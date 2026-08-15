package com.hobby.blockingdead.arena;

import com.hobby.blockingdead.BlockingDeadPlugin;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

public final class BattleArenaMaps {
    private static final String MAPS_FOLDER = "BattleArena/maps";

    private final BlockingDeadPlugin plugin;

    public BattleArenaMaps(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public Optional<MapFile> find(String mapId) {
        String wanted = mapId.toLowerCase(Locale.ROOT);
        File root = mapsRoot();
        if (!root.isDirectory()) {
            return Optional.empty();
        }
        File[] arenaFolders = root.listFiles(File::isDirectory);
        if (arenaFolders == null) {
            return Optional.empty();
        }
        File preferred = null;
        File fallback = null;
        for (File arenaFolder : arenaFolders) {
            File yaml = yamlNamed(arenaFolder, wanted);
            if (yaml == null) {
                continue;
            }
            if (arenaFolder.getName().equalsIgnoreCase("blockingdead")) {
                preferred = yaml;
                break;
            }
            if (fallback == null) {
                fallback = yaml;
            }
        }
        File chosen = preferred != null ? preferred : fallback;
        return chosen == null ? Optional.empty() : parse(chosen);
    }

    public List<String> mapNames() {
        List<String> names = new ArrayList<>();
        File root = mapsRoot();
        if (!root.isDirectory()) {
            return names;
        }
        File[] arenaFolders = root.listFiles(File::isDirectory);
        if (arenaFolders == null) {
            return names;
        }
        for (File arenaFolder : arenaFolders) {
            if (!arenaFolder.getName().equalsIgnoreCase("blockingdead")) {
                continue;
            }
            File[] files = arenaFolder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
            if (files == null) {
                continue;
            }
            for (File file : files) {
                String id = file.getName().substring(0, file.getName().length() - 4);
                if (!names.contains(id.toLowerCase(Locale.ROOT))) {
                    names.add(id.toLowerCase(Locale.ROOT));
                }
            }
        }
        return names;
    }

    private File mapsRoot() {
        return new File(plugin.getDataFolder().getParentFile(), MAPS_FOLDER);
    }

    private static File yamlNamed(File arenaFolder, String mapId) {
        File[] files = arenaFolder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files == null) {
            return null;
        }
        for (File file : files) {
            String id = file.getName().substring(0, file.getName().length() - 4);
            if (id.equalsIgnoreCase(mapId)) {
                return file;
            }
        }
        return null;
    }

    private Optional<MapFile> parse(File file) {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        String name = yaml.getString("name", stripExtension(file.getName()));
        String world = yaml.getString("world");
        ConfigurationSection boundsSection = yaml.getConfigurationSection("bounds");
        if (world == null || world.isBlank() || boundsSection == null) {
            return Optional.empty();
        }
        if (!boundsSection.contains("min-x") || !boundsSection.contains("max-x")) {
            return Optional.empty();
        }
        Bounds bounds = new Bounds(
                boundsSection.getInt("min-x"),
                boundsSection.getInt("min-y"),
                boundsSection.getInt("min-z"),
                boundsSection.getInt("max-x"),
                boundsSection.getInt("max-y"),
                boundsSection.getInt("max-z")
        );
        return Optional.of(new MapFile(name, world, bounds, file));
    }

    private static String stripExtension(String fileName) {
        int dot = fileName.lastIndexOf('.');
        return dot < 0 ? fileName : fileName.substring(0, dot);
    }

    public record MapFile(String name, String world, Bounds bounds, File file) {
    }

    public record Bounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public boolean contains(int x, int y, int z) {
            return x >= minX && x <= maxX && y >= minY && y <= maxY && z >= minZ && z <= maxZ;
        }

        public String describe() {
            return "(" + minX + "," + minY + "," + minZ + ")..(" + maxX + "," + maxY + "," + maxZ + ")";
        }
    }
}
