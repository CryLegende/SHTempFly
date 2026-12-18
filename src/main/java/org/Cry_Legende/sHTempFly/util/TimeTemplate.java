package org.Cry_Legende.sHTempFly.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongFunction;

/**
 * Texte d'affichage découpé une fois au chargement : seuls les placeholders de temps ({TIME}, {RAW}, {DAYS},
 * {HOURS}, {MINUTES}, {SECONDS}) sont remplacés à l'affichage, sans recherche ni recoloration à chaque seconde.
 */
public final class TimeTemplate {

    private static final String[] TOKENS = {"{TIME}", "{RAW}", "{DAYS}", "{HOURS}", "{MINUTES}", "{SECONDS}"};

    private final String[] literals;
    private final int[] tokens;
    private final String constant;

    private TimeTemplate(String[] literals, int[] tokens, String constant) {
        this.literals = literals;
        this.tokens = tokens;
        this.constant = constant;
    }

    /**
     * @param text texte déjà coloré, préfixes remplacés
     */
    public static TimeTemplate compile(String text) {
        List<String> literals = new ArrayList<>();
        List<Integer> kinds = new ArrayList<>();
        int from = 0;
        while (true) {
            int best = -1;
            int bestKind = -1;
            for (int kind = 0; kind < TOKENS.length; kind++) {
                int at = text.indexOf(TOKENS[kind], from);
                if (at >= 0 && (best < 0 || at < best)) {
                    best = at;
                    bestKind = kind;
                }
            }
            if (best < 0) {
                literals.add(text.substring(from));
                break;
            }
            literals.add(text.substring(from, best));
            kinds.add(bestKind);
            from = best + TOKENS[bestKind].length();
        }
        int[] kindArray = kinds.stream().mapToInt(Integer::intValue).toArray();
        return new TimeTemplate(literals.toArray(String[]::new), kindArray, kindArray.length == 0 ? text : null);
    }

    public boolean isEmpty() {
        return constant != null && constant.isEmpty();
    }

    /**
     * @param formatter met une durée en secondes sous la forme de {TIME}
     */
    public String render(long seconds, LongFunction<String> formatter) {
        if (constant != null) {
            return constant;
        }
        StringBuilder builder = new StringBuilder(48);
        for (int i = 0; i < tokens.length; i++) {
            builder.append(literals[i]);
            switch (tokens[i]) {
                case 0 -> builder.append(formatter.apply(seconds));
                case 1 -> builder.append(seconds);
                case 2 -> builder.append(TimeUtil.days(seconds));
                case 3 -> builder.append(TimeUtil.hours(seconds));
                case 4 -> builder.append(TimeUtil.minutes(seconds));
                default -> builder.append(TimeUtil.seconds(seconds));
            }
        }
        return builder.append(literals[tokens.length]).toString();
    }
}
