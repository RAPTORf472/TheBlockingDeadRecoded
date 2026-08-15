package com.hobby.blockingdead.zombie;

import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.ZombieConfig;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class SpawnValidator {
    static final int MAX_VERTICAL = 6;

    public boolean isValid(MatchSession session, Location location, Collection<Player> alivePlayers, boolean hunter) {
        return rejectReason(session, location, alivePlayers, hunter) == null;
    }

    public String rejectReason(MatchSession session, Location location, Collection<Player> alivePlayers, boolean hunter) {
        ZombieConfig config = sessionConfig(session);
        World matchWorld = session.world();
        if (matchWorld == null || location.getWorld() == null
                || !location.getWorld().getUID().equals(matchWorld.getUID())) {
            return "wrong-world";
        }
        if (location.getBlockY() <= matchWorld.getMinHeight() + 1
                || location.getBlockY() >= matchWorld.getMaxHeight() - 2) {
            return "void-or-ceiling";
        }
        int chunkX = location.getBlockX() >> 4;
        int chunkZ = location.getBlockZ() >> 4;
        matchWorld.getChunkAt(chunkX, chunkZ);
        if (config.requireSolidGround() && !solidGround(location)) {
            return "no-solid-ground";
        }
        if (!enoughAir(location, config.minAirHeight())) {
            return "no-air";
        }
        if (!hunter && session.state() == GameState.LAST_STAND && session.extractionZone() != null
                && session.extractionZone().contains(location)) {
            return "inside-extract";
        }
        if (alivePlayers.isEmpty()) {
            return "no-alive-players";
        }
        return distanceReason(location, alivePlayers, config.minDistance(), config.maxDistance(), true);
    }

    public String wanderRejectReason(MatchSession session, Location location, Collection<Player> alivePlayers) {
        ZombieConfig config = sessionConfig(session);
        World matchWorld = session.world();
        if (matchWorld == null || location.getWorld() == null
                || !location.getWorld().getUID().equals(matchWorld.getUID())) {
            return "wrong-world";
        }
        if (location.getBlockY() <= matchWorld.getMinHeight() + 1
                || location.getBlockY() >= matchWorld.getMaxHeight() - 2) {
            return "void-or-ceiling";
        }
        if (config.requireSolidGround() && !solidGround(location)) {
            return "no-solid-ground";
        }
        if (!enoughAir(location, config.minAirHeight())) {
            return "no-air";
        }
        if (session.state() == GameState.LAST_STAND && session.extractionZone() != null
                && session.extractionZone().contains(location)) {
            return "inside-extract";
        }
        if (alivePlayers.isEmpty()) {
            return "no-alive-players";
        }
        return distanceReason(location, alivePlayers, config.wanderMinDistance(), Double.MAX_VALUE, false);
    }

    public Location wanderOnMap(MatchSession session, List<Player> alive) {
        World world = session.world();
        if (world == null || alive.isEmpty()) {
            return null;
        }
        org.bukkit.Chunk[] chunks = world.getLoadedChunks();
        if (chunks.length == 0) {
            return null;
        }
        org.bukkit.Chunk chunk = chunks[ThreadLocalRandom.current().nextInt(chunks.length)];
        int x = (chunk.getX() << 4) + ThreadLocalRandom.current().nextInt(16);
        int z = (chunk.getZ() << 4) + ThreadLocalRandom.current().nextInt(16);
        int anchorY = alive.get(ThreadLocalRandom.current().nextInt(alive.size())).getLocation().getBlockY();
        Location floor = findFloor(world, x, z, anchorY);
        if (floor == null || wanderRejectReason(session, floor, alive) != null) {
            return null;
        }
        return floor;
    }

    private String distanceReason(
            Location location,
            Collection<Player> alivePlayers,
            double min,
            double max,
            boolean sameFloor
    ) {
        double nearest = Double.MAX_VALUE;
        for (Player player : alivePlayers) {
            if (!player.getWorld().getUID().equals(location.getWorld().getUID())) {
                continue;
            }
            if (sameFloor && Math.abs(player.getLocation().getY() - location.getY()) > MAX_VERTICAL) {
                continue;
            }
            double dx = player.getLocation().getX() - location.getX();
            double dz = player.getLocation().getZ() - location.getZ();
            nearest = Math.min(nearest, Math.hypot(dx, dz));
        }
        if (nearest == Double.MAX_VALUE) {
            return sameFloor ? "no-player-same-floor" : "no-player-same-world";
        }
        if (nearest < min) {
            return "too-close:" + (int) nearest;
        }
        if (nearest > max) {
            return "too-far:" + (int) nearest;
        }
        return null;
    }

    public Location nearbyOnFloor(Player player, double min, double max) {
        World world = player.getWorld();
        double angle = ThreadLocalRandom.current().nextDouble() * Math.PI * 2;
        double distance = min + ThreadLocalRandom.current().nextDouble() * (max - min);
        Location origin = player.getLocation();
        int x = origin.getBlockX() + (int) Math.round(Math.cos(angle) * distance);
        int z = origin.getBlockZ() + (int) Math.round(Math.sin(angle) * distance);
        world.getChunkAt(x >> 4, z >> 4);
        return findFloor(world, x, z, origin.getBlockY());
    }

    public Location findFloor(World world, int x, int z, int anchorY) {
        for (int delta = 0; delta <= MAX_VERTICAL; delta++) {
            if (delta == 0) {
                Location same = tryFloor(world, x, anchorY, z);
                if (same != null) {
                    return same;
                }
                continue;
            }
            Location down = tryFloor(world, x, anchorY - delta, z);
            if (down != null) {
                return down;
            }
            Location up = tryFloor(world, x, anchorY + delta, z);
            if (up != null) {
                return up;
            }
        }
        return null;
    }

    private Location tryFloor(World world, int x, int feetY, int z) {
        if (feetY <= world.getMinHeight() + 1 || feetY >= world.getMaxHeight() - 2) {
            return null;
        }
        Location feet = new Location(world, x + 0.5, feetY, z + 0.5);
        if (!solidGround(feet) || !enoughAir(feet, 2)) {
            return null;
        }
        return feet;
    }

    private boolean solidGround(Location location) {
        Block below = location.clone().subtract(0, 1, 0).getBlock();
        return below.getType().isSolid();
    }

    private boolean enoughAir(Location location, int height) {
        for (int i = 0; i < height; i++) {
            if (!location.clone().add(0, i, 0).getBlock().isPassable()) {
                return false;
            }
        }
        return true;
    }

    private ZombieConfig sessionConfig(MatchSession session) {
        return com.hobby.blockingdead.BlockingDeadPlugin.get().configs().zombies();
    }

    public List<MapConfig.ZombieSpawnConfig> points(MatchSession session) {
        return session.map().zombieSpawns();
    }
}
