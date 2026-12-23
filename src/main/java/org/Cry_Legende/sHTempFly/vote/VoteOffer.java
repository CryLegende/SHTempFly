package org.Cry_Legende.sHTempFly.vote;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.config.Messages;
import org.Cry_Legende.sHTempFly.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/**
 * Le vol que rapporte un vote, et la proposition de voter quand il en reste peu.
 * <p>
 * Le nombre est lu là où la récompense est réglée (vote.source : une réponse JSON), toutes les quelques minutes, hors du
 * fil principal. Une lecture ratée garde le dernier nombre connu. Tant qu'il n'est pas connu, ou quand un vote ne donne
 * pas de vol, rien n'est proposé ni affiché.
 */
public final class VoteOffer {

    /** Au-delà, ce n'est plus un nombre de minutes : la réponse a changé de sens. */
    private static final int MAX_MINUTES = 1440;

    private final SHTempFly plugin;
    private BukkitTask task;
    private volatile String source = "";
    private volatile int minutes;
    private volatile boolean failed;

    public VoteOffer(SHTempFly plugin) {
        this.plugin = plugin;
    }

    /** Lit le nombre bientôt, puis régulièrement ; à rappeler après un rechargement de la configuration. */
    public void start() {
        stop();
        PluginConfig config = plugin.config();
        if (!config.voteSource().equals(source)) {
            source = config.voteSource();
            minutes = 0;
            failed = false;
        }
        if (!source.isEmpty()) {
            long period = config.voteRefreshMinutes() * 60L * 20L;
            task = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::refresh, 40L, period);
        }
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    /** Minutes de vol que donne un vote ; 0 : aucune, ou pas encore lu. Depuis n'importe quel fil. */
    public int minutes() {
        return minutes;
    }

    private void refresh() {
        String from = source;
        try {
            int read = read(body(from), plugin.config().votePath());
            if (read != minutes || failed) {
                plugin.getLogger().info(read == 0 ? "Un vote ne donne pas de vol (lu à " + from + ")."
                    : "Un vote donne " + read + " min de vol (lu à " + from + ").");
            }
            minutes = read;
            failed = false;
        } catch (IOException | RuntimeException e) {
            if (!failed) {
                String why = e.getMessage() == null ? "pas de réponse (" + e.getClass().getSimpleName() + ")." : e.getMessage();
                plugin.getLogger().warning("Vol donné par un vote illisible à " + from + " : " + why
                    + (minutes > 0 ? " Dernier nombre gardé : " + minutes + " min." : " Aucun vote n'est proposé d'ici là."));
            }
            failed = true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static String body(String from) throws IOException, InterruptedException {
        URI uri = URI.create(from);
        if ("file".equalsIgnoreCase(uri.getScheme())) {
            return Files.readString(Path.of(uri));
        }
        try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build()) {
            HttpResponse<String> response = client.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15))
                .header("Accept", "application/json").header("User-Agent", "SHTempFly").GET().build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IOException("réponse " + response.statusCode() + ".");
            }
            return response.body();
        }
    }

    /**
     * Le nombre entier au bout de ce chemin (« vote.gains.fly ») dans une réponse JSON.
     *
     * @throws IllegalArgumentException si la réponse n'en a pas à cet endroit
     */
    static int read(String json, String path) {
        JsonElement at;
        try {
            at = JsonParser.parseString(json);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("ce n'est pas du JSON.");
        }
        for (String key : path.split("\\.")) {
            at = at instanceof JsonObject object ? object.get(key) : null;
        }
        int value;
        try {
            value = at == null ? -1 : at.getAsInt();
        } catch (RuntimeException e) {
            value = -1;
        }
        if (value < 0 || value > MAX_MINUTES) {
            throw new IllegalArgumentException("pas de nombre de minutes sous « " + path + " ».");
        }
        return value;
    }

    /** Le temps de vol du joueur vient de descendre sous le seuil : la ligne à cliquer, s'il peut voter et si ça en rapporte. */
    public void propose(Player player) {
        int gain = minutes;
        if (gain <= 0 || !canVote(player)) {
            return;
        }
        PluginConfig config = plugin.config();
        Messages messages = plugin.messages();
        String[] values = {"{TIME}", messages.formatTime(config.voteAtSeconds()), "{GAIN}", messages.formatTime(gain * 60L)};
        String text = messages.get("vote.reminder", values);
        if (text.isEmpty()) {
            return;
        }
        Component line = LegacyComponentSerializer.legacySection().deserialize(text);
        if (!config.voteCommand().isEmpty()) {
            line = line.clickEvent(ClickEvent.runCommand(config.voteCommand()));
            String hover = messages.get("vote.hover", values);
            if (!hover.isEmpty()) {
                line = line.hoverEvent(HoverEvent.showText(LegacyComponentSerializer.legacySection().deserialize(hover)));
            }
        }
        player.sendMessage(line);
    }

    /** La phrase des menus (%shtempfly_vote%), vide quand un vote ne donne pas de vol. */
    public String sentence() {
        int gain = minutes;
        return gain <= 0 ? "" : plugin.messages().get("vote.menu", "{GAIN}", plugin.messages().formatTime(gain * 60L));
    }

    /** Un vote est-il ouvert au joueur ? Sans PlaceholderAPI, on ne le sait pas : non. */
    private boolean canVote(Player player) {
        PluginConfig config = plugin.config();
        if (config.votePlaceholders().isEmpty()) {
            return true;
        }
        for (String placeholder : config.votePlaceholders()) {
            if (plugin.placeholders(player, placeholder).trim().equalsIgnoreCase(config.voteAvailable())) {
                return true;
            }
        }
        return false;
    }
}
