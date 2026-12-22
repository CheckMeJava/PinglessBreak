package dev.pinglesscracks.model;

import org.bukkit.Material;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class CrackEntry {

    public final BlockPosKey pos;
    public final UUID ownerId; // null when shared
    public final Material blockType;
    public final int virtualEntityId;
    public final Set<UUID> viewers = ConcurrentHashMap.newKeySet();

    public volatile double progress;        // 0.0 .. 1.0
    public volatile double peakProgress;    // progress when player last stopped digging
    public volatile int lastSentStage = -1; // -1..9
    public volatile long lastHitMillis;
    public volatile long lastRefreshMillis;
    public volatile boolean activelyMined;

    public CrackEntry(BlockPosKey pos, UUID ownerId, Material blockType, int virtualEntityId, long nowMillis) {
        this.pos = pos;
        this.ownerId = ownerId;
        this.blockType = blockType;
        this.virtualEntityId = virtualEntityId;
        this.lastHitMillis = nowMillis;
        this.lastRefreshMillis = 0L;
    }

    public static int progressToStage(double progress) {
        if (progress <= 0.0) return -1;
        int stage = (int) Math.floor(progress * 10.0);
        if (stage > 9) return 9;
        return Math.max(0, stage);
    }
}
