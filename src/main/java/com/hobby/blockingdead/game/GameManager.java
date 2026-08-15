package com.hobby.blockingdead.game;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.util.Messages;
import org.battleplugins.arena.ArenaPlayer;
import org.battleplugins.arena.competition.Competition;
import org.battleplugins.arena.competition.LiveCompetition;
import org.battleplugins.arena.competition.map.LiveCompetitionMap;
import org.battleplugins.arena.competition.map.MapType;
import org.battleplugins.arena.competition.phase.CompetitionPhase;
import org.battleplugins.arena.competition.phase.CompetitionPhaseType;
import org.battleplugins.arena.competition.phase.phases.VictoryPhase;
import org.bukkit.GameRule;
import org.bukkit.World;
import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GameManager {
    private final BlockingDeadPlugin plugin;
    private final Map<Competition<?>, MatchSession> sessions = new HashMap<>();
    private final Map<Competition<?>, MatchTicker> tickers = new HashMap<>();
    private long nextBindLog;

    public GameManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(Competition<?> competition) {
        if (sessions.containsKey(competition)) {
            return;
        }
        LiveCompetition<?> live = competition instanceof LiveCompetition<?> value ? value : null;
        if (live == null) {
            plugin.getLogger().warning("Blocking Dead received a non-live competition.");
            return;
        }
        String mapName = live.getMap().getName();
        MapConfig foundMap = plugin.configs().map(mapName);
        if (foundMap == null) {
            World playerWorld = worldOf(live);
            if (playerWorld != null) {
                foundMap = plugin.configs().mapByWorld(playerWorld.getName());
            }
        }
        if (foundMap == null) {
            plugin.getLogger().severe("No arenas.yml entry for BattleArena map '" + mapName + "'.");
            return;
        }
        if (foundMap.extractionZones().isEmpty()) {
            plugin.getLogger().severe("Map '" + foundMap.id() + "' has no extraction zones. Use /bd setextract.");
            for (ArenaPlayer arenaPlayer : live.getPlayers()) {
                Player player = arenaPlayer.getPlayer();
                if (player != null) {
                    Messages.send(player, "<red>This map has no extraction zones. Add one with /bd setextract.</red>");
                }
            }
            return;
        }

        MatchSession session = new MatchSession(competition, foundMap, null);
        sessions.put(competition, session);
        plugin.players().registerParticipants(session);

        MatchTicker ticker = new MatchTicker(plugin, session);
        tickers.put(competition, ticker);
        ticker.start();
        plugin.getLogger().info("Blocking Dead waiting to bind live world for map " + foundMap.id());
    }

    public boolean prepareIfReady(MatchSession session) {
        if (session.prepared() || session.isEnding()) {
            return session.prepared();
        }
        LiveCompetition<?> live = session.liveCompetition();
        if (live == null) {
            return false;
        }
        World matchWorld = resolveCompetitionWorld(live, session.map());
        if (matchWorld == null || !isUsableMatchWorld(live, session.map(), matchWorld)) {
            debugBind("waiting for live world map=" + session.map().id()
                    + " resolved=" + (matchWorld == null ? "none" : matchWorld.getName()));
            return false;
        }
        if (!playersInWorld(session, matchWorld)) {
            debugBind("waiting for players in " + matchWorld.getName());
            return false;
        }
        session.setWorld(matchWorld);
        session.setPrepared(true);
        matchWorld.setDifficulty(org.bukkit.Difficulty.HARD);
        applyWorldTime(matchWorld);
        teleportToConfiguredSpawns(session, matchWorld);
        plugin.loot().giveStarterKits(session);
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (session.isEnding() || session.state() == GameState.ENDED || session.world() == null) {
                return;
            }
            plugin.loot().generateChests(session, 0);
        }, 1L);
        Messages.broadcast(plugin.players().participants(session),
                "<green>Match started.</green> <gray>Loot up. Watch your aim. Rescue comes later.</gray>");
        plugin.getLogger().info("Started Blocking Dead session on map " + session.map().id()
                + " in world " + matchWorld.getName());
        return true;
    }

    public void syncWorld(MatchSession session) {
        LiveCompetition<?> live = session.liveCompetition();
        if (live == null) {
            return;
        }
        World matchWorld = resolveCompetitionWorld(live, session.map());
        if (matchWorld != null && isUsableMatchWorld(live, session.map(), matchWorld) && matchWorld != session.world()) {
            plugin.getLogger().info("Rebound Blocking Dead world from "
                    + (session.world() == null ? "none" : session.world().getName())
                    + " to " + matchWorld.getName());
            session.setWorld(matchWorld);
        }
    }

    public boolean isUsableMatchWorld(MatchSession session, World world) {
        return isUsableMatchWorld(session.liveCompetition(), session.map(), world);
    }

    public boolean isUsableMatchWorld(LiveCompetition<?> live, MapConfig map, World world) {
        if (world == null || live == null) {
            return false;
        }
        if (!(live.getMap() instanceof LiveCompetitionMap liveMap)) {
            return true;
        }
        World mapWorld = liveMap.getWorld();
        World parent = liveMap.getParentWorld();
        World template = plugin.getServer().getWorld(map.worldName());
        if (liveMap.getType() == MapType.DYNAMIC) {
            if (mapWorld == null || sameWorld(mapWorld, parent, template)) {
                return false;
            }
            return world.getUID().equals(mapWorld.getUID());
        }
        return mapWorld == null || world.getUID().equals(mapWorld.getUID());
    }

    public void stop(Competition<?> competition) {
        MatchTicker ticker = tickers.remove(competition);
        if (ticker != null) {
            ticker.stop();
        }
        MatchSession session = sessions.remove(competition);
        if (session == null) {
            return;
        }
        session.setState(GameState.ENDED);
        plugin.zombies().cleanup(session);
        plugin.holograms().removeAll(session);
        plugin.scoreboards().removeAll(session);
        plugin.getLogger().info("Stopped Blocking Dead session " + session.id());
    }

    public void resolve(MatchSession session) {
        if (session.isEnding() || session.state() == GameState.ENDED) {
            return;
        }
        session.setEnding(true);
        session.setState(GameState.ENDED);

        LiveCompetition<?> live = session.liveCompetition();
        if (live == null) {
            stop(session.competition());
            return;
        }

        Set<ArenaPlayer> victors = new HashSet<>();
        for (Player player : plugin.players().winners(session)) {
            ArenaPlayer arenaPlayer = ArenaPlayer.getArenaPlayer(player);
            if (arenaPlayer != null) {
                victors.add(arenaPlayer);
            }
        }

        if (victors.isEmpty()) {
            Messages.broadcast(plugin.players().participants(session), "<red>Nobody reached the rescue.</red>");
        } else {
            Messages.broadcast(plugin.players().participants(session),
                    "<green>" + victors.size() + " survivor(s) extracted.</green>");
        }

        live.getPhaseManager().setPhase(CompetitionPhaseType.VICTORY);
        CompetitionPhase<?> phase = live.getPhaseManager().getCurrentPhase();
        if (phase instanceof VictoryPhase<?> victoryPhase) {
            if (victors.isEmpty()) {
                victoryPhase.onDraw();
            } else {
                victoryPhase.onVictory(victors);
            }
        }
        live.getVictoryManager().end(false);
        stop(session.competition());
    }

    public MatchSession session(Competition<?> competition) {
        return sessions.get(competition);
    }

    public MatchSession session(Player player) {
        for (MatchSession session : sessions.values()) {
            if (session.statuses().containsKey(player.getUniqueId())) {
                return session;
            }
        }
        return null;
    }

    public MatchSession sessionById(UUID id) {
        for (MatchSession session : sessions.values()) {
            if (session.id().equals(id)) {
                return session;
            }
        }
        return null;
    }

    public boolean hasActiveSession() {
        return !sessions.isEmpty();
    }

    public boolean isWorldInUse(World world) {
        if (world == null) {
            return false;
        }
        for (MatchSession session : sessions.values()) {
            if (session.world() != null && session.world().getUID().equals(world.getUID())) {
                return true;
            }
        }
        return false;
    }

    @SuppressWarnings("removal")
    public void applyWorldTime(World world) {
        PluginConfig config = plugin.configs().plugin();
        world.setGameRule(GameRule.DO_DAYLIGHT_CYCLE, false);
        world.setTime(config.startTime());
    }

    public void advanceWorldTime(MatchSession session) {
        World world = session.world();
        if (world == null) {
            return;
        }
        int advance = plugin.configs().plugin().advanceTicksPerSecond();
        if (advance <= 0) {
            return;
        }
        world.setTime(world.getTime() + advance);
    }

    World resolveCompetitionWorld(LiveCompetition<?> live, MapConfig map) {
        World template = plugin.getServer().getWorld(map.worldName());
        World mapWorld = null;
        World parentWorld = null;
        MapType mapType = null;
        if (live.getMap() instanceof LiveCompetitionMap liveMap) {
            mapWorld = liveMap.getWorld();
            parentWorld = liveMap.getParentWorld();
            mapType = liveMap.getType();
        }

        if (mapWorld != null && (mapType != MapType.DYNAMIC || !sameWorld(mapWorld, parentWorld, template))) {
            return mapWorld;
        }
        if (mapType == MapType.DYNAMIC) {
            return null;
        }
        for (ArenaPlayer player : live.getPlayers()) {
            Player bukkit = player.getPlayer();
            if (bukkit != null && bukkit.isOnline()) {
                return bukkit.getWorld();
            }
        }
        return mapWorld != null ? mapWorld : template;
    }

    private void teleportToConfiguredSpawns(MatchSession session, World world) {
        var spawns = session.map().playerSpawns();
        if (spawns.isEmpty()) {
            return;
        }
        int index = 0;
        for (Player player : plugin.players().alivePlayers(session)) {
            player.teleport(spawns.get(index % spawns.size()).toLocation(world));
            index++;
        }
    }

    private void debugBind(String message) {
        long now = System.currentTimeMillis();
        if (now < nextBindLog) {
            return;
        }
        nextBindLog = now + 2000L;
        plugin.debug(message);
    }

    private boolean playersInWorld(MatchSession session, World world) {
        boolean any = false;
        for (Player player : plugin.players().alivePlayers(session)) {
            any = true;
            if (!player.getWorld().getUID().equals(world.getUID())) {
                return false;
            }
        }
        return any;
    }

    private static boolean sameWorld(World world, World parent, World template) {
        if (world == null) {
            return true;
        }
        if (parent != null && world.getUID().equals(parent.getUID())) {
            return true;
        }
        return template != null && world.getUID().equals(template.getUID());
    }

    private World worldOf(LiveCompetition<?> live) {
        for (ArenaPlayer player : live.getPlayers()) {
            return player.getPlayer().getWorld();
        }
        return null;
    }
}
