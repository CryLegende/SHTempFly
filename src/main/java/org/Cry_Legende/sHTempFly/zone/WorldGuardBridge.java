package org.Cry_Legende.sHTempFly.zone;

import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldguard.WorldGuard;
import com.sk89q.worldguard.protection.ApplicableRegionSet;
import com.sk89q.worldguard.protection.regions.ProtectedRegion;
import com.sk89q.worldguard.protection.regions.RegionContainer;
import com.sk89q.worldguard.protection.managers.RegionManager;
import com.sk89q.worldguard.protection.regions.RegionQuery;
import com.sk89q.worldedit.math.BlockVector3;
import org.bukkit.Location;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Acces isole a WorldGuard : cette classe n'est chargee que si le plugin est present.
 */
public final class WorldGuardBridge {

    private final RegionContainer container;

    public WorldGuardBridge() {
        this.container = WorldGuard.getInstance().getPlatform().getRegionContainer();
    }

    /**
     * Identifiants des regions couvrant la position, de la priorite la plus haute a la plus basse.
     */
    public List<String> regionsAt(Location location) {
        RegionQuery query = container.createQuery();
        ApplicableRegionSet set = query.getApplicableRegions(BukkitAdapter.adapt(location));
        if (set.size() == 0) {
            return List.of();
        }
        List<ProtectedRegion> regions = new ArrayList<>(set.getRegions());
        regions.sort(Comparator.comparingInt(ProtectedRegion::getPriority).reversed());
        List<String> ids = new ArrayList<>(regions.size());
        for (ProtectedRegion region : regions) {
            ids.add(region.getId().toLowerCase(Locale.ROOT));
        }
        return ids;
    }

    /**
     * Identifiants (minuscules, sans ordre) des regions couvrant la position, ou null si le monde n'a pas de
     * gestionnaire de regions. Sert au double saut, qui ne trie rien.
     */
    public List<String> regionIdsAt(Location location) {
        RegionManager manager = container.get(BukkitAdapter.adapt(location.getWorld()));
        if (manager == null) {
            return null;
        }
        ApplicableRegionSet set = manager.getApplicableRegions(
            BlockVector3.at(location.getX(), location.getY(), location.getZ()));
        if (set.size() == 0) {
            return List.of();
        }
        List<String> ids = new ArrayList<>(set.size());
        for (ProtectedRegion region : set) {
            ids.add(region.getId().toLowerCase(Locale.ROOT));
        }
        return ids;
    }
}
