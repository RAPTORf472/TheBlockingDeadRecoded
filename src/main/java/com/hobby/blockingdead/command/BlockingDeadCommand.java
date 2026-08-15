package com.hobby.blockingdead.command;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.arena.BattleArenaMaps;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.LootConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.loot.ChestSeeder;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

public final class BlockingDeadCommand implements CommandExecutor, TabCompleter {
    private static final long CONFIRM_MS = 15_000;

    private final BlockingDeadPlugin plugin;
    private final Map<UUID, Location> extractPos1 = new HashMap<>();
    private final Map<UUID, Location> extractPos2 = new HashMap<>();
    private final Map<UUID, PendingPopulate> pendingPopulate = new HashMap<>();

    public BlockingDeadCommand(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Messages.parse("<gray>/bd setspawn | setzspawn [weight] [zone] | setchest <category> | scanchests <map> [replace] | populatechests <map> [mode...] [count] [replace|replace-all] | clearchests <map> [blocks] | confirm | cancelseed | extractpos <1|2> | setextract <name> [radius|cuboid] | listextract | reload | debug | info</gray>"));
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("reload")) {
            if (plugin.configs().reloadIfIdle()) {
                sender.sendMessage(Messages.parse("<green>Configuration reloaded. Debug is "
                        + (plugin.configs().debug() ? "ON" : "OFF") + ".</green>"));
            } else {
                sender.sendMessage(Messages.parse("<red>Cannot reload while a match or chest scan is running.</red>"));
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
            case "populatechests" -> populateChests(player, args);
            case "clearchests" -> clearChests(player, args);
            case "confirm" -> confirmPopulate(player);
            case "cancelseed" -> cancelSeed(player);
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
        ChestSeeder.StartResult result = plugin.chests().startScan(player, mapId, replace);
        if (!result.ok()) {
            player.sendMessage(Messages.parse("<red>" + result.error() + "</red>"));
        }
        return true;
    }

    private boolean populateChests(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Messages.parse("<red>Usage: /bd populatechests <map> [scan|walls|corners|rooms|scatter|grid|outdoor|facade...] [count] [replace|replace-all]</red>"));
            return true;
        }
        String mapId = args[1].toLowerCase(Locale.ROOT);
        PluginConfig.ChestSeed defaults = plugin.configs().plugin().seed();
        LinkedHashSet<PluginConfig.SeedMode> modes = new LinkedHashSet<>();
        int count = defaults.count();
        ChestSeeder.ReplaceMode replace = ChestSeeder.ReplaceMode.NONE;
        boolean confirm = false;
        for (int i = 2; i < args.length; i++) {
            String token = args[i].toLowerCase(Locale.ROOT);
            if (token.equals("replace-all")) {
                replace = ChestSeeder.ReplaceMode.ALL;
                continue;
            }
            if (token.equals("replace")) {
                replace = ChestSeeder.ReplaceMode.MARKED;
                continue;
            }
            if (token.equals("confirm")) {
                confirm = true;
                continue;
            }
            PluginConfig.SeedMode parsedMode = PluginConfig.SeedMode.from(token);
            if (parsedMode != null) {
                modes.add(parsedMode);
                continue;
            }
            try {
                count = Math.max(1, Integer.parseInt(token));
            } catch (NumberFormatException ignored) {
                player.sendMessage(Messages.parse("<red>Unknown option '" + args[i]
                        + "'. Use a mode, count, replace, replace-all, or confirm.</red>"));
                return true;
            }
        }
        if (modes.isEmpty()) {
            modes.addAll(defaults.modes());
        }
        if (modes.contains(PluginConfig.SeedMode.SCAN) && modes.size() > 1) {
            player.sendMessage(Messages.parse("<red>scan cannot be combined with other modes.</red>"));
            return true;
        }
        if (replace != ChestSeeder.ReplaceMode.NONE && !modes.contains(PluginConfig.SeedMode.SCAN) && !confirm) {
            return promptPopulate(player, mapId, modes, count, replace);
        }
        if (confirm && !consumePopulateConfirm(player, mapId, modes, count, replace)) {
            return true;
        }
        return runPopulate(player, mapId, modes, count, replace);
    }

    private boolean promptPopulate(
            Player player,
            String mapId,
            Set<PluginConfig.SeedMode> modes,
            int count,
            ChestSeeder.ReplaceMode replace
    ) {
        ChestSeeder.WipePreview preview = plugin.chests().preview(mapId, replace);
        if (!preview.ok()) {
            player.sendMessage(Messages.parse("<red>" + preview.error() + "</red>"));
            return true;
        }
        pendingPopulate.put(player.getUniqueId(), new PendingPopulate(
                mapId, Set.copyOf(modes), count, replace, System.currentTimeMillis() + CONFIRM_MS));
        String modeName = ChestSeeder.describeModes(modes);
        if (replace == ChestSeeder.ReplaceMode.ALL) {
            player.sendMessage(Messages.parse("<red>This will remove <white>all " + preview.blocks()
                    + "</white> chests/barrels in bounds on <white>" + preview.mapId()
                    + "</white>, then place <white>" + count + "</white> (" + modeName + ").</red>"));
        } else {
            player.sendMessage(Messages.parse("<red>This will remove <white>" + preview.blocks()
                    + "</white> marked chests from arenas.yml on <white>" + preview.mapId()
                    + "</white> (" + preview.markers() + " entries), then place <white>" + count
                    + "</white> (" + modeName + "). Unlisted chests stay.</red>"));
        }
        player.sendMessage(Messages.parse("<gray>Expires in 15s. <click:run_command:'/bd confirm'><red><bold>[Confirm]</bold></red></click> or type <white>/bd confirm</white>.</gray>"));
        return true;
    }

    private boolean consumePopulateConfirm(
            Player player,
            String mapId,
            Set<PluginConfig.SeedMode> modes,
            int count,
            ChestSeeder.ReplaceMode replace
    ) {
        PendingPopulate pending = pendingPopulate.get(player.getUniqueId());
        if (pending == null || !pending.valid()) {
            pendingPopulate.remove(player.getUniqueId());
            player.sendMessage(Messages.parse("<red>Nothing to confirm. Run replace or replace-all first, then /bd confirm within 15s.</red>"));
            return false;
        }
        if (!pending.mapId().equals(mapId) || !pending.modes().equals(modes)
                || pending.count() != count || pending.replace() != replace) {
            player.sendMessage(Messages.parse("<red>That does not match the pending populate. Use /bd confirm or run the same command again.</red>"));
            return false;
        }
        pendingPopulate.remove(player.getUniqueId());
        return true;
    }

    private boolean confirmPopulate(Player player) {
        PendingPopulate pending = pendingPopulate.remove(player.getUniqueId());
        if (pending == null || !pending.valid()) {
            player.sendMessage(Messages.parse("<red>Nothing to confirm, or it expired. Run replace or replace-all again.</red>"));
            return true;
        }
        return runPopulate(player, pending.mapId(), pending.modes(), pending.count(), pending.replace());
    }

    private boolean runPopulate(
            Player player,
            String mapId,
            Set<PluginConfig.SeedMode> modes,
            int count,
            ChestSeeder.ReplaceMode replace
    ) {
        ChestSeeder.StartResult result = plugin.chests().startPopulate(player, mapId, modes, count, replace);
        if (!result.ok()) {
            player.sendMessage(Messages.parse("<red>" + result.error() + "</red>"));
        }
        return true;
    }

    private boolean cancelSeed(Player player) {
        if (!plugin.chests().cancel("Chest scan cancelled.")) {
            player.sendMessage(Messages.parse("<gray>No chest scan is running.</gray>"));
        }
        return true;
    }

    private boolean clearChests(Player player, String[] args) {
        if (args.length < 2) {
            player.sendMessage(Messages.parse("<red>Usage: /bd clearchests <map> [blocks]</red>"));
            return true;
        }
        String mapId = args[1].toLowerCase(Locale.ROOT);
        boolean removeBlocks = args.length > 2 && args[2].equalsIgnoreCase("blocks");
        ChestSeeder.Result result = plugin.chests().clear(mapId, removeBlocks);
        if (!result.ok()) {
            player.sendMessage(Messages.parse("<red>" + result.error() + "</red>"));
            return true;
        }
        boolean keptManual = plugin.configs().plugin().seed().keepManual();
        player.sendMessage(Messages.parse("<green>Cleared <white>" + result.placed() + "</white> chest markers on <white>"
                + result.mapId() + "</white>"
                + (removeBlocks ? " and removed their blocks" : "")
                + (keptManual ? ". Manual /bd setchest entries were kept." : ".")
                + "</green>"));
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
            return Stream.of("setspawn", "setzspawn", "setchest", "scanchests", "populatechests", "clearchests",
                            "confirm", "cancelseed", "extractpos", "setextract", "listextract", "reload", "debug", "info")
                    .filter(value -> value.startsWith(args[0].toLowerCase(Locale.ROOT)))
                    .toList();
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("scanchests")
                || args[0].equalsIgnoreCase("populatechests")
                || args[0].equalsIgnoreCase("clearchests"))) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return Stream.concat(
                            plugin.configs().maps().stream().map(MapConfig::id),
                            new BattleArenaMaps(plugin).mapNames().stream()
                    )
                    .distinct()
                    .filter(value -> value.startsWith(prefix))
                    .toList();
        }
        if (args.length >= 3 && args[0].equalsIgnoreCase("populatechests")) {
            String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
            return Stream.of("scan", "walls", "corners", "rooms", "scatter", "grid", "outdoor", "facade",
                            "replace", "replace-all", "confirm")
                    .filter(value -> value.startsWith(prefix))
                    .toList();
        }
        if (args.length == 3 && args[0].equalsIgnoreCase("clearchests")) {
            return Stream.of("blocks")
                    .filter(value -> value.startsWith(args[2].toLowerCase(Locale.ROOT)))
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

    private record PendingPopulate(
            String mapId,
            Set<PluginConfig.SeedMode> modes,
            int count,
            ChestSeeder.ReplaceMode replace,
            long expiresAt
    ) {
        boolean valid() {
            return System.currentTimeMillis() <= expiresAt;
        }
    }
}
