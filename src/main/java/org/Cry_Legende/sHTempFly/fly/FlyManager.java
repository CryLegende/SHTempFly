package org.Cry_Legende.sHTempFly.fly;

import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.config.PluginConfig;
import org.Cry_Legende.sHTempFly.data.FlyUser;
import org.Cry_Legende.sHTempFly.util.TimeRules;
import org.Cry_Legende.sHTempFly.zone.ZoneCache;
import org.Cry_Legende.sHTempFly.zone.ZoneMode;
import org.Cry_Legende.sHTempFly.zone.ZoneResult;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerToggleFlightEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;

/**
 * Moteur du vol : decide chaque seconde si un joueur peut voler, consomme son temps
 * et applique l'etat au joueur.
 */
public final class FlyManager {

    private static final long TICK_PERIOD = 20L;
    private static final double TICK_SECONDS = 1D;
    /**
     * Delai minimal avant de renvoyer au joueur le meme message d'etat de vol.
     */
    private static final long NOTIFY_COOLDOWN_MS = 3000L;

    private final SHTempFly plugin;
    private final Map<UUID, FlyUser> users = new ConcurrentHashMap<>();
    /**
     * Immunite de chute accordee a la connexion, avant meme que les donnees soient chargees.
     */
    private final Map<UUID, Long> joinGrace = new ConcurrentHashMap<>();
    /**
     * Temps donne, retire ou fixe a un joueur connecte dont les donnees sont encore en chargement
     * (recompense de vote a la connexion...) : applique a leur arrivee, ou ecrit en base s'il part avant.
     * Il etait refuse ("donnees en cours de chargement") et donc perdu pour les commandes de recompense.
     */
    private final Map<UUID, List<PendingGrant>> pendingGrants = new ConcurrentHashMap<>();

    private record PendingGrant(String name, double amount, boolean absolute) {
    }

    /**
     * Protège le passage entre « données en chargement » et « données chargées » : un don reçu à cet instant est
     * soit appliqué à l'arrivée, soit au joueur chargé, jamais perdu.
     */
    private final Object pendingLock = new Object();
    private static final int LOAD_ATTEMPTS = 4;
    private static final long LOAD_RETRY_TICKS = 60L;
    private static final long FALL_EXTENSION_MS = 2500L;
    private static final String BYPASS_PERMISSION = "shtempfly.bypass";

    private BukkitTask tickTask;
    private BukkitTask saveTask;
    /**
     * Un gain de temps vient d'avoir lieu : le prochain passage l'écrit en base sans attendre la sauvegarde
     * automatique, pour qu'un plantage ne le fasse pas disparaître.
     */
    private volatile boolean urgentSave;

    // Mesure (general.debug) : coût de la passe d'une seconde
    private long benchNanos;
    private int benchPlayers;
    private int benchPasses;

    public FlyManager(SHTempFly plugin) {
        this.plugin = plugin;
    }

    public void start() {
        reschedule();
        for (Player player : Bukkit.getOnlinePlayers()) {
            handleJoin(player);
        }
    }

    /**
     * Recree les taches periodiques (utilise apres un /shtempfly reload).
     */
    public void reschedule() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        if (saveTask != null) {
            saveTask.cancel();
        }
        tickTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, TICK_PERIOD, TICK_PERIOD);
        int autosave = plugin.config().autosaveInterval();
        saveTask = autosave > 0
            ? Bukkit.getScheduler().runTaskTimer(plugin, () -> save(plugin.config().offlineDecay()), autosave * 20L, autosave * 20L)
            : null;
    }

    public void stop() {
        if (tickTask != null) {
            tickTask.cancel();
        }
        if (saveTask != null) {
            saveTask.cancel();
        }
        long now = System.currentTimeMillis();
        users.values().forEach(user -> user.lastSeen(now));
        pendingGrants.forEach(this::flushPending);
        pendingGrants.clear();
        plugin.storage().saveAllNow(new ArrayList<>(users.values()));
        users.clear();
        joinGrace.clear();
    }

    public FlyUser user(UUID uuid) {
        return users.get(uuid);
    }

    public Collection<FlyUser> onlineUsers() {
        return users.values();
    }

    public boolean isUnlimited(Player player) {
        for (String permission : plugin.config().unlimitedPermissions()) {
            if (player.hasPermission(permission)) {
                return true;
            }
        }
        return false;
    }

    public void handleJoin(Player player) {
        UUID uuid = player.getUniqueId();
        PluginConfig config = plugin.config();
        // "Safe login" : les donnees arrivent de facon asynchrone, un joueur reconnecte
        // en plein ciel ne doit pas mourir de chute pendant ce court instant.
        if (config.fallProtection() && config.safeLogin() && isAirborne(player)) {
            joinGrace.put(uuid, System.currentTimeMillis() + config.fallProtectionSeconds() * 1000L);
        }
        load(player, 1);
    }

    /**
     * Lit les données du joueur. Une lecture qui échoue est refaite quelques fois : sans données le joueur ne
     * pourrait ni voler ni voir son temps, et rien ne serait écrit à son départ.
     */
    private void load(Player player, int attempt) {
        UUID uuid = player.getUniqueId();
        plugin.storage().load(uuid, player.getName()).whenComplete((user, error) -> {
            if (!plugin.isEnabled()) {
                return;
            }
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (error != null) {
                    if (attempt < LOAD_ATTEMPTS && player.isOnline()) {
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline() && Bukkit.getPlayer(uuid) == player) {
                                load(player, attempt + 1);
                            }
                        }, LOAD_RETRY_TICKS);
                    } else {
                        plugin.getLogger().log(Level.SEVERE, "Données de vol de " + player.getName()
                            + " illisibles après " + attempt + " essais : le joueur n'a pas de fly jusqu'à sa reconnexion.");
                    }
                    return;
                }
                onLoaded(player, user);
            });
        });
    }

    private void onLoaded(Player player, FlyUser user) {
        UUID uuid = player.getUniqueId();
        // isOnline() vaut aussi true pour l'objet d'une session terminee si le joueur s'est deja reconnecte :
        // ces donnees-la sont perimees, le chargement de la nouvelle session suit.
        // Rien n'est écrit pour un joueur déjà reparti : son temps n'a pas bougé, et noter cette visite effacerait la
        // perte de tout le temps passé hors ligne avant elle.
        if (Bukkit.getPlayer(uuid) != player) {
            return;
        }
        user.name(player.getName());
        user.player(player);
        user.unlimited(isUnlimited(player));
        applyOfflineDecay(player, user);
        if (user.unlimited()) {
            if (plugin.config().unlimitedResetOnJoin()) {
                user.flyEnabled(true);
            }
        } else {
            // Le fly temporaire ne se coupe pas : il est toujours actif tant qu'il reste du temps.
            user.flyEnabled(true);
        }
        user.lastSeen(System.currentTimeMillis());
        List<PendingGrant> grants;
        synchronized (pendingLock) {
            // Le départ a pu passer pendant cette lecture : la déconnexion a déjà rangé les dons en attente, un joueur
            // remis dans la liste après elle ne serait plus jamais retiré et écraserait leur écriture.
            if (!player.isConnected()) {
                return;
            }
            users.put(uuid, user);
            grants = pendingGrants.remove(uuid);
        }
        evaluate(player, user, false);
        // Le vol n'a pas ete rendu : on transfere l'immunite de connexion au joueur.
        Long grace = joinGrace.remove(uuid);
        if (grace != null && !player.getAllowFlight() && grace > user.fallGraceUntil()) {
            user.fallGraceUntil(grace);
        }
        if (grants != null) {
            for (PendingGrant grant : grants) {
                grant(player, grant.amount(), grant.absolute(), !grant.absolute());
            }
        }
    }

    /**
     * Départ d'un joueur (déconnexion) : écrit ses données.
     *
     * @return le futur de l'écriture en base, terminé une fois qu'elle est faite
     */
    public CompletableFuture<Void> handleQuit(Player player) {
        joinGrace.remove(player.getUniqueId());
        FlyUser user;
        List<PendingGrant> grants;
        List<CompletableFuture<?>> writes = new ArrayList<>(2);
        synchronized (pendingLock) {
            user = users.remove(player.getUniqueId());
            grants = pendingGrants.remove(player.getUniqueId());
            if (user != null) {
                // Copie prise sous le verrou des dons : un don qui arrive au même instant est dans la copie, ou
                // trouve le joueur parti et part en base derrière elle (voir grant).
                user.lastSeen(System.currentTimeMillis());
                writes.add(plugin.storage().saveAsync(user));
            }
        }
        if (user != null) {
            // Une évaluation en cours sur un autre fil se termine avant : elle ne réaffiche rien au joueur parti
            ReentrantLock lock = user.lock();
            lock.lock();
            try {
                user.player(null);
                plugin.display().remove(player);
            } finally {
                lock.unlock();
            }
        } else {
            plugin.display().remove(player);
        }
        if (grants != null) {
            // Donnees jamais chargees : les dons attendus partent directement en base
            writes.addAll(flushPending(player.getUniqueId(), grants));
        }
        return CompletableFuture.allOf(writes.toArray(CompletableFuture[]::new));
    }

    /**
     * Ajoute (ou retire si negatif) du temps, ou le fixe si {@code absolute}, a un joueur connecte.
     * Si ses donnees ne sont pas encore chargees, le changement attend leur arrivee au lieu d'etre perdu.
     *
     * @return false si le gain a ete ignore parce que le joueur possede le fly illimite.
     */
    public boolean grant(Player player, double amount, boolean absolute, boolean notify) {
        UUID uuid = player.getUniqueId();
        FlyUser user;
        double applied;
        synchronized (pendingLock) {
            user = users.get(uuid);
            if (user == null) {
                if (!player.isConnected()) {
                    // Parti pendant la commande : sa sauvegarde de départ est déjà en file, le don s'écrit après elle
                    plugin.storage().addTimeOffline(uuid, player.getName(), amount, absolute);
                    return true;
                }
                pendingGrants.computeIfAbsent(uuid, id -> new ArrayList<>())
                    .add(new PendingGrant(player.getName(), amount, absolute));
                return true;
            }
            if (user.unlimited()) {
                return false;
            }
            // Changé sous le verrou des dons : la sauvegarde de départ ne peut pas se glisser entre la lecture du
            // joueur et l'ajout, qui serait alors fait sur un joueur déjà écrit et retiré.
            if (absolute) {
                user.time(amount);
                applied = 0D;
            } else {
                applied = user.addTime(amount);
            }
        }
        urgentSave = true;
        if (notify && applied != 0D) {
            String path = applied > 0 ? "grant.received" : "grant.lost";
            plugin.messages().send(player, path,
                plugin.messages().timePlaceholders((long) Math.abs(Math.round(applied))));
        }
        evaluate(player, user, false);
        return true;
    }

    private List<CompletableFuture<Boolean>> flushPending(UUID uuid, List<PendingGrant> grants) {
        List<CompletableFuture<Boolean>> writes = new ArrayList<>(grants.size());
        for (PendingGrant grant : grants) {
            writes.add(plugin.storage().addTimeOffline(uuid, grant.name(), grant.amount(), grant.absolute()));
        }
        return writes;
    }

    /**
     * Consomme l'immunite de chute du joueur si elle est active.
     *
     * @return true si les degats de chute doivent etre annules.
     */
    public boolean consumeFallGrace(Player player) {
        long now = System.currentTimeMillis();
        FlyUser user = users.get(player.getUniqueId());
        if (user != null && user.consumeFallGrace(now)) {
            return true;
        }
        Long grace = joinGrace.get(player.getUniqueId());
        if (grace != null && grace > now) {
            joinGrace.remove(player.getUniqueId());
            return true;
        }
        return false;
    }

    private boolean isAirborne(Player player) {
        return isAirborne(player, player.getLocation());
    }

    /**
     * Variante sans allocation quand la position du joueur a deja ete resolue.
     */
    private boolean isAirborne(Player player, Location location) {
        return !player.isOnGround()
            && location.getWorld()
            .getBlockAt(location.getBlockX(), location.getBlockY() - 1, location.getBlockZ())
            .isPassable();
    }

    /**
     * Reevalue immediatement un joueur, sans consommer de temps.
     */
    public void refresh(Player player) {
        FlyUser user = users.get(player.getUniqueId());
        if (user != null) {
            evaluate(player, user, false);
        }
    }

    /**
     * Réévaluation déclenchée par un déplacement : si un autre fil évalue déjà ce joueur, on laisse faire, le
     * passage d'une seconde rattrape de toute façon.
     */
    public void refreshIfFree(Player player) {
        FlyUser user = users.get(player.getUniqueId());
        if (user == null) {
            return;
        }
        ReentrantLock lock = user.lock();
        if (lock.tryLock()) {
            try {
                evaluateLocked(player, user, false);
            } finally {
                lock.unlock();
            }
        }
    }

    /**
     * LuckPerms a recalculé les données du joueur : ses droits sont relus à la prochaine évaluation.
     */
    public void markPermissionsDirty(UUID uuid) {
        FlyUser user = users.get(uuid);
        if (user != null) {
            user.perms().markDirty();
        }
    }

    /**
     * Rechargement : la liste des permissions du fly illimité a pu changer, les droits de tous sont relus.
     */
    public void markAllPermissionsDirty() {
        users.values().forEach(user -> user.perms().markDirty());
    }

    public void refreshLater(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) {
                refresh(player);
            }
        });
    }

    /**
     * Active ou desactive le fly d'un joueur.
     *
     * @return le nouvel etat, ou null si les donnees du joueur ne sont pas chargees.
     */
    public Boolean toggle(Player player, Boolean requested) {
        FlyUser user = users.get(player.getUniqueId());
        if (user == null) {
            return null;
        }
        boolean target = requested != null ? requested : !user.flyEnabled();
        if (target == user.flyEnabled()) {
            plugin.messages().send(player, target ? "fly.already-enabled" : "fly.already-disabled");
            return target;
        }
        user.flyEnabled(target);
        if (target) {
            user.lastResult(null);
        }
        evaluate(player, user, false);
        plugin.messages().send(player, target ? "fly.enabled" : "fly.disabled");
        return target;
    }

    /**
     * Écrit les joueurs dont quelque chose a changé.
     *
     * @param seen écrit aussi ceux qui ont du temps sans en consommer : après un plantage, leur perte hors ligne se compte
     *             depuis leur dernière présence connue, pas depuis leur arrivée
     */
    private void save(boolean seen) {
        List<FlyUser> toSave = new ArrayList<>();
        for (FlyUser user : users.values()) {
            if (user.dirty() || seen && user.losesOffline()) {
                toSave.add(user);
            }
        }
        if (!toSave.isEmpty()) {
            long now = System.currentTimeMillis();
            toSave.forEach(user -> user.lastSeen(now));
            plugin.storage().saveAll(toSave);
        }
    }

    private void tick() {
        boolean measure = plugin.config().debug();
        long started = measure ? System.nanoTime() : 0L;
        int evaluated = 0;
        for (FlyUser user : users.values()) {
            Player player = user.player();
            if (player != null && player.isOnline()) {
                evaluate(player, user, true);
                evaluated++;
            }
        }
        if (urgentSave) {
            urgentSave = false;
            save(false);
        }
        if (measure) {
            benchNanos += System.nanoTime() - started;
            benchPlayers += evaluated;
            if (++benchPasses >= 60) {
                plugin.getLogger().info(String.format("Passe d'une seconde : %d joueurs, %.1f µs par joueur, %.3f ms par passe",
                    benchPlayers / benchPasses, benchPlayers == 0 ? 0D : benchNanos / 1000D / benchPlayers,
                    benchNanos / 1_000_000D / benchPasses));
                benchNanos = 0L;
                benchPlayers = 0;
                benchPasses = 0;
            }
        }
    }

    private void evaluate(Player player, FlyUser user, boolean drain) {
        ReentrantLock lock = user.lock();
        lock.lock();
        try {
            evaluateLocked(player, user, drain);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Évaluation d'un joueur, sous le verrou de son état.
     */
    private void evaluateLocked(Player player, FlyUser user, boolean drain) {
        if (user.player() != player) {
            // Le joueur est parti pendant que cette évaluation attendait le verrou : plus rien à faire ni à afficher
            return;
        }
        PluginConfig config = plugin.config();
        long now = System.currentTimeMillis();

        if (drain) {
            extendFallGrace(player, user, config, now);
        }

        if (config.ignoredGameModes().contains(player.getGameMode())) {
            user.lastResult(FlyResult.UNMANAGED);
            markGranted(user, false);
            plugin.display().hide(player);
            return;
        }

        // Une seule Location pour toute l'evaluation : elle est relue par les zones,
        // le hook d'ile et le plafond, et ce chemin tourne a chaque changement de chunk.
        // Aucun de ces appels ne la conserve ni ne la modifie.
        Location location = player.getLocation();
        String worldName = location.getWorld().getName();

        ZoneResult zone = resolveZone(user, location, worldName, config, now);
        user.zoneMode(zone.mode());
        if (zone.mode() == ZoneMode.UNMANAGED) {
            user.lastResult(FlyResult.UNMANAGED);
            markGranted(user, false);
            plugin.display().hide(player);
            return;
        }

        PermissionCache permissions = user.perms();
        long maxAge = plugin.luckPerms() != null
            ? config.permissionRefreshMillis()
            : Math.min(config.permissionRefreshMillis(), 5000L);
        if (permissions.needsRefresh(now, maxAge, worldName, zone.mode())) {
            // Signal baissé avant la lecture : un recalcul de LuckPerms pendant celle-ci la fait refaire
            permissions.beginRefresh();
            boolean unlimited = isUnlimited(player);
            boolean bypass = player.hasPermission(BYPASS_PERMISSION);
            permissions.store(now, worldName, zone.mode(), unlimited, bypass);
        }
        user.unlimited(permissions.unlimited());

        FlyResult result = decide(player, user, zone, location, permissions.bypass());

        if (drain && user.time() > 0D && shouldConsume(config, result) && shouldDrain(config, player)) {
            double amount = TICK_SECONDS * zone.drainMultiplier();
            if (amount > 0D) {
                long before = user.timeSeconds();
                user.addTime(-amount);
                long after = user.timeSeconds();
                warn(player, before, after);
                if (user.time() <= 0D) {
                    result = FlyResult.DENIED_NO_TIME;
                }
            }
        }

        apply(player, user, result, location);
        if (drain) {
            // Les affichages ne sont rafraichis qu'une fois par seconde, pas a chaque deplacement.
            plugin.display().update(player, user);
        }
    }

    /**
     * Zone du joueur : réutilisée tant qu'il reste sur le même bloc (voir {@link ZoneCache}).
     */
    private ZoneResult resolveZone(FlyUser user, Location location, String worldName, PluginConfig config, long now) {
        ZoneCache cache = user.zoneCache();
        int x = location.getBlockX();
        int y = location.getBlockY();
        int z = location.getBlockZ();
        int epoch = plugin.zones().epoch();
        ZoneResult zone = cache.get(worldName, x, y, z, epoch, now, config.zoneCacheMillis());
        if (zone == null) {
            zone = plugin.zones().resolve(location);
            cache.put(zone, worldName, x, y, z, epoch, now);
        }
        return zone;
    }

    /**
     * Le joueur change de monde et le double saut lui reprend allowFlight : s'il arrive en l'air (téléporté près d'un joueur qui
     * vole), il ne paie pas la chute, comme après un vol coupé. isOnGround() vaut encore pour le monde d'avant à cet instant.
     */
    public void protectArrival(Player player) {
        PluginConfig config = plugin.config();
        FlyUser user = users.get(player.getUniqueId());
        if (user != null && config.fallProtection() && player.getLocation().subtract(0, 1, 0).getBlock().isPassable()) {
            user.fallGraceUntil(System.currentTimeMillis() + config.fallProtectionSeconds() * 1000L);
        }
    }

    /**
     * Un joueur qui a perdu son vol en l'air reste protégé tant qu'il tombe, au lieu de perdre l'immunité au bout
     * d'un délai fixe (une chute de très haut durait plus longtemps que l'immunité). Le total reste borné.
     * Seule une vraie chute prolonge : l'eau, une échelle ou une monture remettent la distance de chute à zéro, le
     * joueur qui y passe ne garde pas son immunité pour un saut fait plus tard.
     */
    private void extendFallGrace(Player player, FlyUser user, PluginConfig config, long now) {
        long until = user.fallGraceUntil();
        if (until <= now || player.isOnGround() || player.getFallDistance() <= 0F) {
            return;
        }
        if (now - user.fallGraceSince() < config.fallProtectionMaxSeconds() * 1000L && until < now + FALL_EXTENSION_MS) {
            user.fallGraceUntil(now + FALL_EXTENSION_MS);
        }
    }

    private boolean shouldDrain(PluginConfig config, Player player) {
        return config.drainWhenGrounded() || player.isFlying();
    }

    /**
     * Les zones interdites consomment aussi du temps si la config le demande, avec leur
     * multiplicateur. Les zones gratuites, le fly illimite et les iles qui refusent le
     * vol aux visiteurs ne consomment jamais.
     */
    private boolean shouldConsume(PluginConfig config, FlyResult result) {
        return switch (result) {
            case ALLOWED -> true;
            case DENIED_ZONE, DENIED_HEIGHT -> config.drainInDeniedZones();
            default -> false;
        };
    }

    private FlyResult decide(Player player, FlyUser user, ZoneResult zone, Location location, boolean bypass) {
        // Une activite en cours (parcours SHParkour...) suspend le vol pour tout le monde,
        // bypass compris : sinon le joueur serait ejecte de son parcours des qu'il decolle.
        if (isBlockedByActivity(player)) {
            return FlyResult.DENIED_ACTIVITY;
        }

        if (!bypass) {
            if (zone.mode() == ZoneMode.DENY) {
                return FlyResult.DENIED_ZONE;
            }
            if (plugin.skyblock() != null
                && (!user.unlimited() || plugin.config().skyblockApplyToUnlimited())
                && !plugin.skyblock().canFly(player, location)) {
                return FlyResult.DENIED_ISLAND;
            }
            if (isAboveCeiling(user, location)) {
                return FlyResult.DENIED_HEIGHT;
            }
        }

        if (zone.mode() == ZoneMode.FREE || user.unlimited() || bypass) {
            return FlyResult.ALLOWED_FREE;
        }
        if (user.time() <= 0D) {
            return FlyResult.DENIED_NO_TIME;
        }
        return FlyResult.ALLOWED;
    }

    /**
     * True si le joueur est au-dessus de la hauteur maximale autorisee.
     *
     * <p>Le test porte sur la position seule, jamais sur {@code isFlying()} : sinon le
     * joueur redevenait autorise des la premiere frame de chute, le vol lui etait rendu,
     * il remontait aussitot dans le plafond, et chaque deplacement produisait un couple
     * de messages refus / retour.
     *
     * <p>Une marge d'hysteresis est appliquee tant que le refus est actif : il faut
     * redescendre franchement sous le plafond pour recuperer le vol, ce qui empeche
     * toute oscillation autour de la limite.
     */
    private boolean isAboveCeiling(FlyUser user, Location location) {
        int maxHeight = plugin.config().maxHeight();
        if (maxHeight <= 0) {
            return false;
        }
        double limit = user.lastResult() == FlyResult.DENIED_HEIGHT
            ? maxHeight - plugin.config().maxHeightMargin()
            : maxHeight;
        return location.getY() > limit;
    }

    /**
     * Filtre pose sur PlayerMoveEvent : true si le deplacement peut changer le verdict.
     *
     * <p>Les zones, les regions et les iles ne changent pas a l'interieur d'un meme chunk,
     * il est donc inutile de tout reevaluer a chaque bloc parcouru. Le tick d'une seconde
     * rattrape de toute facon les cas limites. Seule la bande proche du plafond reste
     * suivie au bloc pres, pour couper le vol sans delai.
     */
    public boolean needsRefresh(Location from, Location to) {
        if (from.getBlockX() >> 4 != to.getBlockX() >> 4
            || from.getBlockZ() >> 4 != to.getBlockZ() >> 4) {
            return true;
        }
        if (plugin.config().zoneCheckPerBlock()) {
            return true;
        }
        int maxHeight = plugin.config().maxHeight();
        if (maxHeight <= 0 || from.getBlockY() == to.getBlockY()) {
            return false;
        }
        double band = maxHeight - plugin.config().maxHeightMargin();
        return from.getY() > band || to.getY() > band;
    }

    /**
     * True si un autre plugin a pose une metadata qui suspend le vol
     * (voir fly.blocked-metadata dans config.yml). Aucune dependance de compilation.
     */
    public boolean isBlockedByActivity(Player player) {
        return plugin.isBlockedByActivity(player);
    }

    private void apply(Player player, FlyUser user, FlyResult result, Location location) {
        PluginConfig config = plugin.config();
        FlyResult previous = user.lastResult();
        boolean wantFly = result.allowed() && user.flyEnabled();
        boolean relaunch = false;

        if (wantFly) {
            if (!player.getAllowFlight()) {
                player.setAllowFlight(true);
                if (config.flySpeed() > 0F) {
                    player.setFlySpeed(Math.min(1F, config.flySpeed()));
                }
                // On ne remet le joueur en vol que s'il est en l'air : sinon il se retrouverait
                // a voler sans l'avoir demande juste apres une teleportation au sol.
                // Apres un refus de hauteur en revanche on ne relance jamais le vol : le joueur
                // est encore sous le plafond, il y remonterait immediatement. Il redecolle
                // lui-meme quand il le souhaite.
                relaunch = config.autoEnableOnZoneExit() && previous != null && previous.denied()
                    && previous != FlyResult.DENIED_HEIGHT && isAirborne(player, location);
            }
            // Le vol est accorde : allowFlight est a lui, le double saut se met en retrait (un seul endroit decide,
            // ici). A faire avant un eventuel decollage force plus bas.
            markGranted(user, true);
            plugin.doubleJump().flightGranted(player);
        } else {
            // On ne coupe que ce qu'on a accorde nous-memes (ou un vol reellement en cours),
            // sinon on casserait le allowFlight d'un autre plugin (double saut compris : voir DoubleJump).
            // (allowFlight pose par le double saut n'est pas a couper meme avec respect-other-plugins: false : il est a nous aussi)
            boolean ours = user.granted() || player.isFlying()
                || (!config.respectOtherPlugins() && !plugin.doubleJump().armed(player));
            boolean wasGranted = user.granted();
            if (player.getAllowFlight() && ours) {
                // Le vol est coupé en l'air : en vol ou simplement au-dessus du vide (le joueur avait cessé de
                // voler pour retomber), il ne doit pas payer la chute.
                boolean airborne = player.isFlying() || isAirborne(player, location);
                player.setFlying(false);
                // Au sol, si le double saut est du au joueur, allowFlight lui passe sans etre coupe puis rendu
                if (!plugin.doubleJump().keepForJump(player, location)) {
                    player.setAllowFlight(false);
                }
                if (airborne && config.fallProtection()) {
                    user.fallGraceUntil(System.currentTimeMillis() + config.fallProtectionSeconds() * 1000L);
                }
            }
            markGranted(user, false);
            if (wasGranted) {
                // Le vol vient de finir : le double saut reprend la main des l'atterrissage (au sol : tout de suite)
                plugin.doubleJump().reevaluate(player);
            }
        }

        if (result != previous) {
            notifyChange(player, user, result, previous);
        }
        user.lastResult(result);

        if (relaunch && mayStartFlying(player)) {
            player.setFlying(true);
        }
    }

    /**
     * Le vol relancé à la sortie d'une zone passe par la même question que le décollage du joueur : un plugin qui
     * refuse le vol à cet instant (combat en cours...) annule l'évènement et le joueur reste au sol. Posée après le
     * nouveau verdict et la metadata de vol, pour que SHTempFly et le double saut voient un vol accordé.
     */
    private boolean mayStartFlying(Player player) {
        if (!Bukkit.isPrimaryThread()) {
            // Hors des fils du serveur l'évènement ne peut pas être appelé : le joueur redécolle lui-même
            return false;
        }
        try {
            return new PlayerToggleFlightEvent(player, true).callEvent();
        } catch (LinkageError changed) {
            // Paper réserve la création de cet évènement : s'il la change, le joueur redécolle lui-même
            return false;
        }
    }

    /**
     * Retient que SHTempFly accorde (ou n'accorde plus) le vol au joueur : c'est l'etat que lit le double saut pour
     * savoir a qui est allowFlight.
     */
    private void markGranted(FlyUser user, boolean granted) {
        user.granted(granted);
    }

    /**
     * True si SHTempFly accorde le vol au joueur a cet instant.
     */
    public boolean grantsFlight(UUID uuid) {
        FlyUser user = users.get(uuid);
        return user != null && user.granted();
    }

    /**
     * Le joueur pouvait-il voler juste avant ce verdict ? Au premier verdict (arrivée, /fly) il n'y a pas de
     * précédent : on regarde alors s'il a du temps ou un vol illimité.
     */
    private boolean couldFlyBefore(FlyUser user, FlyResult previous) {
        if (!user.flyEnabled()) {
            return false;
        }
        if (previous == null) {
            return user.unlimited() || user.time() > 0D;
        }
        return previous != FlyResult.DENIED_NO_TIME;
    }

    private void notifyChange(Player player, FlyUser user, FlyResult result, FlyResult previous) {
        // Garde-fou general : un verdict qui va-et-vient (bord de zone, limite d'ile...)
        // ne doit jamais repeter le meme message plusieurs fois par seconde.
        if (!user.shouldNotify(result, NOTIFY_COOLDOWN_MS)) {
            return;
        }
        // Un joueur sans temps de vol (ou qui a coupé son fly) ne perd rien en changeant de zone : on ne lui
        // annonce donc ni refus ni fin de temps à chaque /spawn ou /is go.
        boolean couldFly = couldFlyBefore(user, previous);
        switch (result) {
            case DENIED_ZONE -> {
                if (couldFly) {
                    plugin.messages().send(player, "denied.zone");
                }
            }
            case DENIED_HEIGHT -> {
                if (couldFly) {
                    plugin.messages().send(player, "denied.height");
                }
            }
            case DENIED_ISLAND -> {
                if (couldFly) {
                    plugin.messages().send(player, "denied.island");
                }
            }
            case DENIED_ACTIVITY -> {
                if (couldFly) {
                    plugin.messages().send(player, "denied.activity");
                }
            }
            case DENIED_NO_TIME -> {
                // Seule la fin du temps pendant un vol autorisé mérite le message
                if (previous != null && previous.allowed()) {
                    plugin.messages().send(player, "fly.out-of-time");
                }
            }
            case ALLOWED, ALLOWED_FREE -> {
                if (previous != null && previous.denied() && user.flyEnabled()) {
                    plugin.messages().send(player, "fly.restored");
                }
            }
            default -> {
                // UNMANAGED : aucun message
            }
        }
    }

    private void warn(Player player, long before, long after) {
        if (TimeRules.crossedMarker(plugin.config().voteMarker(), before, after) >= 0L) {
            plugin.votes().propose(player);
        }
        if (!plugin.config().warningEnabled()) {
            return;
        }
        long marker = TimeRules.crossedMarker(plugin.config().warningMarkers(), before, after);
        if (marker >= 0L) {
            plugin.display().warn(player, after);
        }
    }

    private void applyOfflineDecay(Player player, FlyUser user) {
        PluginConfig config = plugin.config();
        if (!config.offlineDecay() || !user.losesOffline() || user.lastSeen() <= 0L) {
            return;
        }
        double offlineSeconds = (System.currentTimeMillis() - user.lastSeen()) / 1000D;
        double loss = TimeRules.offlineLoss(offlineSeconds, config.offlineDecayThreshold(), config.offlineDecayLoss());
        if (loss <= 0D) {
            return;
        }
        double applied = -user.addTime(-loss);
        long rounded = Math.round(applied);
        if (rounded > 0) {
            plugin.messages().send(player, "grant.decay", plugin.messages().timePlaceholders(rounded));
        }
    }
}
