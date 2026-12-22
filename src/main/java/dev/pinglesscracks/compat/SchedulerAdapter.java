package dev.pinglesscracks.compat;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * Unified scheduler abstraction supporting Spigot, Paper, Purpur, and Folia.
 */
public final class SchedulerAdapter {

    private final Plugin plugin;
    private final boolean folia;
    private Method globalRunAtFixedRate;
    private Method globalCancelTasks;
    private Method regionExecute;
    private Method entityGetScheduler;
    private Method entitySchedulerRun;
    private Object globalRegionScheduler;
    private Object regionScheduler;

    public SchedulerAdapter(Plugin plugin) {
        this.plugin = plugin;
        boolean detected = false;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            Method getGlobal = Bukkit.class.getMethod("getGlobalRegionScheduler");
            Method getRegion = Bukkit.class.getMethod("getRegionScheduler");
            this.globalRegionScheduler = getGlobal.invoke(null);
            this.regionScheduler = getRegion.invoke(null);
            this.globalRunAtFixedRate = globalRegionScheduler.getClass().getMethod(
                    "runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class);
            this.globalCancelTasks = globalRegionScheduler.getClass().getMethod(
                    "cancelTasks", Plugin.class);
            this.regionExecute = regionScheduler.getClass().getMethod(
                    "execute", Plugin.class, World.class, int.class, int.class, Runnable.class);
            this.entityGetScheduler = Entity.class.getMethod("getScheduler");
            Class<?> entitySchedulerClass = Class.forName("io.papermc.paper.threadedregions.scheduler.EntityScheduler");
            this.entitySchedulerRun = entitySchedulerClass.getMethod(
                    "run", Plugin.class, Consumer.class, Runnable.class);
            detected = true;
        } catch (Throwable ignored) {
            detected = false;
        }
        this.folia = detected;
    }

    public boolean isFolia() {
        return folia;
    }

    public TaskHandle runGlobalTimer(Runnable task, long delayTicks, long periodTicks) {
        long safeDelay = Math.max(1L, delayTicks);
        long safePeriod = Math.max(1L, periodTicks);
        if (folia) {
            try {
                Consumer<Object> consumer = scheduledTask -> task.run();
                Object scheduled = globalRunAtFixedRate.invoke(globalRegionScheduler, plugin, consumer, safeDelay, safePeriod);
                Method cancel = scheduled.getClass().getMethod("cancel");
                return () -> {
                    try {
                        cancel.invoke(scheduled);
                    } catch (Throwable ignored) {
                    }
                };
            } catch (Throwable ex) {
                plugin.getLogger().warning("Failed to schedule Folia global task: " + ex.getMessage());
                return () -> {};
            }
        }
        BukkitTask bt = Bukkit.getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks);
        return bt::cancel;
    }

    public void runEntity(Entity entity, Runnable task) {
        if (entity == null) return;
        if (folia) {
            try {
                Object scheduler = entityGetScheduler.invoke(entity);
                Consumer<Object> consumer = scheduledTask -> task.run();
                entitySchedulerRun.invoke(scheduler, plugin, consumer, (Runnable) () -> {});
                return;
            } catch (Throwable ignored) {
            }
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void runRegion(World world, int chunkX, int chunkZ, Runnable task) {
        if (world == null) return;
        if (folia) {
            try {
                regionExecute.invoke(regionScheduler, plugin, world, chunkX, chunkZ, task);
                return;
            } catch (Throwable ignored) {
            }
        }
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    public void runRegion(Location loc, Runnable task) {
        if (loc == null || loc.getWorld() == null) return;
        runRegion(loc.getWorld(), loc.getBlockX() >> 4, loc.getBlockZ() >> 4, task);
    }

    public void cancelAll() {
        if (folia) {
            try {
                globalCancelTasks.invoke(globalRegionScheduler, plugin);
            } catch (Throwable ignored) {
            }
        } else {
            Bukkit.getScheduler().cancelTasks(plugin);
        }
    }

    @FunctionalInterface
    public interface TaskHandle {
        void cancel();
    }
}
