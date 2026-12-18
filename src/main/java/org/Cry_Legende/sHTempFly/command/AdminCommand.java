package org.Cry_Legende.sHTempFly.command;

import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.config.Messages;
import org.Cry_Legende.sHTempFly.data.FlyUser;
import org.Cry_Legende.sHTempFly.util.TimeUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * /shtempfly give|remove|set|giveall|check|doublejump|reload
 */
public final class AdminCommand implements CommandExecutor, TabCompleter {

    public static final List<String> SUB_COMMANDS =
        List.of("give", "remove", "set", "giveall", "check", "doublejump", "reload");

    /**
     * Sous-commandes qui parlent du temps de vol : absentes quand general.temp-fly est a false.
     */
    private static final List<String> FLY_SUB_COMMANDS = List.of("give", "remove", "set", "giveall", "check");

    /**
     * Tous les mots reconnus (anciens noms compris : add, take, addall, look) et la sous-commande à laquelle ils mènent.
     * Le droit de chacune est shtempfly.admin.&lt;sous-commande&gt;.
     */
    private static final Map<String, String> WORDS = Map.ofEntries(
        Map.entry("give", "give"), Map.entry("add", "give"),
        Map.entry("remove", "remove"), Map.entry("take", "remove"),
        Map.entry("set", "set"),
        Map.entry("giveall", "giveall"), Map.entry("addall", "giveall"),
        Map.entry("check", "check"), Map.entry("look", "check"),
        Map.entry("doublejump", "doublejump"),
        Map.entry("reload", "reload"));

    private static final String ADMIN_PERMISSION = "shtempfly.admin";

    /**
     * Sous-commande à laquelle mène ce mot, ou null.
     */
    private static String canonical(String argument) {
        return argument == null ? null : WORDS.get(argument.toLowerCase(Locale.ROOT));
    }

    /**
     * True si le premier argument est une sous-commande d'administration acceptée sur /fly et ses alias.
     */
    public static boolean isAdminSubCommand(String argument) {
        return canonical(argument) != null;
    }

    /**
     * True si l'expéditeur peut utiliser cette sous-commande : shtempfly.admin.&lt;sous-commande&gt; ou le parent
     * shtempfly.admin (toutes). shtempfly.admin.check ne donne que check.
     */
    public static boolean canUse(CommandSender sender, String subCommand) {
        String sub = canonical(subCommand);
        return sub != null
            && (sender.hasPermission(ADMIN_PERMISSION) || sender.hasPermission(ADMIN_PERMISSION + "." + sub));
    }

    private final SHTempFly plugin;

    public AdminCommand(SHTempFly plugin) {
        this.plugin = plugin;
    }

    /**
     * Sous-commandes que l'expéditeur a le droit d'utiliser, dans l'ordre de l'aide.
     */
    private List<String> allowed(CommandSender sender) {
        List<String> out = new ArrayList<>();
        for (String sub : SUB_COMMANDS) {
            if (canUse(sender, sub) && (plugin.tempFlyOn() || !FLY_SUB_COMMANDS.contains(sub))) {
                out.add(sub);
            }
        }
        return out;
    }

    private void usage(CommandSender sender) {
        plugin.messages().send(sender, "admin.usage", "{SUBCOMMANDS}", String.join("|", allowed(sender)));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (allowed(sender).isEmpty()) {
            plugin.messages().send(sender, "error.no-permission");
            return true;
        }
        String sub = canonical(args.length > 0 ? args[0] : null);
        if (sub == null) {
            usage(sender);
            return true;
        }
        if (!canUse(sender, sub) || (!plugin.tempFlyOn() && FLY_SUB_COMMANDS.contains(sub))) {
            // une sous-commande hors de ses droits reste invisible, comme pour un joueur sans droit
            plugin.messages().send(sender, "error.no-permission");
            return true;
        }

        switch (sub) {
            case "give" -> modify(sender, args, Operation.ADD);
            case "remove" -> modify(sender, args, Operation.REMOVE);
            case "set" -> modify(sender, args, Operation.SET);
            case "giveall" -> giveAll(sender, args);
            case "check" -> check(sender, args);
            case "doublejump" -> doubleJump(sender, args);
            case "reload" -> plugin.reload(sender);
            default -> usage(sender);
        }
        return true;
    }

    /**
     * /shtempfly doublejump [joueur] : ce qui decide du double saut d'un joueur.
     */
    private void doubleJump(CommandSender sender, String[] args) {
        if (args.length > 2) {
            usage(sender);
            return;
        }
        Player target;
        if (args.length == 2) {
            target = Bukkit.getPlayerExact(args[1]);
            if (target == null) {
                plugin.messages().send(sender, "error.player-not-found", "{ARG}", args[1]);
                return;
            }
        } else if (sender instanceof Player self) {
            target = self;
        } else {
            plugin.messages().send(sender, "doublejump.console-player");
            return;
        }
        plugin.doubleJump().infoLines(target).forEach(sender::sendMessage);
    }

    private enum Operation {
        ADD, REMOVE, SET
    }

    private void modify(CommandSender sender, String[] args, Operation operation) {
        if (args.length < 3) {
            usage(sender);
            return;
        }
        String raw = timeArgument(args, 2);
        long seconds = TimeUtil.parseSeconds(raw);
        if (seconds < 0) {
            plugin.messages().send(sender, "error.invalid-time", "{ARG}", raw);
            return;
        }
        double amount = operation == Operation.REMOVE ? -seconds : seconds;

        Player online = Bukkit.getPlayerExact(args[1]);
        if (online != null) {
            // Donnees encore en chargement (recompense donnee a la connexion) : le changement attend leur arrivee
            boolean applied = operation == Operation.SET
                ? plugin.flyManager().grant(online, seconds, true, false)
                : plugin.flyManager().grant(online, amount, false, true);
            if (!applied) {
                plugin.messages().send(sender, "grant.target-unlimited", "{PLAYER}", online.getName());
                return;
            }
            feedback(sender, operation, online.getName(), seconds);
            return;
        }

        OfflinePlayer offline = resolveOffline(args[1]);
        if (offline != null) {
            applyOffline(sender, operation, offline.getUniqueId(), offline.getName(), args[1], seconds, amount);
            return;
        }
        plugin.messages().send(sender, "error.player-not-found", "{ARG}", args[1]);
    }

    /**
     * Modification d'un joueur connecté nulle part.
     */
    private void applyOffline(CommandSender sender, Operation operation, UUID uuid, String storedName, String shownName,
                              long seconds, double amount) {
        plugin.storage().addTimeOffline(uuid, storedName,
                operation == Operation.SET ? seconds : amount, operation == Operation.SET)
            .thenAccept(applied -> Bukkit.getScheduler().runTask(plugin, () -> {
                if (applied) {
                    feedback(sender, operation, shownName, seconds);
                } else {
                    plugin.messages().send(sender, "grant.target-unlimited", "{PLAYER}", shownName);
                }
            }));
    }

    private void giveAll(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return;
        }
        String raw = timeArgument(args, 1);
        long seconds = TimeUtil.parseSeconds(raw);
        if (seconds < 0) {
            plugin.messages().send(sender, "error.invalid-time", "{ARG}", raw);
            return;
        }
        for (Player player : Bukkit.getOnlinePlayers()) {
            plugin.flyManager().grant(player, seconds, false, true);
        }
        plugin.messages().send(sender, "grant.given-all", plugin.messages().timePlaceholders(seconds));
    }

    private void check(CommandSender sender, String[] args) {
        if (args.length < 2) {
            usage(sender);
            return;
        }
        Messages messages = plugin.messages();
        Player online = Bukkit.getPlayerExact(args[1]);
        if (online != null) {
            FlyUser user = plugin.flyManager().user(online.getUniqueId());
            if (user == null) {
                messages.send(sender, "error.data-not-loaded");
                return;
            }
            messages.sendList(sender, user.unlimited() ? "balance.other-unlimited" : "balance.other",
                Messages.merge(messages.timePlaceholders(user.timeSeconds()), "{PLAYER}", online.getName()));
            return;
        }

        OfflinePlayer offline = resolveOffline(args[1]);
        if (offline != null) {
            showTime(sender, offline.getUniqueId(), args[1]);
            return;
        }
        messages.send(sender, "error.player-not-found", "{ARG}", args[1]);
    }

    private void showTime(CommandSender sender, UUID uuid, String shownName) {
        Messages messages = plugin.messages();
        plugin.storage().readTime(uuid).thenAccept(time ->
            Bukkit.getScheduler().runTask(plugin, () -> {
                messages.sendList(sender, "balance.other",
                    Messages.merge(messages.timePlaceholders((long) Math.floor(time)), "{PLAYER}", shownName));
            }));
    }

    private void feedback(CommandSender sender, Operation operation, String target, long seconds) {
        // La console (votes, boxes, quêtes) en lance des centaines par jour : pas de compte rendu, seulement les erreurs
        if (sender instanceof org.bukkit.command.ConsoleCommandSender || sender instanceof org.bukkit.command.RemoteConsoleCommandSender) {
            return;
        }
        String path = switch (operation) {
            case ADD -> "grant.given-other";
            case REMOVE -> "grant.removed-other";
            case SET -> "grant.set-other";
        };
        plugin.messages().send(sender, path,
            Messages.merge(plugin.messages().timePlaceholders(seconds), "{PLAYER}", target));
    }

    /**
     * La quantite peut etre separee de son unite ("/tf give Cry 30 minutes").
     * On accepte les deux ecritures : "30m" et "30 m".
     */
    private static String timeArgument(String[] args, int index) {
        if (args.length > index + 1) {
            String joined = args[index] + args[index + 1];
            if (TimeUtil.parseSeconds(joined) >= 0) {
                return joined;
            }
        }
        return args[index];
    }

    private OfflinePlayer resolveOffline(String name) {
        OfflinePlayer offline = Bukkit.getOfflinePlayerIfCached(name);
        return offline != null && offline.getUniqueId() != null ? offline : null;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String label, @NotNull String[] args) {
        List<String> permitted = allowed(sender);
        if (permitted.isEmpty()) {
            return List.of();
        }
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return permitted.stream().filter(value -> value.startsWith(prefix)).toList();
        }
        if (args.length >= 2 && !canUse(sender, args[0])) {
            return List.of();
        }
        if (args.length == 2) {
            if ("giveall".equals(canonical(args[0]))) {
                return List.of("30m", "1h", "1j");
            }
            String prefix = args[1].toLowerCase(Locale.ROOT);
            List<String> names = new ArrayList<>();
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    names.add(player.getName());
                }
            }
            return names;
        }
        if (args.length == 3 && List.of("give", "remove", "set").contains(canonical(args[0]))) {
            return List.of("30m", "1h", "1j");
        }
        return List.of();
    }
}
