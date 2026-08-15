package com.hobby.blockingdead.config;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class ZombieConfig {
    private final double minDistance;
    private final double maxDistance;
    private final int minAirHeight;
    private final int maxAttemptsPerTick;
    private final int lastStandAttemptsPerTick;
    private final boolean requireSolidGround;
    private final int tickPeriod;
    private final int nearbyWeight;
    private final int markerWeight;
    private final int wanderWeight;
    private final double wanderMinDistance;
    private final float soundPitch;
    private final NavigableMap<Double, Integer> population;
    private final int lastStandPopulation;
    private final NavigableMap<Double, Double> health;
    private final NavigableMap<Double, Double> speed;

    public ZombieConfig(FileConfiguration yaml) {
        this.minDistance = Math.max(12.0, yaml.getDouble("spawn.min-distance-from-player", 16));
        this.maxDistance = Math.max(this.minDistance + 8.0, yaml.getDouble("spawn.max-distance-from-player", 48));
        this.minAirHeight = yaml.getInt("spawn.min-air-height", 2);
        this.maxAttemptsPerTick = yaml.getInt("spawn.max-attempts-per-tick", 4);
        this.lastStandAttemptsPerTick = yaml.getInt("spawn.last-stand-attempts-per-tick", 12);
        this.requireSolidGround = yaml.getBoolean("spawn.require-solid-ground", true);
        this.tickPeriod = yaml.getInt("spawn.tick-period", 10);
        this.nearbyWeight = Math.max(0, yaml.getInt("spawn.nearby-weight", 8));
        this.markerWeight = Math.max(0, yaml.getInt("spawn.marker-weight", 3));
        this.wanderWeight = Math.max(0, yaml.getInt("spawn.wander-weight", 1));
        this.wanderMinDistance = Math.max(this.minDistance, yaml.getDouble("spawn.wander-min-distance", this.minDistance));
        this.soundPitch = (float) Math.max(0.5, Math.min(2.0, yaml.getDouble("sound-pitch", 0.5)));
        this.population = loadIntCurve(yaml, "population", "count");
        if (this.population.isEmpty()) {
            this.population.put(0.0, 15);
            this.population.put(0.5, 30);
            this.population.put(1.0, 50);
        }
        this.lastStandPopulation = yaml.getInt("last-stand-population", 70);
        this.health = loadDoubleCurve(yaml, "attributes.health", "value");
        if (this.health.isEmpty()) {
            this.health.put(0.0, 20.0);
            this.health.put(1.0, 40.0);
        }
        this.speed = loadDoubleCurve(yaml, "attributes.speed", "value");
        if (this.speed.isEmpty()) {
            this.speed.put(0.0, 0.23);
            this.speed.put(1.0, 0.32);
        }
    }

    public double minDistance() {
        return minDistance;
    }

    public double maxDistance() {
        return maxDistance;
    }

    public int minAirHeight() {
        return minAirHeight;
    }

    public int maxAttemptsPerTick() {
        return maxAttemptsPerTick;
    }

    public int lastStandAttemptsPerTick() {
        return lastStandAttemptsPerTick;
    }

    public boolean requireSolidGround() {
        return requireSolidGround;
    }

    public int tickPeriod() {
        return tickPeriod;
    }

    public int nearbyWeight() {
        return nearbyWeight;
    }

    public int markerWeight() {
        return markerWeight;
    }

    public int wanderWeight() {
        return wanderWeight;
    }

    public double wanderMinDistance() {
        return wanderMinDistance;
    }

    public float soundPitch() {
        return soundPitch;
    }

    public int lastStandPopulation() {
        return lastStandPopulation;
    }

    public int populationPoints() {
        return population.size();
    }

    public int populationAt(double t) {
        return (int) Math.round(lerp(population, t));
    }

    public double healthAt(double t) {
        return lerp(health, t);
    }

    public double speedAt(double t) {
        return lerp(speed, t);
    }

    private static double lerp(NavigableMap<Double, ? extends Number> points, double t) {
        if (points.isEmpty()) {
            return 0;
        }
        double clamped = Math.max(0, Math.min(1, t));
        var floor = points.floorEntry(clamped);
        var ceil = points.ceilingEntry(clamped);
        if (floor == null) {
            return ceil.getValue().doubleValue();
        }
        if (ceil == null || floor.getKey().equals(ceil.getKey())) {
            return floor.getValue().doubleValue();
        }
        double span = ceil.getKey() - floor.getKey();
        double alpha = span == 0 ? 0 : (clamped - floor.getKey()) / span;
        return floor.getValue().doubleValue() + (ceil.getValue().doubleValue() - floor.getValue().doubleValue()) * alpha;
    }

    private static NavigableMap<Double, Integer> loadIntCurve(FileConfiguration yaml, String path, String valueKey) {
        NavigableMap<Double, Double> raw = loadCurve(yaml, path, valueKey, "count");
        NavigableMap<Double, Integer> map = new TreeMap<>();
        raw.forEach((at, value) -> map.put(at, (int) Math.round(value)));
        return map;
    }

    private static NavigableMap<Double, Double> loadDoubleCurve(FileConfiguration yaml, String path, String valueKey) {
        return loadCurve(yaml, path, valueKey, valueKey);
    }

    private static NavigableMap<Double, Double> loadCurve(FileConfiguration yaml, String path, String valueKey, String altKey) {
        NavigableMap<Double, Double> map = new TreeMap<>();
        for (Map<?, ?> entry : yaml.getMapList(path)) {
            Double at = number(entry.get("at"));
            Double value = number(entry.get(valueKey));
            if (value == null) {
                value = number(entry.get(altKey));
            }
            if (at != null && value != null) {
                map.put(at, value);
            }
        }
        if (map.isEmpty()) {
            collectNumericLeaves(map, yaml.get(path));
        }
        return map;
    }

    private static void collectNumericLeaves(NavigableMap<Double, Double> map, Object node) {
        if (node instanceof ConfigurationSection section) {
            for (String key : section.getKeys(false)) {
                Object value = section.get(key);
                if (value instanceof ConfigurationSection || value instanceof Map) {
                    collectNumericLeaves(map, value);
                    continue;
                }
                Double parsedKey = number(key);
                Double parsedValue = number(value);
                if (parsedKey != null && parsedValue != null) {
                    map.put(parsedKey, parsedValue);
                }
            }
            return;
        }
        if (node instanceof Map<?, ?> values) {
            for (Map.Entry<?, ?> entry : values.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof ConfigurationSection || value instanceof Map) {
                    collectNumericLeaves(map, value);
                    continue;
                }
                Double parsedKey = number(entry.getKey());
                Double parsedValue = number(value);
                if (parsedKey != null && parsedValue != null) {
                    map.put(parsedKey, parsedValue);
                }
            }
        }
    }

    private static Double number(Object value) {
        if (value == null || value instanceof ConfigurationSection || value instanceof Map || value instanceof List) {
            return null;
        }
        if (value instanceof Number numberValue) {
            return numberValue.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(value).trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
