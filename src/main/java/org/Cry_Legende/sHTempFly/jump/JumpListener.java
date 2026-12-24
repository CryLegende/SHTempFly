package org.Cry_Legende.sHTempFly.jump;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerToggleFlightEvent;

/**
 * Évènements du double saut. Enregistré seulement quand double-saut.yml a {@code enabled: true}.
 */
final class JumpListener implements Listener {

    private final DoubleJump jump;

    JumpListener(DoubleJump jump) {
        this.jump = jump;
    }

    /**
     * Le double appui sur la touche de saut : décidé ici avant les autres plugins (priorité LOW), comme l'ancien plugin.
     * Si le vol est accordé, l'état du joueur n'est pas armé et l'évènement passe tel quel (décollage).
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onToggleFlight(PlayerToggleFlightEvent event) {
        jump.onToggleFlight(event);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!jump.plugin().config().debug()) {
            handleMove(event);
            return;
        }
        // general.debug : coût du gestionnaire par déplacement, écrit dans la console toutes les 20 000 appels
        long started = System.nanoTime();
        handleMove(event);
        jump.recordMove(System.nanoTime() - started);
    }

    private void handleMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        // Simple rotation de la tête : rien n'a changé pour le double saut
        if (to == null || (from.getX() == to.getX() && from.getY() == to.getY() && from.getZ() == to.getZ())) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.isOnGround()) {
            return;
        }
        DoubleJump.JumpState state = jump.state(player);
        // Atterrissage : les sauts en l'air sont rendus (aussi dans le même bloc)
        jump.landed(state);
        // Même bloc et double saut déjà armé : ni droits ni région à réévaluer
        if (state.armed && from.getBlockX() == to.getBlockX() && from.getBlockY() == to.getBlockY()
            && from.getBlockZ() == to.getBlockZ()) {
            return;
        }
        jump.sync(player, state, to);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();
        DoubleJump.JumpState state = jump.state(player);
        jump.landed(state);
        state.permsDirty = true;
        boolean armed = state.armed;
        jump.sync(player, state, player.getLocation());
        if (armed && !player.getAllowFlight()) {
            jump.plugin().flyManager().protectArrival(player);
        }
    }

    /** Le mode de jeu change après l'évènement : le nouvel état est jugé au tick suivant. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTask(jump.plugin(), () -> {
            if (player.isOnline()) {
                jump.reevaluate(player);
            }
        });
    }

    /** Le serveur remet les capacités du joueur à sa mort : rien n'est plus armé, le prochain pas au sol le réarme. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        DoubleJump.JumpState state = jump.state(event.getPlayer());
        jump.landed(state);
        state.armed = false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        jump.forget(event.getPlayer().getUniqueId());
    }
}
