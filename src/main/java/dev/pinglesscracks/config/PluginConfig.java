package dev.pinglesscracks.config;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.*;
import java.util.logging.Logger;

public final class PluginConfig {

    public enum MiningMode { VISUAL, PROGRESS }
    public enum DecayMode { HOLD, FADE }
    public enum VisibilityMode { PRIVATE, PUBLIC, SHARED }
    public enum FilterMode { ALL, WHITELIST, BLACKLIST }

    public final MiningMode miningMode;
    public final int progressGraceTicks;
    public final int breakCooldownTicks;
    public final double reachTolerance;
    public final boolean ignoreInstantBreak;
    public final boolean showMiningParticles;
    public final boolean playHitSound;

    public final boolean customHardnessEnabled;
    public final boolean customHardnessUseToolSpeed;
    public final Map<Material, Double> customBreakSeconds;

    public final double crackDurationSeconds;
    public final long crackDurationMillis;
    public final DecayMode decayMode;
    public final double decayDelaySeconds;
    public final long decayDelayMillis;
    public final int refreshIntervalTicks;
    public final int maxBlocksPerPlayer;
    public final int maxBlocksGlobal;
    public final VisibilityMode visibilityMode;
    public final int viewDistance;
    public final int viewDistanceSquared;

    public final boolean clientSideBreakEnabled;
    public final Material replacementBlock;
    public final double respawnSeconds;
    public final long respawnMillis;
    public final boolean autoPickup;
    public final boolean damageTool;
    public final boolean awardXp;
    public final boolean playEffects;
    public final boolean playRespawnSound;

    public final FilterMode worldFilterMode;
    public final Set<String> worldList;

    public final FilterMode blockFilterMode;
    public final Set<Material> blockSet;

    public final Set<GameMode> ignoredGameModes;
    public final boolean requirePermission;
    public final boolean resetOnQuit;
    public final boolean resetOnChunkUnload;
    public final boolean resetOnBlockChange;
    public final boolean respectCancelledEvents;

    public final boolean usePacketEvents;

    private PluginConfig(FileConfiguration cfg, Logger logger) {
        this.miningMode = parseEnum(cfg.getString("mining.mode"), MiningMode.PROGRESS, logger, "mining.mode");
        this.progressGraceTicks = Math.max(0, cfg.getInt("mining.progress-grace-ticks", 2));
        this.breakCooldownTicks = Math.max(0, cfg.getInt("mining.break-cooldown-ticks", 0));
        this.reachTolerance = Math.max(0.0, cfg.getDouble("mining.reach-tolerance", 1.0));
        this.ignoreInstantBreak = cfg.getBoolean("mining.ignore-instant-break", true);
        this.showMiningParticles = cfg.getBoolean("mining.show-mining-particles", true);
        this.playHitSound = cfg.getBoolean("mining.play-hit-sound", false);

        this.customHardnessEnabled = cfg.getBoolean("mining.custom-hardness.enabled", false);
        this.customHardnessUseToolSpeed = cfg.getBoolean("mining.custom-hardness.use-tool-speed", true);
        Map<Material, Double> hardnessMap = new EnumMap<>(Material.class);
        ConfigurationSection customSec = cfg.getConfigurationSection("mining.custom-hardness.blocks");
        if (customSec != null) {
            for (String key : customSec.getKeys(false)) {
                Material mat = Material.matchMaterial(key.trim().toUpperCase(Locale.ROOT));
                if (mat == null || !mat.isBlock()) {
                    logger.warning("Unknown block in mining.custom-hardness.blocks: " + key);
                    continue;
                }
                double sec = customSec.getDouble(key, -1.0);
                if (sec > 0.0) {
                    hardnessMap.put(mat, sec);
                }
            }
        }
        this.customBreakSeconds = Collections.unmodifiableMap(hardnessMap);

        this.crackDurationSeconds = Math.max(0.1, cfg.getDouble("cracks.duration", 3.0));
        this.crackDurationMillis = Math.round(this.crackDurationSeconds * 1000.0);
        this.decayMode = parseEnum(cfg.getString("cracks.decay-mode"), DecayMode.FADE, logger, "cracks.decay-mode");
        this.decayDelaySeconds = Math.max(0.0, Math.min(this.crackDurationSeconds, cfg.getDouble("cracks.decay-delay", 1.0)));
        this.decayDelayMillis = Math.round(this.decayDelaySeconds * 1000.0);
        this.refreshIntervalTicks = Math.max(1, cfg.getInt("cracks.refresh-interval-ticks", 10));
        this.maxBlocksPerPlayer = Math.max(1, cfg.getInt("cracks.max-blocks-per-player", 8));
        this.maxBlocksGlobal = Math.max(1, cfg.getInt("cracks.max-blocks-global", 512));
        this.visibilityMode = parseEnum(cfg.getString("cracks.visibility"), VisibilityMode.PRIVATE, logger, "cracks.visibility");
        this.viewDistance = Math.max(4, Math.min(128, cfg.getInt("cracks.view-distance", 32)));
        this.viewDistanceSquared = this.viewDistance * this.viewDistance;

        this.clientSideBreakEnabled = cfg.getBoolean("client-side-break.enabled", false);
        String repName = cfg.getString("client-side-break.replacement-block", "BEDROCK");
        Material rep = Material.matchMaterial(repName == null ? "BEDROCK" : repName.trim().toUpperCase(Locale.ROOT));
        if (rep == null || !rep.isBlock()) {
            logger.warning("Invalid client-side-break.replacement-block '" + repName + "', falling back to BEDROCK.");
            rep = Material.BEDROCK;
        }
        this.replacementBlock = rep;
        this.respawnSeconds = Math.max(0.5, cfg.getDouble("client-side-break.respawn-seconds", 10.0));
        this.respawnMillis = Math.round(this.respawnSeconds * 1000.0);
        this.autoPickup = cfg.getBoolean("client-side-break.auto-pickup", true);
        this.damageTool = cfg.getBoolean("client-side-break.damage-tool", true);
        this.awardXp = cfg.getBoolean("client-side-break.award-xp", true);
        this.playEffects = cfg.getBoolean("client-side-break.play-effects", true);
        this.playRespawnSound = cfg.getBoolean("client-side-break.play-respawn-sound", false);

        this.worldFilterMode = parseEnum(cfg.getString("worlds.mode"), FilterMode.ALL, logger, "worlds.mode");
        Set<String> worlds = new HashSet<>();
        for (String w : cfg.getStringList("worlds.list")) {
            if (w != null && !w.isBlank()) {
                worlds.add(w.trim().toLowerCase(Locale.ROOT));
            }
        }
        this.worldList = Collections.unmodifiableSet(worlds);

        this.blockFilterMode = parseEnum(cfg.getString("blocks.mode"), FilterMode.WHITELIST, logger, "blocks.mode");
        Set<Material> blocks = EnumSet.noneOf(Material.class);
        for (String entry : cfg.getStringList("blocks.list")) {
            if (entry == null || entry.isBlank()) continue;
            String normalized = entry.trim().toUpperCase(Locale.ROOT);
            if (normalized.startsWith("#")) {
                addGroupTag(blocks, normalized, logger);
            } else {
                Material mat = Material.matchMaterial(normalized);
                if (mat != null && mat.isBlock()) {
                    blocks.add(mat);
                } else {
                    logger.warning("Unknown block material in blocks.list: " + entry);
                }
            }
        }
        this.blockSet = Collections.unmodifiableSet(blocks);

        Set<GameMode> gmSet = EnumSet.noneOf(GameMode.class);
        for (String gm : cfg.getStringList("limits.ignored-gamemodes")) {
            if (gm == null || gm.isBlank()) continue;
            try {
                gmSet.add(GameMode.valueOf(gm.trim().toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                logger.warning("Unknown gamemode in limits.ignored-gamemodes: " + gm);
            }
        }
        this.ignoredGameModes = Collections.unmodifiableSet(gmSet);
        this.requirePermission = cfg.getBoolean("limits.require-permission", true);
        this.resetOnQuit = cfg.getBoolean("limits.reset-on-quit", true);
        this.resetOnChunkUnload = cfg.getBoolean("limits.reset-on-chunk-unload", true);
        this.resetOnBlockChange = cfg.getBoolean("limits.reset-on-block-change", true);
        this.respectCancelledEvents = cfg.getBoolean("limits.respect-cancelled-events", true);

        this.usePacketEvents = cfg.getBoolean("hooks.use-packetevents", true);
    }

    public static PluginConfig load(FileConfiguration cfg, Logger logger) {
        return new PluginConfig(cfg, logger);
    }

    public boolean isWorldEnabled(World world) {
        if (world == null) return false;
        return switch (worldFilterMode) {
            case ALL -> true;
            case WHITELIST -> worldList.contains(world.getName().toLowerCase(Locale.ROOT));
            case BLACKLIST -> !worldList.contains(world.getName().toLowerCase(Locale.ROOT));
        };
    }

    public boolean isBlockTracked(Block block) {
        if (block == null) return false;
        return isMaterialTracked(block.getType());
    }

    public boolean isMaterialTracked(Material mat) {
        if (mat == null || !mat.isBlock() || mat.isAir()) return false;
        if (mat.getHardness() < 0.0f) return false; // Unbreakable (Bedrock, Barrier, etc.)
        return switch (blockFilterMode) {
            case ALL -> true;
            case WHITELIST -> blockSet.contains(mat);
            case BLACKLIST -> !blockSet.contains(mat);
        };
    }

    public double getCustomBreakSeconds(Material mat) {
        if (!customHardnessEnabled) return -1.0;
        Double v = customBreakSeconds.get(mat);
        return v == null ? -1.0 : v;
    }

    private static void addGroupTag(Set<Material> target, String tagName, Logger logger) {
        switch (tagName) {
            case "#ORES" -> {
                String[] oreNames = {
                        "COAL_ORE", "DEEPSLATE_COAL_ORE",
                        "IRON_ORE", "DEEPSLATE_IRON_ORE",
                        "COPPER_ORE", "DEEPSLATE_COPPER_ORE",
                        "GOLD_ORE", "DEEPSLATE_GOLD_ORE",
                        "REDSTONE_ORE", "DEEPSLATE_REDSTONE_ORE",
                        "EMERALD_ORE", "DEEPSLATE_EMERALD_ORE",
                        "LAPIS_ORE", "DEEPSLATE_LAPIS_ORE",
                        "DIAMOND_ORE", "DEEPSLATE_DIAMOND_ORE",
                        "NETHER_GOLD_ORE", "NETHER_QUARTZ_ORE",
                        "ANCIENT_DEBRIS"
                };
                for (String n : oreNames) {
                    Material m = Material.matchMaterial(n);
                    if (m != null && m.isBlock()) target.add(m);
                }
            }
            case "#LOGS" -> {
                for (Material m : Tag.LOGS.getValues()) {
                    if (m.isBlock()) target.add(m);
                }
            }
            case "#STONE" -> {
                String[] stoneNames = {
                        "STONE", "COBBLESTONE", "MOSSY_COBBLESTONE",
                        "GRANITE", "DIORITE", "ANDESITE", "TUFF", "CALCITE",
                        "DEEPSLATE", "COBBLED_DEEPSLATE", "SMOOTH_BASALT", "BASALT",
                        "BLACKSTONE", "NETHERRACK", "END_STONE", "SANDSTONE", "RED_SANDSTONE"
                };
                for (String n : stoneNames) {
                    Material m = Material.matchMaterial(n);
                    if (m != null && m.isBlock()) target.add(m);
                }
            }
            case "#DEEPSLATE" -> {
                String[] deepNames = {
                        "DEEPSLATE", "COBBLED_DEEPSLATE", "POLISHED_DEEPSLATE",
                        "DEEPSLATE_BRICKS", "DEEPSLATE_TILES", "CHISELED_DEEPSLATE",
                        "CRACKED_DEEPSLATE_BRICKS", "CRACKED_DEEPSLATE_TILES",
                        "REINFORCED_DEEPSLATE"
                };
                for (String n : deepNames) {
                    Material m = Material.matchMaterial(n);
                    if (m != null && m.isBlock()) target.add(m);
                }
            }
            default -> logger.warning("Unknown block group tag in blocks.list: " + tagName
                    + " (supported: #ORES, #LOGS, #STONE, #DEEPSLATE)");
        }
    }

    private static <E extends Enum<E>> E parseEnum(String raw, E fallback, Logger logger, String path) {
        if (raw == null || raw.isBlank()) return fallback;
        try {
            return Enum.valueOf(fallback.getDeclaringClass(), raw.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            logger.warning("Invalid value '" + raw + "' for " + path + ", using default: " + fallback.name());
            return fallback;
        }
    }
}
