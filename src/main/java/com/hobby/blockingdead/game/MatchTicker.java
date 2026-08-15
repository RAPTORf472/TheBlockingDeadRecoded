package com.hobby.blockingdead.game;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

public final class MatchTicker {
    private final BlockingDeadPlugin plugin;
    private final MatchSession session;
    private BukkitTask task;
    private int tick;

    public MatchTicker(BlockingDeadPlugin plugin, MatchSession session) {
        this.plugin = plugin;
        this.session = session;
    }

    public void start() {
        task = plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 1L, 1L);
    }

    public void stop() {
        if (task != null) {
            task.cancel();
            task = null;
        }
    }

    private void tick() {
        if (session.state() == GameState.ENDED || session.isEnding()) {
            return;
        }
        plugin.getGameManager().syncWorld(session);
        if (plugin.players().alivePlayers(session).isEmpty()) {
            plugin.getGameManager().resolve(session);
            return;
        }
        if (!plugin.getGameManager().prepareIfReady(session)) {
            plugin.scoreboards().update(session);
            return;
        }
        tick++;
        PluginConfig config = plugin.configs().plugin();
        if (tick == 1) {
            plugin.scoreboards().update(session);
        }

        if (tick % 20 == 0) {
            session.incrementElapsed();
            plugin.getGameManager().advanceWorldTime(session);
            transition();
            actionBar();
            plugin.extraction().tickLeftBehind(session);
            plugin.scoreboards().update(session);
        }

        if (tick % 40 == 0) {
            plugin.zombies().tickSounds(session);
        }

        if (tick % config.fireworksPeriodTicks() == 0) {
            plugin.extraction().launchFireworks(session);
        }

        if (tick % plugin.configs().zombies().tickPeriod() == 0) {
            plugin.zombies().maintainPopulation(session);
            plugin.zombies().maintainHunters(session);
        }

        if (session.elapsedSeconds() >= config.maxDurationSeconds()) {
            plugin.getGameManager().resolve(session);
        }
    }

    private void transition() {
        PluginConfig config = plugin.configs().plugin();
        int elapsed = session.elapsedSeconds();
        GameState current = session.state();

        if (current == GameState.QUIET && elapsed >= config.zombieStartDelaySeconds()) {
            session.setState(GameState.SURVIVAL);
            broadcast("<gray>The dead are moving. Stay together and watch your fire.</gray>");
        }
        if (elapsed >= config.announceAtSeconds() && (current == GameState.QUIET || current == GameState.SURVIVAL)) {
            session.setState(GameState.EXTRACT_ANNOUNCED);
            plugin.extraction().announce(session);
        }
        if (elapsed >= config.lastStandStartSeconds() && current != GameState.LAST_STAND && current != GameState.ENDED) {
            session.setState(GameState.LAST_STAND);
            var zone = session.extractionZone();
            if (zone != null) {
                broadcast("<red>Last stand. Hold <white>" + zone.id() + "</white> at <white>"
                        + zone.coordLabel() + "</white> until extraction.</red>");
            } else {
                broadcast("<red>Last stand. Hold the rescue zone until extraction.</red>");
            }
            plugin.extraction().tickLeftBehind(session);
        }
    }

    private void actionBar() {
        PluginConfig config = plugin.configs().plugin();
        int remaining = Math.max(0, config.maxDurationSeconds() - session.elapsedSeconds());
        String label = switch (session.state()) {
            case QUIET -> "Secure the area";
            case SURVIVAL -> "Survive";
            case EXTRACT_ANNOUNCED -> "Get to the rescue";
            case LAST_STAND -> "Hold the zone";
            case ENDED -> "Match over";
        };
        var zone = session.extractionZone();
        if (zone != null && (session.state() == GameState.EXTRACT_ANNOUNCED || session.state() == GameState.LAST_STAND)) {
            label = label + "  •  " + zone.id() + " " + zone.coordLabel();
        }
        Component bar = Component.text(label + "  •  " + format(remaining), NamedTextColor.GOLD);
        for (Player player : plugin.players().participants(session)) {
            player.sendActionBar(bar);
        }
    }

    private void broadcast(String message) {
        Messages.broadcast(plugin.players().participants(session), message);
    }

    private static String format(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }
}
