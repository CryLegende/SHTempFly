package org.Cry_Legende.sHTempFly;

import org.Cry_Legende.sHTempFly.command.AdminCommand;
import org.Cry_Legende.sHTempFly.command.FlyCommand;
import org.Cry_Legende.sHTempFly.config.Messages;
import org.Cry_Legende.sHTempFly.config.PluginConfig;
import org.Cry_Legende.sHTempFly.data.FlyStorage;
import org.Cry_Legende.sHTempFly.data.FlyStore;
import org.Cry_Legende.sHTempFly.display.DisplayService;
import org.Cry_Legende.sHTempFly.fly.FlyListener;
import org.Cry_Legende.sHTempFly.fly.FlyManager;
import org.Cry_Legende.sHTempFly.hook.LuckPermsHook;
import org.Cry_Legende.sHTempFly.hook.PlaceholderHook;
import org.Cry_Legende.sHTempFly.hook.SkyblockHook;
import org.Cry_Legende.sHTempFly.jump.DoubleJump;
import org.Cry_Legende.sHTempFly.util.YamlCheck;
import org.Cry_Legende.sHTempFly.vote.VoteOffer;
import org.Cry_Legende.sHTempFly.zone.ZoneService;
import org.Cry_Legende.socle.FichierConfig;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

public final class SHTempFly extends JavaPlugin {

    /**
     * Sections de contenu de config.yml : leurs clés sont des mondes et des régions du serveur, les exemples du jar n'y
     * sont jamais recopiés.
     */
    private static final String[] CONFIG_CONTENTS = {
        "timer.drain-multiplier.worlds", "timer.drain-multiplier.regions", "zones.regions", "zones.worlds"};

    /**
     * config.yml lu par FichierConfig (rendu par getConfig()).
     */
    private YamlConfiguration settings;
    private volatile PluginConfig config;
    private volatile Messages messages;
    private FlyStore storage;
    private ZoneService zones;
    private DisplayService display;
    private FlyManager flyManager;
    private SkyblockHook skyblock;
    private PlaceholderHook placeholders;
    private LuckPermsHook luckPerms;
    private DoubleJump doubleJump;
    private VoteOffer votes;
    /**
     * general.temp-fly lu au demarrage : false = seul le double saut tourne (ni base, ni minuteries, ni /fly).
     */
    private boolean tempFlyOn;

    @Override
    public void onEnable() {
        declarePermissions();
        config = new PluginConfig(this);
        config.load();

        messages = new Messages(this);
        messages.load();

        tempFlyOn = config.tempFly();
        doubleJump = new DoubleJump(this);
        AdminCommand adminCommand = new AdminCommand(this);
        if (tempFlyOn) {
            FlyStorage local = new FlyStorage(this);
            try {
                local.init();
            } catch (SQLException ex) {
                getLogger().log(Level.SEVERE, "Impossible d'initialiser la base de donnees, arret du plugin.", ex);
                getServer().getPluginManager().disablePlugin(this);
                return;
            }
            storage = local;

            zones = new ZoneService(this);
            zones.setup();

            display = new DisplayService(this);
            votes = new VoteOffer(this);
            setupSkyblock();
            setupPlaceholders();

            flyManager = new FlyManager(this);
        } else {
            getLogger().info("general.temp-fly : false, le vol temporaire et illimité est coupé sur ce serveur "
                + "(ni base de données, ni minuterie, ni /fly) ; seul le double saut tourne.");
        }
        setupLuckPerms();
        if (tempFlyOn) {
            getServer().getPluginManager().registerEvents(new FlyListener(this), this);
            register("fly", new FlyCommand(this, adminCommand));
        } else {
            dropFlyCommands();
        }
        register("shtempfly", adminCommand);
        if (tempFlyOn) {
            flyManager.start();
            votes.start();
        }
        doubleJump.load();
    }

    @Override
    public void onDisable() {
        if (doubleJump != null) {
            // Avant le vol : allowFlight pose par le double saut est rendu
            doubleJump.shutdown();
        }
        if (votes != null) {
            votes.stop();
        }
        if (flyManager != null) {
            flyManager.stop();
        }
        if (display != null) {
            display.shutdown();
        }
        if (placeholders != null) {
            placeholders.unregister();
        }
        if (luckPerms != null) {
            luckPerms.close();
            luckPerms = null;
        }
        if (storage != null) {
            storage.close();
        }
    }

    /**
     * /shtempfly reload : relit config.yml et messages.yml. Un fichier illisible ne change rien : l'ancienne
     * configuration reste en mémoire et l'erreur est affichée avec le nom du fichier. Les données ne sont pas touchées.
     */
    public void reload(CommandSender sender) {
        for (String name : List.of("config.yml", "messages.yml", "double-saut.yml")) {
            String error = YamlCheck.error(new File(getDataFolder(), name));
            if (error != null) {
                getLogger().warning(name + " illisible, configuration inchangée : " + error);
                messages.send(sender, "admin.reload-error", "{FILE}", name, "{ERROR}", error);
                return;
            }
        }
        String restartBefore = restartSettings();
        boolean tempFlyBefore = tempFlyOn;
        reloadEverything();
        messages.send(sender, "admin.reloaded");
        if (config.tempFly() != tempFlyBefore) {
            messages.send(sender, "admin.reload-restart-mode");
        }
        if (!restartBefore.equals(restartSettings())) {
            messages.send(sender, "admin.reload-restart");
        }
    }

    /**
     * Réglages lus seulement au démarrage : leur changement demande un redémarrage.
     */
    private String restartSettings() {
        return String.valueOf(config.overrideCommands());
    }

    private void reloadEverything() {
        // Nouveaux objets publiés d'un coup : les fils qui jouent pendant le rechargement lisent l'ancien ou le nouveau,
        // jamais un état à moitié lu.
        PluginConfig newConfig = new PluginConfig(this);
        newConfig.load();
        Messages newMessages = new Messages(this);
        newMessages.load();
        config = newConfig;
        messages = newMessages;
        if (tempFlyOn) {
            zones.setup();
            setupSkyblock();
            setupPlaceholders();
            flyManager.reschedule();
            votes.start();
            flyManager.markAllPermissionsDirty();
            for (Player player : Bukkit.getOnlinePlayers()) {
                flyManager.refresh(player);
            }
        }
        doubleJump.load();
    }

    /**
     * True si une activite en cours (parcours SHParkour...) suspend le vol et le double saut : le joueur porte une des
     * metadata de fly.blocked-metadata. Aucune dependance de compilation.
     */
    public boolean isBlockedByActivity(Player player) {
        for (String key : config.blockedMetadata()) {
            if (player.hasMetadata(key)) {
                return true;
            }
        }
        return false;
    }

    /**
     * True si le vol temporaire et illimite tourne sur ce serveur (general.temp-fly).
     */
    public boolean tempFlyOn() {
        return tempFlyOn;
    }

    /**
     * Le double saut (un seul objet par serveur, meme quand le vol temporaire est coupe).
     */
    public DoubleJump doubleJump() {
        return doubleJump;
    }

    /**
     * True si SHTempFly accorde le vol au joueur a cet instant (allowFlight est alors au vol, pas au double saut).
     */
    public boolean grantsFlight(Player player) {
        return flyManager != null && flyManager.grantsFlight(player.getUniqueId());
    }

    /**
     * Relit config.yml : les options nouvelles du jar y sont ajoutées, les valeurs du serveur ne changent pas.
     */
    public FileConfiguration loadSettings() {
        settings = loadYaml("config.yml", CONFIG_CONTENTS);
        return settings;
    }

    @Override
    public FileConfiguration getConfig() {
        return settings != null ? settings : super.getConfig();
    }

    /**
     * Lit un fichier YAML du dossier du plugin et y ajoute les options nouvelles du jar. Un fichier illisible donne une
     * configuration vide dont les valeurs viennent du jar ; /shtempfly reload vérifie les fichiers avant d'en arriver là.
     */
    public YamlConfiguration loadYaml(String name, String... contents) {
        try {
            return FichierConfig.charger(this, name, contents);
        } catch (IOException | InvalidConfigurationException e) {
            getLogger().severe(name + " illisible, valeurs du jar utilisées : " + e.getMessage());
            YamlConfiguration empty = new YamlConfiguration();
            InputStream jar = getResource(name);
            if (jar != null) {
                empty.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(jar, StandardCharsets.UTF_8)));
            }
            return empty;
        }
    }

    public PluginConfig config() {
        return config;
    }

    public Messages messages() {
        return messages;
    }

    public FlyStore storage() {
        return storage;
    }

    public ZoneService zones() {
        return zones;
    }

    public DisplayService display() {
        return display;
    }

    public FlyManager flyManager() {
        return flyManager;
    }

    /**
     * Le vol que rapporte un vote.
     */
    public VoteOffer votes() {
        return votes;
    }

    /**
     * Texte dont les placeholders sont lus pour le joueur ; inchangé sans PlaceholderAPI.
     */
    public String placeholders(Player player, String text) {
        return placeholders == null ? text : PlaceholderHook.read(player, text);
    }

    /**
     * Null si SuperiorSkyblock2 est absent ou si le hook est desactive.
     */
    public SkyblockHook skyblock() {
        return skyblock;
    }

    /**
     * Null si LuckPerms est absent : les droits des joueurs sont alors relus plus souvent.
     */
    public LuckPermsHook luckPerms() {
        return luckPerms;
    }

    private void setupLuckPerms() {
        if (getServer().getPluginManager().getPlugin("LuckPerms") == null) {
            return;
        }
        try {
            luckPerms = new LuckPermsHook(this);
        } catch (Throwable throwable) {
            luckPerms = null;
            getLogger().warning("Hook LuckPerms indisponible : " + throwable);
        }
    }

    /**
     * Déclare les permissions de plugin.yml qui manquent : un plugin chargé à chaud ne les enregistre pas, et un
     * droit non déclaré est refusé aux joueurs sans op.
     */
    private void declarePermissions() {
        PluginManager manager = getServer().getPluginManager();
        for (Permission permission : getPluginMeta().getPermissions()) {
            if (manager.getPermission(permission.getName()) == null) {
                manager.addPermission(permission);
            }
        }
    }

    private void setupSkyblock() {
        skyblock = null;
        if (!config.skyblockEnabled() || getServer().getPluginManager().getPlugin("SuperiorSkyblock2") == null) {
            return;
        }
        try {
            SkyblockHook hook = new SkyblockHook(this);
            if (hook.available()) {
                skyblock = hook;
                getLogger().info("SuperiorSkyblock2 detecte, permission d'ile '"
                    + config.skyblockPrivilege() + "' active.");
            }
        } catch (Throwable throwable) {
            getLogger().warning("Hook SuperiorSkyblock2 indisponible : " + throwable);
        }
    }

    private void setupPlaceholders() {
        if (placeholders != null) {
            placeholders.unregister();
            placeholders = null;
        }
        if (!config.placeholderApiEnabled()
            || getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return;
        }
        try {
            placeholders = new PlaceholderHook(this);
            placeholders.register();
        } catch (Throwable throwable) {
            placeholders = null;
            getLogger().warning("Hook PlaceholderAPI indisponible : " + throwable);
        }
    }

    /**
     * Vol temporaire coupe : /fly, /tf et /tfly ne sont plus a nous. Ils sont retires de la table des commandes pour
     * ne pas masquer ceux d'un autre plugin (Essentials...).
     */
    private void dropFlyCommands() {
        PluginCommand command = getCommand("fly");
        if (command == null || !(Bukkit.getCommandMap() instanceof SimpleCommandMap map)) {
            return;
        }
        command.unregister(map);
        map.getKnownCommands().values().removeIf(known -> known == command);
    }

    private void register(String name, Object handler) {
        PluginCommand command = getCommand(name);
        if (command == null) {
            getLogger().severe("Commande '" + name + "' absente de plugin.yml");
            return;
        }
        command.setExecutor((CommandExecutor) handler);
        command.setTabCompleter((TabCompleter) handler);
        if (config.overrideCommands()) {
            takeOver(command);
        }
    }

    /**
     * Reprend le label et les alias a un plugin qui les avait deja enregistres
     * (Essentials...). L'autre plugin reste joignable via son prefixe,
     * par exemple /essentials:fly.
     */
    private void takeOver(PluginCommand command) {
        if (!(Bukkit.getCommandMap() instanceof SimpleCommandMap map)) {
            return;
        }
        Map<String, Command> known = map.getKnownCommands();
        List<String> labels = new ArrayList<>();
        labels.add(command.getName());
        labels.addAll(command.getAliases());
        for (String label : labels) {
            String key = label.toLowerCase(Locale.ROOT);
            Command current = known.get(key);
            if (current == command) {
                continue;
            }
            known.put(key, command);
            if (current != null) {
                getLogger().info("Commande /" + key + " reprise a "
                    + (current instanceof PluginCommand other ? other.getPlugin().getName() : current.getLabel()));
            }
        }
    }
}
