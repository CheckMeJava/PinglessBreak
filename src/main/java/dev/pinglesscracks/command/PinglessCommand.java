package dev.pinglesscracks.command;

import dev.pinglesscracks.PinglessCracksPlugin;
import dev.pinglesscracks.config.Messages;
import dev.pinglesscracks.config.PluginConfig;
import dev.pinglesscracks.mining.CrackManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.*;

public final class PinglessCommand implements CommandExecutor, TabCompleter {

    private final PinglessCracksPlugin plugin;
    private final CrackManager crackManager;
    private final Messages messages;

    public PinglessCommand(PinglessCracksPlugin plugin, CrackManager crackManager, Messages messages) {
        this.plugin = plugin;
        this.crackManager = crackManager;
        this.messages = messages;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            messages.sendList(sender, "help", Map.of());
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                if (!sender.hasPermission("pingless.admin")) {
                    messages.send(sender, "no-permission");
                    return true;
                }
                plugin.reloadPlugin();
                messages.send(sender, "reloaded", Map.of(
                        "mode", crackManager.getConfig().miningMode.name(),
                        "backend", crackManager.getBackend().getName()
                ));
            }
            case "stats" -> {
                if (!sender.hasPermission("pingless.admin")) {
                    messages.send(sender, "no-permission");
                    return true;
                }
                PluginConfig cfg = crackManager.getConfig();
                messages.sendList(sender, "stats", Map.ofEntries(
                        Map.entry("version", plugin.getDescription().getVersion()),
                        Map.entry("backend", crackManager.getBackend().getName()),
                        Map.entry("multiblock", crackManager.getBackend().supportsMultiBlock() ? "Yes" : "No (1-block)"),
                        Map.entry("mode", cfg.miningMode.name()),
                        Map.entry("visibility", cfg.visibilityMode.name()),
                        Map.entry("decay_mode", cfg.decayMode.name()),
                        Map.entry("duration", String.valueOf(cfg.crackDurationSeconds)),
                        Map.entry("max_player", String.valueOf(cfg.maxBlocksPerPlayer)),
                        Map.entry("active_cracks", String.valueOf(crackManager.getActiveCrackCount())),
                        Map.entry("max_global", String.valueOf(cfg.maxBlocksGlobal)),
                        Map.entry("instanced_blocks", String.valueOf(crackManager.getInstancedBlockCount()))
                ));
            }
            case "clear" -> {
                if (!sender.hasPermission("pingless.admin")) {
                    messages.send(sender, "no-permission");
                    return true;
                }
                if (args.length < 2 || args[1].equalsIgnoreCase("all")) {
                    int cleared = crackManager.clearAll();
                    int instanced = crackManager.clearAllInstanced();
                    messages.send(sender, "cleared-all", Map.of(
                            "count", String.valueOf(cleared),
                            "instanced", String.valueOf(instanced)
                    ));
                } else {
                    Player target = Bukkit.getPlayerExact(args[1]);
                    if (target == null) {
                        messages.send(sender, "player-not-found", Map.of("player", args[1]));
                        return true;
                    }
                    int cleared = crackManager.clearPlayer(target.getUniqueId());
                    messages.send(sender, "cleared-player", Map.of(
                            "count", String.valueOf(cleared),
                            "player", target.getName()
                    ));
                }
            }
            case "toggle" -> {
                if (!(sender instanceof Player player)) {
                    messages.send(sender, "player-only");
                    return true;
                }
                if (!sender.hasPermission("pingless.toggle")) {
                    messages.send(sender, "no-permission");
                    return true;
                }
                boolean enabled = crackManager.togglePlayer(player.getUniqueId());
                messages.send(sender, enabled ? "toggled-on" : "toggled-off");
            }
            default -> messages.sendList(sender, "help", Map.of());
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> options = new ArrayList<>();
            if (sender.hasPermission("pingless.toggle")) options.add("toggle");
            if (sender.hasPermission("pingless.admin")) {
                options.add("stats");
                options.add("clear");
                options.add("reload");
            }
            options.add("help");
            String prefix = args[0].toLowerCase(Locale.ROOT);
            options.removeIf(s -> !s.startsWith(prefix));
            return options;
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("clear") && sender.hasPermission("pingless.admin")) {
            List<String> options = new ArrayList<>();
            options.add("all");
            for (Player p : Bukkit.getOnlinePlayers()) {
                options.add(p.getName());
            }
            String prefix = args[1].toLowerCase(Locale.ROOT);
            options.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(prefix));
            return options;
        }
        return Collections.emptyList();
    }
}
