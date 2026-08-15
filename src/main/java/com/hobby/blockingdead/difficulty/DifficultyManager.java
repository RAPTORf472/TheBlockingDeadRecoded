package com.hobby.blockingdead.difficulty;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.config.ZombieConfig;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;

public final class DifficultyManager {
    private final BlockingDeadPlugin plugin;

    public DifficultyManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public double progress(MatchSession session) {
        PluginConfig config = plugin.configs().plugin();
        int roamEnd = Math.max(1, config.lastStandStartSeconds());
        return Math.max(0, Math.min(1, session.elapsedSeconds() / (double) roamEnd));
    }

    public int targetPopulation(MatchSession session) {
        ZombieConfig zombies = plugin.configs().zombies();
        if (session.state() == GameState.LAST_STAND) {
            return zombies.lastStandPopulation();
        }
        return zombies.populationAt(progress(session));
    }

    public int spawnAttempts(MatchSession session) {
        ZombieConfig zombies = plugin.configs().zombies();
        if (session.state() == GameState.LAST_STAND) {
            return zombies.lastStandAttemptsPerTick();
        }
        double t = progress(session);
        return (int) Math.round(zombies.maxAttemptsPerTick()
                + (zombies.lastStandAttemptsPerTick() - zombies.maxAttemptsPerTick()) * t);
    }

    public double health(MatchSession session) {
        return plugin.configs().zombies().healthAt(progress(session));
    }

    public double speed(MatchSession session) {
        return plugin.configs().zombies().speedAt(progress(session));
    }
}
