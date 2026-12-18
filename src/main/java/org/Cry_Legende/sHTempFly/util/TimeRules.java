package org.Cry_Legende.sHTempFly.util;

import java.util.List;

/**
 * Règles de calcul du temps de vol, sans dépendance au serveur.
 */
public final class TimeRules {

    private TimeRules() {
    }

    /**
     * Temps perdu pendant l'absence d'un joueur : {@code lossPerThreshold} secondes toutes les {@code threshold}
     * secondes hors ligne. Une perte de moins d'une seconde n'est pas appliquée.
     */
    public static double offlineLoss(double offlineSeconds, double threshold, double lossPerThreshold) {
        if (offlineSeconds <= 0D || threshold <= 0D) {
            return 0D;
        }
        double loss = offlineSeconds / threshold * lossPerThreshold;
        return loss < 1D ? 0D : loss;
    }

    /**
     * Palier d'avertissement franchi quand le temps passe de {@code before} à {@code after} secondes, ou -1.
     * Les paliers sont triés du plus grand au plus petit.
     */
    public static long crossedMarker(List<Long> markers, long before, long after) {
        if (before == after) {
            return -1L;
        }
        for (long marker : markers) {
            if (before > marker && after <= marker) {
                return marker;
            }
        }
        return -1L;
    }

    /**
     * Progression de la barre de boss de 0 à 1, arrondie au 1/512 pour n'envoyer un paquet que
     * lorsque la barre bouge vraiment.
     */
    public static float barProgress(double time, double fullAt) {
        double ratio = Math.max(0D, Math.min(1D, time / fullAt));
        return Math.round(ratio * 512D) / 512F;
    }
}
