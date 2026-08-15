package com.hobby.blockingdead.arena;

import com.hobby.blockingdead.BlockingDeadPlugin;
import org.battleplugins.arena.Arena;
import org.battleplugins.arena.competition.Competition;
import org.battleplugins.arena.event.ArenaEventHandler;
import org.battleplugins.arena.event.arena.ArenaPhaseCompleteEvent;
import org.battleplugins.arena.event.arena.ArenaPhaseStartEvent;

public final class BlockingDeadArena extends Arena {
    public BlockingDeadArena() {
        super();
    }

    @ArenaEventHandler
    public void onPhaseStart(ArenaPhaseStartEvent event, Competition<?> competition) {
        String phase = event.getPhase().getType().getName();
        BlockingDeadPlugin plugin = BlockingDeadPlugin.get();
        plugin.getLogger().info("BattleArena phase start: " + phase + " on " + competition.getMap().getName());
        if ("ingame".equalsIgnoreCase(phase)) {
            plugin.getGameManager().start(competition);
        }
    }

    @ArenaEventHandler
    public void onPhaseComplete(ArenaPhaseCompleteEvent event, Competition<?> competition) {
        String phase = event.getPhase().getType().getName();
        BlockingDeadPlugin plugin = BlockingDeadPlugin.get();
        plugin.getLogger().info("BattleArena phase complete: " + phase + " on " + competition.getMap().getName());
        if ("ingame".equalsIgnoreCase(phase) || "victory".equalsIgnoreCase(phase)) {
            plugin.getGameManager().stop(competition);
        }
    }
}
