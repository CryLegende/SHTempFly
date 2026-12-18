package org.Cry_Legende.sHTempFly.jump;

import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.config.Messages;
import org.Cry_Legende.sHTempFly.zone.WorldGuardBridge;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Double saut : un joueur en survie ou en aventure peut sauter une fois de plus en l'air, dans les mondes et hors des
 * régions réglés dans double-saut.yml.
 * <p>
 * Le double saut repose sur le même levier que le vol (allowFlight : le double appui sur la touche de saut devient un
 * évènement de décollage que l'on annule pour sauter à la place). C'est donc SHTempFly qui décide, ici et dans
 * {@code FlyManager.apply}, qui possède le allowFlight d'un joueur à un instant donné :
 * <ul>
 *   <li>vol accordé : allowFlight est au vol, le double saut se met en retrait ({@link #flightGranted});</li>
 *   <li>sinon, double saut armé : allowFlight posé par le double saut ({@code armed}), le double appui saute ;</li>
 *   <li>sinon, rien : le double saut ne touche jamais un allowFlight qu'il n'a pas posé lui-même (créatif,
 *       spectateur, autre plugin).</li>
 * </ul>
 * État de chaque joueur dans un {@link JumpState} ; les évènements d'un joueur peuvent venir de plusieurs fils de
 * région, les changements d'état se font sous le verrou de son état.
 */
public final class DoubleJump {

    static final String PERMISSION_PREFIX = "shtempfly.doublejump.";
    static final String BYPASS = PERMISSION_PREFIX + "bypass";
    static final String INFINITE = PERMISSION_PREFIX + "infinite";

    /**
     * État d'un joueur. {@code armed} : le double saut a posé allowFlight (et est seul à pouvoir le reprendre).
     */
    static final class JumpState {
        volatile boolean armed;
        int jumps;
        long lastJump;
        // Droits gardés entre deux vérifications (voir DoubleJump#perms)
        volatile boolean permsDirty = true;
        long permsAt;
        String permsWorld = "";
        boolean bypass;
        boolean infinite;
        int maxJumps = 1;
    }

    private final SHTempFly plugin;
    private final ConcurrentHashMap<UUID, JumpState> states = new ConcurrentHashMap<>();
    private volatile DoubleJumpConfig config;
    private volatile boolean active;
    private WorldGuardBridge worldGuard;
    private JumpListener listener;

    public DoubleJump(SHTempFly plugin) {
        this.plugin = plugin;
    }

    /**
     * Charge double-saut.yml (reprend d'abord les réglages de l'ancien plugin SHDoubleJump s'il en reste) et
     * enregistre ou retire les écouteurs selon {@code enabled}.
     */
    public void load() {
        String template = null;
        try (var in = plugin.getResource(DoubleJumpImport.FILE)) {
            if (in != null) {
                template = new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            }
        } catch (java.io.IOException e) {
            plugin.getLogger().log(Level.WARNING, DoubleJumpImport.FILE + " du jar illisible", e);
        }
        DoubleJumpImport.run(plugin.getDataFolder().getParentFile(), plugin.getDataFolder(), template, plugin.getLogger());
        DoubleJumpConfig loaded = new DoubleJumpConfig(plugin.loadYaml(DoubleJumpImport.FILE), plugin.getLogger());
        config = loaded;
        boolean wanted = loaded.enabled();
        Plugin old = Bukkit.getPluginManager().getPlugin(DoubleJumpImport.OLD_FOLDER);
        // Chargé suffit : l'ancien plugin peut n'être activé qu'après SHTempFly (chacun est softdepend de l'autre)
        if (wanted && old != null) {
            plugin.getLogger().warning("Le plugin " + DoubleJumpImport.OLD_FOLDER + " est encore posé : le double saut de SHTempFly "
                + "reste coupé pour ne pas se battre avec lui. Retirez " + DoubleJumpImport.OLD_FOLDER + ".");
            wanted = false;
        }
        worldGuard = null;
        if (wanted && loaded.hasZones() && Bukkit.getPluginManager().getPlugin("WorldGuard") != null
            && plugin.config().worldGuardEnabled()) {
            try {
                worldGuard = new WorldGuardBridge();
            } catch (Throwable throwable) {
                plugin.getLogger().warning("WorldGuard indisponible, les régions du double saut ne sont pas appliquées : " + throwable);
            }
        } else if (wanted && loaded.hasZones()) {
            plugin.getLogger().warning("WorldGuard non trouvé, la liste de zones du double saut ne sera pas appliquée.");
        }
        states.values().forEach(state -> state.permsDirty = true);
        boolean was = active;
        active = wanted;
        if (wanted && listener == null) {
            listener = new JumpListener(this);
            Bukkit.getPluginManager().registerEvents(listener, plugin);
        } else if (!wanted && listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        if (wanted) {
            for (Player player : Bukkit.getOnlinePlayers()) {
                reevaluate(player);
            }
        } else if (was) {
            releaseAll();
        }
    }

    /** À l'arrêt : le allowFlight posé par le double saut est rendu. */
    public void shutdown() {
        if (listener != null) {
            HandlerList.unregisterAll(listener);
            listener = null;
        }
        active = false;
        releaseAll();
        states.clear();
    }

    private void releaseAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            JumpState state = states.get(player.getUniqueId());
            if (state != null) {
                release(player, state);
            }
        }
    }

    public boolean active() {
        return active;
    }

    /** Le double saut a-t-il pose le allowFlight de ce joueur ? (a ne pas couper depuis le vol) */
    public boolean armed(Player player) {
        JumpState state = states.get(player.getUniqueId());
        return state != null && state.armed;
    }

    SHTempFly plugin() {
        return plugin;
    }

    DoubleJumpConfig config() {
        return config;
    }

    JumpState state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new JumpState());
    }

    void forget(UUID uuid) {
        states.remove(uuid);
    }

    /** LuckPerms a recalculé les données du joueur (fil de LuckPerms : ne lève qu'un drapeau). */
    public void markPermissionsDirty(UUID uuid) {
        JumpState state = states.get(uuid);
        if (state != null) {
            state.permsDirty = true;
        }
    }

    // ------------------------------------------------------------------ décisions

    /**
     * Le vol vient d'être accordé au joueur (verdict de {@code FlyManager}) : allowFlight est à lui, le double saut se
     * met en retrait sans y toucher.
     */
    public void flightGranted(Player player) {
        if (!active) {
            return;
        }
        JumpState state = states.get(player.getUniqueId());
        if (state != null && state.armed) {
            state.armed = false;
        }
    }

    /**
     * Le vol du joueur va être coupé alors qu'il est au sol : si le double saut lui est dû, allowFlight reste posé et
     * passe au double saut (le joueur ne perd pas la touche d'un instant).
     *
     * @return true si le double saut garde allowFlight
     */
    public boolean keepForJump(Player player, Location location) {
        if (!active || !player.isOnGround()) {
            return false;
        }
        JumpState state = state(player);
        if (!eligible(player, state, location)) {
            return false;
        }
        synchronized (state) {
            state.armed = true;
        }
        return true;
    }

    /** Le joueur peut-il avoir le double saut ici, avec ses droits et son mode de jeu ? (ne touche à rien) */
    private boolean eligible(Player player, JumpState state, Location location) {
        if (plugin.isBlockedByActivity(player)) {
            return false;
        }
        if (!modeAllowed(player) || plugin.grantsFlight(player)) {
            return false;
        }
        return !perms(player, state).bypass() && allowedAt(location);
    }

    private boolean modeAllowed(Player player) {
        GameMode mode = player.getGameMode();
        return (mode == GameMode.SURVIVAL || mode == GameMode.ADVENTURE)
            && !plugin.config().ignoredGameModes().contains(mode);
    }

    /**
     * Pose ou rend allowFlight d'après les règles du double saut (au sol : atterrissage, changement de bloc, de monde,
     * de mode de jeu).
     */
    void sync(Player player, JumpState state, Location location) {
        if (plugin.isBlockedByActivity(player)) {
            release(player, state);
            return;
        }
        if (!modeAllowed(player)) {
            // Créatif, spectateur : le vol n'est pas le nôtre, on ne touche à rien
            state.armed = false;
            return;
        }
        if (plugin.grantsFlight(player)) {
            // Vol accordé par SHTempFly : allowFlight est à lui
            state.armed = false;
            return;
        }
        if (perms(player, state).bypass() || !allowedAt(location)) {
            release(player, state);
            return;
        }
        arm(player, state);
    }

    public void reevaluate(Player player) {
        if (!active) {
            return;
        }
        JumpState state = state(player);
        if (player.isOnGround()) {
            sync(player, state, player.getLocation());
        } else if (perms(player, state).bypass() || !allowedAt(player.getLocation())) {
            release(player, state);
        }
    }

    private void arm(Player player, JumpState state) {
        synchronized (state) {
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
                state.armed = true;
            }
        }
    }

    /** Rend le allowFlight que le double saut avait posé, jamais celui d'un autre. */
    void release(Player player, JumpState state) {
        synchronized (state) {
            if (state.armed && modeAllowed(player) && !plugin.grantsFlight(player)) {
                player.setAllowFlight(false);
            }
            state.armed = false;
        }
    }

    /**
     * Double appui sur la touche de saut d'un joueur dont le double saut est armé : le décollage est annulé et le
     * joueur saute. Appelé avant les autres plugins (SHCombat refuse le vol, pas le saut).
     */
    void onToggleFlight(PlayerToggleFlightEvent event) {
        if (!event.isFlying()) {
            return;
        }
        Player player = event.getPlayer();
        JumpState state = states.get(player.getUniqueId());
        if (state == null || !state.armed) {
            return;
        }
        synchronized (state) {
            if (!state.armed) {
                return;
            }
            if (plugin.isBlockedByActivity(player)) {
                // Parcours en cours : aucun double saut, allowFlight rendu
                release(player, state);
                return;
            }
            if (!modeAllowed(player) || plugin.grantsFlight(player)) {
                state.armed = false;
                return;
            }
            Location location = player.getLocation();
            DoubleJumpConfig current = config;
            JumpPerms perms = perms(player, state);
            if (perms.bypass() || !allowedAt(location)) {
                event.setCancelled(true);
                release(player, state);
                return;
            }
            event.setCancelled(true);
            long now = System.currentTimeMillis();
            if (state.lastJump != 0L && now - state.lastJump < current.delayMillis()) {
                return;
            }
            int max = perms.infinite() ? Integer.MAX_VALUE : perms.maxJumps();
            if (state.jumps >= max) {
                return;
            }
            Vector direction = location.getDirection();
            direction.setY(current.power());
            player.setVelocity(direction);
            Sound sound = current.sound();
            if (sound != null) {
                player.getWorld().playSound(location, sound, current.soundVolume(), current.soundPitch());
            }
            Particle particle = current.particle();
            if (particle != null) {
                try {
                    player.getWorld().spawnParticle(particle, location.add(0, 0.1, 0), current.particleCount());
                } catch (IllegalArgumentException e) {
                    // Particule qui demande des données (couleur, bloc...) : rien n'est affiché
                    plugin.getLogger().warning("La particule configurée n'existe pas ou demande des données : " + current.particleName());
                }
            }
            state.lastJump = now;
            state.jumps++;
            if (state.jumps >= max) {
                release(player, state);
            }
        }
    }

    private long benchNanos;
    private long benchMoves;

    /** Mesure (general.debug) : temps passé dans le gestionnaire de déplacement, moyenne écrite toutes les 20 000 mesures. */
    synchronized void recordMove(long nanos) {
        benchNanos += nanos;
        if (++benchMoves >= 20_000) {
            plugin.getLogger().info(String.format("Double saut : %d déplacements, %.2f µs par déplacement",
                benchMoves, benchNanos / 1000D / benchMoves));
            benchNanos = 0L;
            benchMoves = 0L;
        }
    }

    void landed(JumpState state) {
        synchronized (state) {
            state.jumps = 0;
        }
    }

    // ------------------------------------------------------------------ zones et droits

    /** Monde et régions WorldGuard autorisent-ils le double saut à cette position ? */
    boolean allowedAt(Location location) {
        DoubleJumpConfig current = config;
        if (!current.worldAllowed(location.getWorld().getName())) {
            return false;
        }
        WorldGuardBridge bridge = worldGuard;
        if (bridge != null && current.hasZones()) {
            List<String> regions = bridge.regionIdsAt(location);
            return regions == null || current.zonesAllowed(regions);
        }
        return true;
    }

    /** Droits du double saut d'un joueur (voir {@link #perms}). */
    record JumpPerms(boolean bypass, boolean infinite, int maxJumps) {
    }

    /**
     * Droits gardés par joueur : relus quand LuckPerms recalcule ses données, au changement de monde et au plus tard
     * après le délai de sûreté de config.yml. Lire les droits à chaque changement de bloc faisait recalculer les
     * contextes du joueur par LuckPerms.
     */
    JumpPerms perms(Player player, JumpState state) {
        long now = System.currentTimeMillis();
        String world = player.getWorld().getName();
        long maxAge = plugin.luckPerms() != null
            ? plugin.config().permissionRefreshMillis()
            : Math.min(plugin.config().permissionRefreshMillis(), 5000L);
        synchronized (state) {
            if (state.permsDirty || now - state.permsAt >= maxAge || !world.equals(state.permsWorld)) {
                // Drapeau baissé avant la lecture : un recalcul reçu pendant celle-ci la fait refaire
                state.permsDirty = false;
                state.bypass = player.hasPermission(BYPASS);
                state.infinite = player.hasPermission(INFINITE);
                state.maxJumps = readTier(player);
                state.permsAt = now;
                state.permsWorld = world;
            }
            return new JumpPerms(state.bypass, state.infinite, state.maxJumps);
        }
    }

    /** Palier shtempfly.doublejump.&lt;n&gt; le plus haut accordé (1 sans palier). */
    private static int readTier(Player player) {
        int allowed = 1;
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (!info.getValue()) {
                continue;
            }
            String permission = info.getPermission();
            if (permission.length() > PERMISSION_PREFIX.length() && permission.startsWith(PERMISSION_PREFIX)) {
                int tier = parseTier(permission.substring(PERMISSION_PREFIX.length()));
                if (tier > allowed) {
                    allowed = tier;
                }
            }
        }
        return allowed;
    }

    /** Le palier écrit après le préfixe, ou 0 si ce n'est pas un entier (bypass, infinite...). */
    static int parseTier(String suffix) {
        try {
            return Math.max(0, Integer.parseInt(suffix));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ------------------------------------------------------------------ /shtempfly doublejump

    /** Lignes de /shtempfly doublejump : ce qui décide du double saut d'un joueur. */
    public List<String> infoLines(Player target) {
        Messages messages = plugin.messages();
        List<String> lines = new ArrayList<>();
        lines.add(messages.get("doublejump.title", "{PLAYER}", target.getName()));
        if (!active) {
            lines.add(messages.get("doublejump.inactive"));
            return lines;
        }
        DoubleJumpConfig current = config;
        JumpState state = state(target);
        Location location = target.getLocation();
        String world = location.getWorld().getName();
        lines.add(messages.get("doublejump.world", "{WORLD}", world,
            "{STATE}", messages.get(current.worldAllowed(world) ? "doublejump.allowed" : "doublejump.refused")));
        WorldGuardBridge bridge = worldGuard;
        List<String> regions = bridge != null && current.hasZones() ? bridge.regionIdsAt(location) : null;
        if (regions == null) {
            lines.add(messages.get("doublejump.regions-unchecked"));
        } else {
            lines.add(messages.get("doublejump.regions",
                "{REGION}", regions.isEmpty() ? messages.get("doublejump.none") : String.join(", ", regions),
                "{STATE}", messages.get(current.zonesAllowed(regions) ? "doublejump.allowed" : "doublejump.refused")));
        }
        JumpPerms perms = perms(target, state);
        lines.add(messages.get("doublejump.jumps", "{AMOUNT}",
            perms.infinite() ? messages.get("doublejump.unlimited") : String.valueOf(perms.maxJumps())));
        lines.add(messages.get("doublejump.bypass", "{STATE}", messages.get(perms.bypass() ? "doublejump.yes" : "doublejump.no")));
        String cause = null;
        if (plugin.isBlockedByActivity(target)) {
            cause = messages.get("doublejump.cause-activity");
        } else if (!modeAllowed(target)) {
            cause = messages.get("doublejump.cause-mode");
        } else if (plugin.grantsFlight(target)) {
            cause = messages.get("doublejump.cause-fly");
        }
        lines.add(cause == null
            ? messages.get("doublejump.flight-free")
            : messages.get("doublejump.flight-elsewhere", "{CAUSE}", cause));
        lines.add(messages.get("doublejump.armed", "{STATE}", messages.get(state.armed ? "doublejump.yes" : "doublejump.no")));
        return lines;
    }
}
