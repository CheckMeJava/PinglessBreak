package dev.pinglesscracks.compat;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerCommon;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerBlockBreakAnimation;
import dev.pinglesscracks.mining.CrackManager;
import dev.pinglesscracks.model.BlockPosKey;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

/**
 * Optional PacketEvents 2.x backend providing:
 * - Multi-block persistent cracks on Spigot, Paper, Purpur, and Folia (1.16.5 - 26.x)
 * - Direct low-latency START/CANCELLED/FINISHED_DIGGING packet tracking
 */
public final class PacketEventsBackend extends PacketListenerAbstract implements DamageBackend {

    private final CrackManager crackManager;
    private final SchedulerAdapter scheduler;
    private final PacketListenerCommon registered;

    public PacketEventsBackend(CrackManager crackManager, SchedulerAdapter scheduler) {
        super(PacketListenerPriority.MONITOR);
        this.crackManager = crackManager;
        this.scheduler = scheduler;
        this.registered = PacketEvents.getAPI().getEventManager().registerListener(this);
    }

    @Override
    public String getName() {
        return "PacketEvents";
    }

    @Override
    public boolean supportsMultiBlock() {
        return true;
    }

    @Override
    public boolean hasPacketDigListener() {
        return true;
    }

    @Override
    public void sendBlockDamage(Player player, Location location, int entityId, int stage) {
        if (!player.isOnline()) return;
        byte byteStage = stage < 0 ? (byte) -1 : (byte) Math.min(9, stage);
        Vector3i blockPos = new Vector3i(location.getBlockX(), location.getBlockY(), location.getBlockZ());
        WrapperPlayServerBlockBreakAnimation packet =
                new WrapperPlayServerBlockBreakAnimation(entityId, blockPos, byteStage);
        try {
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, packet);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.PLAYER_DIGGING) return;
        Object rawPlayer = event.getPlayer();
        if (!(rawPlayer instanceof Player player)) return;

        WrapperPlayClientPlayerDigging wrapper = new WrapperPlayClientPlayerDigging(event);
        DiggingAction action = wrapper.getAction();
        Vector3i pos = wrapper.getBlockPosition();
        if (pos == null) return;

        switch (action) {
            case START_DIGGING -> scheduler.runEntity(player, () -> {
                if (!player.isOnline()) return;
                World world = player.getWorld();
                BlockPosKey key = new BlockPosKey(world.getUID(), pos.getX(), pos.getY(), pos.getZ());
                crackManager.handlePacketStartDig(player, key);
            });
            case CANCELLED_DIGGING -> scheduler.runEntity(player, () -> {
                if (!player.isOnline()) return;
                World world = player.getWorld();
                BlockPosKey key = new BlockPosKey(world.getUID(), pos.getX(), pos.getY(), pos.getZ());
                crackManager.handlePacketAbortDig(player, key);
            });
            case FINISHED_DIGGING -> scheduler.runEntity(player, () -> {
                if (!player.isOnline()) return;
                World world = player.getWorld();
                BlockPosKey key = new BlockPosKey(world.getUID(), pos.getX(), pos.getY(), pos.getZ());
                crackManager.handlePacketFinishDig(player, key);
            });
            default -> {
                // Ignore drop item / swap / release use item packets.
            }
        }
    }

    @Override
    public void shutdown() {
        try {
            if (registered != null) {
                PacketEvents.getAPI().getEventManager().unregisterListener(registered);
            }
        } catch (Throwable ignored) {
        }
    }
}
