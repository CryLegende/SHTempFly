package org.Cry_Legende.sHTempFly.display;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.config.Messages;
import org.Cry_Legende.sHTempFly.config.PluginConfig;
import org.Cry_Legende.sHTempFly.data.FlyUser;
import org.Cry_Legende.sHTempFly.util.TimeRules;
import org.Cry_Legende.sHTempFly.util.TimeTemplate;
import org.Cry_Legende.socle.Couleurs;
import org.bukkit.Bukkit;
import org.bukkit.boss.BossBar;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Barre d'action, barre de boss et titres d'avertissement.
 * <p>
 * Chaque joueur garde ce qui lui est affiché : rien n'est reconstruit ni envoyé tant que le texte ou la
 * progression de la barre ne changent pas.
 */
public final class DisplayService {

    /**
     * Ce que le joueur voit en ce moment. Utilisé sous le verrou du joueur.
     */
    private static final class State {
        private BossBar bar;
        private boolean barShown;
        private String barText;
        private float barProgress = -1F;
        private boolean actionShown;
    }

    private final SHTempFly plugin;
    private final Map<UUID, State> states = new ConcurrentHashMap<>();

    public DisplayService(SHTempFly plugin) {
        this.plugin = plugin;
    }

    private State state(Player player) {
        return states.computeIfAbsent(player.getUniqueId(), id -> new State());
    }

    public void update(Player player, FlyUser user) {
        PluginConfig config = plugin.config();
        Messages messages = plugin.messages();
        boolean unlimited = user.unlimited();
        long seconds = user.timeSeconds();

        // Plus de temps : on n'affiche pas un compteur a 0, on efface tout.
        if (!unlimited && seconds <= 0L) {
            hide(player);
            return;
        }
        State state = state(player);

        if (config.actionBarEnabled() && (!unlimited || config.actionBarShowUnlimited())) {
            TimeTemplate template = unlimited ? null : messages.actionBar();
            String text = unlimited ? messages.actionBarUnlimited() : template.render(seconds, messages::formatTime);
            if (!text.isEmpty()) {
                // Le client efface la barre d'action au bout de quelques secondes : elle est renvoyée à chaque passe.
                player.sendActionBar(Couleurs.composant(text));
                state.actionShown = true;
            }
        } else {
            clearActionBar(player, state);
        }

        if (config.bossBarEnabled() && (!unlimited || config.bossBarShowUnlimited())
            && config.bossBarShownIn(player.getWorld().getName())) {
            TimeTemplate template = unlimited ? null : messages.bossBar();
            String text = unlimited ? messages.bossBarUnlimited() : template.render(seconds, messages::formatTime);
            float progress = unlimited ? 1F : TimeRules.barProgress(user.time(), config.bossBarFullAt());
            if (state.bar == null) {
                state.bar = Bukkit.createBossBar(text, config.bossBarColor(), config.bossBarStyle());
                state.barText = text;
                state.barProgress = progress;
                state.bar.setProgress(progress);
            }
            if (!text.equals(state.barText)) {
                state.bar.setTitle(text);
                state.barText = text;
            }
            if (progress != state.barProgress) {
                state.bar.setProgress(progress);
                state.barProgress = progress;
            }
            if (!state.barShown) {
                state.bar.addPlayer(player);
                state.barShown = true;
            }
        } else {
            hideBossBar(player, state);
        }
    }

    public void hide(Player player) {
        State state = states.get(player.getUniqueId());
        if (state == null) {
            return;
        }
        hideBossBar(player, state);
        clearActionBar(player, state);
    }

    public void warn(Player player, long secondsLeft) {
        PluginConfig config = plugin.config();
        if (!config.warningEnabled()) {
            return;
        }
        Messages messages = plugin.messages();
        String[] placeholders = messages.timePlaceholders(secondsLeft);
        String title = messages.get("warning.title", placeholders);
        String subtitle = messages.get("warning.subtitle", placeholders);
        if (title.isEmpty() && subtitle.isEmpty()) {
            return;
        }
        player.showTitle(Title.title(Couleurs.composant(title), Couleurs.composant(subtitle),
            config.warningFadeIn(), config.warningStay(), config.warningFadeOut()));
    }

    public void remove(Player player) {
        State state = states.remove(player.getUniqueId());
        if (state != null && state.bar != null) {
            state.bar.removeAll();
        }
    }

    public void shutdown() {
        states.values().forEach(state -> {
            if (state.bar != null) {
                state.bar.removeAll();
            }
        });
        states.clear();
    }

    /**
     * Efface la barre d'action, mais une seule fois : la reenvoyer en boucle
     * ecraserait celle des autres plugins.
     */
    private void clearActionBar(Player player, State state) {
        if (state.actionShown) {
            state.actionShown = false;
            player.sendActionBar(Component.empty());
        }
    }

    private void hideBossBar(Player player, State state) {
        if (state.barShown && state.bar != null) {
            state.bar.removePlayer(player);
            state.barShown = false;
        }
    }
}
