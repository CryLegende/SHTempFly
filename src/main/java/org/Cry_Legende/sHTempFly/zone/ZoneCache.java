package org.Cry_Legende.sHTempFly.zone;

/**
 * Dernier mode de zone calculé pour un joueur : tant qu'il reste sur le même bloc, le même monde et que la
 * configuration est la même, le résultat est réutilisé (la requête WorldGuard est la partie chère). Un joueur
 * immobile ne recalcule rien ; le délai de sûreté rattrape une région redessinée.
 * Utilisée sous le verrou du joueur.
 */
public final class ZoneCache {

    private ZoneResult result;
    private String world;
    private int x;
    private int y;
    private int z;
    private int epoch = -1;
    private long computedAt;

    public ZoneResult get(String world, int x, int y, int z, int epoch, long now, long maxAgeMillis) {
        if (result != null && epoch == this.epoch && x == this.x && y == this.y && z == this.z
            && now - computedAt < maxAgeMillis && world.equals(this.world)) {
            return result;
        }
        return null;
    }

    public void put(ZoneResult result, String world, int x, int y, int z, int epoch, long now) {
        this.result = result;
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.epoch = epoch;
        this.computedAt = now;
    }

    public void clear() {
        result = null;
    }
}
