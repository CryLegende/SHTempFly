package org.Cry_Legende.sHTempFly.hook;

import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.data.FlyUser;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Placeholders : %shtempfly_time%, %shtempfly_time_raw%, %shtempfly_unlimited%,
 * %shtempfly_flying%, %shtempfly_can_fly%, %shtempfly_zone%, %shtempfly_vote%, %shtempfly_vote_minutes%.
 */
public final class PlaceholderHook extends PlaceholderExpansion {

    private final SHTempFly plugin;

    public PlaceholderHook(SHTempFly plugin) {
        this.plugin = plugin;
    }

    /** Texte dont les placeholders de tous les plugins sont lus pour ce joueur. */
    public static String read(Player player, String text) {
        return PlaceholderAPI.setPlaceholders(player, text);
    }

    @Override
    public @NotNull String getIdentifier() {
        return "shtempfly";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Cry_Legende";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onPlaceholderRequest(Player player, @NotNull String params) {
        // Ce que donne un vote est le même pour tous
        if (params.equalsIgnoreCase("vote")) {
            return plugin.votes().sentence();
        }
        if (params.equalsIgnoreCase("vote_minutes")) {
            return String.valueOf(plugin.votes().minutes());
        }
        if (player == null) {
            return "";
        }
        FlyUser user = plugin.flyManager().user(player.getUniqueId());
        if (user == null) {
            return "";
        }
        return switch (params.toLowerCase()) {
            case "time" -> user.unlimited()
                ? plugin.messages().infinite()
                : plugin.messages().formatTime(user.timeSeconds());
            case "time_raw" -> user.unlimited() ? "-1" : String.valueOf(user.timeSeconds());
            case "unlimited" -> String.valueOf(user.unlimited());
            case "flying" -> String.valueOf(player.isFlying());
            case "can_fly" -> String.valueOf(player.getAllowFlight());
            case "enabled" -> String.valueOf(user.flyEnabled());
            case "zone" -> user.zoneMode().name();
            default -> null;
        };
    }
}
