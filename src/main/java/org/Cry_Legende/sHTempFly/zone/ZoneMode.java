package org.Cry_Legende.sHTempFly.zone;

public enum ZoneMode {

    /**
     * Fly autorise, consomme du temps si le joueur n'est pas illimite.
     */
    ALLOW,
    /**
     * Fly interdit.
     */
    DENY,
    /**
     * Fly gratuit pour tout le monde, aucun temps requis ni consomme.
     */
    FREE,
    /**
     * Le plugin n'intervient jamais dans cette zone.
     */
    UNMANAGED;

    /** Le mode écrit dans la config, ou null s'il n'existe pas. */
    public static ZoneMode parse(String raw) {
        for (ZoneMode mode : values()) {
            if (raw != null && mode.name().equalsIgnoreCase(raw.trim())) {
                return mode;
            }
        }
        return null;
    }
}
