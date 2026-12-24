package org.Cry_Legende.sHTempFly;

import org.Cry_Legende.sHTempFly.data.FlyUser;
import org.Cry_Legende.sHTempFly.fly.PermissionCache;
import org.Cry_Legende.sHTempFly.util.TimeRules;
import org.Cry_Legende.sHTempFly.util.TimeTemplate;
import org.Cry_Legende.sHTempFly.util.TimeUtil;
import org.Cry_Legende.sHTempFly.zone.ZoneCache;
import org.Cry_Legende.sHTempFly.zone.ZoneMode;
import org.Cry_Legende.sHTempFly.zone.ZoneResult;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Logique du temps de vol : arithmétique, perte hors ligne, paliers, cache des droits et des zones, immunité de chute.
 */
class TempsDeVolTest {

    private static FlyUser user(double time) {
        return new FlyUser(UUID.randomUUID(), "Test", time, true, 0L);
    }

    @Test
    void durees() {
        assertEquals(1800, TimeUtil.parseSeconds("30m"));
        assertEquals(129_600, TimeUtil.parseSeconds("1j12h"));
        assertEquals(3600, TimeUtil.parseSeconds("3600"));
        assertEquals(90, TimeUtil.parseSeconds("1m30s"));
        assertEquals(-1, TimeUtil.parseSeconds("abc"));
        assertEquals(-1, TimeUtil.parseSeconds("10x"));
        assertEquals(-1, TimeUtil.parseSeconds(""));
        assertEquals(-1, TimeUtil.parseSeconds("999999999999999999j"));
        assertEquals(-1, TimeUtil.parseSeconds("9223372036854775807s 1s"));
    }

    @Test
    void modesDeZone() {
        assertEquals(ZoneMode.DENY, ZoneMode.parse(" deny "));
        assertNull(ZoneMode.parse("DENNY"));
        assertNull(ZoneMode.parse(null));
    }

    @Test
    void letempsNeDescendJamaisSousZero() {
        FlyUser user = user(10D);
        assertEquals(-10D, user.addTime(-50D), 1e-9);
        assertEquals(0D, user.time(), 1e-9);
        user.time(-5D);
        assertEquals(0D, user.time(), 1e-9);
        assertEquals(5D, user.addTime(5D), 1e-9);
    }

    @Test
    void seulUnTempsQuiCourtDiminueHorsLigne() {
        assertTrue(user(10D).losesOffline());
        assertFalse(user(0D).losesOffline());
        FlyUser illimite = user(10D);
        illimite.unlimited(true);
        assertFalse(illimite.losesOffline());
    }

    @Test
    void ecritureEnBaseRemiseSiEchec() {
        FlyUser user = user(10D);
        user.clean();
        assertFalse(user.dirty());
        user.addTime(1D);
        assertTrue(user.dirty());
        user.clean();
        user.markDirty();
        assertTrue(user.dirty());
    }

    @Test
    void ajoutsSimultanesSansPerte() throws Exception {
        FlyUser user = user(0D);
        int threads = 8;
        int each = 20_000;
        var pool = Executors.newFixedThreadPool(threads);
        CountDownLatch done = new CountDownLatch(threads);
        for (int i = 0; i < threads; i++) {
            pool.execute(() -> {
                for (int j = 0; j < each; j++) {
                    user.addTime(1D);
                }
                done.countDown();
            });
        }
        assertTrue(done.await(30, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertEquals((double) threads * each, user.time(), 1e-6);
    }

    @Test
    void perteHorsLigne() {
        // 1 seconde perdue toutes les 5 secondes absent
        assertEquals(0D, TimeRules.offlineLoss(2D, 5D, 1D), 1e-9);
        assertEquals(12D, TimeRules.offlineLoss(60D, 5D, 1D), 1e-9);
        assertEquals(0D, TimeRules.offlineLoss(-10D, 5D, 1D), 1e-9);
        assertEquals(0D, TimeRules.offlineLoss(100D, 0D, 1D), 1e-9);
        // moins d'une seconde de perte : rien n'est retiré
        assertEquals(0D, TimeRules.offlineLoss(4.9D, 5D, 1D), 1e-9);
    }

    @Test
    void paliersDAvertissement() {
        List<Long> markers = List.of(60L, 10L, 3L, 2L, 1L);
        assertEquals(60L, TimeRules.crossedMarker(markers, 61L, 60L));
        assertEquals(-1L, TimeRules.crossedMarker(markers, 60L, 59L));
        assertEquals(10L, TimeRules.crossedMarker(markers, 11L, 9L));
        assertEquals(-1L, TimeRules.crossedMarker(markers, 9L, 9L));
        assertEquals(1L, TimeRules.crossedMarker(markers, 2L, 0L));
    }

    @Test
    void progressionDeLaBarre() {
        assertEquals(0F, TimeRules.barProgress(0D, 3600D));
        assertEquals(1F, TimeRules.barProgress(99_999D, 3600D));
        // deux secondes consécutives donnent la même progression : aucun paquet entre les deux
        assertEquals(TimeRules.barProgress(1800D, 3600D), TimeRules.barProgress(1799D, 3600D));
        assertNotEquals(TimeRules.barProgress(1800D, 3600D), TimeRules.barProgress(1700D, 3600D));
    }

    @Test
    void modeleDAffichage() {
        TimeTemplate template = TimeTemplate.compile("Reste {TIME} ({RAW}s, {MINUTES}m {SECONDS}s) {TIME}");
        assertEquals("Reste X (125s, 2m 5s) X", template.render(125L, seconds -> "X"));
        assertEquals("fixe", TimeTemplate.compile("fixe").render(5L, seconds -> "X"));
        assertTrue(TimeTemplate.compile("").isEmpty());
    }

    @Test
    void droitsGardesEnMemoire() {
        PermissionCache cache = new PermissionCache();
        long t = 1_000_000L;
        assertTrue(cache.needsRefresh(t, 60_000L, "w", ZoneMode.ALLOW), "jamais lus");
        cache.beginRefresh();
        cache.store(t, "w", ZoneMode.ALLOW, true, false);
        assertTrue(cache.unlimited());
        assertFalse(cache.needsRefresh(t + 59_000L, 60_000L, "w", ZoneMode.ALLOW));
        assertTrue(cache.needsRefresh(t + 60_000L, 60_000L, "w", ZoneMode.ALLOW), "filet de sécurité");
        assertTrue(cache.needsRefresh(t + 1L, 60_000L, "autre", ZoneMode.ALLOW), "changement de monde");
        assertTrue(cache.needsRefresh(t + 1L, 60_000L, "w", ZoneMode.DENY), "changement de zone");
        cache.markDirty();
        assertTrue(cache.needsRefresh(t + 1L, 60_000L, "w", ZoneMode.ALLOW), "recalcul LuckPerms");
        cache.beginRefresh();
        cache.store(t + 2L, "w", ZoneMode.ALLOW, false, true);
        assertFalse(cache.needsRefresh(t + 3L, 60_000L, "w", ZoneMode.ALLOW));
        assertTrue(cache.bypass());
    }

    @Test
    void recalculPendantLaLectureNEstPasPerdu() {
        PermissionCache cache = new PermissionCache();
        long t = 1_000_000L;
        cache.beginRefresh();
        // LuckPerms recalcule le joueur pendant que ses anciens droits sont lus
        cache.markDirty();
        cache.store(t, "w", ZoneMode.ALLOW, true, false);
        assertTrue(cache.needsRefresh(t + 1L, 60_000L, "w", ZoneMode.ALLOW), "relu à la passe suivante");
    }

    @Test
    void zoneGardeeTantQueLeJoueurNeBougePas() {
        ZoneCache cache = new ZoneCache();
        ZoneResult zone = new ZoneResult(ZoneMode.DENY, 0.1D);
        assertNull(cache.get("w", 1, 64, 1, 0, 0L, 5_000L));
        cache.put(zone, "w", 1, 64, 1, 0, 0L);
        assertSame(zone, cache.get("w", 1, 64, 1, 0, 4_999L, 5_000L));
        assertNull(cache.get("w", 2, 64, 1, 0, 100L, 5_000L), "autre bloc");
        assertNull(cache.get("autre", 1, 64, 1, 0, 100L, 5_000L), "autre monde");
        assertNull(cache.get("w", 1, 64, 1, 1, 100L, 5_000L), "configuration relue");
        assertNull(cache.get("w", 1, 64, 1, 0, 5_000L, 5_000L), "délai de sûreté");
        assertNull(cache.get("w", 1, 64, 1, 0, 100L, 0L), "cache coupé");
    }

    @Test
    void immuniteDeChuteUneSeuleFois() {
        FlyUser user = user(0D);
        long now = System.currentTimeMillis();
        assertFalse(user.consumeFallGrace(now));
        user.fallGraceUntil(now + 8_000L);
        assertTrue(user.fallGraceSince() >= now);
        assertTrue(user.consumeFallGrace(now + 1_000L));
        assertFalse(user.consumeFallGrace(now + 1_000L), "consommée");
        user.fallGraceUntil(now + 100L);
        assertFalse(user.consumeFallGrace(now + 200L), "expirée");
    }

    @Test
    void prolongationNeChangePasLeDebut() {
        FlyUser user = user(0D);
        long now = System.currentTimeMillis();
        user.fallGraceUntil(now + 8_000L);
        long since = user.fallGraceSince();
        user.fallGraceUntil(now + 10_000L);
        assertEquals(since, user.fallGraceSince(), "le début ne bouge pas tant que l'immunité court");
    }
}
