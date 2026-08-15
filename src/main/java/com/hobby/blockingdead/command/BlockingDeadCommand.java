package com.hobby.blockingdead.command;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.arena.BattleArenaMaps;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.LootConfig;
import com.hobby.blockingdead.loot.ChestScanner;
import com.hobby.blockingdead.util.Messages;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

public final class BlockingDeadCommand implements CommandExecutor, TabCompleter {
    private final BlockingDeadPlugin plugin;
    private final Map<UUID, Location> extractPos1 = new HashMap<>();
    private final Map<UUID, Location> extractPos2 = new HashMap<>();

    public BlockingDeadCommand(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Messages.parse("<gray>/bd setspawn | setzspawn [weight] [zone] | setchest <category> | scanchests <map> [replace] | extractpos <1|2> | setextract <name> [radius|cuboid] | listextract | reload | debug | info</gray>"));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (plugin.configs().reloadIfIdle()) {
                sender.sendMessage(Messages.parse("<green>Configuration reloaded. Debug is "
                        + (plugin.configs().debug() ? "ON" : "OFF") + ".</green>"));
            } else {
                sender.sendMessage(Messages.parse("<red>Cannot reload while a match is running.</red>"));
            }
            return true;
        }
        if (sub.equals("debug")) {
            return toggleDebug(sender, args);
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Messages.parse("<red>This command must be used in-game.</red>"));
            return true;
        }
        return switch (sub) {
            case "setspawn" -> setSpawn(player);
            case "setzspawn" -> setZombieSpawn(player, args);
            case "setchest" -> setChest(player, args);
            case "scanchests" -> scanChests(player, args);
            case "extractpos" -> setExtractPos(player, args);
            case "setextract" -> setExtract(player, args);
            case "listextract" -> listExtract(player);
            case "info" -> info(player);
            default -> {
                player.sendMessage(Messages.parse("<red>Unknown subcommand.</red>"));
                yield true;
            }
        };
    }

    private boolean setSpawn(Player player) {
        MapConfig map = mapFor(player);
        map.playerSpawns().add(new MapConfig.ConfiguredLocation(
                player.getLocation().getX(),
                player.getLocation().getY(),
                player.getLocation().getZ(),
                player.getLocation().getYaw(),
                player.getLocation().getPitch()
        ));
        plugin.configs().saveArenas();
        player.sendMessage(Messages.parse("<green>Added player spawn to map <white>" + map.id() + "</white>.</green>"));
        return true;
    }

    private boolean setZombieSpawn(Player player, String[] args) {
        int weight = args.length > 1 ? parseInt(args[1], 1) : 10;
        String zone = args.length > 2 ? args[2] : "default";
        MapConfig map = mapFor(player);
        map.zombieSpawns().add(new MapConfig.ZombieSpawnConfig(
                player.getLocation().getX(),
                player.getLocation().getY(),
                player.getLocation().getZ(),
                weight,
                zone
        ));
        plugin.configs().saveArenas();
        player.sendMessage(Messages.parse("<green>Added zombie spawn (weight " + weight + ", zone " + zone + ").</green>"));
        return true;
    }

    private boolean setChest(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Messages.parse("<red>Usage: /bd setchest <category></red>"));
            return true;
        }
        String category = args[1].toLowerCase(Locale.ROOT);
        LootConfig.LootTable table = plugin.configs().loot().table(category);
        if (table == null) {
            player.sendMessage(Messages.parse("<red>Unknown category. Use "
                    + String.join(", ", plugin.configs().loot().tables().keySet()) + ".</red>"));
            return true;
        }
        Block target = player.getTargetBlockExact(6);
        if (target == null || !(target.getState() instanceof Container)) {
            player.sendMessage(Messages.parse("<red>Look at a chest, barrel, or other container.</red>"));
            return true;
        }
        MapConfig map = mapFor(player);
        map.chests().removeIf(marker -> marker.sameBlock(target.getX(), target.getY(), target.getZ()));
        map.chests().add(new MapConfig.ChestMarker(target.getX(), target.getY(), target.getZ(), category, false));
        plugin.configs().saveArenas();
        player.sendMessage(Messages.parse("<green>Registered " + category + " chest at "
                + target.getX() + ", " + target.getY() + ", " + target.getZ() + ".</green>"));
        return true;
    }

    private boolean scanChests(Player player, String[] args) {
        if (args.length < 2 || args[1].equalsIgnoreCase("replace")) {
            player.sendMessage(Messages.parse("<red>Usage: /bd scanchests <map> [replace]</red>"));
            return true;
        }
        String mapId = args[1].toLowerCase(Locale.ROOT);
        boolean replace = args.length > 2 && args[2].equalsIgnoreCase("replace");
        ChestScanner.ScanResult result = new ChestScanner(plugin).scan(mapId, replace);
        if (!result.ok()) {
            player.sendMessage(Messages.parse("<red>" + result.error() + "</red>"));
            return true;
        }
        player.sendMessage(Messages.parse("<green>Registered <white>" + result.added() + "</white> auto chests on map <white>"
                + result.mapId() + "</white>"
                + (replace ? " (replaced previous auto chests)" : "")
                + ". Manual /bd setchest entries were kept.</green>"));
        player.sendMessage(Messages.parse("<gray>Scanned BattleArena bounds " + result.bounds()
                + " in world " + result.worldName() + ".</gray>"));
        return true;
    }

    private boolean setExtractPos(Player player, String[] args) {
        if (args.length < 2 || (!args[1].equals("1") && !args[1].equals("2"))) {
            player.sendMessage(Messages.parse("<red>Usage: /bd extractpos <1|2></red>"));
            return true;
        }
        Location location = player.getLocation().getBlock().getLocation();
        if (args[1].equals("1")) {
            extractPos1.put(player.getUniqueId(), location);
        } else {
            extractPos2.put(player.getUniqueId(), location);
        }
        player.sendMessage(Messages.parse("<green>Extract pos" + args[1] + " set at <white>"
                + location.getBlockX() + ", " + location.getBlockY() + ", " + location.getBlockZ()
                + "</white>. Then /bd setextract <name> cuboid</green>"));
        return true;
    }

    private boolean setExtract(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Messages.parse("<red>Usage: /bd setextract <name> [radius|cuboid]</red>"));
            return true;
        }
        String name = args[1].toLowerCase(Locale.ROOT);
        MapConfig map = mapFor(player);
        MapConfig.ExtractionZoneConfig zone;
        if (args.length > 2 && args[2].equalsIgnoreCase("cuboid")) {
            Location pos1 = extractPos1.get(player.getUniqueId());
            Location pos2 = extractPos2.get(player.getUniqueId());
            if (pos1 == null || pos2 == null) {
                player.sendMessage(Messages.parse("<red>Set both corners first with /bd extractpos 1 and /bd extractpos 2.</red>"));
                return true;
            }
            if (pos1.getWorld() == null || pos2.getWorld() == null
                    || !pos1.getWorld().getUID().equals(pos2.getWorld().getUID())) {
                player.sendMessage(Messages.parse("<red>Both extract corners must be in the same world.</red>"));
                return true;
            }
            zone = MapConfig.ExtractionZoneConfig.cuboid(
                    name,
                    pos1.getBlockX(), pos1.getBlockY(), pos1.getBlockZ(),
                    pos2.getBlockX(), pos2.getBlockY(), pos2.getBlockZ()
            );
        } else {
            double radius = args.length > 2 ? parseDouble(args[2], 10) : 10;
            zone = MapConfig.ExtractionZoneConfig.sphere(
                    name,
                    player.getLocation().getX(),
                    player.getLocation().getY(),
                    player.getLocation().getZ(),
                    radius
            );
        }
        map.extractionZones().put(name, zone);
        plugin.configs().saveArenas();
        player.sendMessage(Messages.parse("<green>Set extraction zone <white>" + name + "</white> "
                + zone.describe() + ".</green>"));
        return true;
    }

    private boolean listExtract(Player player) {
        MapConfig map = plugin.configs().mapByWorld(player.getWorld().getName());
        if (map == null || map.extractionZones().isEmpty()) {
            player.sendMessage(Messages.parse("<gray>No extraction zones for this world.</gray>"));
            return true;
        }
        player.sendMessage(Messages.parse("<gold>Extraction zones for <white>" + map.id() + "</white>:</gold>"));
        for (MapConfig.ExtractionZoneConfig zone : map.extractionZones().values()) {
            player.sendMessage(Messages.parse("<gray>- " + zone.id() + " @ " + zone.describe() + "</gray>"));
        }
        return true;
    }

    private boolean toggleDebug(CommandSender sender, String[] args) {
        boolean enabled;
        if (args.length > 1) {
            String value = args[1].toLowerCase(Locale.ROOT);
            if (value.equals("on") || value.equals("true") || value.equals("1")) {
                enabled = true;
            } else if (value.equals("off") || value.equals("false") || value.equals("0")) {
                enabled = false;
            } else {
                sender.sendMessage(Messages.parse("<red>Usage: /bd debug [on|off]</red>"));
                return true;
            }
        } else {
            enabled = !plugin.configs().debug();
        }
        plugin.configs().setDebug(enabled);
        sender.sendMessage(Messages.parse(enabled
                ? "<green>Debug logging ON. Watch console for [debug] lines.</green>"
                : "<gray>Debug logging OFF.</gray>"));
        plugin.getLogger().info("Debug logging " + (enabled ? "ON" : "OFF") + " by " + sender.getName());
        return true;
    }

    private boolean info(Player player) {
        var session = plugin.getGameManager().session(player);
        if (session == null) {
            player.sendMessage(Messages.parse("<gray>You are not in a Blocking Dead match.</gray>"));
            return true;
        }
        player.sendMessage(Messages.parse("<gold>State:</gold> <white>" + session.state()
                + "</white> <gray>•</gray> <gold>Elapsed:</gold> <white>" + session.elapsedSeconds() + "s</white>"));
        player.sendMessage(Messages.parse("<gold>World:</gold> <white>"
                + (session.world() == null ? "none" : session.world().getName())
                + "</white> <gray>•</gray> <gold>Prepared:</gold> <white>" + session.prepared() + "</white>"));
        player.sendMessage(Messages.parse("<gold>Zombies:</gold> <white>" + session.trackedZombies().size()
                + "</white> <gray>•</gray> <gold>Target:</gold> <white>"
                + plugin.difficulty().targetPopulation(session)
                + "</white> <gray>•</gray> <gold>Debug:</gold> <white>"
                + (plugin.configs().debug() ? "ON" : "OFF") + "</white>"));
        return true;
    }

    private MapConfig mapFor(Player player) {
        return plugin.configs().mapOrCreateForWorld(player.getWorld().getName());
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static double parseDouble(String value, double fallback) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Stream.of("setspawn", "setzspawn", "setchest", "scanchests", "extractpos", "setextract", "listextract", "reload", "debug", "info")
                    .filter(value -> value.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("scanchests")) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return Stream.concat(
                            plugin.configs().maps().stream().map(MapConfig::id),
                            new BattleArenaMaps(plugin).mapNames().stream()
                    )
                    .distinct()
                    .filter(value -> value.startsWith(prefix))
                    .toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("scanchests")) {
            return Stream.of("replace")
                    .filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("debug")) {
            return Stream.of("on", "off")
                    .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("extractpos")) {
            return Stream.of("1", "2")
                    .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("setextract")) {
            return Stream.of("cuboid")
                    .filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("setchest")) {
            return plugin.configs().loot().tables().keySet().stream()
                    .filter(value -> value.startsWith(args[1].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        return List.of();
    }
}
