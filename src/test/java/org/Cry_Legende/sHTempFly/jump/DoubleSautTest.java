package org.Cry_Legende.sHTempFly.jump;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reprise de la configuration de l'ancien plugin SHDoubleJump (fichiers réels d'Opale et du lobby) et lecture des
 * paliers de droits.
 */
class DoubleSautTest {

    private static String resource(String name) throws IOException {
        try (InputStream in = DoubleSautTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static YamlConfiguration load(String text) throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void repriseOpaleDonneLesMemesValeursDansLeModeleDuJar() throws Exception {
        String rendu = DoubleJumpImport.render(resource("double-saut.yml"), load(resource("shdoublejump-opale.yml")));
        assertNotNull(rendu);
        YamlConfiguration repris = load(rendu);
        assertTrue(repris.getBoolean("enabled"));
        assertEquals(java.util.List.of("spawn"), repris.getStringList("worlds"));
        assertEquals("whitelist", repris.getString("worlds-mode"));
        assertEquals(java.util.List.of("1vs1"), repris.getStringList("worldguard-zones"));
        assertEquals("blacklist", repris.getString("worldguard-zones-mode"));
        assertEquals(0.8D, repris.getDouble("jump.power"));
        assertEquals(500, repris.getInt("jump.delay"));
        assertEquals("ENTITY_ENDER_DRAGON_FLAP", repris.getString("jump.sound.name"));
        assertEquals("CLOUD", repris.getString("jump.particle.name"));
        assertEquals(10, repris.getInt("jump.particle.count"));
        // le modèle garde ses commentaires (en-tête de SHTempFly), pas ceux de l'ancien plugin
        assertTrue(rendu.contains("SHTempFly - Double saut"));
        assertFalse(rendu.contains("/shdoublejump"));
    }

    @Test
    void repriseDuLobbyGardeSesListes() throws Exception {
        String rendu = DoubleJumpImport.render(resource("double-saut.yml"), load(resource("shdoublejump-lobby.yml")));
        assertNotNull(rendu);
        YamlConfiguration repris = load(rendu);
        assertEquals(java.util.List.of("world"), repris.getStringList("worlds"));
        assertEquals(java.util.List.of("zone-pvp", "entrerzonepvp"), repris.getStringList("worldguard-zones"));
        assertEquals("blacklist", repris.getString("worldguard-zones-mode"));
    }

    @Test
    void nomsDeMondeSpeciauxSontEntreGuillemets() throws Exception {
        YamlConfiguration vieux = load("worlds:\n  - \"mon monde\"\n  - '123'\n  - 'true'\nworlds-mode: blacklist\n");
        String rendu = DoubleJumpImport.render(resource("double-saut.yml"), vieux);
        assertNotNull(rendu);
        YamlConfiguration repris = load(rendu);
        assertEquals(java.util.List.of("mon monde", "123", "true"), repris.getStringList("worlds"));
        assertEquals("blacklist", repris.getString("worlds-mode"));
        // une clé absente de l'ancien fichier garde la valeur du modèle
        assertEquals(500, repris.getInt("jump.delay"));
    }

    @Test
    void listeVideReprise() throws Exception {
        YamlConfiguration vieux = load("worlds: []\nworldguard-zones: []\n");
        String rendu = DoubleJumpImport.render(resource("double-saut.yml"), vieux);
        assertNotNull(rendu);
        YamlConfiguration repris = load(rendu);
        assertTrue(repris.getStringList("worlds").isEmpty());
        assertTrue(repris.getStringList("worldguard-zones").isEmpty());
    }

    @Test
    void paliersDeDroits() {
        assertEquals(2, DoubleJump.parseTier("2"));
        assertEquals(10, DoubleJump.parseTier("10"));
        assertEquals(0, DoubleJump.parseTier("bypass"));
        assertEquals(0, DoubleJump.parseTier("infinite"));
        assertEquals(0, DoubleJump.parseTier("-3"));
        assertEquals(0, DoubleJump.parseTier(""));
    }

    @Test
    void guillemetsSeulementQuandIlLeFaut() {
        assertEquals("spawn", DoubleJumpImport.quote("spawn"));
        assertEquals("1vs1", DoubleJumpImport.quote("1vs1"));
        assertEquals("\"123\"", DoubleJumpImport.quote("123"));
        assertEquals("\"yes\"", DoubleJumpImport.quote("yes"));
        assertEquals("\"a b\"", DoubleJumpImport.quote("a b"));
        assertEquals("\"a\\\"b\"", DoubleJumpImport.quote("a\"b"));
    }
}
