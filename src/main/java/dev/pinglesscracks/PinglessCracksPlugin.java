package dev.pinglesscracks;

import dev.pinglesscracks.command.PinglessCommand;
import dev.pinglesscracks.compat.BreakSpeedCompat;
import dev.pinglesscracks.compat.BukkitDamageBackend;
import dev.pinglesscracks.compat.DamageBackend;
import dev.pinglesscracks.compat.PacketEventsBackend;
import dev.pinglesscracks.compat.SchedulerAdapter;
import dev.pinglesscracks.config.Messages;
import dev.pinglesscracks.config.PluginConfig;
import dev.pinglesscracks.mining.CrackManager;
import dev.pinglesscracks.mining.MiningListener;
import dev.pinglesscracks.mining.MiningSpeedCalculator;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

public final class PinglessCracksPlugin extends JavaPlugin {

    private SchedulerAdapter scheduler;
    private BreakSpeedCompat breakSpeedCompat;
    private CrackManager crackManager;
    private Messages messages;
    private DamageBackend damageBackend;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.messages = new Messages(this);
        PluginConfig cfg = PluginConfig.load(getConfig(), getLogger());

        this.scheduler = new SchedulerAdapter(this);
        this.breakSpeedCompat = new BreakSpeedCompat();
        MiningSpeedCalculator speedCalculator = new MiningSpeedCalculator(breakSpeedCompat);

        this.crackManager = new CrackManager(this, cfg, scheduler, breakSpeedCompat, speedCalculator);
        this.damageBackend = createBackend(cfg);
        this.crackManager.setBackend(this.damageBackend);

        Bukkit.getPluginManager().registerEvents(new MiningListener(crackManager), this);
        registerAbortListenerIfAvailable();

        PluginCommand cmd = getCommand("pingless");
        if (cmd != null) {
            PinglessCommand handler = new PinglessCommand(this, crackManager, messages);
            cmd.setExecutor(handler);
            cmd.setTabCompleter(handler);
        }

        crackManager.start();

        getLogger().info("Enabled PinglessBreak v" + getDescription().getVersion()
                + " | Core: " + (scheduler.isFolia() ? "Folia" : Bukkit.getName())
                + " | Backend: " + damageBackend.getName()
                + " (multi-block: " + damageBackend.supportsMultiBlock() + ")"
                + " | Mode: " + cfg.miningMode
                + " | Break speed API: " + (breakSpeedCompat.usesAttribute() ? "Attribute" : "Mining Fatigue fallback"));

        if (!damageBackend.supportsMultiBlock()) {
            getLogger().info("Tip: Install PacketEvents or run Paper/Purpur/Folia 1.17+ to enable simultaneous multi-block cracks.");
        }
    }

    @Override
    public void onDisable() {
        if (crackManager != null) {
            crackManager.shutdown();
        }
        if (damageBackend != null) {
            damageBackend.shutdown();
            damageBackend = null;
        }
        if (scheduler != null) {
            scheduler.cancelAll();
        }
    }

    public void reloadPlugin() {
        reloadConfig();
        messages.reload();
        PluginConfig cfg = PluginConfig.load(getConfig(), getLogger());

        DamageBackend oldBackend = this.damageBackend;
        this.damageBackend = createBackend(cfg);
        crackManager.setBackend(this.damageBackend);
        if (oldBackend != null && oldBackend != this.damageBackend) {
            oldBackend.shutdown();
        }

        crackManager.reloadConfig(cfg);
    }

    private DamageBackend createBackend(PluginConfig cfg) {
        if (cfg.usePacketEvents) {
            Plugin pe = Bukkit.getPluginManager().getPlugin("packetevents");
            if (pe != null && pe.isEnabled()) {
                try {
                    return new PacketEventsBackend(crackManager, scheduler);
                } catch (Throwable ex) {
                    getLogger().warning("PacketEvents detected, but failed to hook ("
                            + ex.getMessage() + "). Falling back to native API.");
                }
            }
        }
        return new BukkitDamageBackend();
    }

    private void registerAbortListenerIfAvailable() {
        try {
            Class.forName("org.bukkit.event.block.BlockDamageAbortEvent");
            Bukkit.getPluginManager().registerEvents(new MiningListener.AbortListener(crackManager), this);
        } catch (ClassNotFoundException ignored) {
            getLogger().info("BlockDamageAbortEvent not present on this server version; relying on PacketEvents/dig timeout.");
        }
    }
}
