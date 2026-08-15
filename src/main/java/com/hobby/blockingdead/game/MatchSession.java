package com.hobby.blockingdead.game;

import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.player.PlayerStatus;
import org.battleplugins.arena.competition.Competition;
import org.battleplugins.arena.competition.LiveCompetition;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class MatchSession {
    private final UUID id = UUID.randomUUID();
    private final Competition<?> competition;
    private final MapConfig map;
    private World world;
    private boolean prepared;
    private GameState state = GameState.QUIET;
    private int elapsedSeconds;
    private MapConfig.ExtractionZoneConfig extractionZone;
    private final Map<UUID, PlayerStatus> statuses = new HashMap<>();
    private final Map<UUID, Integer> humanKills = new HashMap<>();
    private final Map<UUID, Integer> zombieKills = new HashMap<>();
    private final Map<UUID, TextDisplay> holograms = new HashMap<>();
    private final Map<UUID, Scoreboard> scoreboards = new HashMap<>();
    private final Map<Location, ItemStack[]> generatedChests = new HashMap<>();
    private final List<MapConfig.ChestMarker> matchChests = new ArrayList<>();
    private boolean matchChestsResolved;
    private final Set<UUID> trackedZombies = new HashSet<>();
    private final Set<UUID> leftBehind = new HashSet<>();
    private boolean ending;

    public MatchSession(Competition<?> competition, MapConfig map, World world) {
        this.competition = competition;
        this.map = map;
        this.world = world;
    }

    public UUID id() {
        return id;
    }

    public Competition<?> competition() {
        return competition;
    }

    public LiveCompetition<?> liveCompetition() {
        return competition instanceof LiveCompetition<?> live ? live : null;
    }

    public MapConfig map() {
        return map;
    }

    public World world() {
        return world;
    }

    public void setWorld(World world) {
        this.world = world;
    }

    public boolean prepared() {
        return prepared;
    }

    public void setPrepared(boolean prepared) {
        this.prepared = prepared;
    }

    public boolean inMatchWorld(Player player) {
        return world != null && player.getWorld().getUID().equals(world.getUID());
    }

    public GameState state() {
        return state;
    }

    public void setState(GameState state) {
        this.state = state;
    }

    public int elapsedSeconds() {
        return elapsedSeconds;
    }

    public void incrementElapsed() {
        elapsedSeconds++;
    }

    public MapConfig.ExtractionZoneConfig extractionZone() {
        return extractionZone;
    }

    public void setExtractionZone(MapConfig.ExtractionZoneConfig extractionZone) {
        this.extractionZone = extractionZone;
    }

    public Map<UUID, PlayerStatus> statuses() {
        return statuses;
    }

    public Map<UUID, Integer> humanKills() {
        return humanKills;
    }

    public Map<UUID, Integer> zombieKills() {
        return zombieKills;
    }

    public Map<UUID, TextDisplay> holograms() {
        return holograms;
    }

    public Map<UUID, Scoreboard> scoreboards() {
        return scoreboards;
    }

    public Map<Location, ItemStack[]> generatedChests() {
        return generatedChests;
    }

    public List<MapConfig.ChestMarker> matchChests() {
        return matchChests;
    }

    public boolean matchChestsResolved() {
        return matchChestsResolved;
    }

    public void setMatchChestsResolved(boolean matchChestsResolved) {
        this.matchChestsResolved = matchChestsResolved;
    }

    public Set<UUID> trackedZombies() {
        return trackedZombies;
    }

    public Set<UUID> leftBehind() {
        return leftBehind;
    }

    public boolean isEnding() {
        return ending;
    }

    public void setEnding(boolean ending) {
        this.ending = ending;
    }

    public Collection<UUID> aliveIds() {
        return statuses.entrySet().stream()
                .filter(entry -> entry.getValue() == PlayerStatus.ALIVE || entry.getValue() == PlayerStatus.LEFT_BEHIND)
                .map(Map.Entry::getKey)
                .toList();
    }

    public boolean isAlive(UUID id) {
        PlayerStatus status = statuses.get(id);
        return status == PlayerStatus.ALIVE || status == PlayerStatus.LEFT_BEHIND;
    }

    public boolean zombiesActive() {
        return state == GameState.SURVIVAL
                || state == GameState.EXTRACT_ANNOUNCED
                || state == GameState.LAST_STAND;
    }

    public boolean extractionActive() {
        return state == GameState.EXTRACT_ANNOUNCED || state == GameState.LAST_STAND;
    }
}
