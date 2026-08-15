package com.hobby.blockingdead.config;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MapConfig {
    private final String id;
    private String worldName;
    private final List<ConfiguredLocation> playerSpawns = new ArrayList<>();
    private final Map<String, ExtractionZoneConfig> extractionZones = new LinkedHashMap<>();
    private final List<ChestMarker> chests = new ArrayList<>();
    private final List<ZombieSpawnConfig> zombieSpawns = new ArrayList<>();

    public MapConfig(String id) {
        this.id = id;
        this.worldName = id;
    }

    public static MapConfig from(String id, ConfigurationSection section) {
        MapConfig config = new MapConfig(id);
        config.worldName = section.getString("world", id);

        List<Map<?, ?>> spawnMaps = section.getMapList("player-spawns");
        for (Map<?, ?> map : spawnMaps) {
            config.playerSpawns.add(ConfiguredLocation.from(map));
        }

        ConfigurationSection zones = section.getConfigurationSection("extraction-zones");
        if (zones != null) {
            for (String zoneId : zones.getKeys(false)) {
                ConfigurationSection zone = zones.getConfigurationSection(zoneId);
                if (zone != null) {
                    config.extractionZones.put(zoneId, ExtractionZoneConfig.from(zoneId, zone));
                }
            }
        }

        List<Map<?, ?>> chestMaps = section.getMapList("chests");
        for (Map<?, ?> map : chestMaps) {
            config.chests.add(ChestMarker.from(map));
        }

        List<Map<?, ?>> zombieMaps = section.getMapList("zombie-spawns");
        for (Map<?, ?> map : zombieMaps) {
            config.zombieSpawns.add(ZombieSpawnConfig.from(map));
        }
        return config;
    }

    public void write(FileConfiguration yaml) {
        String base = "maps." + id;
        yaml.set(base + ".world", worldName);
        yaml.set(base + ".player-spawns", playerSpawns.stream().map(ConfiguredLocation::toMap).toList());
        yaml.set(base + ".chests", chests.stream().map(ChestMarker::toMap).toList());
        yaml.set(base + ".zombie-spawns", zombieSpawns.stream().map(ZombieSpawnConfig::toMap).toList());
        yaml.set(base + ".extraction-zones", null);
        for (ExtractionZoneConfig zone : extractionZones.values()) {
            zone.write(yaml, base + ".extraction-zones." + zone.id());
        }
    }

    public String id() {
        return id;
    }

    public String worldName() {
        return worldName;
    }

    public void setWorldName(String worldName) {
        this.worldName = worldName;
    }

    public List<ConfiguredLocation> playerSpawns() {
        return playerSpawns;
    }

    public Map<String, ExtractionZoneConfig> extractionZones() {
        return extractionZones;
    }

    public List<ChestMarker> chests() {
        return chests;
    }

    public List<ZombieSpawnConfig> zombieSpawns() {
        return zombieSpawns;
    }

    public record ConfiguredLocation(double x, double y, double z, float yaw, float pitch) {
        static ConfiguredLocation from(Map<?, ?> map) {
            return new ConfiguredLocation(
                    number(map, "x", 0),
                    number(map, "y", 64),
                    number(map, "z", 0),
                    (float) number(map, "yaw", 0),
                    (float) number(map, "pitch", 0)
            );
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", x);
            map.put("y", y);
            map.put("z", z);
            map.put("yaw", yaw);
            map.put("pitch", pitch);
            return map;
        }

        public Location toLocation(World world) {
            return new Location(world, x, y, z, yaw, pitch);
        }
    }

    public record ChestMarker(int x, int y, int z, String category, boolean auto) {
        static ChestMarker from(Map<?, ?> map) {
            return new ChestMarker(
                    (int) number(map, "x", 0),
                    (int) number(map, "y", 64),
                    (int) number(map, "z", 0),
                    string(map, "category", "residential"),
                    bool(map, "auto", false)
            );
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", x);
            map.put("y", y);
            map.put("z", z);
            map.put("category", category);
            map.put("auto", auto);
            return map;
        }

        public boolean sameBlock(int x, int y, int z) {
            return this.x == x && this.y == y && this.z == z;
        }
    }

    public record ZombieSpawnConfig(double x, double y, double z, int weight, String zone) {
        static ZombieSpawnConfig from(Map<?, ?> map) {
            return new ZombieSpawnConfig(
                    number(map, "x", 0),
                    number(map, "y", 64),
                    number(map, "z", 0),
                    (int) number(map, "weight", 1),
                    string(map, "zone", "default")
            );
        }

        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("x", x);
            map.put("y", y);
            map.put("z", z);
            map.put("weight", weight);
            map.put("zone", zone);
            return map;
        }

        public Location toLocation(World world) {
            return new Location(world, x, y, z);
        }
    }

    public record ExtractionZoneConfig(
            String id,
            boolean cuboid,
            double x,
            double y,
            double z,
            double radius,
            int minX,
            int minY,
            int minZ,
            int maxX,
            int maxY,
            int maxZ
    ) {
        public static ExtractionZoneConfig sphere(String id, double x, double y, double z, double radius) {
            return new ExtractionZoneConfig(id, false, x, y, z, Math.max(0.5, radius), 0, 0, 0, 0, 0, 0);
        }

        public static ExtractionZoneConfig cuboid(String id, int x1, int y1, int z1, int x2, int y2, int z2) {
            int minX = Math.min(x1, x2);
            int minY = Math.min(y1, y2);
            int minZ = Math.min(z1, z2);
            int maxX = Math.max(x1, x2);
            int maxY = Math.max(y1, y2);
            int maxZ = Math.max(z1, z2);
            return new ExtractionZoneConfig(
                    id,
                    true,
                    (minX + maxX + 1) / 2.0,
                    (minY + maxY + 1) / 2.0,
                    (minZ + maxZ + 1) / 2.0,
                    0,
                    minX,
                    minY,
                    minZ,
                    maxX,
                    maxY,
                    maxZ
            );
        }

        static ExtractionZoneConfig from(String id, ConfigurationSection section) {
            String type = section.getString("type", "");
            boolean cuboid = type.equalsIgnoreCase("cuboid") || section.contains("min-x");
            if (cuboid) {
                return cuboid(
                        id,
                        section.getInt("min-x"),
                        section.getInt("min-y"),
                        section.getInt("min-z"),
                        section.getInt("max-x"),
                        section.getInt("max-y"),
                        section.getInt("max-z")
                );
            }
            return sphere(
                    id,
                    section.getDouble("x"),
                    section.getDouble("y"),
                    section.getDouble("z"),
                    section.getDouble("radius", 10)
            );
        }

        void write(FileConfiguration yaml, String path) {
            if (cuboid) {
                yaml.set(path + ".type", "cuboid");
                yaml.set(path + ".min-x", minX);
                yaml.set(path + ".min-y", minY);
                yaml.set(path + ".min-z", minZ);
                yaml.set(path + ".max-x", maxX);
                yaml.set(path + ".max-y", maxY);
                yaml.set(path + ".max-z", maxZ);
            } else {
                yaml.set(path + ".type", "sphere");
                yaml.set(path + ".x", x);
                yaml.set(path + ".y", y);
                yaml.set(path + ".z", z);
                yaml.set(path + ".radius", radius);
            }
        }

        public Location toLocation(World world) {
            return new Location(world, x, y, z);
        }

        public boolean contains(Location location) {
            if (location.getWorld() == null) {
                return false;
            }
            if (cuboid) {
                int bx = location.getBlockX();
                int by = location.getBlockY();
                int bz = location.getBlockZ();
                return bx >= minX && bx <= maxX && by >= minY && by <= maxY && bz >= minZ && bz <= maxZ;
            }
            Location center = new Location(location.getWorld(), x, y, z);
            return location.distanceSquared(center) <= radius * radius;
        }

        public String coordLabel() {
            return (int) Math.floor(x) + ", " + (int) Math.floor(y) + ", " + (int) Math.floor(z);
        }

        public String describe() {
            if (cuboid) {
                return "cuboid " + minX + "," + minY + "," + minZ + " -> " + maxX + "," + maxY + "," + maxZ;
            }
            return coordLabel() + " r=" + (int) Math.round(radius);
        }
    }

    private static String string(Map<?, ?> map, String key, String fallback) {
        Object value = map.get(key);
        return value == null ? fallback : String.valueOf(value);
    }

    private static boolean bool(Map<?, ?> map, String key, boolean fallback) {
        Object value = map.get(key);
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value != null) {
            return Boolean.parseBoolean(String.valueOf(value));
        }
        return fallback;
    }

    private static double number(Map<?, ?> map, String key, double fallback) {
        Object value = map.get(key);
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value != null) {
            try {
                return Double.parseDouble(String.valueOf(value));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }
}
