package com.hobby.blockingdead.config;

import com.hobby.blockingdead.BlockingDeadPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;

public final class ConfigService {
    private final BlockingDeadPlugin plugin;
    private PluginConfig pluginConfig;
    private LootConfig lootConfig;
    private ZombieConfig zombieConfig;
    private final Map<String, MapConfig> maps = new LinkedHashMap<>();
    private FileConfiguration arenasYaml;
    private File arenasFile;
    private boolean debug;

    public ConfigService(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void load() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        pluginConfig = new PluginConfig(plugin.getConfig());
        debug = plugin.getConfig().getBoolean("debug", false);
        plugin.getLogger().info("Chest assignment=" + pluginConfig.chestAssignment().name().toLowerCase());
        lootConfig = new LootConfig(loadYaml("loot.yml"));
        zombieConfig = new ZombieConfig(loadYaml("zombies.yml"));
        plugin.getLogger().info("Zombie curve points=" + zombieConfig.populationPoints()
                + " start-population=" + zombieConfig.populationAt(0)
                + " last-stand=" + zombieConfig.lastStandPopulation());
        loadArenas();
    }

    public boolean reloadIfIdle() {
        if (plugin.getGameManager().hasActiveSession()) {
            return false;
        }
        if (plugin.chests() != null && plugin.chests().busy()) {
            return false;
        }
        load();
        return true;
    }

    public PluginConfig plugin() {
        return pluginConfig;
    }

    public boolean debug() {
        return debug;
    }

    public void setDebug(boolean debug) {
        this.debug = debug;
        plugin.getConfig().set("debug", debug);
        plugin.saveConfig();
    }

    public LootConfig loot() {
        return lootConfig;
    }

    public ZombieConfig zombies() {
        return zombieConfig;
    }

    public Collection<MapConfig> maps() {
        return maps.values();
    }

    public MapConfig map(String id) {
        return maps.get(id.toLowerCase());
    }

    public MapConfig mapOrCreate(String id) {
        MapConfig existing = map(id);
        if (existing != null) {
            return existing;
        }
        MapConfig created = new MapConfig(id.toLowerCase());
        maps.put(created.id(), created);
        return created;
    }

    public MapConfig mapByWorld(String worldName) {
        for (MapConfig map : maps.values()) {
            if (map.worldName().equalsIgnoreCase(worldName) || map.id().equalsIgnoreCase(worldName)) {
                return map;
            }
        }
        return null;
    }

    public MapConfig mapOrCreateForWorld(String worldName) {
        MapConfig existing = mapByWorld(worldName);
        if (existing != null) {
            return existing;
        }
        MapConfig created = new MapConfig(worldName.toLowerCase());
        created.setWorldName(worldName);
        maps.put(created.id(), created);
        return created;
    }

    public void saveArenas() {
        arenasYaml.set("maps", null);
        for (MapConfig map : maps.values()) {
            map.write(arenasYaml);
        }
        try {
            arenasYaml.save(arenasFile);
        } catch (IOException exception) {
            plugin.getLogger().severe("Could not save arenas.yml: " + exception.getMessage());
        }
    }

    private void loadArenas() {
        maps.clear();
        arenasFile = new File(plugin.getDataFolder(), "arenas.yml");
        if (!arenasFile.exists()) {
            plugin.saveResource("arenas.yml", false);
        }
        arenasYaml = YamlConfiguration.loadConfiguration(arenasFile);
        ConfigurationSection mapsSection = arenasYaml.getConfigurationSection("maps");
        if (mapsSection == null) {
            return;
        }
        for (String id : mapsSection.getKeys(false)) {
            ConfigurationSection section = mapsSection.getConfigurationSection(id);
            if (section != null) {
                maps.put(id.toLowerCase(), MapConfig.from(id, section));
            }
        }
    }

    private FileConfiguration loadYaml(String name) {
        File file = new File(plugin.getDataFolder(), name);
        if (!file.exists()) {
            plugin.saveResource(name, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }
}
