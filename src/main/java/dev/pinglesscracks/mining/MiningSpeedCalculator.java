package dev.pinglesscracks.mining;

import dev.pinglesscracks.compat.BreakSpeedCompat;
import dev.pinglesscracks.config.PluginConfig;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.block.Block;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Method;

/**
 * Estimates per-tick block breaking progress (0.0 .. 1.0) matching vanilla formulas
 * and applying optional custom break time overrides from config.yml.
 */
public final class MiningSpeedCalculator {

    private final BreakSpeedCompat breakSpeedCompat;
    private final Enchantment efficiencyEnchant;
    private final Enchantment aquaAffinityEnchant;
    private final Method isPreferredToolMethod;

    public MiningSpeedCalculator(BreakSpeedCompat breakSpeedCompat) {
        this.breakSpeedCompat = breakSpeedCompat;
        this.efficiencyEnchant = findEnchantment("efficiency", "DIG_SPEED");
        this.aquaAffinityEnchant = findEnchantment("aqua_affinity", "WATER_WORKER");
        Method preferred = null;
        try {
            preferred = Block.class.getMethod("isPreferredTool", ItemStack.class);
        } catch (NoSuchMethodException ignored) {
        }
        this.isPreferredToolMethod = preferred;
    }

    /**
     * Returns the fraction of the block broken per single server tick (1/20s).
     */
    public double calculateProgressPerTick(Player player, Block block, ItemStack tool, PluginConfig config) {
        Material mat = block.getType();
        double customSec = config.getCustomBreakSeconds(mat);
        if (customSec > 0.0) {
            if (!config.customHardnessUseToolSpeed) {
                return 1.0 / Math.max(1.0, customSec * 20.0);
            }
            double multiplier = calculateEnvironmentMultiplier(player, block, tool, false);
            double effectiveTicks = Math.max(1.0, (customSec * 20.0) / Math.max(0.05, multiplier));
            return Math.min(1.0, 1.0 / effectiveTicks);
        }

        float hardness = mat.getHardness();
        if (hardness < 0.0f) return 0.0;
        if (hardness == 0.0f) return 1.0;

        boolean preferred = isPreferredTool(block, tool);
        boolean correctCategory = preferred || isToolCategoryMatch(tool, mat);
        boolean canHarvest = preferred || doesNotRequireTool(mat);
        double speedMultiplier = calculateEnvironmentMultiplier(player, block, tool, correctCategory);
        double divisor = canHarvest ? 30.0 : 100.0;
        double damage = (speedMultiplier / hardness) / divisor;
        return Math.min(1.0, Math.max(0.0, damage));
    }

    private double calculateEnvironmentMultiplier(Player player, Block block, ItemStack tool, boolean correctCategory) {
        double speed = 1.0;
        Material toolType = (tool == null) ? Material.AIR : tool.getType();

        if (correctCategory || isEffectiveSpecialTool(toolType, block.getType())) {
            speed = getToolBaseSpeed(toolType, block.getType());
            if (tool != null && efficiencyEnchant != null) {
                int eff = tool.getEnchantmentLevel(efficiencyEnchant);
                if (eff > 0) {
                    speed += (eff * eff) + 1.0;
                }
            }
        }

        PotionEffectType hasteType = breakSpeedCompat.getHasteType();
        if (hasteType != null) {
            PotionEffect haste = player.getPotionEffect(hasteType);
            if (haste != null) {
                speed *= 1.0 + (0.2 * (haste.getAmplifier() + 1));
            }
        }

        PotionEffectType fatigueType = breakSpeedCompat.getMiningFatigueType();
        if (fatigueType != null) {
            PotionEffect fatigue = player.getPotionEffect(fatigueType);
            // Ignore our own transient ambient particle-less Mining Fatigue V used on pre-1.20.5 servers.
            boolean isOurSuppress = fatigue != null
                    && fatigue.getAmplifier() == 4
                    && fatigue.isAmbient()
                    && !fatigue.hasParticles();
            if (fatigue != null && !isOurSuppress) {
                int level = Math.min(4, fatigue.getAmplifier() + 1);
                speed *= Math.pow(0.3, level);
            }
        }

        if (isSubmergedHead(player) && !hasAquaAffinity(player)) {
            speed /= 5.0;
        }

        if (!isOnGroundSafe(player)) {
            speed /= 5.0;
        }

        return speed;
    }

    private boolean isPreferredTool(Block block, ItemStack tool) {
        if (tool == null || tool.getType().isAir()) return false;
        if (isPreferredToolMethod != null) {
            try {
                Object res = isPreferredToolMethod.invoke(block, tool);
                if (res instanceof Boolean b) return b;
            } catch (Throwable ignored) {
            }
        }
        String toolName = tool.getType().name();
        String blockName = block.getType().name();
        if (toolName.endsWith("_PICKAXE") && (blockName.contains("ORE") || blockName.contains("STONE")
                || blockName.contains("DEEPSLATE") || blockName.equals("ANCIENT_DEBRIS")
                || blockName.equals("OBSIDIAN") || blockName.equals("CRYING_OBSIDIAN"))) {
            return true;
        }
        if (toolName.endsWith("_AXE") && (blockName.endsWith("_LOG") || blockName.endsWith("_WOOD")
                || blockName.endsWith("_PLANKS") || blockName.endsWith("_STEM") || blockName.endsWith("_HYPHAE"))) {
            return true;
        }
        if (toolName.endsWith("_SHOVEL") && (blockName.contains("DIRT") || blockName.contains("SAND")
                || blockName.contains("GRAVEL") || blockName.contains("CLAY") || blockName.contains("SNOW"))) {
            return true;
        }
        return false;
    }

    private static boolean isEffectiveSpecialTool(Material tool, Material block) {
        if (tool == Material.SHEARS) {
            String n = block.name();
            return n.endsWith("_WOOL") || n.endsWith("_LEAVES") || block == Material.COBWEB;
        }
        if (tool.name().endsWith("_SWORD") && block == Material.COBWEB) {
            return true;
        }
        return false;
    }

    private static boolean isToolCategoryMatch(ItemStack tool, Material block) {
        if (tool == null || tool.getType().isAir()) return false;
        String toolName = tool.getType().name();
        String blockName = block.name();
        if (toolName.endsWith("_PICKAXE")) {
            return blockName.contains("ORE") || blockName.contains("STONE")
                    || blockName.contains("DEEPSLATE") || blockName.equals("ANCIENT_DEBRIS")
                    || blockName.contains("OBSIDIAN") || blockName.contains("BASALT")
                    || blockName.equals("NETHERRACK") || blockName.equals("END_STONE")
                    || blockName.contains("TERRACOTTA") || blockName.contains("CONCRETE")
                    || blockName.contains("PRISMARINE") || blockName.contains("BRICK")
                    || blockName.equals("AMETHYST_BLOCK") || blockName.equals("AMETHYST_CLUSTER")
                    || blockName.equals("CALCITE") || blockName.equals("TUFF")
                    || blockName.equals("DRIPSTONE_BLOCK") || blockName.equals("POINTED_DRIPSTONE");
        }
        if (toolName.endsWith("_AXE")) {
            return blockName.endsWith("_LOG") || blockName.endsWith("_WOOD")
                    || blockName.endsWith("_PLANKS") || blockName.endsWith("_STEM")
                    || blockName.endsWith("_HYPHAE") || blockName.contains("CHEST")
                    || blockName.equals("BARREL") || blockName.equals("CRAFTING_TABLE");
        }
        if (toolName.endsWith("_SHOVEL")) {
            return blockName.contains("DIRT") || blockName.contains("SAND")
                    || blockName.contains("GRAVEL") || blockName.contains("CLAY")
                    || blockName.contains("SNOW") || blockName.equals("GRASS_BLOCK")
                    || blockName.equals("SOUL_SOIL") || blockName.equals("MYCELIUM")
                    || blockName.equals("PODZOL") || blockName.equals("MUD");
        }
        if (toolName.endsWith("_HOE")) {
            return blockName.endsWith("_LEAVES") || blockName.contains("SCULK")
                    || blockName.equals("HAY_BLOCK") || blockName.equals("SPONGE")
                    || blockName.equals("WET_SPONGE") || blockName.contains("WART_BLOCK")
                    || blockName.equals("SHROOMLIGHT") || blockName.equals("MOSS_BLOCK");
        }
        return false;
    }

    private static double getToolBaseSpeed(Material tool, Material block) {
        String n = tool.name();
        if (tool == Material.SHEARS) {
            if (block == Material.COBWEB || block.name().endsWith("_LEAVES")) return 15.0;
            if (block.name().endsWith("_WOOL")) return 5.0;
            return 1.5;
        }
        if (n.endsWith("_SWORD") && block == Material.COBWEB) return 15.0;
        if (n.startsWith("NETHERITE_")) return 9.0;
        if (n.startsWith("DIAMOND_")) return 8.0;
        if (n.startsWith("IRON_")) return 6.0;
        if (n.startsWith("COPPER_")) return 5.0;
        if (n.startsWith("STONE_")) return 4.0;
        if (n.startsWith("GOLDEN_")) return 12.0;
        if (n.startsWith("WOODEN_")) return 2.0;
        return 1.0;
    }

    private static boolean doesNotRequireTool(Material mat) {
        String n = mat.name();
        if (n.contains("ORE") || n.equals("ANCIENT_DEBRIS") || n.contains("OBSIDIAN")
                || n.contains("STONE") || n.contains("DEEPSLATE") || n.contains("BASALT")
                || n.equals("BLACKSTONE") || n.equals("NETHERRACK") || n.equals("END_STONE")
                || n.equals("TERRACOTTA") || n.equals("ANVIL") || n.contains("_BLOCK")
                && (n.startsWith("IRON_") || n.startsWith("GOLD_") || n.startsWith("DIAMOND_")
                || n.startsWith("EMERALD_") || n.startsWith("LAPIS_") || n.startsWith("NETHERITE_")
                || n.startsWith("RAW_") || n.startsWith("COPPER_") || n.startsWith("COAL_")
                || n.startsWith("REDSTONE_"))) {
            return false;
        }
        return true;
    }

    private boolean hasAquaAffinity(Player player) {
        if (aquaAffinityEnchant == null) return false;
        ItemStack helmet = player.getInventory().getHelmet();
        return helmet != null && helmet.getEnchantmentLevel(aquaAffinityEnchant) > 0;
    }

    private static boolean isSubmergedHead(Player player) {
        Material eyeMat = player.getEyeLocation().getBlock().getType();
        return eyeMat == Material.WATER || eyeMat.name().equals("BUBBLE_COLUMN");
    }

    @SuppressWarnings("deprecation")
    private static boolean isOnGroundSafe(Player player) {
        return player.isOnGround();
    }

    @SuppressWarnings("deprecation")
    private static Enchantment findEnchantment(String key, String legacyName) {
        try {
            Enchantment e = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(key));
            if (e != null) return e;
        } catch (Throwable ignored) {
        }
        return Enchantment.getByName(legacyName);
    }
}
