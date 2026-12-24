package org.Cry_Legende.sHTempFly.config;

import org.Cry_Legende.sHTempFly.SHTempFly;
import org.Cry_Legende.sHTempFly.util.TimeTemplate;
import org.Cry_Legende.sHTempFly.util.TimeUtil;
import org.Cry_Legende.socle.Couleurs;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.util.ArrayList;
import java.util.List;

/**
 * Charge messages.yml et fabrique les textes envoyes aux joueurs.
 */
public final class Messages {

    private static final String DEFAULT_FORMAT = "{QUANTITY}{UNIT}";

    private final SHTempFly plugin;

    private volatile YamlConfiguration config;
    private volatile TimeTemplate bossBar = TimeTemplate.compile("");
    private volatile TimeTemplate actionBar = TimeTemplate.compile("");
    private volatile String bossBarUnlimited = "";
    private volatile String actionBarUnlimited = "";

    private String prefixInfo = "";
    private String prefixSuccess = "";
    private String prefixWarning = "";
    private String prefixError = "";

    private String timeFormat = "{QUANTITY}{UNIT}";
    private String timeSeparator = " ";
    private String unitSeconds = "s";
    private String unitMinutes = "m";
    private String unitHours = "h";
    private String unitDays = "j";
    private String timeInfinite = "Infini";
    private String timeZero = "0s";

    public Messages(SHTempFly plugin) {
        this.plugin = plugin;
    }

    public void load() {
        config = plugin.loadYaml("messages.yml");

        prefixInfo = text("prefix.info");
        prefixSuccess = text("prefix.success");
        prefixWarning = text("prefix.warning");
        prefixError = text("prefix.error");

        timeFormat = text("time.format");
        timeSeparator = text("time.separator");
        unitSeconds = text("time.units.seconds");
        unitMinutes = text("time.units.minutes");
        unitHours = text("time.units.hours");
        unitDays = text("time.units.days");
        timeInfinite = text("time.infinite");
        timeZero = text("time.zero");

        // Affichages rafraîchis chaque seconde : découpés ici une fois pour toutes
        bossBar = compile("boss-bar");
        actionBar = compile("action-bar");
        bossBarUnlimited = get("boss-bar-unlimited");
        actionBarUnlimited = get("action-bar-unlimited");
    }

    private TimeTemplate compile(String path) {
        String raw = config.getString(path);
        return TimeTemplate.compile(raw == null ? "" : Couleurs.codes(applyPrefixes(raw)));
    }

    public TimeTemplate bossBar() {
        return bossBar;
    }

    public TimeTemplate actionBar() {
        return actionBar;
    }

    public String bossBarUnlimited() {
        return bossBarUnlimited;
    }

    public String actionBarUnlimited() {
        return actionBarUnlimited;
    }

    /**
     * Texte brut de messages.yml : une clé absente du fichier du serveur prend le texte du jar.
     */
    private String text(String path) {
        String value = config.getString(path);
        return value == null ? "" : value;
    }

    /**
     * Recupere un message brut, colore, avec les placeholders remplaces.
     * Les placeholders sont passes par paires cle/valeur : "{PLAYER}", "Steve".
     */
    public String get(String path, String... placeholders) {
        String raw = config.getString(path);
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return Couleurs.codes(applyPrefixes(replace(raw, placeholders)));
    }

    public List<String> getList(String path, String... placeholders) {
        List<String> raw = config.getStringList(path);
        List<String> out = new ArrayList<>(raw.size());
        for (String line : raw) {
            out.add(Couleurs.codes(applyPrefixes(replace(line, placeholders))));
        }
        return out;
    }

    public void send(CommandSender sender, String path, String... placeholders) {
        String message = get(path, placeholders);
        if (!message.isEmpty()) {
            sender.sendMessage(message);
        }
    }

    public void sendList(CommandSender sender, String path, String... placeholders) {
        for (String line : getList(path, placeholders)) {
            if (!line.isEmpty()) {
                sender.sendMessage(line);
            }
        }
    }

    /**
     * Formate une duree en n'affichant que les unites pertinentes ("1j 3h 20s").
     */
    public String formatTime(long totalSeconds) {
        if (totalSeconds <= 0) {
            return timeZero;
        }
        StringBuilder builder = new StringBuilder();
        appendUnit(builder, TimeUtil.days(totalSeconds), unitDays);
        appendUnit(builder, TimeUtil.hours(totalSeconds), unitHours);
        appendUnit(builder, TimeUtil.minutes(totalSeconds), unitMinutes);
        appendUnit(builder, TimeUtil.seconds(totalSeconds), unitSeconds);
        return builder.toString();
    }

    public String infinite() {
        return timeInfinite;
    }

    /**
     * Placeholders temps prets a l'emploi pour {@link #get(String, String...)}.
     */
    public String[] timePlaceholders(long totalSeconds) {
        return new String[]{
            "{TIME}", formatTime(totalSeconds),
            "{RAW}", String.valueOf(totalSeconds),
            "{DAYS}", String.valueOf(TimeUtil.days(totalSeconds)),
            "{HOURS}", String.valueOf(TimeUtil.hours(totalSeconds)),
            "{MINUTES}", String.valueOf(TimeUtil.minutes(totalSeconds)),
            "{SECONDS}", String.valueOf(TimeUtil.seconds(totalSeconds))
        };
    }

    public static String[] merge(String[] first, String... second) {
        String[] merged = new String[first.length + second.length];
        System.arraycopy(first, 0, merged, 0, first.length);
        System.arraycopy(second, 0, merged, first.length, second.length);
        return merged;
    }

    private void appendUnit(StringBuilder builder, long quantity, String unit) {
        if (quantity <= 0) {
            return;
        }
        if (builder.length() > 0) {
            builder.append(timeSeparator);
        }
        if (DEFAULT_FORMAT.equals(timeFormat)) {
            builder.append(quantity).append(unit);
        } else {
            builder.append(timeFormat.replace("{QUANTITY}", String.valueOf(quantity)).replace("{UNIT}", unit));
        }
    }

    private String applyPrefixes(String input) {
        if (input.indexOf('{') < 0) {
            return input;
        }
        return input
            .replace("{PREFIX}", prefixInfo)
            .replace("{PREFIX_SUCCESS}", prefixSuccess)
            .replace("{PREFIX_WARNING}", prefixWarning)
            .replace("{PREFIX_ERROR}", prefixError);
    }

    private String replace(String input, String... placeholders) {
        String result = input;
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            result = result.replace(placeholders[i], placeholders[i + 1]);
        }
        return result;
    }
}
