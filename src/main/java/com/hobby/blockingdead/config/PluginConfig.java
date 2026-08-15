package com.hobby.blockingdead.config;

import org.bukkit.NamespacedKey;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class PluginConfig {
    private final int minPlayers;
    private final int maxPlayers;
    private final int maxDurationSeconds;
    private final int zombieStartDelaySeconds;
    private final int spawnIframesSeconds;
    private final int travelWindowSeconds;
    private final int lastStandSeconds;
    private final int fireworksPeriodTicks;
    private final int hunterZombies;
    private final List<PotionEffect> missedEffects;
    private final boolean announceHumanKills;
    private final int hologramFromKills;
    private final boolean scoreboard;
    private final boolean dropInventoryOnDeath;
    private final boolean disconnectIsDeath;
    private final boolean cancelNaturalRegen;
    private final long startTime;
    private final int advanceTicksPerSecond;
    private final ChestAssignment chestAssignment;

    public enum ChestAssignment {
        OFF,
        RELABEL,
        RESCAN;

        static ChestAssignment from(String raw) {
            return switch (raw == null ? "" : raw.toLowerCase(Locale.ROOT).trim()) {
                case "off", "saved", "false" -> OFF;
                case "rescan", "scan" -> RESCAN;
                default -> RELABEL;
            };
        }
    }

    public PluginConfig(FileConfiguration yaml) {
        this.minPlayers = yaml.getInt("match.min-players", 2);
        this.maxPlayers = yaml.getInt("match.max-players", 8);
        this.maxDurationSeconds = yaml.getInt("match.max-duration-seconds", 600);
        this.zombieStartDelaySeconds = yaml.getInt("match.zombie-start-delay-seconds", 30);
        this.spawnIframesSeconds = yaml.getInt("match.spawn-iframes-seconds", 2);
        this.travelWindowSeconds = yaml.getInt("extraction.travel-window-seconds", 90);
        this.lastStandSeconds = yaml.getInt("extraction.last-stand-seconds", 180);
        this.fireworksPeriodTicks = yaml.getInt("extraction.fireworks-period-ticks", 40);
        this.hunterZombies = yaml.getInt("extraction.hunter-zombies", 12);
        this.missedEffects = parseEffects(yaml.getStringList("extraction.missed-effects"));
        this.announceHumanKills = yaml.getBoolean("pvp.announce-human-kills", true);
        this.hologramFromKills = yaml.getInt("pvp.hologram-from-kills", 1);
        this.scoreboard = yaml.getBoolean("match.scoreboard", true);
        this.dropInventoryOnDeath = yaml.getBoolean("player.drop-inventory-on-death", true);
        this.disconnectIsDeath = yaml.getBoolean("player.disconnect-is-death", true);
        this.cancelNaturalRegen = yaml.getBoolean("player.cancel-natural-regen", true);
        this.startTime = parseWorldTime(yaml, "world.start-time", 14000);
        this.advanceTicksPerSecond = Math.max(0, yaml.getInt("world.advance-ticks-per-second", 20));
        this.chestAssignment = ChestAssignment.from(yaml.getString("loot.chest-assignment", "relabel"));
    }

    public int minPlayers() {
        return minPlayers;
    }

    public int maxPlayers() {
        return maxPlayers;
    }

    public int maxDurationSeconds() {
        return maxDurationSeconds;
    }

    public int zombieStartDelaySeconds() {
        return zombieStartDelaySeconds;
    }

    public int spawnIframesSeconds() {
        return spawnIframesSeconds;
    }

    public int travelWindowSeconds() {
        return travelWindowSeconds;
    }

    public int lastStandSeconds() {
        return lastStandSeconds;
    }

    public int fireworksPeriodTicks() {
        return fireworksPeriodTicks;
    }

    public int hunterZombies() {
        return hunterZombies;
    }

    public List<PotionEffect> missedEffects() {
        return missedEffects;
    }

    public boolean announceHumanKills() {
        return announceHumanKills;
    }

    public int hologramFromKills() {
        return hologramFromKills;
    }

    public boolean scoreboard() {
        return scoreboard;
    }

    public boolean dropInventoryOnDeath() {
        return dropInventoryOnDeath;
    }

    public boolean disconnectIsDeath() {
        return disconnectIsDeath;
    }

    public boolean cancelNaturalRegen() {
        return cancelNaturalRegen;
    }

    public long startTime() {
        return startTime;
    }

    public int advanceTicksPerSecond() {
        return advanceTicksPerSecond;
    }

    public ChestAssignment chestAssignment() {
        return chestAssignment;
    }

    public int lastStandStartSeconds() {
        return Math.max(0, maxDurationSeconds - lastStandSeconds);
    }

    public int announceAtSeconds() {
        return Math.max(0, lastStandStartSeconds() - travelWindowSeconds);
    }

    private static List<PotionEffect> parseEffects(List<String> raw) {
        List<PotionEffect> effects = new ArrayList<>();
        for (String entry : raw) {
            String[] parts = entry.split(":");
            @SuppressWarnings("deprecation")
            PotionEffectType type = PotionEffectType.getByKey(NamespacedKey.minecraft(parts[0].toLowerCase(Locale.ROOT)));
            if (type == null) {
                continue;
            }
            int amplifier = parts.length > 1 ? parseInt(parts[1], 0) : 0;
            int duration = parts.length > 2 ? parseInt(parts[2], 200) : 200;
            effects.add(new PotionEffect(type, duration, amplifier, true, false, true));
        }
        return List.copyOf(effects);
    }

    private static long parseWorldTime(FileConfiguration yaml, String path, long fallback) {
        if (yaml.isInt(path) || yaml.isLong(path) || yaml.isDouble(path)) {
            long ticks = yaml.getLong(path, fallback);
            return Math.floorMod(ticks, 24000L);
        }
        String named = yaml.getString(path, "");
        return switch (named.toLowerCase(Locale.ROOT).trim()) {
            case "sunrise", "dawn" -> 0L;
            case "day" -> 1000L;
            case "noon" -> 6000L;
            case "sunset", "dusk" -> 12000L;
            case "night" -> 13000L;
            case "midnight" -> 18000L;
            default -> {
                try {
                    yield Math.floorMod(Long.parseLong(named.trim()), 24000L);
                } catch (NumberFormatException ignored) {
                    yield fallback;
                }
            }
        };
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
