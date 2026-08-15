package com.hobby.blockingdead;

import com.hobby.blockingdead.arena.BlockingDeadArena;
import com.hobby.blockingdead.command.BlockingDeadCommand;
import com.hobby.blockingdead.command.MapPickerCommand;
import com.hobby.blockingdead.config.ConfigService;
import com.hobby.blockingdead.difficulty.DifficultyManager;
import com.hobby.blockingdead.extraction.ExtractionManager;
import com.hobby.blockingdead.game.GameManager;
import com.hobby.blockingdead.gui.MapPicker;
import com.hobby.blockingdead.hologram.KillHologramManager;
import com.hobby.blockingdead.listener.FirstAidListener;
import com.hobby.blockingdead.listener.MatchListener;
import com.hobby.blockingdead.listener.ZombieSpawnListener;
import com.hobby.blockingdead.loot.LootManager;
import com.hobby.blockingdead.loot.ChestSeeder;
import com.hobby.blockingdead.loot.WeaponService;
import com.hobby.blockingdead.player.PlayerManager;
import com.hobby.blockingdead.scoreboard.MatchScoreboardManager;
import com.hobby.blockingdead.util.Keys;
import com.hobby.blockingdead.zombie.ZombieManager;
import org.battleplugins.arena.BattleArenaApi;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;

public final class BlockingDeadPlugin extends JavaPlugin {
    private static BlockingDeadPlugin instance;

    private ConfigService configs;
    private Keys keys;
    private WeaponService weapons;
    private GameManager gameManager;
    private LootManager lootManager;
    private ZombieManager zombieManager;
    private DifficultyManager difficultyManager;
    private PlayerManager playerManager;
    private ExtractionManager extractionManager;
    private KillHologramManager hologramManager;
    private MatchScoreboardManager scoreboardManager;
    private MapPicker mapPicker;
    private ChestSeeder chestSeeder;

    public static BlockingDeadPlugin get() {
        return instance;
    }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        saveResourceIfMissing("arenas.yml");
        saveResourceIfMissing("loot.yml");
        saveResourceIfMissing("zombies.yml");

        keys = new Keys(this);
        configs = new ConfigService(this);
        configs.load();
        weapons = new WeaponService(this);
        lootManager = new LootManager(this);
        zombieManager = new ZombieManager(this);
        difficultyManager = new DifficultyManager(this);
        playerManager = new PlayerManager(this);
        extractionManager = new ExtractionManager(this);
        hologramManager = new KillHologramManager(this);
        scoreboardManager = new MatchScoreboardManager(this);
        mapPicker = new MapPicker(this);
        chestSeeder = new ChestSeeder(this);
        gameManager = new GameManager(this);

        getServer().getPluginManager().registerEvents(new MatchListener(this), this);
        getServer().getPluginManager().registerEvents(new ZombieSpawnListener(this), this);
        getServer().getPluginManager().registerEvents(new FirstAidListener(this), this);
        getServer().getPluginManager().registerEvents(mapPicker, this);

        BlockingDeadCommand command = new BlockingDeadCommand(this);
        PluginCommand pluginCommand = getCommand("blockingdead");
        if (pluginCommand != null) {
            pluginCommand.setExecutor(command);
            pluginCommand.setTabCompleter(command);
        }
        PluginCommand mapsCommand = getCommand("bdmaps");
        if (mapsCommand != null) {
            mapsCommand.setExecutor(new MapPickerCommand(this));
        }

        BattleArenaApi.get().registerArena(this, "BlockingDead", BlockingDeadArena.class, BlockingDeadArena::new);
        copyBattleArenaExample();

        getLogger().info("Blocking Dead enabled. Register a BattleArena map, then use /bd to mark chests, spawns, and extracts.");
        if (configs.debug()) {
            getLogger().info("Debug logging is ON. Use /bd debug to toggle.");
        }
    }

    @Override
    public void onDisable() {
        if (chestSeeder != null) {
            chestSeeder.cancel("Plugin disabled.");
        }
        instance = null;
    }

    public ConfigService configs() {
        return configs;
    }

    public Keys keys() {
        return keys;
    }

    public WeaponService weapons() {
        return weapons;
    }

    public GameManager getGameManager() {
        return gameManager;
    }

    public LootManager loot() {
        return lootManager;
    }

    public ZombieManager zombies() {
        return zombieManager;
    }

    public DifficultyManager difficulty() {
        return difficultyManager;
    }

    public PlayerManager players() {
        return playerManager;
    }

    public ExtractionManager extraction() {
        return extractionManager;
    }

    public KillHologramManager holograms() {
        return hologramManager;
    }

    public MatchScoreboardManager scoreboards() {
        return scoreboardManager;
    }

    public MapPicker mapPicker() {
        return mapPicker;
    }

    public ChestSeeder chests() {
        return chestSeeder;
    }

    public void debug(String message) {
        if (configs.debug()) {
            getLogger().info("[debug] " + message);
        }
    }

    private void saveResourceIfMissing(String name) {
        File file = new File(getDataFolder(), name);
        if (!file.exists()) {
            saveResource(name, false);
        }
    }

    private void copyBattleArenaExample() {
        File destination = new File(getDataFolder().getParentFile(), "BattleArena/arenas/blockingdead.yml");
        if (destination.exists()) {
            return;
        }
        File parent = destination.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            getLogger().warning("Could not create BattleArena arenas folder.");
            return;
        }
        try (InputStream input = getResource("examples/blockingdead.yml")) {
            if (input == null) {
                return;
            }
            Files.copy(input, destination.toPath());
            getLogger().info("Wrote example BattleArena config to " + destination.getPath());
        } catch (IOException exception) {
            getLogger().warning("Could not copy BattleArena example: " + exception.getMessage());
        }
    }
}
