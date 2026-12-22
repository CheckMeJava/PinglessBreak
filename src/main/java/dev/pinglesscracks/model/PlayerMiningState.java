package dev.pinglesscracks.model;

import org.bukkit.block.BlockFace;

import java.util.Deque;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;

public final class PlayerMiningState {

    public final UUID playerId;
    public volatile BlockPosKey activeBlock;
    public volatile BlockFace lastHitFace = BlockFace.UP;
    public volatile long lastDigPacketMillis;
    public volatile long lastBreakMillis;
    public volatile int miningTicks;
    public volatile boolean diggingActive;
    public volatile boolean breakSpeedSuppressed;

    /** Tracks the player's cracked blocks ordered oldest -> newest (for LRU eviction). */
    public final Deque<BlockPosKey> recentCracks = new ConcurrentLinkedDeque<>();

    /** Tracks instanced (client-side broken) blocks awaiting respawn for this player. */
    public final ConcurrentHashMap<BlockPosKey, Long> instancedBlocks = new ConcurrentHashMap<>();

    public PlayerMiningState(UUID playerId) {
        this.playerId = playerId;
    }

    public void touchCrack(BlockPosKey pos) {
        recentCracks.remove(pos);
        recentCracks.addLast(pos);
    }

    public void removeCrack(BlockPosKey pos) {
        recentCracks.remove(pos);
    }
}
