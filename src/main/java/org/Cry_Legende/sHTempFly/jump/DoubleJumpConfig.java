package org.Cry_Legende.sHTempFly.jump;

import org.Cry_Legende.socle.NomsJeu;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Vue typée de double-saut.yml. Tout est résolu une seule fois au chargement : les évènements des joueurs ne lisent
 * jamais le YAML ni ne cherchent un son par son nom.
 */
public final class DoubleJumpConfig {

    /**
     * Mode d'une liste : whitelist (seuls les éléments listés), blacklist (tous sauf les listés), autre (tout refusé,
     * comme l'ancien plugin).
     */
    public enum ListMode {
        WHITELIST, BLACKLIST, INVALID;

        static ListMode parse(String raw) {
            if (raw == null) {
                return WHITELIST;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "whitelist" -> WHITELIST;
                case "blacklist" -> BLACKLIST;
                default -> INVALID;
            };
        }
    }

    private final boolean enabled;
    private final Set<String> worlds;
    private final ListMode worldsMode;
    private final Set<String> zones;
    private final ListMode zonesMode;
    private final double power;
    private final long delayMillis;
    private final Sound sound;
    private final float soundVolume;
    private final float soundPitch;
    private final String particleName;
    private final Particle particle;
    private final int particleCount;

    public DoubleJumpConfig(FileConfiguration config, Logger log) {
        enabled = config.getBoolean("enabled", false);
        worlds = Set.copyOf(config.getStringList("worlds"));
        worldsMode = ListMode.parse(config.getString("worlds-mode", "whitelist"));
        Set<String> regionIds = new HashSet<>();
        for (String id : config.getStringList("worldguard-zones")) {
            regionIds.add(id.toLowerCase(Locale.ROOT));
        }
        zones = Set.copyOf(regionIds);
        zonesMode = ListMode.parse(config.getString("worldguard-zones-mode", "whitelist"));
        power = config.getDouble("jump.power", 1.0);
        delayMillis = Math.max(0L, config.getLong("jump.delay", 0));
        sound = NomsJeu.son(config.getString("jump.sound.name", "ENTITY_PLAYER_LEVELUP"), log, "double-saut.yml jump.sound.name");
        soundVolume = (float) config.getDouble("jump.sound.volume", 1.0);
        soundPitch = (float) config.getDouble("jump.sound.pitch", 1.0);
        particleName = config.getString("jump.particle.name", "CLOUD");
        particle = NomsJeu.particule(particleName, log, "double-saut.yml jump.particle.name");
        particleCount = config.getInt("jump.particle.count", 10);
    }

    public boolean enabled() {
        return enabled;
    }

    public double power() {
        return power;
    }

    public long delayMillis() {
        return delayMillis;
    }

    /** Null : nom inconnu, signalé une fois au chargement. */
    public Sound sound() {
        return sound;
    }

    public float soundVolume() {
        return soundVolume;
    }

    public float soundPitch() {
        return soundPitch;
    }

    public String particleName() {
        return particleName;
    }

    /** Null : nom inconnu, signalé une fois au chargement. */
    public Particle particle() {
        return particle;
    }

    public int particleCount() {
        return particleCount;
    }

    /** Aucune région configurée : WorldGuard n'est jamais interrogé. */
    public boolean hasZones() {
        return !zones.isEmpty();
    }

    public Set<String> zones() {
        return zones;
    }

    public boolean worldAllowed(String world) {
        return switch (worldsMode) {
            case WHITELIST -> worlds.isEmpty() || worlds.contains(world);
            case BLACKLIST -> !worlds.contains(world);
            case INVALID -> false;
        };
    }

    /**
     * Verdict des régions WorldGuard présentes à la position, {@code regionIds} en minuscules.
     */
    public boolean zonesAllowed(Iterable<String> regionIds) {
        switch (zonesMode) {
            case WHITELIST -> {
                for (String id : regionIds) {
                    if (zones.contains(id)) {
                        return true;
                    }
                }
                return zones.isEmpty();
            }
            case BLACKLIST -> {
                for (String id : regionIds) {
                    if (zones.contains(id)) {
                        return false;
                    }
                }
                return true;
            }
            default -> {
                return false;
            }
        }
    }
}
