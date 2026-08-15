package com.hobby.blockingdead.scoreboard;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.player.PlayerStatus;
import io.papermc.paper.scoreboard.numbers.NumberFormat;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MatchScoreboardManager {
    private static final String OBJECTIVE = "bd";
    private static final int MAX_LINES = 14;
    private static final TextColor GOLD = TextColor.color(0xF4C25A);
    private static final TextColor MUTED = TextColor.color(0x8A8A8A);
    private static final TextColor VALUE = TextColor.color(0xF2F2F2);
    private static final TextColor ACCENT = TextColor.color(0xE85D4C);

    private final BlockingDeadPlugin plugin;

    public MatchScoreboardManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void update(MatchSession session) {
        if (!plugin.configs().plugin().scoreboard()) {
            removeAll(session);
            return;
        }
        for (Player player : plugin.players().participants(session)) {
            apply(session, player);
        }
    }

    public void remove(MatchSession session, Player player) {
        session.scoreboards().remove(player.getUniqueId());
        if (player.isOnline()) {
            player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
        }
    }

    public void removeAll(MatchSession session) {
        for (Player player : plugin.players().participants(session)) {
            if (player.getScoreboard() != Bukkit.getScoreboardManager().getMainScoreboard()) {
                player.setScoreboard(Bukkit.getScoreboardManager().getMainScoreboard());
            }
        }
        session.scoreboards().clear();
    }

    private void apply(MatchSession session, Player player) {
        Scoreboard board = session.scoreboards().computeIfAbsent(player.getUniqueId(),
                id -> Bukkit.getScoreboardManager().getNewScoreboard());
        Objective objective = board.getObjective(OBJECTIVE);
        if (objective == null) {
            objective = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY, title(session));
            objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            objective.numberFormat(NumberFormat.blank());
        } else {
            objective.displayName(title(session));
        }
        List<Component> lines = lines(session, player);
        int shown = Math.min(lines.size(), MAX_LINES);
        for (int i = 0; i < MAX_LINES; i++) {
            String entry = entry(i);
            Team team = board.getTeam("l" + i);
            if (i >= shown) {
                board.resetScores(entry);
                if (team != null) {
                    team.removeEntry(entry);
                }
                continue;
            }
            if (team == null) {
                team = board.registerNewTeam("l" + i);
            }
            team.prefix(lines.get(i));
            team.suffix(Component.empty());
            if (!team.hasEntry(entry)) {
                team.addEntry(entry);
            }
            objective.getScore(entry).setScore(shown - i);
        }
        if (player.getScoreboard() != board) {
            player.setScoreboard(board);
        }
    }

    private Component title(MatchSession session) {
        TextColor color = switch (session.state()) {
            case LAST_STAND -> ACCENT;
            case EXTRACT_ANNOUNCED -> GOLD;
            case QUIET -> TextColor.color(0x6EC8C8);
            case ENDED -> MUTED;
            default -> GOLD;
        };
        return Component.text("BLOCKING DEAD", color, TextDecoration.BOLD);
    }

    private List<Component> lines(MatchSession session, Player player) {
        PluginConfig config = plugin.configs().plugin();
        int remaining = Math.max(0, config.maxDurationSeconds() - session.elapsedSeconds());
        PlayerStatus status = session.statuses().getOrDefault(player.getUniqueId(), PlayerStatus.ALIVE);
        int kills = session.humanKills().getOrDefault(player.getUniqueId(), 0);
        int zombieKills = session.zombieKills().getOrDefault(player.getUniqueId(), 0);
        int alive = plugin.players().aliveCount(session);

        List<Component> lines = new ArrayList<>();
        lines.add(blank());
        lines.add(Component.text(prettyMap(session.map().id()), VALUE));
        lines.add(phaseLine(session, status));
        lines.add(divider());
        lines.add(stat("Time", format(remaining), remainingColor(session, remaining)));
        lines.add(stat("Alive", String.valueOf(alive), alive > 1 ? TextColor.color(0x7DDA7D) : ACCENT));
        lines.add(stat("Zombies", String.valueOf(zombieKills), zombieKills > 0 ? TextColor.color(0xC9785A) : MUTED));
        lines.add(stat("Kills", String.valueOf(kills), kills > 0 ? ACCENT : MUTED));
        MapConfig.ExtractionZoneConfig zone = session.extractionZone();
        if (zone != null && (session.state() == GameState.EXTRACT_ANNOUNCED
                || session.state() == GameState.LAST_STAND
                || session.state() == GameState.ENDED)) {
            lines.add(divider());
            lines.add(labelValue("Rescue", zone.id(), GOLD));
            lines.add(Component.text("  " + zone.coordLabel(), MUTED));
        }
        if (status == PlayerStatus.LEFT_BEHIND) {
            lines.add(blank());
            lines.add(Component.text("LEFT BEHIND", ACCENT, TextDecoration.BOLD));
        } else if (status == PlayerStatus.DEAD) {
            lines.add(blank());
            lines.add(Component.text("Spectating", MUTED));
        }
        return lines;
    }

    private static Component phaseLine(MatchSession session, PlayerStatus status) {
        if (status == PlayerStatus.LEFT_BEHIND) {
            return Component.text("Hold the zone", ACCENT);
        }
        return switch (session.state()) {
            case QUIET -> Component.text("Loot up", TextColor.color(0x6EC8C8));
            case SURVIVAL -> Component.text("Survive", GOLD);
            case EXTRACT_ANNOUNCED -> Component.text("Get to rescue", GOLD);
            case LAST_STAND -> Component.text("Last stand", ACCENT, TextDecoration.BOLD);
            case ENDED -> Component.text("Match over", MUTED);
        };
    }

    private static TextColor remainingColor(MatchSession session, int remaining) {
        if (session.state() == GameState.LAST_STAND || remaining <= 30) {
            return ACCENT;
        }
        if (remaining <= 90) {
            return GOLD;
        }
        return VALUE;
    }

    private static Component stat(String label, String value, TextColor valueColor) {
        return labelValue(label, value, valueColor);
    }

    private static Component labelValue(String label, String value, TextColor valueColor) {
        int pad = Math.max(1, 12 - label.length() - value.length());
        return Component.text(label, MUTED)
                .append(Component.text(" ".repeat(pad), MUTED))
                .append(Component.text(value, valueColor));
    }

    private static Component divider() {
        return Component.text("────────────", NamedTextColor.DARK_GRAY);
    }

    private static Component blank() {
        return Component.text(" ");
    }

    private static String prettyMap(String id) {
        if (id == null || id.isBlank()) {
            return "Unknown map";
        }
        String[] parts = id.replace('_', ' ').split(" ");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(part.substring(0, 1).toUpperCase(Locale.ROOT));
            if (part.length() > 1) {
                builder.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return builder.toString();
    }

    private static String format(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private static String entry(int index) {
        return "\u00A7" + Integer.toHexString(index);
    }
}
