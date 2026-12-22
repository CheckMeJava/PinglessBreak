package dev.pinglesscracks.compat;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/**
 * Zero-dependency backend using Paper's sendBlockDamage(Location, float, int sourceId)
 * when available, or Spigot's single-block sendBlockDamage(Location, float) fallback.
 */
public final class BukkitDamageBackend implements DamageBackend {

    private final Method multiBlockMethod;
    private final Method singleBlockMethod;

    public BukkitDamageBackend() {
        Method multi = null;
        Method single = null;
        try {
            multi = Player.class.getMethod("sendBlockDamage", Location.class, float.class, int.class);
        } catch (NoSuchMethodException ignored) {
        }
        try {
            single = Player.class.getMethod("sendBlockDamage", Location.class, float.class);
        } catch (NoSuchMethodException ignored) {
        }
        this.multiBlockMethod = multi;
        this.singleBlockMethod = single;
    }

    @Override
    public String getName() {
        return multiBlockMethod != null ? "Paper Native API" : "Bukkit Fallback (1-block)";
    }

    @Override
    public boolean supportsMultiBlock() {
        return multiBlockMethod != null;
    }

    @Override
    public boolean hasPacketDigListener() {
        return false;
    }

    @Override
    public void sendBlockDamage(Player player, Location location, int entityId, int stage) {
        if (!player.isOnline() || location.getWorld() == null) return;
        float progress = DamageBackend.stageToProgress(stage);
        try {
            if (multiBlockMethod != null) {
                multiBlockMethod.invoke(player, location, progress, entityId);
            } else if (singleBlockMethod != null) {
                singleBlockMethod.invoke(player, location, progress);
            }
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void shutdown() {
        // Nothing to unregister.
    }
}
