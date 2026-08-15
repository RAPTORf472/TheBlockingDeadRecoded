package com.hobby.blockingdead.loot;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.arena.BattleArenaMaps;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.util.Messages;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.block.data.Directional;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.BoundingBox;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class ChestSeeder {
    private static final BlockFace[] CARDINAL = {
            BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST
    };
    private static final Set<String> SPREAD_CATEGORIES = Set.of("special", "medical");
    private static final int MIN_ROOM_CELLS = 6;
    private static final int SPAWN_CLEARANCE = 3;

    private static final int CELLS_PER_TICK = 24000;
    private static final int CHUNKS_PER_TICK = 24;
    private static final long PROGRESS_MS = 1000L;

    private final BlockingDeadPlugin plugin;
    private Job job;

    public ChestSeeder(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean busy() {
        return job != null;
    }

    public boolean cancel(String reason) {
        if (job == null) {
            return false;
        }
        fail(reason);
        return true;
    }

    public enum ReplaceMode {
        NONE,
        MARKED,
        ALL
    }

    public StartResult startPopulate(Player player, String mapId, PluginConfig.SeedMode mode, int count, ReplaceMode replace) {
        return startPopulate(player, mapId, Set.of(mode), count, replace);
    }

    public StartResult startPopulate(
            Player player,
            String mapId,
            Set<PluginConfig.SeedMode> modes,
            int count,
            ReplaceMode replace
    ) {
        if (job != null) {
            return StartResult.error("A chest scan is already running. Wait or use /bd cancelseed.");
        }
        LinkedHashSet<PluginConfig.SeedMode> selected = new LinkedHashSet<>(modes);
        if (selected.isEmpty()) {
            return StartResult.error("No placement mode given.");
        }
        Context context = resolve(mapId);
        if (context.error != null) {
            return StartResult.error(context.error);
        }
        boolean scan = selected.contains(PluginConfig.SeedMode.SCAN);
        if (scan && selected.size() > 1) {
            return StartResult.error("scan cannot be combined with other modes.");
        }
        if (scan && replace == ReplaceMode.ALL) {
            return StartResult.error("scan does not remove blocks. Use a place mode with replace-all.");
        }
        count = Math.max(1, count);
        MapConfig map = plugin.configs().mapOrCreate(mapId);
        job = new Job(player.getUniqueId(), context, map, selected, count, replace);
        job.task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 0L, 1L);
        Messages.send(player, "<gray>Scanning bounds <white>" + context.mapFile.bounds().describe()
                + "</white> in <white>" + context.world.getName()
                + "</white> (" + describeModes(selected)
                + "). Use <white>/bd cancelseed</white> to stop.</gray>");
        tick();
        return StartResult.started();
    }

    public StartResult startScan(Player player, String mapId, boolean replaceAuto) {
        return startPopulate(player, mapId, PluginConfig.SeedMode.SCAN, 1,
                replaceAuto ? ReplaceMode.MARKED : ReplaceMode.NONE);
    }

    public WipePreview preview(String mapId, ReplaceMode replace) {
        if (job != null) {
            return WipePreview.error("A chest scan is already running. Wait or use /bd cancelseed.");
        }
        Context context = resolve(mapId);
        if (context.error != null) {
            return WipePreview.error(context.error);
        }
        MapConfig map = plugin.configs().map(mapId);
        int markers = 0;
        int blocks = 0;
        if (replace == ReplaceMode.MARKED) {
            if (map != null) {
                for (MapConfig.ChestMarker marker : map.chests()) {
                    markers++;
                    if (ChestScanner.isLootContainer(context.world.getBlockAt(marker.x(), marker.y(), marker.z()).getType())) {
                        blocks++;
                    }
                }
            }
        } else if (replace == ReplaceMode.ALL) {
            markers = map == null ? 0 : map.chests().size();
            blocks = new ChestScanner(plugin).findLootContainers(context.world, context.mapFile.bounds()).size();
        }
        return new WipePreview(true, null, markers, blocks, context.mapFile.name(),
                context.world.getName(), context.mapFile.bounds().describe());
    }

    public Result clear(String mapId, boolean removeBlocks) {
        if (job != null) {
            return Result.error("A chest scan is already running. Wait or use /bd cancelseed.");
        }
        Context context = resolve(mapId);
        if (context.error != null) {
            return Result.error(context.error);
        }
        MapConfig map = plugin.configs().map(mapId);
        if (map == null || map.chests().isEmpty()) {
            return new Result(true, null, 0, 0, mapId, context.world.getName(),
                    context.mapFile.bounds().describe(), null, 0);
        }
        PluginConfig.ChestSeed seed = plugin.configs().plugin().seed();
        int removed = clearAutos(context.world, map, context.mapFile.bounds(), seed.keepManual(), removeBlocks, false);
        plugin.configs().saveArenas();
        return new Result(true, null, removed, 0, map.id(), context.world.getName(),
                context.mapFile.bounds().describe(), null, removed);
    }

    private Context resolve(String mapId) {
        BattleArenaMaps.MapFile baMap = new BattleArenaMaps(plugin).find(mapId).orElse(null);
        if (baMap == null) {
            return Context.error("No BattleArena map file for '" + mapId
                    + "'. Expected plugins/BattleArena/maps/blockingdead/" + mapId + ".yml with world and bounds.");
        }
        World world = plugin.getServer().getWorld(baMap.world());
        if (world == null) {
            return Context.error("BattleArena world '" + baMap.world() + "' for map '" + mapId + "' is not loaded.");
        }
        if (plugin.getGameManager().isWorldInUse(world)) {
            return Context.error("Cannot edit chests while a match is using world '" + world.getName() + "'.");
        }
        return new Context(null, baMap, world);
    }

    private int clearAutos(
            World world,
            MapConfig map,
            BattleArenaMaps.Bounds bounds,
            boolean keepManual,
            boolean removeBlocks,
            boolean stripUnmarked
    ) {
        List<MapConfig.ChestMarker> keep = new ArrayList<>();
        List<MapConfig.ChestMarker> drop = new ArrayList<>();
        for (MapConfig.ChestMarker marker : map.chests()) {
            if (keepManual && !marker.auto()) {
                keep.add(marker);
            } else {
                drop.add(marker);
            }
        }
        int removed = 0;
        if (removeBlocks) {
            for (MapConfig.ChestMarker marker : drop) {
                Block block = world.getBlockAt(marker.x(), marker.y(), marker.z());
                if (ChestScanner.isLootContainer(block.getType())) {
                    block.setType(Material.AIR, false);
                    removed++;
                }
            }
        }
        if (stripUnmarked) {
            Set<String> manuals = new HashSet<>();
            for (MapConfig.ChestMarker marker : keep) {
                manuals.add(key(marker.x(), marker.y(), marker.z()));
            }
            for (org.bukkit.block.BlockState state : new ChestScanner(plugin).findLootContainers(world, bounds)) {
                if (manuals.contains(key(state.getX(), state.getY(), state.getZ()))) {
                    continue;
                }
                world.getBlockAt(state.getX(), state.getY(), state.getZ()).setType(Material.AIR, false);
                removed++;
            }
        }
        map.chests().clear();
        map.chests().addAll(keep);
        return removed;
    }

    private void tick() {
        Job current = job;
        if (current == null) {
            return;
        }
        World world = current.context.world;
        if (plugin.getServer().getWorld(world.getUID()) == null) {
            fail("World unloaded.");
            return;
        }
        if (plugin.getGameManager().isWorldInUse(world)) {
            fail("A match started in this world.");
            return;
        }
        switch (current.phase) {
            case WIPE_TILES -> tickWipeTiles(current);
            case SCAN_TILES -> tickScanTiles(current);
            case SCAN_BLOCKS -> tickScanBlocks(current);
        }
    }

    private void tickWipeTiles(Job current) {
        int processed = 0;
        while (current.chunkIndex < current.chunks.size() && processed < CHUNKS_PER_TICK) {
            ChunkPos pos = current.chunks.get(current.chunkIndex++);
            Chunk chunk = current.context.world.getChunkAt(pos.x, pos.z);
            BattleArenaMaps.Bounds bounds = current.context.mapFile.bounds();
            for (BlockState state : chunk.getTileEntities()) {
                if (!bounds.contains(state.getX(), state.getY(), state.getZ())) {
                    continue;
                }
                if (state instanceof Container && ChestScanner.isLootContainer(state.getType())) {
                    current.context.world.getBlockAt(state.getX(), state.getY(), state.getZ()).setType(Material.AIR, false);
                    current.removed++;
                }
            }
            processed++;
        }
        progress(current, "Clearing containers " + current.chunkIndex + "/" + current.chunks.size() + " chunks");
        if (current.chunkIndex >= current.chunks.size()) {
            current.chunkIndex = 0;
            current.phase = Phase.SCAN_BLOCKS;
        }
    }

    private void tickScanTiles(Job current) {
        int processed = 0;
        BattleArenaMaps.Bounds bounds = current.context.mapFile.bounds();
        while (current.chunkIndex < current.chunks.size() && processed < CHUNKS_PER_TICK) {
            ChunkPos pos = current.chunks.get(current.chunkIndex++);
            Chunk chunk = current.context.world.getChunkAt(pos.x, pos.z);
            for (BlockState state : chunk.getTileEntities()) {
                if (!bounds.contains(state.getX(), state.getY(), state.getZ())) {
                    continue;
                }
                if (!(state instanceof Container) || !ChestScanner.isLootContainer(state.getType())) {
                    continue;
                }
                String id = key(state.getX(), state.getY(), state.getZ());
                if (!current.reserved.add(id)) {
                    continue;
                }
                current.map.chests().add(new MapConfig.ChestMarker(
                        state.getX(), state.getY(), state.getZ(),
                        plugin.configs().loot().rollAutoCategory(), true));
                current.added++;
            }
            processed++;
        }
        progress(current, "Indexing chests " + current.chunkIndex + "/" + current.chunks.size() + " chunks");
        if (current.chunkIndex >= current.chunks.size()) {
            finishScan(current);
        }
    }

    private void tickScanBlocks(Job current) {
        World world = current.context.world;
        BattleArenaMaps.Bounds bounds = current.context.mapFile.bounds();
        int height = Math.max(1, current.maxY - current.minY + 1);
        int columns = Math.max(4, CELLS_PER_TICK / height);
        int processed = 0;
        while (processed < columns && current.x <= current.maxX) {
            world.getChunkAt(current.x >> 4, current.z >> 4);
            for (int y = current.minY; y <= current.maxY; y++) {
                if (current.reserved.contains(key(current.x, y, current.z))) {
                    continue;
                }
                Candidate candidate = inspect(world, current.x, y, current.z, current.seed.indoorCeiling());
                if (candidate == null || blockedBySetup(current.map, world, candidate)) {
                    continue;
                }
                Candidate tagged = firstMatch(current.modes, candidate, bounds, current.seed);
                if (tagged != null) {
                    current.candidates.add(tagged);
                }
            }
            processed++;
            current.columnsDone++;
            current.z++;
            if (current.z > current.maxZ) {
                current.z = current.minZ;
                current.x++;
            }
        }
        int percent = current.columnsTotal == 0 ? 100 : (int) (current.columnsDone * 100L / current.columnsTotal);
        progress(current, "Scanning " + percent + "% (" + current.columnsDone + "/" + current.columnsTotal + " columns)");
        if (current.x > current.maxX) {
            finishPopulate(current);
        }
    }

    private void finishPopulate(Job current) {
        List<Candidate> chosen = pick(current.candidates, current.modes, current.count, current.seed, current.map);
        int placed = 0;
        Set<String> occupied = occupiedKeys(current.map);
        Set<Placed> rares = new HashSet<>();
        for (Candidate candidate : chosen) {
            if (occupied.contains(key(candidate.x, candidate.y, candidate.z))
                    || wouldDouble(current.context.world, candidate.x, candidate.y, candidate.z, occupied)) {
                continue;
            }
            String category = categoryFor(candidate, current.seed, rares);
            if (!placeChest(current.context.world, candidate)) {
                continue;
            }
            current.map.chests().add(new MapConfig.ChestMarker(candidate.x, candidate.y, candidate.z, category, true));
            occupied.add(key(candidate.x, candidate.y, candidate.z));
            if (SPREAD_CATEGORIES.contains(category)) {
                rares.add(new Placed(candidate.x, candidate.y, candidate.z, category));
            }
            placed++;
        }
        plugin.configs().saveArenas();
        plugin.getLogger().info("Seeded " + placed + "/" + current.count + " chests on " + current.context.mapFile.name()
                + " mode=" + describeModes(current.modes)
                + " replace=" + current.replace.name().toLowerCase()
                + " removed=" + current.removed
                + " candidates=" + current.candidates.size()
                + " bounds=" + current.context.mapFile.bounds().describe());
        String wipe = switch (current.replace) {
            case ALL -> " Removed <white>" + current.removed + "</white> chests in bounds.";
            case MARKED -> " Removed <white>" + current.removed + "</white> marked chests.";
            case NONE -> " Existing chests were left in place.";
        };
        current.tell("<green>Placed <white>" + placed + "</white> / <white>" + current.count
                + "</white> chests on <white>" + current.context.mapFile.name() + "</white> using <white>"
                + describeModes(current.modes) + "</white>." + wipe + "</green>");
        current.tell("<gray>" + current.candidates.size() + " candidate spots in bounds "
                + current.context.mapFile.bounds().describe() + " (" + current.context.world.getName() + ").</gray>");
        stopJob();
    }

    private void finishScan(Job current) {
        plugin.configs().saveArenas();
        current.tell("<green>Registered <white>" + current.added + "</white> auto chests on map <white>"
                + current.context.mapFile.name() + "</white>"
                + (current.replace == ReplaceMode.MARKED ? " (re-indexed auto entries)" : "")
                + ". Existing blocks were not removed.</green>");
        current.tell("<gray>Scanned BattleArena bounds " + current.context.mapFile.bounds().describe()
                + " in world " + current.context.world.getName() + ".</gray>");
        stopJob();
    }

    private void progress(Job current, String status) {
        long now = System.currentTimeMillis();
        if (now - current.lastProgress < PROGRESS_MS) {
            return;
        }
        current.lastProgress = now;
        current.tell("<gray>" + status + "</gray>");
    }

    private void fail(String reason) {
        Job current = job;
        if (current == null) {
            return;
        }
        current.tell("<red>" + reason + "</red>");
        stopJob();
    }

    private void stopJob() {
        Job current = job;
        job = null;
        if (current != null && current.task != null) {
            current.task.cancel();
        }
    }

    private List<ChunkPos> chunksOf(BattleArenaMaps.Bounds bounds) {
        List<ChunkPos> chunks = new ArrayList<>();
        int minChunkX = bounds.minX() >> 4;
        int maxChunkX = bounds.maxX() >> 4;
        int minChunkZ = bounds.minZ() >> 4;
        int maxChunkZ = bounds.maxZ() >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                chunks.add(new ChunkPos(chunkX, chunkZ));
            }
        }
        return chunks;
    }

    private Candidate inspect(World world, int x, int y, int z, int indoorCeiling) {
        Block block = world.getBlockAt(x, y, z);
        if (!block.getType().isAir()) {
            return null;
        }
        if (!world.getBlockAt(x, y + 1, z).isPassable()) {
            return null;
        }
        if (!isFloor(world.getBlockAt(x, y - 1, z))) {
            return null;
        }
        boolean indoor = hasCeiling(world, x, y, z, indoorCeiling);
        boolean north = isWall(world.getBlockAt(x, y, z - 1));
        boolean south = isWall(world.getBlockAt(x, y, z + 1));
        boolean west = isWall(world.getBlockAt(x - 1, y, z));
        boolean east = isWall(world.getBlockAt(x + 1, y, z));
        BlockFace facing = facing(world, x, y, z, north, south, west, east);
        if (facing == null) {
            return null;
        }
        boolean wall = north || south || west || east;
        boolean corner = (north && east) || (north && west) || (south && east) || (south && west);
        boolean hallway = (north && south && !east && !west) || (east && west && !north && !south);
        boolean facade = !indoor && isFacade(world, x, y, z, indoorCeiling, north, south, west, east);
        return new Candidate(x, y, z, facing, wall, corner, hallway, indoor, facade, null);
    }

    private boolean matches(PluginConfig.SeedMode mode, Candidate candidate, BattleArenaMaps.Bounds bounds, int spacing) {
        return switch (mode) {
            case WALLS -> candidate.indoor && candidate.wall && !candidate.hallway;
            case CORNERS -> candidate.indoor && candidate.corner;
            case ROOMS -> candidate.indoor && !candidate.hallway;
            case SCATTER -> candidate.indoor;
            case GRID -> candidate.indoor
                    && (Math.floorMod(candidate.x - bounds.minX(), spacing) == 0)
                    && (Math.floorMod(candidate.z - bounds.minZ(), spacing) == 0);
            case OUTDOOR -> !candidate.indoor;
            case FACADE -> candidate.facade;
            case SCAN -> false;
        };
    }

    private Candidate firstMatch(
            Set<PluginConfig.SeedMode> modes,
            Candidate candidate,
            BattleArenaMaps.Bounds bounds,
            PluginConfig.ChestSeed seed
    ) {
        for (PluginConfig.SeedMode mode : modes) {
            if (matches(mode, candidate, bounds, seed.distanceFor(mode))) {
                return candidate.withMode(mode);
            }
        }
        return null;
    }

    public static String describeModes(Set<PluginConfig.SeedMode> modes) {
        StringBuilder out = new StringBuilder();
        for (PluginConfig.SeedMode mode : modes) {
            if (out.length() > 0) {
                out.append('+');
            }
            out.append(mode.name().toLowerCase(Locale.ROOT));
        }
        return out.toString();
    }

    private List<Candidate> pick(
            List<Candidate> candidates,
            Set<PluginConfig.SeedMode> modes,
            int count,
            PluginConfig.ChestSeed seed,
            MapConfig map
    ) {
        if (candidates.isEmpty() || count <= 0) {
            return List.of();
        }
        if (modes.size() == 1 && modes.contains(PluginConfig.SeedMode.ROOMS)) {
            return pickRooms(candidates, count, seed, map);
        }
        if (modes.size() == 1 && modes.contains(PluginConfig.SeedMode.GRID)) {
            return thin(candidates, count);
        }
        List<Candidate> shuffled = new ArrayList<>(candidates);
        Collections.shuffle(shuffled, ThreadLocalRandom.current());
        return greedy(shuffled, count, seed, occupiedKeys(map));
    }

    private List<Candidate> pickRooms(List<Candidate> candidates, int count, PluginConfig.ChestSeed seed, MapConfig map) {
        List<List<Candidate>> rooms = roomsOf(candidates);
        rooms.sort((a, b) -> Integer.compare(b.size(), a.size()));
        List<Candidate> chosen = new ArrayList<>();
        Set<String> occupied = occupiedKeys(map);
        int remaining = count;
        for (int pass = 0; pass < seed.perRoom() && remaining > 0; pass++) {
            for (List<Candidate> room : rooms) {
                if (remaining <= 0) {
                    break;
                }
                List<Candidate> shuffled = new ArrayList<>(room);
                Collections.shuffle(shuffled, ThreadLocalRandom.current());
                List<Candidate> one = greedy(shuffled, 1, seed, occupied);
                if (one.isEmpty()) {
                    continue;
                }
                Candidate placed = one.get(0);
                chosen.add(placed);
                occupied.add(key(placed.x, placed.y, placed.z));
                remaining--;
            }
        }
        return chosen;
    }

    private List<List<Candidate>> roomsOf(List<Candidate> candidates) {
        java.util.Map<String, Candidate> byKey = new java.util.HashMap<>();
        for (Candidate candidate : candidates) {
            if (!candidate.hallway) {
                byKey.put(key(candidate.x, candidate.y, candidate.z), candidate);
            }
        }
        Set<String> seen = new HashSet<>();
        List<List<Candidate>> rooms = new ArrayList<>();
        for (Candidate start : byKey.values()) {
            String startKey = key(start.x, start.y, start.z);
            if (!seen.add(startKey)) {
                continue;
            }
            List<Candidate> room = new ArrayList<>();
            ArrayDeque<Candidate> queue = new ArrayDeque<>();
            queue.add(start);
            while (!queue.isEmpty()) {
                Candidate current = queue.removeFirst();
                room.add(current);
                for (BlockFace face : CARDINAL) {
                    String nextKey = key(current.x + face.getModX(), current.y, current.z + face.getModZ());
                    if (!seen.add(nextKey)) {
                        continue;
                    }
                    Candidate next = byKey.get(nextKey);
                    if (next != null) {
                        queue.add(next);
                    }
                }
            }
            if (room.size() >= MIN_ROOM_CELLS) {
                rooms.add(room);
            }
        }
        return rooms;
    }

    private List<Candidate> greedy(
            List<Candidate> ordered,
            int count,
            PluginConfig.ChestSeed seed,
            Set<String> occupied
    ) {
        List<Candidate> chosen = new ArrayList<>();
        for (Candidate candidate : ordered) {
            if (chosen.size() >= count) {
                break;
            }
            if (occupied.contains(key(candidate.x, candidate.y, candidate.z))) {
                continue;
            }
            int distance = seed.distanceFor(candidate.mode());
            int minSq = distance * distance;
            if (tooClose(candidate, chosen, occupied, minSq)) {
                continue;
            }
            chosen.add(candidate);
        }
        return chosen;
    }

    private static List<Candidate> thin(List<Candidate> candidates, int count) {
        if (candidates.size() <= count) {
            return candidates;
        }
        List<Candidate> thinned = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            thinned.add(candidates.get(i * candidates.size() / count));
        }
        return thinned;
    }

    private boolean tooClose(Candidate candidate, List<Candidate> chosen, Set<String> occupied, int minSq) {
        for (Candidate other : chosen) {
            if (candidate.mode() != null && other.mode() != null && candidate.mode() != other.mode()) {
                continue;
            }
            if (distanceSq(candidate.x, candidate.y, candidate.z, other.x, other.y, other.z) < minSq) {
                return true;
            }
        }
        for (String key : occupied) {
            int[] xyz = parseKey(key);
            if (xyz != null && distanceSq(candidate.x, candidate.y, candidate.z, xyz[0], xyz[1], xyz[2]) < minSq) {
                return true;
            }
        }
        return false;
    }

    private String categoryFor(Candidate candidate, PluginConfig.ChestSeed seed, Set<Placed> rares) {
        String category = plugin.configs().loot().rollAutoCategory();
        if (seed.categories() != PluginConfig.CategoryMode.SPREAD) {
            return category;
        }
        int minSq = seed.distanceFor(candidate.mode()) * seed.distanceFor(candidate.mode());
        for (int attempt = 0; attempt < 8; attempt++) {
            if (!SPREAD_CATEGORIES.contains(category) || !nearRare(candidate, rares, minSq)) {
                return category;
            }
            category = plugin.configs().loot().rollAutoCategory();
        }
        return SPREAD_CATEGORIES.contains(category) && nearRare(candidate, rares, minSq) ? "generic" : category;
    }

    private static boolean nearRare(Candidate candidate, Set<Placed> rares, int minSq) {
        for (Placed rare : rares) {
            if (distanceSq(candidate.x, candidate.y, candidate.z, rare.x, rare.y, rare.z) < minSq) {
                return true;
            }
        }
        return false;
    }

    private boolean placeChest(World world, Candidate candidate) {
        Block block = world.getBlockAt(candidate.x, candidate.y, candidate.z);
        if (!block.getType().isAir()) {
            return false;
        }
        block.setType(Material.CHEST, false);
        if (block.getBlockData() instanceof Directional directional) {
            directional.setFacing(candidate.facing);
            block.setBlockData(directional, false);
        }
        return ChestScanner.isLootContainer(block.getType());
    }

    private boolean blockedBySetup(MapConfig map, World world, Candidate candidate) {
        Location location = new Location(world, candidate.x + 0.5, candidate.y, candidate.z + 0.5);
        for (MapConfig.ExtractionZoneConfig zone : map.extractionZones().values()) {
            if (zone.contains(location)) {
                return true;
            }
        }
        int clearSq = SPAWN_CLEARANCE * SPAWN_CLEARANCE;
        for (MapConfig.ConfiguredLocation spawn : map.playerSpawns()) {
            int sx = (int) Math.floor(spawn.x());
            int sy = (int) Math.floor(spawn.y());
            int sz = (int) Math.floor(spawn.z());
            if (distanceSq(candidate.x, candidate.y, candidate.z, sx, sy, sz) <= clearSq) {
                return true;
            }
        }
        return wouldDouble(world, candidate.x, candidate.y, candidate.z, Set.of());
    }

    private static boolean wouldDouble(World world, int x, int y, int z, Set<String> occupied) {
        for (BlockFace face : CARDINAL) {
            int nx = x + face.getModX();
            int nz = z + face.getModZ();
            if (occupied.contains(key(nx, y, nz))) {
                return true;
            }
            Material type = world.getBlockAt(nx, y, nz).getType();
            if (type == Material.CHEST || type == Material.TRAPPED_CHEST) {
                return true;
            }
        }
        return false;
    }

    private static BlockFace facing(World world, int x, int y, int z,
                                    boolean north, boolean south, boolean west, boolean east) {
        if (!south && isOpenFront(world, x, y, z + 1)) {
            return BlockFace.SOUTH;
        }
        if (!north && isOpenFront(world, x, y, z - 1)) {
            return BlockFace.NORTH;
        }
        if (!east && isOpenFront(world, x + 1, y, z)) {
            return BlockFace.EAST;
        }
        if (!west && isOpenFront(world, x - 1, y, z)) {
            return BlockFace.WEST;
        }
        if (!south) {
            return BlockFace.SOUTH;
        }
        if (!north) {
            return BlockFace.NORTH;
        }
        if (!east) {
            return BlockFace.EAST;
        }
        if (!west) {
            return BlockFace.WEST;
        }
        return null;
    }

    private static boolean isFacade(
            World world,
            int x,
            int y,
            int z,
            int indoorCeiling,
            boolean north,
            boolean south,
            boolean west,
            boolean east
    ) {
        if (north && hasCeiling(world, x, y, z - 2, indoorCeiling)) {
            return true;
        }
        if (south && hasCeiling(world, x, y, z + 2, indoorCeiling)) {
            return true;
        }
        if (west && hasCeiling(world, x - 2, y, z, indoorCeiling)) {
            return true;
        }
        return east && hasCeiling(world, x + 2, y, z, indoorCeiling);
    }

    private static boolean isOpenFront(World world, int x, int y, int z) {
        Block feet = world.getBlockAt(x, y, z);
        Block head = world.getBlockAt(x, y + 1, z);
        return feet.isPassable() && head.isPassable();
    }

    private static boolean hasCeiling(World world, int x, int y, int z, int maxUp) {
        for (int i = 1; i <= maxUp; i++) {
            Block above = world.getBlockAt(x, y + i, z);
            if (isWall(above) || (above.getType().isSolid() && !above.isPassable())) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFloor(Block block) {
        Material type = block.getType();
        if (!type.isSolid() || !isFullBlock(block) || ChestScanner.isLootContainer(type)) {
            return false;
        }
        return !Tag.LEAVES.isTagged(type);
    }

    private static boolean isWall(Block block) {
        Material type = block.getType();
        if (!type.isSolid() || block.isPassable() || !isFullBlock(block)
                || ChestScanner.isLootContainer(type)) {
            return false;
        }
        return !Tag.LEAVES.isTagged(type);
    }

    private static boolean isFullBlock(Block block) {
        var boxes = block.getCollisionShape().getBoundingBoxes();
        if (boxes.size() != 1) {
            return false;
        }
        BoundingBox box = boxes.iterator().next();
        return box.getWidthX() > 0.99 && box.getHeight() > 0.99 && box.getWidthZ() > 0.99;
    }

    private static Set<String> occupiedKeys(MapConfig map) {
        Set<String> occupied = new HashSet<>();
        for (MapConfig.ChestMarker marker : map.chests()) {
            occupied.add(key(marker.x(), marker.y(), marker.z()));
        }
        return occupied;
    }

    private static int distanceSq(int x1, int y1, int z1, int x2, int y2, int z2) {
        int dx = x1 - x2;
        int dy = y1 - y2;
        int dz = z1 - z2;
        return dx * dx + dy * dy + dz * dz;
    }

    private static String key(int x, int y, int z) {
        return x + "," + y + "," + z;
    }

    private static int[] parseKey(String value) {
        String[] parts = value.split(",");
        if (parts.length != 3) {
            return null;
        }
        try {
            return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1]), Integer.parseInt(parts[2])};
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private enum Phase {
        WIPE_TILES,
        SCAN_TILES,
        SCAN_BLOCKS
    }

    private record ChunkPos(int x, int z) {
    }

    private final class Job {
        final UUID playerId;
        final Context context;
        final MapConfig map;
        final Set<PluginConfig.SeedMode> modes;
        final int count;
        final ReplaceMode replace;
        final PluginConfig.ChestSeed seed;
        final List<Candidate> candidates = new ArrayList<>();
        final Set<String> reserved;
        final List<ChunkPos> chunks;
        final int minX;
        final int maxX;
        final int minY;
        final int maxY;
        final int minZ;
        final int maxZ;
        final int columnsTotal;
        Phase phase;
        BukkitTask task;
        int x;
        int z;
        int columnsDone;
        int chunkIndex;
        int removed;
        int added;
        long lastProgress;

        Job(
                UUID playerId,
                Context context,
                MapConfig map,
                Set<PluginConfig.SeedMode> modes,
                int count,
                ReplaceMode replace
        ) {
            this.playerId = playerId;
            this.context = context;
            this.map = map;
            this.modes = Collections.unmodifiableSet(new LinkedHashSet<>(modes));
            this.count = count;
            this.replace = replace;
            this.seed = plugin.configs().plugin().seed();
            BattleArenaMaps.Bounds bounds = context.mapFile.bounds();
            this.minX = bounds.minX();
            this.maxX = bounds.maxX();
            this.minY = Math.max(bounds.minY(), context.world.getMinHeight() + 1);
            this.maxY = Math.min(bounds.maxY(), context.world.getMaxHeight() - 3);
            this.minZ = bounds.minZ();
            this.maxZ = bounds.maxZ();
            this.x = minX;
            this.z = minZ;
            this.columnsTotal = Math.max(1, (maxX - minX + 1) * (maxZ - minZ + 1));
            this.chunks = chunksOf(bounds);
            boolean scan = this.modes.contains(PluginConfig.SeedMode.SCAN);
            if (scan) {
                if (replace == ReplaceMode.MARKED) {
                    map.chests().removeIf(MapConfig.ChestMarker::auto);
                }
                this.reserved = occupiedKeys(map);
                this.phase = Phase.SCAN_TILES;
            } else if (replace == ReplaceMode.ALL) {
                this.removed = clearAutos(context.world, map, bounds, false, false, false);
                this.reserved = occupiedKeys(map);
                this.phase = Phase.WIPE_TILES;
            } else if (replace == ReplaceMode.MARKED) {
                this.removed = clearAutos(context.world, map, bounds, false, true, false);
                this.reserved = occupiedKeys(map);
                this.phase = Phase.SCAN_BLOCKS;
            } else {
                this.reserved = occupiedKeys(map);
                this.phase = Phase.SCAN_BLOCKS;
            }
        }

        void tell(String miniMessage) {
            Player player = plugin.getServer().getPlayer(playerId);
            if (player != null) {
                Messages.send(player, miniMessage);
            }
        }
    }

    private record Candidate(
            int x,
            int y,
            int z,
            BlockFace facing,
            boolean wall,
            boolean corner,
            boolean hallway,
            boolean indoor,
            boolean facade,
            PluginConfig.SeedMode mode
    ) {
        Candidate withMode(PluginConfig.SeedMode mode) {
            return new Candidate(x, y, z, facing, wall, corner, hallway, indoor, facade, mode);
        }
    }

    private record Placed(int x, int y, int z, String category) {
    }

    private record Context(String error, BattleArenaMaps.MapFile mapFile, World world) {
        static Context error(String message) {
            return new Context(message, null, null);
        }
    }

    public record WipePreview(
            boolean ok,
            String error,
            int markers,
            int blocks,
            String mapId,
            String worldName,
            String bounds
    ) {
        static WipePreview error(String message) {
            return new WipePreview(false, message, 0, 0, null, null, null);
        }
    }

    public record Result(
            boolean ok,
            String error,
            int placed,
            int candidates,
            String mapId,
            String worldName,
            String bounds,
            PluginConfig.SeedMode mode,
            int removed
    ) {
        static Result error(String message) {
            return new Result(false, message, 0, 0, null, null, null, null, 0);
        }
    }

    public record StartResult(boolean ok, String error) {
        static StartResult error(String message) {
            return new StartResult(false, message);
        }

        static StartResult started() {
            return new StartResult(true, null);
        }
    }
}
