package com.hobby.blockingdead.zombie;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.ZombieConfig;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.player.PlayerStatus;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Zombie;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class ZombieManager {
    private final BlockingDeadPlugin plugin;
    private final SpawnValidator validator = new SpawnValidator();
    private long nextSkipLog;
    private volatile UUID pendingSpawn;
    private volatile String lastCancelNote;

    public ZombieManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void maintainPopulation(MatchSession session) {
        if (!session.prepared() || session.world() == null) {
            logSkip("not-prepared world=" + (session.world() == null ? "none" : session.world().getName()));
            return;
        }
        if (!session.zombiesActive()) {
            logSkip("phase=" + session.state() + " elapsed=" + session.elapsedSeconds() + "s");
            return;
        }
        pruneDead(session);
        int current = session.trackedZombies().size();
        int target = plugin.difficulty().targetPopulation(session);
        if (current >= target) {
            if (target <= 0) {
                logSkip("target-population=" + target + " (curve empty or zero; check zombies.yml)");
            }
            return;
        }
        List<Player> alive = alivePlayers(session);
        if (alive.isEmpty()) {
            logSkip("no-alive-in-match-world statuses=" + session.statuses().size()
                    + " world=" + session.world().getName());
            return;
        }
        int attempts = plugin.difficulty().spawnAttempts(session);
        int spawned = 0;
        int needed = target - current;
        int noLocation = 0;
        int spawnFailed = 0;
        for (int i = 0; i < attempts && spawned < needed; i++) {
            Location location = pickSpawn(session, alive, false);
            if (location == null) {
                noLocation++;
                continue;
            }
            if (spawn(session, location, false) != null) {
                spawned++;
            } else {
                spawnFailed++;
            }
        }
        if (spawned == 0 && needed > 0) {
            logSkip("pass spawned=0/" + needed
                    + " attempts=" + attempts
                    + " no-location=" + noLocation
                    + " spawn-failed=" + spawnFailed
                    + " alive=" + alive.size()
                    + " markers=" + session.map().zombieSpawns().size()
                    + " world=" + session.world().getName()
                    + " difficulty=" + session.world().getDifficulty());
        }
    }

    public void maintainHunters(MatchSession session) {
        if (!session.prepared() || session.world() == null
                || session.state() != com.hobby.blockingdead.game.GameState.LAST_STAND) {
            return;
        }
        ZombieConfig config = plugin.configs().zombies();
        int desired = plugin.configs().plugin().hunterZombies();
        for (UUID playerId : session.leftBehind()) {
            Player player = plugin.getServer().getPlayer(playerId);
            if (player == null || !session.isAlive(playerId) || !session.inMatchWorld(player)) {
                continue;
            }
            int hunters = countHuntersNear(session, player);
            int missing = desired - hunters;
            for (int i = 0; i < missing; i++) {
                Location location = validator.nearbyOnFloor(player, config.minDistance(), config.maxDistance());
                if (location != null && validator.isValid(session, location, List.of(player), true)) {
                    spawn(session, location, true);
                }
            }
        }
    }

    public Zombie spawn(MatchSession session, Location location, boolean hunter) {
        World world = location.getWorld();
        if (!session.prepared() || session.world() == null || world == null) {
            plugin.debug("spawn aborted: session not bound");
            return null;
        }
        if (!world.getUID().equals(session.world().getUID())
                || !plugin.getGameManager().isUsableMatchWorld(session, world)) {
            plugin.debug("spawn aborted: world " + world.getName() + " is not the live match world");
            return null;
        }
        lastCancelNote = null;
        pendingSpawn = null;
        Zombie zombie = world.spawn(location, Zombie.class, CreatureSpawnEvent.SpawnReason.CUSTOM, spawned -> {
          spawned.setAdult();
            spawned.setShouldBurnInDay(false);
            spawned.setCanPickupItems(false);
            spawned.setPersistent(true);
            spawned.setRemoveWhenFarAway(false);
            spawned.setSilent(true);
            spawned.setConversionTime(-1);
            var equipment = spawned.getEquipment();
            if (equipment != null) {
                equipment.clear();
                equipment.setHelmetDropChance(0);
                equipment.setChestplateDropChance(0);
                equipment.setLeggingsDropChance(0);
                equipment.setBootsDropChance(0);
                equipment.setItemInMainHandDropChance(0);
                equipment.setItemInOffHandDropChance(0);
            }
            spawned.getPersistentDataContainer().set(plugin.keys().session, PersistentDataType.STRING, session.id().toString());
            if (hunter) {
                spawned.getPersistentDataContainer().set(plugin.keys().hunter, PersistentDataType.BOOLEAN, true);
            }
            applyAttributes(session, spawned);
            pendingSpawn = spawned.getUniqueId();
        });
        UUID id = zombie.getUniqueId();
        pendingSpawn = id;
        if (!zombie.isValid() || zombie.isDead()) {
            plugin.debug("spawn returned invalid zombie " + id
                    + " at " + format(location)
                    + (lastCancelNote == null ? "" : " cancel=" + lastCancelNote));
            pendingSpawn = null;
            return null;
        }
        session.trackedZombies().add(id);
        plugin.debug((hunter ? "hunter" : "horde") + " spawned " + id
                + " at " + format(location)
                + " tracked=" + session.trackedZombies().size());
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Entity entity = plugin.getServer().getEntity(id);
            if (entity == null || !entity.isValid() || entity.isDead()) {
                plugin.debug("zombie vanished 1 tick later " + id
                        + (lastCancelNote == null ? "" : " cancel=" + lastCancelNote));
                session.trackedZombies().remove(id);
            }
            if (id.equals(pendingSpawn)) {
                pendingSpawn = null;
            }
        });
        return zombie;
    }

    public void noteSpawnCancelled(String note) {
        lastCancelNote = note;
    }

    public boolean isPendingOrTracked(Entity entity) {
        UUID id = entity.getUniqueId();
        if (id.equals(pendingSpawn)) {
            return true;
        }
        String tag = entity.getPersistentDataContainer().get(plugin.keys().session, PersistentDataType.STRING);
        if (tag == null) {
            return false;
        }
        try {
            MatchSession session = plugin.getGameManager().sessionById(UUID.fromString(tag));
            return session != null && session.trackedZombies().contains(id);
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    public void cleanup(MatchSession session) {
        String sessionId = session.id().toString();
        for (UUID id : List.copyOf(session.trackedZombies())) {
            Entity entity = plugin.getServer().getEntity(id);
            if (entity != null) {
                entity.remove();
            }
        }
        for (World world : plugin.getServer().getWorlds()) {
            for (Zombie zombie : world.getEntitiesByClass(Zombie.class)) {
                String tag = zombie.getPersistentDataContainer().get(plugin.keys().session, PersistentDataType.STRING);
                if (sessionId.equals(tag)) {
                    zombie.remove();
                }
            }
        }
        session.trackedZombies().clear();
    }

    public void tickSounds(MatchSession session) {
        if (!session.prepared() || session.world() == null) {
            return;
        }
        float pitch = plugin.configs().zombies().soundPitch();
        for (UUID id : session.trackedZombies()) {
            Entity entity = plugin.getServer().getEntity(id);
            if (!(entity instanceof Zombie zombie) || !zombie.isValid() || zombie.isDead()) {
                continue;
            }
            if (ThreadLocalRandom.current().nextFloat() < 0.08f) {
                play(zombie, org.bukkit.Sound.ENTITY_ZOMBIE_AMBIENT, pitch);
            }
        }
    }

    public void play(Zombie zombie, org.bukkit.Sound sound) {
        play(zombie, sound, plugin.configs().zombies().soundPitch());
    }

    public void play(Zombie zombie, org.bukkit.Sound sound, float pitch) {
        zombie.getWorld().playSound(zombie.getLocation(), sound, org.bukkit.SoundCategory.HOSTILE, 1.0f, pitch);
    }

    public void spawnBlood(Zombie zombie) {
        Location location = zombie.getLocation().add(0, zombie.getHeight() * 0.65, 0);
        World world = location.getWorld();
        if (world == null) {
            return;
        }
        world.spawnParticle(
                org.bukkit.Particle.BLOCK,
                location,
                24,
                0.28,
                0.4,
                0.28,
                0.12,
                Material.REDSTONE_BLOCK.createBlockData()
        );
        world.spawnParticle(
                org.bukkit.Particle.DUST,
                location,
                10,
                0.22,
                0.3,
                0.22,
                0,
                new org.bukkit.Particle.DustOptions(org.bukkit.Color.fromRGB(140, 8, 8), 1.35f)
        );
    }

    public boolean isTaggedMatchZombie(Entity entity) {
        if (!(entity instanceof Zombie zombie)) {
            return false;
        }
        return zombie.getPersistentDataContainer().has(plugin.keys().session, PersistentDataType.STRING);
    }

    private void applyAttributes(MatchSession session, Zombie zombie) {
        double health = plugin.difficulty().health(session);
        setAttribute(zombie, Attribute.MAX_HEALTH, health);
        zombie.setHealth(health);
        setAttribute(zombie, Attribute.MOVEMENT_SPEED, plugin.difficulty().speed(session));
    }

    private void setAttribute(Zombie zombie, Attribute attribute, double value) {
        AttributeInstance instance = zombie.getAttribute(attribute);
        if (instance != null) {
            instance.setBaseValue(value);
        }
    }

    private Location pickSpawn(MatchSession session, List<Player> alive, boolean hunter) {
        ZombieConfig config = plugin.configs().zombies();
        int nearby = Math.max(0, config.nearbyWeight());
        int marker = session.map().zombieSpawns().isEmpty() ? 0 : Math.max(0, config.markerWeight());
        int wander = Math.max(0, config.wanderWeight());
        int total = nearby + marker + wander;
        if (total <= 0) {
            nearby = 1;
            total = 1;
        }
        int roll = ThreadLocalRandom.current().nextInt(total);
        if (roll < nearby) {
            return pickNearby(session, alive, hunter);
        }
        roll -= nearby;
        if (roll < marker) {
            Location location = pickMarker(session, alive, hunter);
            return location != null ? location : pickNearby(session, alive, hunter);
        }
        Location location = validator.wanderOnMap(session, alive);
        return location != null ? location : pickNearby(session, alive, hunter);
    }

    private Location pickNearby(MatchSession session, List<Player> alive, boolean hunter) {
        Player anchor = alive.get(ThreadLocalRandom.current().nextInt(alive.size()));
        ZombieConfig config = plugin.configs().zombies();
        Location nearby = validator.nearbyOnFloor(anchor, config.minDistance(), Math.max(config.minDistance(), config.maxDistance()));
        if (nearby == null) {
            return null;
        }
        return validator.isValid(session, nearby, alive, hunter) ? nearby : null;
    }

    private Location pickMarker(MatchSession session, List<Player> alive, boolean hunter) {
        World world = session.world();
        List<MapConfig.ZombieSpawnConfig> points = session.map().zombieSpawns();
        if (world == null || points.isEmpty()) {
            return null;
        }
        int totalWeight = points.stream().mapToInt(MapConfig.ZombieSpawnConfig::weight).sum();
        int roll = ThreadLocalRandom.current().nextInt(Math.max(totalWeight, 1));
        int cursor = 0;
        MapConfig.ZombieSpawnConfig chosen = points.getFirst();
        for (MapConfig.ZombieSpawnConfig point : points) {
            cursor += Math.max(1, point.weight());
            if (roll < cursor) {
                chosen = point;
                break;
            }
        }
        Location location = chosen.toLocation(world).add(0.5, 0, 0.5);
        Location floor = validator.findFloor(world, location.getBlockX(), location.getBlockZ(), location.getBlockY());
        Location candidate = floor != null ? floor : location;
        return validator.isValid(session, candidate, alive, hunter) ? candidate : null;
    }

    private void pruneDead(MatchSession session) {
        session.trackedZombies().removeIf(id -> {
            Entity entity = plugin.getServer().getEntity(id);
            return entity == null || !entity.isValid() || entity.isDead();
        });
    }

    private int countHuntersNear(MatchSession session, Player player) {
        int count = 0;
        for (UUID id : session.trackedZombies()) {
            Entity entity = plugin.getServer().getEntity(id);
            if (entity instanceof Zombie zombie
                    && Boolean.TRUE.equals(zombie.getPersistentDataContainer().get(plugin.keys().hunter, PersistentDataType.BOOLEAN))
                    && zombie.getWorld().equals(player.getWorld())
                    && zombie.getLocation().distanceSquared(player.getLocation()) <= 48 * 48) {
                count++;
            }
        }
        return count;
    }

    private List<Player> alivePlayers(MatchSession session) {
        List<Player> players = new ArrayList<>();
        for (var entry : session.statuses().entrySet()) {
            if (entry.getValue() == PlayerStatus.ALIVE || entry.getValue() == PlayerStatus.LEFT_BEHIND) {
                Player player = plugin.getServer().getPlayer(entry.getKey());
                if (player != null && player.isOnline() && session.inMatchWorld(player)) {
                    players.add(player);
                }
            }
        }
        return players;
    }

    private void logSkip(String reason) {
        if (!plugin.configs().debug()) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now < nextSkipLog) {
            return;
        }
        nextSkipLog = now + 2000L;
        plugin.debug("zombie skip: " + reason);
    }

    private static String format(Location location) {
        return location.getWorld().getName()
                + " " + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }
}
