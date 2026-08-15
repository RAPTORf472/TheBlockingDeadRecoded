package com.hobby.blockingdead.config;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.potion.PotionType;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class LootConfig {
    private final List<String> starterWeapons;
    private final List<LootEntry> starterExtras;
    private final Map<String, LootTable> tables;
    private final Map<String, Integer> autoChestWeights;
    private final Map<String, WeaponAmmo> weaponAmmo;
    private static final Map<String, String> CATEGORY_ALIASES = Map.of(
            "residential", "generic",
            "police", "light",
            "military", "standard"
    );

    public LootConfig(FileConfiguration yaml) {
        this.starterWeapons = List.copyOf(yaml.getStringList("starter-kit.weapons"));
        this.starterExtras = parseEntries(yaml.getMapList("starter-kit.extras"));
        this.tables = new LinkedHashMap<>();
        ConfigurationSection tablesSection = yaml.getConfigurationSection("tables");
        if (tablesSection != null) {
            for (String id : tablesSection.getKeys(false)) {
                ConfigurationSection table = tablesSection.getConfigurationSection(id);
                if (table != null) {
                    this.tables.put(id.toLowerCase(Locale.ROOT), LootTable.from(id, table));
                }
            }
        }
        this.autoChestWeights = new LinkedHashMap<>();
        ConfigurationSection weights = yaml.getConfigurationSection("auto-chest-weights");
        if (weights != null) {
            for (String id : weights.getKeys(false)) {
                autoChestWeights.put(id.toLowerCase(Locale.ROOT), Math.max(0, weights.getInt(id)));
            }
        }
        if (this.autoChestWeights.isEmpty()) {
            autoChestWeights.put("generic", 40);
            autoChestWeights.put("supplies", 20);
            autoChestWeights.put("ammo", 18);
            autoChestWeights.put("light", 14);
            autoChestWeights.put("standard", 8);
        }
        this.weaponAmmo = new LinkedHashMap<>();
        ConfigurationSection ammoSection = yaml.getConfigurationSection("weapon-ammo");
        if (ammoSection != null) {
            for (String weapon : ammoSection.getKeys(false)) {
                ConfigurationSection spec = ammoSection.getConfigurationSection(weapon);
                if (spec == null) {
                    String ammo = ammoSection.getString(weapon);
                    if (ammo != null && !ammo.isBlank()) {
                        weaponAmmo.put(weapon, new WeaponAmmo(ammo, 8, 16));
                    }
                    continue;
                }
                String ammo = spec.getString("ammo", "");
                if (!ammo.isBlank()) {
                    weaponAmmo.put(weapon, new WeaponAmmo(
                            ammo,
                            spec.getInt("min", 8),
                            spec.getInt("max", 16)
                    ));
                }
            }
        }
    }

    public List<String> starterWeapons() {
        return starterWeapons;
    }

    public List<LootEntry> starterExtras() {
        return starterExtras;
    }

    public LootTable table(String category) {
        String id = category.toLowerCase(Locale.ROOT);
        LootTable table = tables.get(id);
        if (table != null) {
            return table;
        }
        String alias = CATEGORY_ALIASES.get(id);
        return alias == null ? null : tables.get(alias);
    }

    public Optional<WeaponAmmo> ammoFor(String weapon) {
        if (weapon == null || weapon.isBlank()) {
            return Optional.empty();
        }
        WeaponAmmo spec = weaponAmmo.get(weapon);
        if (spec != null) {
            return Optional.of(spec);
        }
        for (Map.Entry<String, WeaponAmmo> entry : weaponAmmo.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(weapon)) {
                return Optional.of(entry.getValue());
            }
        }
        return Optional.empty();
    }

    public Map<String, LootTable> tables() {
        return tables;
    }

    public String rollAutoCategory() {
        int total = 0;
        for (int weight : autoChestWeights.values()) {
            total += weight;
        }
        if (total <= 0) {
            return "generic";
        }
        int roll = java.util.concurrent.ThreadLocalRandom.current().nextInt(total);
        int cursor = 0;
        String last = "generic";
        for (Map.Entry<String, Integer> entry : autoChestWeights.entrySet()) {
            cursor += entry.getValue();
            last = entry.getKey();
            if (roll < cursor) {
                return entry.getKey();
            }
        }
        return last;
    }

    public record LootTable(String id, int rolls, int minGuns, int maxGuns, List<LootEntry> entries) {
        static LootTable from(String id, ConfigurationSection section) {
            int rolls = Math.max(0, section.getInt("rolls", 3));
            int minGuns = Math.max(0, section.getInt("min-guns", 0));
            int maxGuns = Math.max(minGuns, section.getInt("max-guns", minGuns));
            ConfigurationSection entriesSection = section.getConfigurationSection("entries");
            List<LootEntry> entries = new ArrayList<>();
            if (entriesSection != null) {
                for (String key : entriesSection.getKeys(false)) {
                    ConfigurationSection entry = entriesSection.getConfigurationSection(key);
                    if (entry != null) {
                        entries.add(LootEntry.from(key, entry));
                    }
                }
            }
            return new LootTable(id, rolls, minGuns, maxGuns, List.copyOf(entries));
        }

        public int totalWeight() {
            return weightOf(entries);
        }

        public static int weightOf(List<LootEntry> pool) {
            int total = 0;
            for (LootEntry entry : pool) {
                total += Math.max(0, entry.weight());
            }
            return Math.max(total, 1);
        }
    }

    public record LootEntry(
            String id,
            int weight,
            Type type,
            String weapon,
            String ammo,
            boolean magazine,
            Material material,
            PotionType potion,
            int potionSeconds,
            int min,
            int max
    ) {
        public boolean isGun() {
            if (type != Type.WEAPONMECHANICS || weapon == null || weapon.isBlank()) {
                return false;
            }
            String title = weapon.toLowerCase(Locale.ROOT);
            return !title.contains("grenade")
                    && !title.contains("flash")
                    && !title.contains("semtex")
                    && !title.contains("stim")
                    && !title.contains("knife")
                    && !title.contains("airstrike")
                    && !title.contains("torch");
        }

        public enum Type {
            EMPTY,
            VANILLA,
            FIRST_AID_KIT,
            WEAPONMECHANICS,
            WEAPONMECHANICS_AMMO
        }

        static LootEntry from(String id, ConfigurationSection section) {
            Type type = parseType(section.getString("type", "empty"));
            Material material = Material.matchMaterial(section.getString("material", "AIR"));
            int amount = section.getInt("amount", 1);
            int min = section.getInt("min", amount);
            int max = section.getInt("max", amount);
            return new LootEntry(
                    id,
                    section.getInt("weight", 1),
                    type,
                    section.getString("weapon", ""),
                    section.getString("ammo", ""),
                    section.getBoolean("magazine", true),
                    material == null ? Material.AIR : material,
                    parsePotion(section.getString("potion")),
                    Math.max(0, section.getInt("potion-seconds", 0)),
                    min,
                    max
            );
        }

        static LootEntry from(Map<?, ?> map) {
            Type type = parseType(string(map, "type", "vanilla"));
            Material material = Material.matchMaterial(string(map, "material", "AIR"));
            int amount = intValue(map.get("amount"), 1);
            return new LootEntry(
                    "extra",
                    1,
                    type,
                    string(map, "weapon", ""),
                    string(map, "ammo", ""),
                    booleanValue(map.get("magazine"), true),
                    material == null ? Material.AIR : material,
                    parsePotion(string(map, "potion", "")),
                    Math.max(0, intValue(map.get("potion-seconds"), 0)),
                    intValue(map.get("min"), amount),
                    intValue(map.get("max"), amount)
            );
        }

        private static String string(Map<?, ?> map, String key, String fallback) {
            Object value = map.get(key);
            return value == null ? fallback : String.valueOf(value);
        }

        private static PotionType parsePotion(String raw) {
            if (raw == null || raw.isBlank()) {
                return null;
            }
            String key = raw.toLowerCase(Locale.ROOT).trim().replace('-', '_').replace(' ', '_');
            return switch (key) {
                case "strong_healing", "healing_2", "health_2", "instant_health_2",
                     "health_potion_2", "potion_of_healing_2" -> PotionType.STRONG_HEALING;
                default -> {
                    try {
                        yield PotionType.valueOf(key.toUpperCase(Locale.ROOT));
                    } catch (IllegalArgumentException ignored) {
                        yield null;
                    }
                }
            };
        }

        private static Type parseType(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "vanilla" -> Type.VANILLA;
                case "first-aid-kit", "first_aid_kit", "firstaid" -> Type.FIRST_AID_KIT;
                case "weaponmechanics" -> Type.WEAPONMECHANICS;
                case "weaponmechanics-ammo" -> Type.WEAPONMECHANICS_AMMO;
                default -> Type.EMPTY;
            };
        }

        private static int intValue(Object value, int fallback) {
            if (value instanceof Number number) {
                return number.intValue();
            }
            if (value != null) {
                try {
                    return Integer.parseInt(String.valueOf(value));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
            return fallback;
        }

        private static boolean booleanValue(Object value, boolean fallback) {
            if (value instanceof Boolean bool) {
                return bool;
            }
            if (value != null) {
                return Boolean.parseBoolean(String.valueOf(value));
            }
            return fallback;
        }
    }

    private static List<LootEntry> parseEntries(List<Map<?, ?>> maps) {
        List<LootEntry> entries = new ArrayList<>();
        for (Map<?, ?> map : maps) {
            entries.add(LootEntry.from(map));
        }
        return List.copyOf(entries);
    }

    public record WeaponAmmo(String ammo, int min, int max) {
    }
}
