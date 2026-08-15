package com.hobby.blockingdead.loot;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.arena.BattleArenaMaps;
import com.hobby.blockingdead.config.LootConfig;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.game.MatchSession;
import org.bukkit.Chunk;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChestScanner {
    private final BlockingDeadPlugin plugin;

    public ChestScanner(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public ScanResult scan(String mapId, boolean replaceAuto) {
        BattleArenaMaps.MapFile baMap = new BattleArenaMaps(plugin).find(mapId).orElse(null);
        if (baMap == null) {
            return ScanResult.error("No BattleArena map file for '" + mapId
                    + "'. Expected plugins/BattleArena/maps/blockingdead/" + mapId + ".yml with world and bounds.");
        }
        World world = plugin.getServer().getWorld(baMap.world());
        if (world == null) {
            return ScanResult.error("BattleArena world '" + baMap.world() + "' for map '" + mapId + "' is not loaded.");
        }
        MapConfig map = plugin.configs().mapOrCreate(mapId);
        if (replaceAuto) {
            map.chests().removeIf(MapConfig.ChestMarker::auto);
        }
        Set<String> marked = new HashSet<>();
        for (MapConfig.ChestMarker marker : map.chests()) {
            marked.add(key(marker.x(), marker.y(), marker.z()));
        }
        int added = 0;
        BattleArenaMaps.Bounds bounds = baMap.bounds();
        for (BlockState state : findLootContainers(world, bounds)) {
            int x = state.getX();
            int y = state.getY();
            int z = state.getZ();
            if (!marked.add(key(x, y, z))) {
                continue;
            }
            String category = plugin.configs().loot().rollAutoCategory();
            map.chests().add(new MapConfig.ChestMarker(x, y, z, category, true));
            added++;
        }
        plugin.configs().saveArenas();
        return new ScanResult(true, null, added, map.id(), world.getName(), bounds.describe());
    }

    public int prepareMatchChests(MatchSession session) {
        PluginConfig.ChestAssignment mode = plugin.configs().plugin().chestAssignment();
        if (mode == PluginConfig.ChestAssignment.RESCAN) {
            return mergeLiveScan(session);
        }
        if (session.matchChestsResolved()) {
            return 0;
        }
        List<MapConfig.ChestMarker> source = session.map().chests();
        if (mode == PluginConfig.ChestAssignment.RELABEL) {
            LootConfig loot = plugin.configs().loot();
            int auto = 0;
            for (MapConfig.ChestMarker marker : source) {
                if (marker.auto()) {
                    session.matchChests().add(new MapConfig.ChestMarker(
                            marker.x(), marker.y(), marker.z(), loot.rollAutoCategory(), true));
                    auto++;
                } else {
                    session.matchChests().add(marker);
                }
            }
            plugin.getLogger().info("Relabeled " + auto + " auto chests for this match ("
                    + (source.size() - auto) + " manual kept).");
        } else {
            session.matchChests().addAll(source);
        }
        session.setMatchChestsResolved(true);
        return session.matchChests().size();
    }

    private int mergeLiveScan(MatchSession session) {
        if (!session.matchChestsResolved()) {
            for (MapConfig.ChestMarker marker : session.map().chests()) {
                if (!marker.auto()) {
                    session.matchChests().add(marker);
                }
            }
            session.setMatchChestsResolved(true);
        }
        World world = session.world();
        if (world == null) {
            return 0;
        }
        BattleArenaMaps.MapFile baMap = new BattleArenaMaps(plugin).find(session.map().id()).orElse(null);
        if (baMap == null) {
            return fallbackRelabelSavedAutos(session);
        }
        Set<String> marked = new HashSet<>();
        for (MapConfig.ChestMarker marker : session.matchChests()) {
            marked.add(key(marker.x(), marker.y(), marker.z()));
        }
        LootConfig loot = plugin.configs().loot();
        int added = 0;
        for (BlockState state : findLootContainers(world, baMap.bounds())) {
            int x = state.getX();
            int y = state.getY();
            int z = state.getZ();
            if (!marked.add(key(x, y, z))) {
                continue;
            }
            session.matchChests().add(new MapConfig.ChestMarker(x, y, z, loot.rollAutoCategory(), true));
            added++;
        }
        return added;
    }

    private int fallbackRelabelSavedAutos(MatchSession session) {
        boolean alreadySeeded = session.matchChests().stream().anyMatch(MapConfig.ChestMarker::auto);
        if (alreadySeeded) {
            return 0;
        }
        plugin.getLogger().warning("chest-assignment rescan: no BattleArena bounds for '"
                + session.map().id() + "', using saved auto chests.");
        LootConfig loot = plugin.configs().loot();
        int added = 0;
        Set<String> marked = new HashSet<>();
        for (MapConfig.ChestMarker marker : session.matchChests()) {
            marked.add(key(marker.x(), marker.y(), marker.z()));
        }
        for (MapConfig.ChestMarker marker : session.map().chests()) {
            if (!marker.auto() || !marked.add(key(marker.x(), marker.y(), marker.z()))) {
                continue;
            }
            session.matchChests().add(new MapConfig.ChestMarker(
                    marker.x(), marker.y(), marker.z(), loot.rollAutoCategory(), true));
            added++;
        }
        return added;
    }

    public List<BlockState> findLootContainers(World world, BattleArenaMaps.Bounds bounds) {
        List<BlockState> found = new ArrayList<>();
        int minChunkX = bounds.minX() >> 4;
        int maxChunkX = bounds.maxX() >> 4;
        int minChunkZ = bounds.minZ() >> 4;
        int maxChunkZ = bounds.maxZ() >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                Chunk chunk = world.getChunkAt(chunkX, chunkZ);
                collect(chunk, bounds, found);
            }
        }
        return found;
    }

    private static void collect(Chunk chunk, BattleArenaMaps.Bounds bounds, List<BlockState> found) {
        for (BlockState state : chunk.getTileEntities()) {
            if (!bounds.contains(state.getX(), state.getY(), state.getZ())) {
                continue;
            }
            if (state instanceof Container && isLootContainer(state.getType())) {
                found.add(state);
            }
        }
    }

    private static boolean isLootContainer(Material material) {
        return material == Material.CHEST
                || material == Material.TRAPPED_CHEST
                || material == Material.BARREL;
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    public record ScanResult(boolean ok, String error, int added, String mapId, String worldName, String bounds) {
        static ScanResult error(String message) {
            return new ScanResult(false, message, 0, null, null, null);
        }
    }
}
