package dev.pinglesscracks.mining;

import dev.pinglesscracks.compat.BreakSpeedCompat;
import dev.pinglesscracks.compat.DamageBackend;
import dev.pinglesscracks.compat.SchedulerAdapter;
import dev.pinglesscracks.config.PluginConfig;
import dev.pinglesscracks.model.BlockPosKey;
import dev.pinglesscracks.model.CrackEntry;
import dev.pinglesscracks.model.PlayerMiningState;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Core engine managing persistent block cracks, resumeable PROGRESS mining,
 * LRU caps, decay modes (HOLD/FADE), visibility modes (PRIVATE/PUBLIC/SHARED),
 * and optional per-player client-side instanced block breaks.
 */
public final class CrackManager {

    private static final int MIN_VIRTUAL_ENTITY_ID = 1_000_000_000;
    private static final int MAX_VIRTUAL_ENTITY_ID = 1_999_999_999;

    private final Plugin plugin;
    private final SchedulerAdapter scheduler;
    private final BreakSpeedCompat breakSpeedCompat;
    private final MiningSpeedCalculator speedCalculator;
    private final Enchantment unbreakingEnchant;
    private final Particle blockBreakParticle;

    private volatile PluginConfig config;
    private volatile DamageBackend backend;
    private SchedulerAdapter.TaskHandle tickTask;

    private final AtomicInteger entityIdCounter = new AtomicInteger(MIN_VIRTUAL_ENTITY_ID);
    private final ConcurrentHashMap<UUID, PlayerMiningState> playerStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<UUID, ConcurrentHashMap<BlockPosKey, CrackEntry>> privateCracks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<BlockPosKey, CrackEntry> sharedCracks = new ConcurrentHashMap<>();
    private final Set<UUID> toggledOffPlayers = ConcurrentHashMap.newKeySet();
    private final Set<BlockPosKey> internalBreakGuard = ConcurrentHashMap.newKeySet();

    public CrackManager(Plugin plugin,
                        PluginConfig config,
                        SchedulerAdapter scheduler,
                        BreakSpeedCompat breakSpeedCompat,
                        MiningSpeedCalculator speedCalculator) {
        this.plugin = plugin;
        this.config = config;
        this.scheduler = scheduler;
        this.breakSpeedCompat = breakSpeedCompat;
        this.speedCalculator = speedCalculator;
        this.unbreakingEnchant = findUnbreaking();
        this.blockBreakParticle = findBlockParticle();
    }

    public void setBackend(DamageBackend backend) {
        this.backend = backend;
    }

    public DamageBackend getBackend() {
        return backend;
    }

    public PluginConfig getConfig() {
        return config;
    }

    public void start() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        tickTask = scheduler.runGlobalTimer(this::tickAll, 1L, 1L);
    }

    public void reloadConfig(PluginConfig newConfig) {
        clearAll();
        this.config = newConfig;
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        clearAll();
        for (Player player : Bukkit.getOnlinePlayers()) {
            PlayerMiningState state = playerStates.get(player.getUniqueId());
            if (state != null && state.breakSpeedSuppressed) {
                scheduler.runEntity(player, () -> breakSpeedCompat.restore(player));
                state.breakSpeedSuppressed = false;
            }
        }
        playerStates.clear();
    }

    public boolean togglePlayer(UUID playerId) {
        if (toggledOffPlayers.remove(playerId)) {
            return true; // enabled
        }
        toggledOffPlayers.add(playerId);
        clearPlayer(playerId);
        return false; // disabled
    }

    public boolean isEnabledForPlayer(Player player) {
        PluginConfig cfg = this.config;
        if (player == null || !player.isOnline()) return false;
        if (toggledOffPlayers.contains(player.getUniqueId())) return false;
        if (cfg.ignoredGameModes.contains(player.getGameMode())) return false;
        if (player.hasPermission("pingless.bypass")) return false;
        if (cfg.requirePermission && !player.hasPermission("pingless.use")) return false;
        return cfg.isWorldEnabled(player.getWorld());
    }

    public boolean isInternalBreak(BlockPosKey pos) {
        return internalBreakGuard.contains(pos);
    }

    public boolean isBlockOnClientCooldown(Player player, BlockPosKey pos) {
        PlayerMiningState state = playerStates.get(player.getUniqueId());
        if (state == null) return false;
        Long until = state.instancedBlocks.get(pos);
        if (until == null) return false;
        if (System.currentTimeMillis() >= until) {
            state.instancedBlocks.remove(pos);
            return false;
        }
        return true;
    }

    public int getActiveCrackCount() {
        int count = sharedCracks.size();
        for (ConcurrentHashMap<BlockPosKey, CrackEntry> map : privateCracks.values()) {
            count += map.size();
        }
        return count;
    }

    public int getInstancedBlockCount() {
        int count = 0;
        for (PlayerMiningState state : playerStates.values()) {
            count += state.instancedBlocks.size();
        }
        return count;
    }

    // -------------------------------------------------------------------------
    // Dig lifecycle entry points (called from Bukkit events or PacketEvents)
    // -------------------------------------------------------------------------

    public void handlePacketStartDig(Player player, BlockPosKey pos) {
        if (!isEnabledForPlayer(player)) return;
        World world = Bukkit.getWorld(pos.worldId());
        if (world == null || !world.isChunkLoaded(pos.chunkX(), pos.chunkZ())) return;
        if (isBlockOnClientCooldown(player, pos)) {
            resendReplacementIfNeeded(player, pos);
            return;
        }
        Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        startMining(player, block, pos, null);
    }

    public void handlePacketAbortDig(Player player, BlockPosKey pos) {
        stopMining(player, pos, false);
    }

    public void handlePacketFinishDig(Player player, BlockPosKey pos) {
        PluginConfig cfg = this.config;
        if (cfg.miningMode == PluginConfig.MiningMode.VISUAL) {
            clearCrackAt(player, pos);
            stopMining(player, pos, true);
        } else {
            // In PROGRESS mode, server determines actual break completion.
            PlayerMiningState state = playerStates.get(player.getUniqueId());
            if (state != null && pos.equals(state.activeBlock)) {
                state.lastDigPacketMillis = System.currentTimeMillis();
            }
        }
    }

    public void handleBukkitStartDig(Player player, Block block, BlockFace hitFace) {
        if (!isEnabledForPlayer(player)) return;
        BlockPosKey pos = BlockPosKey.fromBlock(block);
        if (isBlockOnClientCooldown(player, pos)) {
            resendReplacementIfNeeded(player, pos);
            return;
        }
        startMining(player, block, pos, hitFace);
    }

    public void handleBukkitAbortDig(Player player, Block block) {
        stopMining(player, BlockPosKey.fromBlock(block), false);
    }

    public void handleBlockBroken(Player player, Block block) {
        BlockPosKey pos = BlockPosKey.fromBlock(block);
        if (isInternalBreak(pos)) return;
        clearBlockAllOwners(pos);
        if (player != null) {
            PlayerMiningState state = playerStates.get(player.getUniqueId());
            if (state != null && pos.equals(state.activeBlock)) {
                state.diggingActive = false;
                state.activeBlock = null;
                restoreBreakSpeedIfNeeded(player, state);
            }
        }
    }

    public void handleWorldBlockChanged(BlockPosKey pos) {
        if (!config.resetOnBlockChange) return;
        clearBlockAllOwners(pos);
        for (PlayerMiningState state : playerStates.values()) {
            state.instancedBlocks.remove(pos);
            if (pos.equals(state.activeBlock)) {
                state.diggingActive = false;
                state.activeBlock = null;
            }
        }
    }

    public void handleChunkUnload(UUID worldId, int chunkX, int chunkZ) {
        if (!config.resetOnChunkUnload) return;
        List<BlockPosKey> sharedRemove = new ArrayList<>();
        for (BlockPosKey key : sharedCracks.keySet()) {
            if (key.worldId().equals(worldId) && key.chunkX() == chunkX && key.chunkZ() == chunkZ) {
                sharedRemove.add(key);
            }
        }
        for (BlockPosKey key : sharedRemove) {
            CrackEntry entry = sharedCracks.remove(key);
            if (entry != null) clearEntryPackets(entry);
        }
        for (Map.Entry<UUID, ConcurrentHashMap<BlockPosKey, CrackEntry>> mapEntry : privateCracks.entrySet()) {
            ConcurrentHashMap<BlockPosKey, CrackEntry> playerMap = mapEntry.getValue();
            List<BlockPosKey> removeList = new ArrayList<>();
            for (BlockPosKey key : playerMap.keySet()) {
                if (key.worldId().equals(worldId) && key.chunkX() == chunkX && key.chunkZ() == chunkZ) {
                    removeList.add(key);
                }
            }
            PlayerMiningState state = playerStates.get(mapEntry.getKey());
            for (BlockPosKey key : removeList) {
                CrackEntry entry = playerMap.remove(key);
                if (entry != null) clearEntryPackets(entry);
                if (state != null) state.removeCrack(key);
            }
        }
        for (PlayerMiningState state : playerStates.values()) {
            state.instancedBlocks.keySet().removeIf(k ->
                    k.worldId().equals(worldId) && k.chunkX() == chunkX && k.chunkZ() == chunkZ);
        }
    }

    public void handlePlayerQuit(Player player) {
        UUID id = player.getUniqueId();
        PlayerMiningState state = playerStates.get(id);
        if (state != null && state.breakSpeedSuppressed) {
            breakSpeedCompat.restore(player);
            state.breakSpeedSuppressed = false;
        }
        if (config.resetOnQuit) {
            clearPlayer(id);
            playerStates.remove(id);
        } else if (state != null) {
            state.diggingActive = false;
            state.activeBlock = null;
        }
    }

    public void handleWorldChange(Player player) {
        PlayerMiningState state = playerStates.get(player.getUniqueId());
        if (state != null) {
            state.diggingActive = false;
            state.activeBlock = null;
            restoreBreakSpeedIfNeeded(player, state);
            state.instancedBlocks.clear();
        }
    }

    private void startMining(Player player, Block block, BlockPosKey pos, BlockFace hitFace) {
        PluginConfig cfg = this.config;
        if (!cfg.isBlockTracked(block)) {
            // Switching to a non-tracked block: release previous active block and restore speed!
            PlayerMiningState state = playerStates.get(player.getUniqueId());
            if (state != null) {
                if (state.activeBlock != null) {
                    stopMining(player, state.activeBlock, false);
                }
                restoreBreakSpeedIfNeeded(player, state);
            }
            return;
        }

        if (cfg.ignoreInstantBreak) {
            ItemStack tool = player.getInventory().getItemInMainHand();
            double perTick = speedCalculator.calculateProgressPerTick(player, block, tool, cfg);
            if (perTick >= 1.0) {
                return;
            }
        }

        long now = System.currentTimeMillis();
        PlayerMiningState state = playerStates.computeIfAbsent(player.getUniqueId(), PlayerMiningState::new);

        // If switching from a different block, freeze the previous one immediately.
        if (state.activeBlock != null && !state.activeBlock.equals(pos)) {
            markEntryStopped(player.getUniqueId(), state.activeBlock, now, true);
        }

        CrackEntry entry = getOrCreateEntry(player, pos, block.getType(), now);
        entry.activelyMined = true;
        entry.lastHitMillis = now;
        // If resuming after partial fade, keep current visible progress!
        if (entry.progress < 0.0) entry.progress = 0.0;
        entry.peakProgress = entry.progress;

        // In VISUAL mode, vanilla restarts breaking from 0%, so clear any old virtual
        // overlay and reset tracked progress to match the fresh vanilla dig.
        if (cfg.miningMode == PluginConfig.MiningMode.VISUAL) {
            entry.progress = 0.0;
            entry.peakProgress = 0.0;
            if (entry.lastSentStage >= 0) {
                sendStageToPlayer(player, entry, -1);
                entry.lastSentStage = -1;
            }
        } else if (cfg.miningMode == PluginConfig.MiningMode.PROGRESS) {
            suppressBreakSpeedIfNeeded(player, state);
            int stage = CrackEntry.progressToStage(entry.progress);
            if (stage >= 0) {
                broadcastStage(entry, player, stage, now);
            }
        }

        state.activeBlock = pos;
        if (hitFace != null) {
            state.lastHitFace = hitFace;
        }
        state.miningTicks = 0;
        state.diggingActive = true;
        state.lastDigPacketMillis = now;
        state.touchCrack(pos);
        if (cfg.miningMode == PluginConfig.MiningMode.PROGRESS && cfg.showMiningParticles) {
            spawnMiningHitParticles(player, block, pos, state, maxReachFor(player, cfg), cfg, 3);
        }
        enforcePlayerCap(player.getUniqueId(), state, cfg);
        enforceGlobalCap(cfg);
    }

    private void stopMining(Player player, BlockPosKey pos, boolean finished) {
        PlayerMiningState state = playerStates.get(player.getUniqueId());
        if (state == null) return;
        long now = System.currentTimeMillis();
        if (pos.equals(state.activeBlock)) {
            state.diggingActive = false;
            state.activeBlock = null;
            restoreBreakSpeedIfNeeded(player, state);
        }
        if (!finished) {
            markEntryStopped(player.getUniqueId(), pos, now, true);
        }
    }

    private void markEntryStopped(UUID playerId, BlockPosKey pos, long now, boolean showImmediately) {
        CrackEntry entry = findEntry(playerId, pos);
        if (entry == null) return;
        entry.activelyMined = false;
        entry.lastHitMillis = now;
        entry.peakProgress = Math.max(0.0, Math.min(1.0, entry.progress));

        if (entry.peakProgress <= 0.0) {
            removeEntry(playerId, pos, entry);
            return;
        }

        if (showImmediately) {
            int stage = CrackEntry.progressToStage(entry.peakProgress);
            if (stage >= 0) {
                Player owner = Bukkit.getPlayer(playerId);
                broadcastStage(entry, owner, stage, now);
            }
        }
    }

    // -------------------------------------------------------------------------
    // Periodic tick engine (zero overhead when idle)
    // -------------------------------------------------------------------------

    private void tickAll() {
        if (playerStates.isEmpty() && privateCracks.isEmpty() && sharedCracks.isEmpty()) {
            return;
        }
        long now = System.currentTimeMillis();
        PluginConfig cfg = this.config;
        long graceMillis = cfg.progressGraceTicks * 50L;
        long refreshMillis = cfg.refreshIntervalTicks * 50L;

        // 1. Advance active miners & respawn expired instanced blocks.
        for (PlayerMiningState state : playerStates.values()) {
            boolean hasActive = state.diggingActive && state.activeBlock != null;
            boolean hasInstanced = !state.instancedBlocks.isEmpty();
            if (!hasActive && !hasInstanced) continue;

            Player player = Bukkit.getPlayer(state.playerId);
            if (player == null || !player.isOnline()) {
                if (cfg.resetOnQuit) {
                    clearPlayer(state.playerId);
                    playerStates.remove(state.playerId);
                }
                continue;
            }

            if (hasInstanced) {
                List<BlockPosKey> ready = null;
                for (Map.Entry<BlockPosKey, Long> e : state.instancedBlocks.entrySet()) {
                    if (now >= e.getValue()) {
                        if (ready == null) ready = new ArrayList<>();
                        ready.add(e.getKey());
                    }
                }
                if (ready != null) {
                    final List<BlockPosKey> toRestore = ready;
                    for (BlockPosKey pos : toRestore) {
                        state.instancedBlocks.remove(pos);
                        restoreInstancedBlock(player, pos, cfg);
                    }
                }
            }

            if (hasActive) {
                final BlockPosKey targetPos = state.activeBlock;
                scheduler.runEntity(player, () -> tickActiveMiner(player, state, targetPos, cfg, now, graceMillis, refreshMillis));
            }
        }

        // 2. Decay & refresh idle cracks (shared + private).
        tickIdleShared(cfg, now, refreshMillis);
        tickIdlePrivate(cfg, now, refreshMillis);
    }

    private void tickActiveMiner(Player player,
                                 PlayerMiningState state,
                                 BlockPosKey pos,
                                 PluginConfig cfg,
                                 long now,
                                 long graceMillis,
                                 long refreshMillis) {
        if (!player.isOnline() || !state.diggingActive || !pos.equals(state.activeBlock)) return;
        if (!isEnabledForPlayer(player)) {
            stopMining(player, pos, false);
            return;
        }
        if (isBlockOnClientCooldown(player, pos)) {
            stopMining(player, pos, false);
            return;
        }

        // Validate reach server-side.
        double maxReach = breakSpeedCompat.getInteractionRange(player) + cfg.reachTolerance;
        if (pos.distanceSquared(player.getEyeLocation()) > maxReach * maxReach) {
            stopMining(player, pos, false);
            return;
        }

        World world = Bukkit.getWorld(pos.worldId());
        if (world == null || !world.isChunkLoaded(pos.chunkX(), pos.chunkZ())) {
            stopMining(player, pos, true);
            clearBlockAllOwners(pos);
            return;
        }

        Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
        if (!cfg.isBlockTracked(block)) {
            stopMining(player, pos, true);
            clearBlockAllOwners(pos);
            return;
        }

        // Respect configured break cooldown between blocks in PROGRESS mode.
        if (cfg.miningMode == PluginConfig.MiningMode.PROGRESS && cfg.breakCooldownTicks > 0) {
            if (now - state.lastBreakMillis < cfg.breakCooldownTicks * 50L) {
                return;
            }
        }

        // Wait gracefully if aborted very recently? (diggingActive is already false on abort)
        if (graceMillis > 0 && now - state.lastDigPacketMillis < graceMillis) {
            // Active packet window is fresh.
        }

        CrackEntry entry = findEntry(player.getUniqueId(), pos);
        if (entry == null) {
            stopMining(player, pos, true);
            return;
        }

        ItemStack tool = player.getInventory().getItemInMainHand();
        double delta = speedCalculator.calculateProgressPerTick(player, block, tool, cfg);
        entry.progress = Math.min(1.0, entry.progress + delta);
        entry.peakProgress = entry.progress;
        entry.lastHitMillis = now;
        entry.activelyMined = true;

        int stage = CrackEntry.progressToStage(entry.progress);
        state.miningTicks++;
        if (cfg.miningMode == PluginConfig.MiningMode.PROGRESS) {
            if (entry.progress >= 1.0) {
                completeProgressBreak(player, state, block, pos, entry, tool, cfg, now);
                return;
            }
            if (cfg.showMiningParticles) {
                spawnMiningHitParticles(player, block, pos, state, maxReach, cfg, 2);
            }
            if (cfg.playHitSound && (state.miningTicks % 4 == 0)) {
                playMiningHitSound(player, block, cfg);
            }
            if (stage != entry.lastSentStage || now - entry.lastRefreshMillis >= refreshMillis) {
                broadcastStage(entry, player, stage, now);
            }
        } else {
            // VISUAL mode: don't overlay on the miner themselves; only show nearby players in PUBLIC mode.
            if (cfg.visibilityMode != PluginConfig.VisibilityMode.PRIVATE) {
                if (stage != entry.lastSentStage || now - entry.lastRefreshMillis >= refreshMillis) {
                    broadcastStageExcluding(entry, player.getUniqueId(), stage, now);
                }
            }
        }
    }

    private void completeProgressBreak(Player player,
                                       PlayerMiningState state,
                                       Block block,
                                       BlockPosKey pos,
                                       CrackEntry entry,
                                       ItemStack tool,
                                       PluginConfig cfg,
                                       long now) {
        state.lastBreakMillis = now;
        state.diggingActive = false;
        state.activeBlock = null;
        restoreBreakSpeedIfNeeded(player, state);

        clearEntryPackets(entry);
        removeEntry(player.getUniqueId(), pos, entry);

        // Fire standard BlockBreakEvent so WorldGuard, CoreProtect, Towny, Jobs, etc. work natively.
        internalBreakGuard.add(pos);
        try {
            BlockBreakEvent breakEvent = new BlockBreakEvent(block, player);
            Bukkit.getPluginManager().callEvent(breakEvent);
            if (breakEvent.isCancelled()) {
                return;
            }

            if (cfg.clientSideBreakEnabled) {
                applyClientSideBreak(player, state, block, pos, tool, breakEvent, cfg, now);
            } else {
                // Normal world break with drops + sound + particles + XP + tool durability.
                if (breakEvent.isDropItems()) {
                    spawnBreakEffects(player, block, true);
                    int exp = breakEvent.getExpToDrop();
                    block.breakNaturally(tool);
                    if (exp > 0) {
                        spawnXp(block.getLocation().add(0.5, 0.5, 0.5), exp);
                    }
                } else {
                    spawnBreakEffects(player, block, true);
                    block.setType(Material.AIR);
                }
                if (cfg.damageTool) {
                    damageHeldTool(player, tool);
                }
            }
        } finally {
            internalBreakGuard.remove(pos);
        }
    }

    private void applyClientSideBreak(Player player,
                                      PlayerMiningState state,
                                      Block block,
                                      BlockPosKey pos,
                                      ItemStack tool,
                                      BlockBreakEvent breakEvent,
                                      PluginConfig cfg,
                                      long now) {
        if (breakEvent.isDropItems()) {
            Collection<ItemStack> drops = block.getDrops(tool, player);
            Location dropLoc = block.getLocation().add(0.5, 0.5, 0.5);
            for (ItemStack drop : drops) {
                if (drop == null || drop.getType().isAir() || drop.getAmount() <= 0) continue;
                if (cfg.autoPickup) {
                    Map<Integer, ItemStack> overflow = player.getInventory().addItem(drop);
                    for (ItemStack left : overflow.values()) {
                        block.getWorld().dropItemNaturally(player.getLocation(), left);
                    }
                } else {
                    block.getWorld().dropItemNaturally(dropLoc, drop);
                }
            }
        }

        if (cfg.awardXp && breakEvent.getExpToDrop() > 0) {
            spawnXp(player.getLocation().add(0.0, 0.5, 0.0), breakEvent.getExpToDrop());
        }

        if (cfg.damageTool) {
            damageHeldTool(player, tool);
        }

        if (cfg.playEffects) {
            spawnBreakEffects(player, block, false);
        }

        state.instancedBlocks.put(pos, now + cfg.respawnMillis);
        sendBlockChangeSafe(player, block.getLocation(), cfg.replacementBlock.createBlockData());
    }

    private void restoreInstancedBlock(Player player, BlockPosKey pos, PluginConfig cfg) {
        World world = Bukkit.getWorld(pos.worldId());
        if (world == null || !world.isChunkLoaded(pos.chunkX(), pos.chunkZ())) return;
        scheduler.runRegion(world, pos.chunkX(), pos.chunkZ(), () -> {
            if (!player.isOnline()) return;
            BlockData realData = world.getBlockAt(pos.x(), pos.y(), pos.z()).getBlockData();
            scheduler.runEntity(player, () -> {
                if (!player.isOnline()) return;
                sendBlockChangeSafe(player, pos.toLocation(world), realData);
                if (cfg.playRespawnSound) {
                    player.playSound(pos.toLocation(world), Sound.BLOCK_STONE_PLACE, 0.5f, 1.2f);
                }
            });
        });
    }

    private void resendReplacementIfNeeded(Player player, BlockPosKey pos) {
        World world = Bukkit.getWorld(pos.worldId());
        if (world == null) return;
        sendBlockChangeSafe(player, pos.toLocation(world), config.replacementBlock.createBlockData());
    }

    private void tickIdleShared(PluginConfig cfg, long now, long refreshMillis) {
        if (sharedCracks.isEmpty()) return;
        List<BlockPosKey> expired = null;
        for (CrackEntry entry : sharedCracks.values()) {
            if (entry.activelyMined) continue;
            if (!processIdleEntry(entry, null, cfg, now, refreshMillis)) {
                if (expired == null) expired = new ArrayList<>();
                expired.add(entry.pos);
            }
        }
        if (expired != null) {
            for (BlockPosKey key : expired) {
                CrackEntry removed = sharedCracks.remove(key);
                if (removed != null) clearEntryPackets(removed);
            }
        }
    }

    private void tickIdlePrivate(PluginConfig cfg, long now, long refreshMillis) {
        if (privateCracks.isEmpty()) return;
        for (Map.Entry<UUID, ConcurrentHashMap<BlockPosKey, CrackEntry>> mapEntry : privateCracks.entrySet()) {
            UUID ownerId = mapEntry.getKey();
            ConcurrentHashMap<BlockPosKey, CrackEntry> map = mapEntry.getValue();
            if (map.isEmpty()) {
                privateCracks.remove(ownerId, map);
                continue;
            }
            Player owner = Bukkit.getPlayer(ownerId);
            List<BlockPosKey> expired = null;
            for (CrackEntry entry : map.values()) {
                if (entry.activelyMined) continue;
                if (!processIdleEntry(entry, owner, cfg, now, refreshMillis)) {
                    if (expired == null) expired = new ArrayList<>();
                    expired.add(entry.pos);
                }
            }
            if (expired != null) {
                PlayerMiningState state = playerStates.get(ownerId);
                for (BlockPosKey key : expired) {
                    CrackEntry removed = map.remove(key);
                    if (removed != null) clearEntryPackets(removed);
                    if (state != null) state.removeCrack(key);
                }
            }
        }
    }

    /**
     * @return true to keep entry alive, false if expired and should be removed.
     */
    private boolean processIdleEntry(CrackEntry entry,
                                     Player owner,
                                     PluginConfig cfg,
                                     long now,
                                     long refreshMillis) {
        long elapsed = now - entry.lastHitMillis;
        if (elapsed >= cfg.crackDurationMillis) {
            return false;
        }

        double displayProgress = entry.peakProgress;
        if (cfg.decayMode == PluginConfig.DecayMode.FADE && elapsed > cfg.decayDelayMillis) {
            long fadeWindow = Math.max(1L, cfg.crackDurationMillis - cfg.decayDelayMillis);
            double ratio = 1.0 - ((double) (elapsed - cfg.decayDelayMillis) / (double) fadeWindow);
            displayProgress = Math.max(0.0, entry.peakProgress * ratio);
            // Update stored progress smoothly in PROGRESS mode so resuming matches the visible crack!
            if (cfg.miningMode == PluginConfig.MiningMode.PROGRESS) {
                entry.progress = displayProgress;
            }
        }

        int stage = CrackEntry.progressToStage(displayProgress);
        if (stage < 0) {
            return false;
        }

        if (stage != entry.lastSentStage || now - entry.lastRefreshMillis >= refreshMillis) {
            broadcastStage(entry, owner, stage, now);
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Clearing & caps
    // -------------------------------------------------------------------------

    public int clearAll() {
        int count = 0;
        for (CrackEntry entry : sharedCracks.values()) {
            clearEntryPackets(entry);
            count++;
        }
        sharedCracks.clear();

        for (ConcurrentHashMap<BlockPosKey, CrackEntry> map : privateCracks.values()) {
            for (CrackEntry entry : map.values()) {
                clearEntryPackets(entry);
                count++;
            }
            map.clear();
        }
        privateCracks.clear();

        for (PlayerMiningState state : playerStates.values()) {
            state.recentCracks.clear();
            state.diggingActive = false;
            state.activeBlock = null;
            Player p = Bukkit.getPlayer(state.playerId);
            if (p != null && p.isOnline()) {
                restoreBreakSpeedIfNeeded(p, state);
            }
        }
        return count;
    }

    public int clearAllInstanced() {
        int count = 0;
        PluginConfig cfg = this.config;
        for (PlayerMiningState state : playerStates.values()) {
            if (state.instancedBlocks.isEmpty()) continue;
            Player p = Bukkit.getPlayer(state.playerId);
            for (BlockPosKey pos : state.instancedBlocks.keySet()) {
                count++;
                if (p != null && p.isOnline()) {
                    restoreInstancedBlock(p, pos, cfg);
                }
            }
            state.instancedBlocks.clear();
        }
        return count;
    }

    public int clearPlayer(UUID playerId) {
        int count = 0;
        ConcurrentHashMap<BlockPosKey, CrackEntry> map = privateCracks.remove(playerId);
        if (map != null) {
            for (CrackEntry entry : map.values()) {
                clearEntryPackets(entry);
                count++;
            }
            map.clear();
        }
        PlayerMiningState state = playerStates.get(playerId);
        if (state != null) {
            state.recentCracks.clear();
            state.diggingActive = false;
            state.activeBlock = null;
            Player p = Bukkit.getPlayer(playerId);
            if (p != null && p.isOnline()) {
                restoreBreakSpeedIfNeeded(p, state);
                for (BlockPosKey pos : state.instancedBlocks.keySet()) {
                    restoreInstancedBlock(p, pos, config);
                }
            }
            state.instancedBlocks.clear();
        }
        return count;
    }

    private void clearCrackAt(Player player, BlockPosKey pos) {
        if (config.visibilityMode == PluginConfig.VisibilityMode.SHARED) {
            CrackEntry removed = sharedCracks.remove(pos);
            if (removed != null) clearEntryPackets(removed);
            return;
        }
        ConcurrentHashMap<BlockPosKey, CrackEntry> map = privateCracks.get(player.getUniqueId());
        if (map != null) {
            CrackEntry removed = map.remove(pos);
            if (removed != null) clearEntryPackets(removed);
        }
        PlayerMiningState state = playerStates.get(player.getUniqueId());
        if (state != null) state.removeCrack(pos);
    }

    private void clearBlockAllOwners(BlockPosKey pos) {
        CrackEntry shared = sharedCracks.remove(pos);
        if (shared != null) clearEntryPackets(shared);

        for (Map.Entry<UUID, ConcurrentHashMap<BlockPosKey, CrackEntry>> mapEntry : privateCracks.entrySet()) {
            CrackEntry removed = mapEntry.getValue().remove(pos);
            if (removed != null) {
                clearEntryPackets(removed);
                PlayerMiningState state = playerStates.get(mapEntry.getKey());
                if (state != null) state.removeCrack(pos);
            }
        }
    }

    private void enforcePlayerCap(UUID playerId, PlayerMiningState state, PluginConfig cfg) {
        if (cfg.visibilityMode == PluginConfig.VisibilityMode.SHARED) return;
        ConcurrentHashMap<BlockPosKey, CrackEntry> map = privateCracks.get(playerId);
        if (map == null) return;
        int safety = map.size() + 2;
        while (map.size() > cfg.maxBlocksPerPlayer && safety-- > 0) {
            BlockPosKey oldest = state.recentCracks.pollFirst();
            if (oldest == null) break;
            if (oldest.equals(state.activeBlock)) {
                state.recentCracks.addLast(oldest);
                continue;
            }
            CrackEntry removed = map.remove(oldest);
            if (removed != null) clearEntryPackets(removed);
        }
    }

    private void enforceGlobalCap(PluginConfig cfg) {
        int current = getActiveCrackCount();
        while (current > cfg.maxBlocksGlobal) {
            CrackEntry oldestEntry = null;
            UUID oldestOwner = null;
            long oldestTime = Long.MAX_VALUE;

            for (CrackEntry entry : sharedCracks.values()) {
                if (!entry.activelyMined && entry.lastHitMillis < oldestTime) {
                    oldestTime = entry.lastHitMillis;
                    oldestEntry = entry;
                    oldestOwner = null;
                }
            }
            for (Map.Entry<UUID, ConcurrentHashMap<BlockPosKey, CrackEntry>> mapEntry : privateCracks.entrySet()) {
                for (CrackEntry entry : mapEntry.getValue().values()) {
                    if (!entry.activelyMined && entry.lastHitMillis < oldestTime) {
                        oldestTime = entry.lastHitMillis;
                        oldestEntry = entry;
                        oldestOwner = mapEntry.getKey();
                    }
                }
            }
            if (oldestEntry == null) break;
            clearEntryPackets(oldestEntry);
            removeEntry(oldestOwner, oldestEntry.pos, oldestEntry);
            current--;
        }
    }

    // -------------------------------------------------------------------------
    // Entry & packet helpers
    // -------------------------------------------------------------------------

    private CrackEntry getOrCreateEntry(Player player, BlockPosKey pos, Material blockType, long now) {
        if (config.visibilityMode == PluginConfig.VisibilityMode.SHARED) {
            return sharedCracks.computeIfAbsent(pos,
                    k -> new CrackEntry(k, null, blockType, nextVirtualEntityId(), now));
        }
        ConcurrentHashMap<BlockPosKey, CrackEntry> map =
                privateCracks.computeIfAbsent(player.getUniqueId(), id -> new ConcurrentHashMap<>());
        return map.computeIfAbsent(pos,
                k -> new CrackEntry(k, player.getUniqueId(), blockType, nextVirtualEntityId(), now));
    }

    private CrackEntry findEntry(UUID playerId, BlockPosKey pos) {
        if (config.visibilityMode == PluginConfig.VisibilityMode.SHARED) {
            return sharedCracks.get(pos);
        }
        ConcurrentHashMap<BlockPosKey, CrackEntry> map = privateCracks.get(playerId);
        return map == null ? null : map.get(pos);
    }

    private void removeEntry(UUID ownerId, BlockPosKey pos, CrackEntry entry) {
        if (ownerId == null) {
            sharedCracks.remove(pos, entry);
        } else {
            ConcurrentHashMap<BlockPosKey, CrackEntry> map = privateCracks.get(ownerId);
            if (map != null) map.remove(pos, entry);
            PlayerMiningState state = playerStates.get(ownerId);
            if (state != null) state.removeCrack(pos);
        }
    }

    private void broadcastStage(CrackEntry entry, Player owner, int stage, long now) {
        PluginConfig cfg = this.config;
        entry.lastSentStage = stage;
        entry.lastRefreshMillis = now;

        if (cfg.visibilityMode == PluginConfig.VisibilityMode.PRIVATE) {
            if (owner != null && owner.isOnline()) {
                sendStageToPlayer(owner, entry, stage);
            }
            return;
        }

        World world = Bukkit.getWorld(entry.pos.worldId());
        if (world == null) return;
        Location loc = entry.pos.toLocation(world);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getWorld().getUID().equals(entry.pos.worldId())) continue;
            if (entry.pos.distanceSquared(p.getLocation()) <= cfg.viewDistanceSquared) {
                entry.viewers.add(p.getUniqueId());
                scheduler.runEntity(p, () -> sendStageRaw(p, loc, entry.virtualEntityId, stage));
            }
        }
    }

    private void broadcastStageExcluding(CrackEntry entry, UUID excludedPlayerId, int stage, long now) {
        PluginConfig cfg = this.config;
        entry.lastSentStage = stage;
        entry.lastRefreshMillis = now;
        World world = Bukkit.getWorld(entry.pos.worldId());
        if (world == null) return;
        Location loc = entry.pos.toLocation(world);
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.getUniqueId().equals(excludedPlayerId)) continue;
            if (!p.getWorld().getUID().equals(entry.pos.worldId())) continue;
            if (entry.pos.distanceSquared(p.getLocation()) <= cfg.viewDistanceSquared) {
                entry.viewers.add(p.getUniqueId());
                scheduler.runEntity(p, () -> sendStageRaw(p, loc, entry.virtualEntityId, stage));
            }
        }
    }

    private void sendStageToPlayer(Player player, CrackEntry entry, int stage) {
        World world = Bukkit.getWorld(entry.pos.worldId());
        if (world == null) return;
        entry.viewers.add(player.getUniqueId());
        Location loc = entry.pos.toLocation(world);
        scheduler.runEntity(player, () -> sendStageRaw(player, loc, entry.virtualEntityId, stage));
    }

    private void clearEntryPackets(CrackEntry entry) {
        World world = Bukkit.getWorld(entry.pos.worldId());
        if (world == null) {
            entry.viewers.clear();
            return;
        }
        Location loc = entry.pos.toLocation(world);
        for (UUID viewerId : entry.viewers) {
            Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer != null && viewer.isOnline()) {
                scheduler.runEntity(viewer, () -> sendStageRaw(viewer, loc, entry.virtualEntityId, -1));
            }
        }
        entry.viewers.clear();
        entry.lastSentStage = -1;
    }

    private void sendStageRaw(Player player, Location loc, int entityId, int stage) {
        DamageBackend activeBackend = this.backend;
        if (activeBackend == null || !player.isOnline()) return;
        if (!player.getWorld().getUID().equals(loc.getWorld().getUID())) return;
        activeBackend.sendBlockDamage(player, loc, entityId, stage);
    }

    private void suppressBreakSpeedIfNeeded(Player player, PlayerMiningState state) {
        if (!state.breakSpeedSuppressed) {
            breakSpeedCompat.suppress(player);
            state.breakSpeedSuppressed = true;
        }
    }

    private void restoreBreakSpeedIfNeeded(Player player, PlayerMiningState state) {
        if (state.breakSpeedSuppressed) {
            breakSpeedCompat.restore(player);
            state.breakSpeedSuppressed = false;
        }
    }

    private int nextVirtualEntityId() {
        while (true) {
            int current = entityIdCounter.get();
            int next = (current >= MAX_VIRTUAL_ENTITY_ID) ? MIN_VIRTUAL_ENTITY_ID : current + 1;
            if (entityIdCounter.compareAndSet(current, next)) {
                return current;
            }
        }
    }

    private void damageHeldTool(Player player, ItemStack tool) {
        if (tool == null || tool.getType().isAir()) return;
        if (tool.getType().getMaxDurability() <= 0) return;
        ItemMeta meta = tool.getItemMeta();
        if (!(meta instanceof Damageable dmg) || meta.isUnbreakable()) return;

        int unbreaking = (unbreakingEnchant != null) ? tool.getEnchantmentLevel(unbreakingEnchant) : 0;
        if (unbreaking > 0 && ThreadLocalRandom.current().nextInt(unbreaking + 1) != 0) {
            return;
        }

        int newDamage = dmg.getDamage() + 1;
        if (newDamage >= tool.getType().getMaxDurability()) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.AIR));
            player.playSound(player.getLocation(), Sound.ENTITY_ITEM_BREAK, 1.0f, 1.0f);
        } else {
            dmg.setDamage(newDamage);
            tool.setItemMeta(dmg);
        }
    }

    private double maxReachFor(Player player, PluginConfig cfg) {
        return breakSpeedCompat.getInteractionRange(player) + cfg.reachTolerance;
    }

    private void spawnMiningHitParticles(Player player,
                                         Block block,
                                         BlockPosKey pos,
                                         PlayerMiningState state,
                                         double maxReach,
                                         PluginConfig cfg,
                                         int count) {
        if (blockBreakParticle == null) return;
        RayTraceResult hit = player.rayTraceBlocks(maxReach, FluidCollisionMode.NEVER);
        Location spawnLoc;
        BlockFace face = state.lastHitFace != null ? state.lastHitFace : BlockFace.UP;
        if (hit != null && hit.getHitBlock() != null && BlockPosKey.fromBlock(hit.getHitBlock()).equals(pos)) {
            if (hit.getHitBlockFace() != null) {
                face = hit.getHitBlockFace();
                state.lastHitFace = face;
            }
            Vector v = hit.getHitPosition();
            spawnLoc = new Location(
                    block.getWorld(),
                    v.getX() + face.getModX() * 0.06,
                    v.getY() + face.getModY() * 0.06,
                    v.getZ() + face.getModZ() * 0.06
            );
        } else {
            // Skip if crosshair moved off this block so particles never float in air.
            return;
        }

        double ox = face.getModX() == 0 ? 0.12 : 0.02;
        double oy = face.getModY() == 0 ? 0.12 : 0.02;
        double oz = face.getModZ() == 0 ? 0.12 : 0.02;
        BlockData data = block.getBlockData();
        if (cfg.visibilityMode == PluginConfig.VisibilityMode.PRIVATE) {
            player.spawnParticle(blockBreakParticle, spawnLoc, count, ox, oy, oz, 0.02, data);
        } else {
            block.getWorld().spawnParticle(blockBreakParticle, spawnLoc, count, ox, oy, oz, 0.02, data);
        }
    }

    private static void playMiningHitSound(Player player, Block block, PluginConfig cfg) {
        SoundGroup group = block.getBlockData().getSoundGroup();
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        float vol = (group.getVolume() + 1.0f) / 8.0f;
        float pitch = group.getPitch() * 0.5f;
        if (cfg.visibilityMode == PluginConfig.VisibilityMode.PRIVATE) {
            player.playSound(center, group.getHitSound(), SoundCategory.BLOCKS, vol, pitch);
        } else {
            block.getWorld().playSound(center, group.getHitSound(), SoundCategory.BLOCKS, vol, pitch);
        }
    }

    private void spawnBreakEffects(Player player, Block block, boolean worldWide) {
        Location center = block.getLocation().add(0.5, 0.5, 0.5);
        BlockData data = block.getBlockData();
        Sound breakSound = data.getSoundGroup().getBreakSound();
        if (worldWide) {
            block.getWorld().playSound(center, breakSound, 1.0f, 0.8f);
            if (blockBreakParticle != null) {
                block.getWorld().spawnParticle(blockBreakParticle, center, 16, 0.25, 0.25, 0.25, data);
            }
        } else {
            player.playSound(center, breakSound, 1.0f, 0.8f);
            if (blockBreakParticle != null) {
                player.spawnParticle(blockBreakParticle, center, 16, 0.25, 0.25, 0.25, data);
            }
        }
    }

    private static void spawnXp(Location loc, int amount) {
        World world = loc.getWorld();
        if (world == null || amount <= 0) return;
        world.spawn(loc, ExperienceOrb.class, orb -> orb.setExperience(amount));
    }

    @SuppressWarnings("deprecation")
    private static void sendBlockChangeSafe(Player player, Location loc, BlockData data) {
        if (!player.isOnline() || loc.getWorld() == null) return;
        player.sendBlockChange(loc, data);
    }

    @SuppressWarnings("deprecation")
    private static Enchantment findUnbreaking() {
        try {
            Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("unbreaking"));
            if (e != null) return e;
        } catch (Throwable ignored) {
        }
        return Enchantment.getByName("DURABILITY");
    }

    private static Particle findBlockParticle() {
        for (String name : new String[]{"BLOCK", "BLOCK_CRACK"}) {
            try {
                return Particle.valueOf(name);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return null;
    }
}
