package dev.pinglesscracks.compat;

import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Cross-version helper for suppressing vanilla break speed in PROGRESS mode
 * and reading player block interaction range.
 *
 * - 1.21.2+      : uses minecraft:block_break_speed attribute (no icon/particles, normal hand swing)
 * - 1.20.5-1.21.1: uses minecraft:player.block_break_speed attribute
 * - 1.16.5-1.20.4: falls back to temporary Mining Fatigue V effect
 */
public final class BreakSpeedCompat {

    private static final UUID MODIFIER_UUID = UUID.fromString("a7d68c2e-5b11-4f3d-988e-1b2c3d4e5f60");
    private static final String MODIFIER_NAME = "pinglessbreak_suppress_break";
    private static final NamespacedKey MODIFIER_KEY = new NamespacedKey("pinglessbreak", "suppress_break");

    private final Attribute breakSpeedAttribute;
    private final Attribute interactionRangeAttribute;
    private final PotionEffectType miningFatigueType;
    private final PotionEffectType hasteType;

    private final Constructor<AttributeModifier> keyCtor;
    private final Method modifierGetKeyMethod;

    @SuppressWarnings("unchecked")
    public BreakSpeedCompat() {
        this.breakSpeedAttribute = findAttribute("block_break_speed", "player.block_break_speed");
        this.interactionRangeAttribute = findAttribute("block_interaction_range", "player.block_interaction_range");
        this.miningFatigueType = findPotionEffect("mining_fatigue", "SLOW_DIGGING");
        this.hasteType = findPotionEffect("haste", "FAST_DIGGING");

        Constructor<AttributeModifier> foundKeyCtor = null;
        Method foundGetKey = null;
        try {
            foundKeyCtor = AttributeModifier.class.getConstructor(
                    NamespacedKey.class, double.class, AttributeModifier.Operation.class);
            foundGetKey = AttributeModifier.class.getMethod("getKey");
        } catch (NoSuchMethodException ignored) {
        }
        this.keyCtor = foundKeyCtor;
        this.modifierGetKeyMethod = foundGetKey;
    }

    public boolean usesAttribute() {
        return breakSpeedAttribute != null;
    }

    public PotionEffectType getMiningFatigueType() {
        return miningFatigueType;
    }

    public PotionEffectType getHasteType() {
        return hasteType;
    }

    public double getInteractionRange(Player player) {
        if (interactionRangeAttribute != null) {
            AttributeInstance inst = player.getAttribute(interactionRangeAttribute);
            if (inst != null) {
                return inst.getValue();
            }
        }
        return player.getGameMode().name().equals("CREATIVE") ? 5.0 : 4.5;
    }

    public void suppress(Player player) {
        if (breakSpeedAttribute != null) {
            AttributeInstance inst = player.getAttribute(breakSpeedAttribute);
            if (inst == null) return;
            if (hasOurModifier(inst)) return;
            AttributeModifier modifier = createModifier(-1.0, AttributeModifier.Operation.MULTIPLY_SCALAR_1);
            if (modifier != null) {
                inst.addModifier(modifier);
            }
        } else if (miningFatigueType != null) {
            PotionEffect existing = player.getPotionEffect(miningFatigueType);
            if (existing != null && existing.getAmplifier() >= 4 && existing.getDuration() > 200) {
                return; // Respect stronger/longer external Mining Fatigue
            }
            player.addPotionEffect(new PotionEffect(miningFatigueType, 200, 4, true, false, false));
        }
    }

    public void restore(Player player) {
        if (breakSpeedAttribute != null) {
            AttributeInstance inst = player.getAttribute(breakSpeedAttribute);
            if (inst == null) return;
            List<AttributeModifier> toRemove = new ArrayList<>();
            for (AttributeModifier mod : inst.getModifiers()) {
                if (isOurModifier(mod)) {
                    toRemove.add(mod);
                }
            }
            for (AttributeModifier mod : toRemove) {
                inst.removeModifier(mod);
            }
        } else if (miningFatigueType != null) {
            PotionEffect existing = player.getPotionEffect(miningFatigueType);
            if (existing != null && existing.getAmplifier() == 4 && existing.isAmbient() && !existing.hasParticles()) {
                player.removePotionEffect(miningFatigueType);
            }
        }
    }

    private boolean hasOurModifier(AttributeInstance inst) {
        for (AttributeModifier mod : inst.getModifiers()) {
            if (isOurModifier(mod)) return true;
        }
        return false;
    }

    @SuppressWarnings("deprecation")
    private boolean isOurModifier(AttributeModifier mod) {
        if (modifierGetKeyMethod != null) {
            try {
                Object key = modifierGetKeyMethod.invoke(mod);
                if (MODIFIER_KEY.equals(key)) return true;
            } catch (Throwable ignored) {
            }
        }
        try {
            if (MODIFIER_UUID.equals(mod.getUniqueId())) return true;
        } catch (Throwable ignored) {
        }
        return MODIFIER_NAME.equals(mod.getName());
    }

    @SuppressWarnings("deprecation")
    private AttributeModifier createModifier(double amount, AttributeModifier.Operation op) {
        if (keyCtor != null) {
            try {
                return keyCtor.newInstance(MODIFIER_KEY, amount, op);
            } catch (Throwable ignored) {
            }
        }
        return new AttributeModifier(MODIFIER_UUID, MODIFIER_NAME, amount, op);
    }

    private static Attribute findAttribute(String... keys) {
        for (String k : keys) {
            try {
                Attribute attr = Registry.ATTRIBUTE.get(NamespacedKey.minecraft(k));
                if (attr != null) return attr;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static PotionEffectType findPotionEffect(String registryKey, String legacyName) {
        try {
            PotionEffectType type = Registry.EFFECT.get(NamespacedKey.minecraft(registryKey));
            if (type != null) return type;
        } catch (Throwable ignored) {
        }
        return PotionEffectType.getByName(legacyName);
    }
}
