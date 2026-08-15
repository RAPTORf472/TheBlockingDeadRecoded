package com.hobby.blockingdead.listener;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.game.MatchSession;
import org.battleplugins.arena.event.player.ArenaLeaveEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public final class MatchListener implements Listener {
    private final BlockingDeadPlugin plugin;

    public MatchListener(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getPlayer();
        MatchSession session = plugin.getGameManager().session(victim);
        if (session == null) {
            return;
        }
        Player killer = victim.getKiller();
        plugin.players().handleDeath(session, victim, killer, event);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        MatchSession session = plugin.getGameManager().session(event.getPlayer());
        if (session == null) {
            return;
        }
        plugin.players().handleDisconnect(session, event.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onArenaLeave(ArenaLeaveEvent event) {
        ArenaLeaveEvent.Cause cause = event.getCause();
        if (cause == ArenaLeaveEvent.Cause.GAME
                || cause == ArenaLeaveEvent.Cause.SHUTDOWN
                || cause == ArenaLeaveEvent.Cause.PLUGIN
                || cause == ArenaLeaveEvent.Cause.REMOVED) {
            return;
        }
        MatchSession session = plugin.getGameManager().session(event.getPlayer());
        if (session == null) {
            return;
        }
        plugin.players().handleLeave(session, event.getPlayer());
    }

    @EventHandler
    public void onRegen(EntityRegainHealthEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (!plugin.configs().plugin().cancelNaturalRegen()) {
            return;
        }
        if (plugin.getGameManager().session(player) == null) {
            return;
        }
        if (event.getRegainReason() == EntityRegainHealthEvent.RegainReason.SATIATED
                || event.getRegainReason() == EntityRegainHealthEvent.RegainReason.REGEN) {
            event.setCancelled(true);
        }
    }
}
