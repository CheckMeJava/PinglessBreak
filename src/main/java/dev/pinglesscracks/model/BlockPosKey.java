package dev.pinglesscracks.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

import java.util.Objects;
import java.util.UUID;

public final class BlockPosKey {

    private final UUID worldId;
    private final int x;
    private final int y;
    private final int z;
    private final int hash;

    public BlockPosKey(UUID worldId, int x, int y, int z) {
        this.worldId = Objects.requireNonNull(worldId, "worldId");
        this.x = x;
        this.y = y;
        this.z = z;
        int h = worldId.hashCode();
        h = 31 * h + x;
        h = 31 * h + y;
        h = 31 * h + z;
        this.hash = h;
    }

    public static BlockPosKey fromBlock(Block block) {
        return new BlockPosKey(block.getWorld().getUID(), block.getX(), block.getY(), block.getZ());
    }

    public static BlockPosKey fromLocation(Location loc) {
        World world = loc.getWorld();
        if (world == null) throw new IllegalArgumentException("Location has null world");
        return new BlockPosKey(world.getUID(), loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
    }

    public UUID worldId() {
        return worldId;
    }

    public int x() {
        return x;
    }

    public int y() {
        return y;
    }

    public int z() {
        return z;
    }

    public int chunkX() {
        return x >> 4;
    }

    public int chunkZ() {
        return z >> 4;
    }

    public Location toLocation() {
        World world = Bukkit.getWorld(worldId);
        return world == null ? null : new Location(world, x, y, z);
    }

    public Location toLocation(World world) {
        return new Location(world, x, y, z);
    }

    public double distanceSquared(Location loc) {
        if (loc.getWorld() == null || !loc.getWorld().getUID().equals(worldId)) {
            return Double.MAX_VALUE;
        }
        double dx = (x + 0.5) - loc.getX();
        double dy = (y + 0.5) - loc.getY();
        double dz = (z + 0.5) - loc.getZ();
        return dx * dx + dy * dy + dz * dz;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof BlockPosKey other)) return false;
        return x == other.x && y == other.y && z == other.z && worldId.equals(other.worldId);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return worldId + ":" + x + "," + y + "," + z;
    }
}
