package dev.pinglesscracks.mining;

import dev.pinglesscracks.model.BlockPosKey;
import org.bukkit.block.Block;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.ChunkUnloadEvent;

public final class MiningListener implements Listener {

    private final CrackManager crackManager;

    public MiningListener(CrackManager crackManager) {
        this.crackManager = crackManager;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onBlockDamage(BlockDamageEvent event) {
        if (event.isCancelled() && crackManager.getConfig().respectCancelledEvents) {
            return;
        }
        if (event.getInstaBreak() && crackManager.getConfig().ignoreInstantBreak) {
            return;
        }
        crackManager.handleBukkitStartDig(event.getPlayer(), event.getBlock(), event.getBlockFace());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        BlockPosKey pos = BlockPosKey.fromBlock(event.getBlock());
        if (crackManager.isBlockOnClientCooldown(event.getPlayer(), pos)) {
            event.setCancelled(true);
            return;
        }
        crackManager.handleBlockBroken(event.getPlayer(), event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        for (Block block : event.blockList()) {
            crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(block));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        for (Block block : event.blockList()) {
            crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(block));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonExtend(BlockPistonExtendEvent event) {
        for (Block block : event.getBlocks()) {
            crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(block));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPistonRetract(BlockPistonRetractEvent event) {
        for (Block block : event.getBlocks()) {
            crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(block));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBurn(BlockBurnEvent event) {
        crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockFade(BlockFadeEvent event) {
        crackManager.handleWorldBlockChanged(BlockPosKey.fromBlock(event.getBlock()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        crackManager.handlePlayerQuit(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        crackManager.handleWorldChange(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onChunkUnload(ChunkUnloadEvent event) {
        crackManager.handleChunkUnload(
                event.getWorld().getUID(),
                event.getChunk().getX(),
                event.getChunk().getZ()
        );
    }

    /**
     * Registered only on Spigot/Paper 1.18.1+ where BlockDamageAbortEvent exists.
     */
    public static final class AbortListener implements Listener {
        private final CrackManager crackManager;

        public AbortListener(CrackManager crackManager) {
            this.crackManager = crackManager;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onBlockDamageAbort(BlockDamageAbortEvent event) {
            crackManager.handleBukkitAbortDig(event.getPlayer(), event.getBlock());
        }
    }
}
