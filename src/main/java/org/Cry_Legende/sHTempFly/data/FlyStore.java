package org.Cry_Legende.sHTempFly.data;

import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Ce dont le plugin a besoin pour garder le temps de vol des joueurs. {@link FlyStorage} (SQLite, un seul serveur)
 * est le stockage.
 */
public interface FlyStore {

    /**
     * Lit un joueur à son arrivée ; un joueur inconnu est rendu avec 0 seconde et le fly activé.
     */
    CompletableFuture<FlyUser> load(UUID uuid, String name);

    /**
     * Sauvegarde un joueur ; le futur se termine une fois l'écriture faite.
     */
    CompletableFuture<Void> saveAsync(FlyUser user);

    /**
     * Sauvegarde groupée en arrière-plan.
     */
    void saveAll(Collection<FlyUser> users);

    /**
     * Sauvegarde bloquante, utilisée uniquement à l'arrêt du serveur.
     */
    void saveAllNow(Collection<FlyUser> users);

    /**
     * Ajoute (ou définit) du temps pour un joueur hors ligne.
     *
     * @return false si la modification a été ignorée.
     */
    CompletableFuture<Boolean> addTimeOffline(UUID uuid, String name, double amount, boolean absolute);

    /**
     * Temps d'un joueur hors ligne.
     */
    CompletableFuture<Double> readTime(UUID uuid);

    void close();
}
