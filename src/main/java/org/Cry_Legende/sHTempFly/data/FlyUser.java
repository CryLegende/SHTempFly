package org.Cry_Legende.sHTempFly.data;

import org.Cry_Legende.sHTempFly.fly.FlyResult;
import org.Cry_Legende.sHTempFly.fly.PermissionCache;
import org.Cry_Legende.sHTempFly.zone.ZoneCache;
import org.Cry_Legende.sHTempFly.zone.ZoneMode;
import org.bukkit.entity.Player;

import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * État d'un joueur : données persistées + état runtime de la session.
 * <p>
 * Plusieurs fils s'en servent à la fois (tick d'une seconde, évènements des régions, commandes, écriture en
 * base) : le temps et les drapeaux sont synchronisés ou volatils, et l'évaluation du vol se fait sous
 * {@link #lock()}.
 */
public final class FlyUser {

    private final UUID uuid;
    private final ReentrantLock lock = new ReentrantLock();
    private final PermissionCache perms = new PermissionCache();
    private final ZoneCache zoneCache = new ZoneCache();

    private volatile String name;
    private double time;
    private volatile boolean flyEnabled;
    private volatile long lastSeen;
    private volatile boolean dirty;

    private volatile boolean unlimited;
    private volatile FlyResult lastResult;
    private volatile FlyResult lastNotified;
    private volatile long lastNotifiedAt;
    private volatile long fallGraceUntil;
    private volatile long fallGraceSince;
    private volatile boolean granted;
    private volatile Player player;
    private volatile ZoneMode zoneMode = ZoneMode.ALLOW;

    public FlyUser(UUID uuid, String name, double time, boolean flyEnabled, long lastSeen) {
        this.uuid = uuid;
        this.name = name;
        this.time = time;
        this.flyEnabled = flyEnabled;
        this.lastSeen = lastSeen;
    }

    public UUID uuid() {
        return uuid;
    }

    public ReentrantLock lock() {
        return lock;
    }

    public PermissionCache perms() {
        return perms;
    }

    public ZoneCache zoneCache() {
        return zoneCache;
    }

    /**
     * Joueur de la session en cours ; null une fois parti.
     */
    public Player player() {
        return player;
    }

    public void player(Player player) {
        this.player = player;
    }

    /**
     * Dernier mode de zone calculé pour le joueur.
     */
    public ZoneMode zoneMode() {
        return zoneMode;
    }

    public void zoneMode(ZoneMode zoneMode) {
        this.zoneMode = zoneMode;
    }

    public String name() {
        return name;
    }

    public void name(String name) {
        if (!name.equals(this.name)) {
            this.name = name;
            this.dirty = true;
        }
    }

    public synchronized double time() {
        return time;
    }

    public long timeSeconds() {
        return (long) Math.floor(time());
    }

    public synchronized void time(double time) {
        this.time = Math.max(0D, time);
        this.dirty = true;
    }

    /**
     * Ajoute (ou retire si négatif) du temps. Retourne la variation réellement appliquée.
     */
    public synchronized double addTime(double amount) {
        double before = time;
        time = Math.max(0D, time + amount);
        dirty = true;
        return time - before;
    }

    public boolean flyEnabled() {
        return flyEnabled;
    }

    public void flyEnabled(boolean flyEnabled) {
        if (this.flyEnabled != flyEnabled) {
            this.flyEnabled = flyEnabled;
            this.dirty = true;
        }
    }

    public long lastSeen() {
        return lastSeen;
    }

    public void lastSeen(long lastSeen) {
        this.lastSeen = lastSeen;
        this.dirty = true;
    }

    public boolean dirty() {
        return dirty;
    }

    /** Du temps qui diminue pendant les absences : ni vide, ni gelé par le vol illimité. */
    public boolean losesOffline() {
        return !unlimited && time() > 0D;
    }

    public void clean() {
        this.dirty = false;
    }

    /**
     * Remet le joueur à sauvegarder : une écriture en base qui a échoué ne doit pas faire oublier son temps.
     */
    public void markDirty() {
        this.dirty = true;
    }

    public boolean unlimited() {
        return unlimited;
    }

    public void unlimited(boolean unlimited) {
        if (this.unlimited != unlimited) {
            this.unlimited = unlimited;
            this.dirty = true;
        }
    }

    public FlyResult lastResult() {
        return lastResult;
    }

    public void lastResult(FlyResult lastResult) {
        this.lastResult = lastResult;
    }

    /**
     * Réserve l'envoi du message correspondant à ce verdict, au maximum une fois
     * par période de {@code cooldownMs}. Évite qu'un verdict qui oscille (bord de zone,
     * plafond de vol...) ne répète le même message à chaque déplacement.
     *
     * @return true si le message doit être envoyé.
     */
    public synchronized boolean shouldNotify(FlyResult result, long cooldownMs) {
        long now = System.currentTimeMillis();
        if (result == lastNotified && now - lastNotifiedAt < cooldownMs) {
            return false;
        }
        lastNotified = result;
        lastNotifiedAt = now;
        return true;
    }

    /**
     * True si c'est SHTempFly qui a accordé le vol au joueur (et pas un autre plugin).
     */
    public boolean granted() {
        return granted;
    }

    public void granted(boolean granted) {
        this.granted = granted;
    }

    public long fallGraceUntil() {
        return fallGraceUntil;
    }

    /**
     * Fin de l'immunité de chute ; 0 la supprime. Un nouveau départ d'immunité note l'heure de début, pour
     * borner la prolongation tant que le joueur tombe.
     */
    public synchronized void fallGraceUntil(long fallGraceUntil) {
        if (fallGraceUntil > 0L && this.fallGraceUntil <= System.currentTimeMillis()) {
            this.fallGraceSince = System.currentTimeMillis();
        }
        this.fallGraceUntil = fallGraceUntil;
    }

    public long fallGraceSince() {
        return fallGraceSince;
    }

    /**
     * Consomme l'immunité de chute si elle court encore à {@code now}.
     */
    public synchronized boolean consumeFallGrace(long now) {
        if (fallGraceUntil > now) {
            fallGraceUntil = 0L;
            return true;
        }
        return false;
    }
}
