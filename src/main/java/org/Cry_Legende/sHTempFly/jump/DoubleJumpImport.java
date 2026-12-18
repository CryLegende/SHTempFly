package org.Cry_Legende.sHTempFly.jump;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reprise de la configuration de l'ancien plugin SHDoubleJump : au premier démarrage, si double-saut.yml n'existe pas
 * et que plugins/SHDoubleJump/config.yml existe, ses réglages passent dans double-saut.yml (même clés, mêmes valeurs,
 * commentaires de SHTempFly) avec {@code enabled: true}. Le dossier de l'ancien plugin n'est jamais modifié.
 */
public final class DoubleJumpImport {

    static final String OLD_FOLDER = "SHDoubleJump";
    static final String FILE = "double-saut.yml";

    private static final List<String> SCALARS = List.of(
        "worlds-mode", "worldguard-zones-mode", "jump.power", "jump.delay", "jump.sound.name", "jump.sound.volume",
        "jump.sound.pitch", "jump.particle.name", "jump.particle.count");
    private static final List<String> LISTS = List.of("worlds", "worldguard-zones");
    private static final Set<String> YAML_WORDS = Set.of("true", "false", "yes", "no", "on", "off", "null", "y", "n", "~");
    // Nom lisible sans guillemets : au moins une lettre (sinon 123 serait lu comme un nombre). Un cas piège (0x1F...) est
    // rattrapé par la relecture de render(), qui refuse alors le modèle.
    private static final Pattern PLAIN = Pattern.compile("(?=.*[A-Za-z_])[A-Za-z0-9_][A-Za-z0-9_.-]*");
    private static final Pattern KEY_LINE = Pattern.compile("^(\\s*)([A-Za-z0-9_-]+):(.*)$");

    private DoubleJumpImport() {
    }

    /**
     * Écrit double-saut.yml depuis l'ancienne configuration si besoin.
     *
     * @return true si le fichier vient d'être écrit par la reprise
     */
    public static boolean run(File pluginsFolder, File dataFolder, String jarTemplate, Logger log) {
        File target = new File(dataFolder, FILE);
        File old = new File(new File(pluginsFolder, OLD_FOLDER), "config.yml");
        if (target.exists() || !old.isFile() || jarTemplate == null) {
            return false;
        }
        try {
            String oldText = Files.readString(old.toPath(), StandardCharsets.UTF_8);
            if (!oldText.isEmpty() && oldText.charAt(0) == '﻿') {
                oldText = oldText.substring(1);
            }
            YamlConfiguration oldConfig = new YamlConfiguration();
            oldConfig.loadFromString(oldText);
            String text = render(jarTemplate, oldConfig);
            String how = "dans le modèle de SHTempFly";
            if (text == null) {
                text = "enabled: true\n\n" + oldText;
                how = "recopiés tels quels (modèle non applicable)";
            }
            if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
                log.warning(FILE + " : dossier " + dataFolder + " impossible à créer, reprise de SHDoubleJump annulée.");
                return false;
            }
            Files.writeString(target.toPath(), text, StandardCharsets.UTF_8);
            log.info(FILE + " : réglages repris de plugins/" + OLD_FOLDER + "/config.yml, " + how + " ; double saut actif.");
            return true;
        } catch (IOException | InvalidConfigurationException e) {
            log.warning(FILE + " : reprise de plugins/" + OLD_FOLDER + "/config.yml impossible (" + e.getMessage()
                + "), le double saut reste coupé tant que le fichier n'existe pas.");
            return false;
        }
    }

    /**
     * Le modèle de SHTempFly avec les valeurs de l'ancienne configuration, ou null si le résultat ne relit pas
     * exactement les mêmes valeurs.
     */
    static String render(String template, YamlConfiguration old) {
        List<String> lines = new ArrayList<>(List.of(template.split("\\R", -1)));
        if (!setScalar(lines, "enabled", "true")) {
            return null;
        }
        for (String path : LISTS) {
            if (old.isSet(path) && !setList(lines, path, old.getStringList(path))) {
                return null;
            }
        }
        for (String path : SCALARS) {
            if (old.isSet(path) && !setScalar(lines, path, scalar(old.get(path)))) {
                return null;
            }
        }
        String text = String.join("\n", lines);
        YamlConfiguration check = new YamlConfiguration();
        try {
            check.loadFromString(text);
        } catch (InvalidConfigurationException e) {
            return null;
        }
        for (String path : LISTS) {
            if (old.isSet(path) && !old.getStringList(path).equals(check.getStringList(path))) {
                return null;
            }
        }
        for (String path : SCALARS) {
            if (old.isSet(path) && !String.valueOf(old.get(path)).equals(String.valueOf(check.get(path)))) {
                return null;
            }
        }
        return check.getBoolean("enabled") ? text : null;
    }

    private static String scalar(Object value) {
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }
        return quote(String.valueOf(value));
    }

    static String quote(String value) {
        if (PLAIN.matcher(value).matches() && !YAML_WORDS.contains(value.toLowerCase(Locale.ROOT))) {
            return value;
        }
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    /** Index de la ligne de la clé {@code path}, ou -1. Les commentaires et lignes vides ne comptent pas. */
    private static int find(List<String> lines, String path) {
        String[] parts = path.split("\\.");
        int depth = 0;
        int[] indents = new int[parts.length];
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank() || line.stripLeading().startsWith("#")) {
                continue;
            }
            Matcher m = KEY_LINE.matcher(line);
            if (!m.matches()) {
                continue;
            }
            int indent = m.group(1).length();
            while (depth > 0 && indents[depth - 1] >= indent) {
                depth--;
            }
            if (depth < parts.length && m.group(2).equals(parts[depth])) {
                indents[depth] = indent;
                depth++;
                if (depth == parts.length) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean setScalar(List<String> lines, String path, String value) {
        int index = find(lines, path);
        if (index < 0) {
            return false;
        }
        Matcher m = Pattern.compile("^(\\s*[A-Za-z0-9_-]+:\\s*)(\"[^\"]*\"|'[^']*'|[^#\\s][^#]*?)(\\s*#.*)?\\s*$").matcher(lines.get(index));
        if (!m.matches()) {
            return false;
        }
        lines.set(index, m.group(1) + value + (m.group(3) == null ? "" : m.group(3)));
        return true;
    }

    private static boolean setList(List<String> lines, String path, List<String> values) {
        int index = find(lines, path);
        if (index < 0 || !lines.get(index).trim().endsWith(":")) {
            return false;
        }
        int indent = KEY_LINE.matcher(lines.get(index)).replaceFirst("$1").length();
        int end = index + 1;
        while (end < lines.size() && lines.get(end).stripLeading().startsWith("- ")) {
            end++;
        }
        List<String> items = new ArrayList<>();
        String pad = " ".repeat(indent + 2);
        for (String value : values) {
            items.add(pad + "- " + quote(value));
        }
        lines.subList(index + 1, end).clear();
        lines.addAll(index + 1, items);
        return true;
    }
}
