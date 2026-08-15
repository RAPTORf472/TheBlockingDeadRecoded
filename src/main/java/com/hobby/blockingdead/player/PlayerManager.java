package com.hobby.blockingdead.player;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.util.Messages;
import org.battleplugins.arena.ArenaPlayer;
import org.battleplugins.arena.competition.LiveCompetition;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PlayerManager {
    private final BlockingDeadPlugin plugin;

    public PlayerManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void registerParticipants(MatchSession session) {
        LiveCompetition<?> live = session.liveCompetition();
        if (live == null) {
            return;
        }
        int iframes = plugin.configs().plugin().spawnIframesSeconds() * 20;
        for (ArenaPlayer arenaPlayer : live.getPlayers()) {
            Player player = arenaPlayer.getPlayer();
            session.statuses().put(player.getUniqueId(), PlayerStatus.ALIVE);
            player.setGameMode(GameMode.ADVENTURE);
            var maxHealth = player.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
            player.setHealth(maxHealth == null ? 20.0 : maxHealth.getValue());
            player.setFoodLevel(20);
            player.setSaturation(20);
            player.setFireTicks(0);
            player.setNoDamageTicks(iframes);
        }
    }

    public void handleDeath(MatchSession session, Player victim, Player killer, PlayerDeathEvent event) {
        if (!session.isAlive(victim.getUniqueId())) {
            return;
        }
        if (!plugin.configs().plugin().dropInventoryOnDeath()) {
            event.getDrops().clear();
        }
        event.setKeepInventory(false);
        event.setDroppedExp(0);
        markDead(session, victim);

        if (killer != null && session.isAlive(killer.getUniqueId()) && !killer.getUniqueId().equals(victim.getUniqueId())) {
            int kills = session.humanKills().merge(killer.getUniqueId(), 1, Integer::sum);
            plugin.holograms().update(session, killer);
            if (plugin.configs().plugin().announceHumanKills()) {
                var message = Messages.humanKillAnnounce(killer.getName(), victim.getName(), kills);
                for (Player player : participants(session)) {
                    player.sendMessage(message);
                }
            }
        }
        plugin.scoreboards().update(session);

        if (aliveCount(session) == 0 || alivePlayers(session).isEmpty()) {
            plugin.getGameManager().resolve(session);
        }
    }

    public void handleDisconnect(MatchSession session, Player player) {
        if (session.isEnding() || session.state() == GameState.ENDED) {
            return;
        }
        if (!plugin.configs().plugin().disconnectIsDeath()) {
            endIfEmpty(session);
            return;
        }
        if (!session.isAlive(player.getUniqueId())) {
            session.statuses().remove(player.getUniqueId());
            plugin.holograms().remove(session, player);
            plugin.scoreboards().remove(session, player);
            endIfEmpty(session);
            return;
        }
        dropMatchInventory(player);
        markDead(session, player);
        plugin.scoreboards().remove(session, player);
        plugin.scoreboards().update(session);
        endIfEmpty(session);
    }

    public void handleLeave(MatchSession session, Player player) {
        if (session.isEnding() || session.state() == GameState.ENDED) {
            plugin.scoreboards().remove(session, player);
            return;
        }
        if (!session.isAlive(player.getUniqueId())) {
            plugin.holograms().remove(session, player);
            plugin.scoreboards().remove(session, player);
            endIfEmpty(session);
            return;
        }
        dropMatchInventory(player);
        markDead(session, player);
        plugin.scoreboards().remove(session, player);
        plugin.scoreboards().update(session);
        endIfEmpty(session);
    }

    private void dropMatchInventory(Player player) {
        if (!plugin.configs().plugin().dropInventoryOnDeath()) {
            return;
        }
        for (var item : player.getInventory().getContents()) {
            if (item != null) {
                player.getWorld().dropItemNaturally(player.getLocation(), item);
            }
        }
        player.getInventory().clear();
    }

    private void endIfEmpty(MatchSession session) {
        if (aliveCount(session) == 0 || alivePlayers(session).isEmpty()) {
            plugin.getGameManager().resolve(session);
        }
    }

    public void markDead(MatchSession session, Player player) {
        session.statuses().put(player.getUniqueId(), PlayerStatus.DEAD);
        session.leftBehind().remove(player.getUniqueId());
        plugin.holograms().remove(session, player);
        player.setGameMode(GameMode.SPECTATOR);
    }

    public int aliveCount(MatchSession session) {
        int count = 0;
        for (PlayerStatus status : session.statuses().values()) {
            if (status == PlayerStatus.ALIVE || status == PlayerStatus.LEFT_BEHIND) {
                count++;
            }
        }
        return count;
    }

    public List<Player> alivePlayers(MatchSession session) {
        List<Player> players = new ArrayList<>();
        for (UUID id : session.aliveIds()) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null && player.isOnline()) {
                players.add(player);
            }
        }
        return players;
    }

    public List<Player> participants(MatchSession session) {
        List<Player> players = new ArrayList<>();
        for (UUID id : session.statuses().keySet()) {
            Player player = plugin.getServer().getPlayer(id);
            if (player != null && player.isOnline()) {
                players.add(player);
            }
        }
        return players;
    }

    public void creditZombieKill(Player killer) {
        MatchSession session = plugin.getGameManager().session(killer);
        if (session == null || session.isEnding() || session.state() == GameState.ENDED) {
            return;
        }
        if (!session.isAlive(killer.getUniqueId())) {
            return;
        }
        session.zombieKills().merge(killer.getUniqueId(), 1, Integer::sum);
        plugin.scoreboards().update(session);
    }

    public List<Player> winners(MatchSession session) {
        List<Player> winners = new ArrayList<>();
        if (session.extractionZone() == null) {
            return winners;
        }
        for (Player player : alivePlayers(session)) {
            if (session.statuses().get(player.getUniqueId()) == PlayerStatus.ALIVE
                    && plugin.extraction().isInside(session, player)) {
                winners.add(player);
            }
        }
        return winners;
    }
}
