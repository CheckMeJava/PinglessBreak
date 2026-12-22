package dev.pinglesscracks.compat;

import org.bukkit.Location;
import org.bukkit.entity.Player;

public interface DamageBackend {

    String getName();

    boolean supportsMultiBlock();

    boolean hasPacketDigListener();

    /**
     * @param stage -1 to clear, 0..9 for vanilla destroy stages.
     */
    void sendBlockDamage(Player player, Location location, int entityId, int stage);

    void shutdown();

    static float stageToProgress(int stage) {
        if (stage < 0) return 0.0f;
        int clamped = Math.min(9, stage);
        // Works identically for both (int)(9.0f * p) (Paper/Purpur 1.21+/26.x)
        // and (int)(10.0f * p) - 1 (older Paper/Spigot).
        return Math.min(1.0f, (clamped + 1.0f) / 10.0f + 0.001f);
    }
}
