package org.Cry_Legende.sHTempFly.fly;

import org.Cry_Legende.sHTempFly.zone.ZoneMode;

/**
 * Droits d'un joueur (fly illimité, bypass) gardés entre deux vérifications : demander un droit à LuckPerms
 * fait recalculer les contextes du joueur, ce qui coûte bien plus que le reste du calcul du vol.
 * <p>
 * Les droits sont relus quand LuckPerms signale un recalcul des données du joueur ({@link #markDirty()}),
 * quand le joueur change de monde ou de mode de zone, et au plus tard après un délai de sûreté.
 * Lue et écrite sous le verrou du joueur, sauf {@code markDirty} qui vient du fil de LuckPerms.
 */
public final class PermissionCache {

    private volatile boolean dirty = true;
    private long checkedAt;
    private String world;
    private ZoneMode zone;
    private boolean unlimited;
    private boolean bypass;

    public void markDirty() {
        dirty = true;
    }

    public boolean needsRefresh(long now, long maxAgeMillis, String currentWorld, ZoneMode currentZone) {
        return dirty
            || now - checkedAt >= maxAgeMillis
            || currentZone != zone
            || !currentWorld.equals(world);
    }

    /**
     * À appeler avant de lire les droits : un {@link #markDirty()} reçu pendant la lecture reste levé et la lecture
     * suivante est refaite, au lieu d'être effacé par {@link #store}.
     */
    public void beginRefresh() {
        dirty = false;
    }

    public void store(long now, String currentWorld, ZoneMode currentZone, boolean unlimited, boolean bypass) {
        this.checkedAt = now;
        this.world = currentWorld;
        this.zone = currentZone;
        this.unlimited = unlimited;
        this.bypass = bypass;
    }

    public boolean unlimited() {
        return unlimited;
    }

    public boolean bypass() {
        return bypass;
    }
}
