package com.hobby.blockingdead.extraction;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.player.PlayerStatus;
import com.hobby.blockingdead.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.Color;
import org.bukkit.FireworkEffect;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Firework;
import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.potion.PotionEffect;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class ExtractionManager {
    private final BlockingDeadPlugin plugin;

    public ExtractionManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void announce(MatchSession session) {
        List<MapConfig.ExtractionZoneConfig> zones = new ArrayList<>(session.map().extractionZones().values());
        if (zones.isEmpty()) {
            plugin.getLogger().warning("Map " + session.map().id() + " has no extraction zones.");
            return;
        }
        MapConfig.ExtractionZoneConfig zone = zones.get(ThreadLocalRandom.current().nextInt(zones.size()));
        session.setExtractionZone(zone);
        String name = zone.id();
        String coords = zone.coordLabel();
        Title title = Title.title(
                Component.text("RESCUE INCOMING", NamedTextColor.GOLD),
                Component.text(name + "  @  " + coords, NamedTextColor.YELLOW),
                Title.Times.times(Duration.ofMillis(250), Duration.ofSeconds(4), Duration.ofMillis(500))
        );
        String chat = zone.cuboid()
                ? "<gold>Rescue incoming at <white>" + name + "</white> (<white>" + coords
                    + "</white>). Zone: <white>" + zone.minX() + "," + zone.minY() + "," + zone.minZ()
                    + " -> " + zone.maxX() + "," + zone.maxY() + "," + zone.maxZ()
                    + "</white>. Get there before the last stand.</gold>"
                : "<gold>Rescue incoming at <white>" + name + "</white> (<white>" + coords
                    + "</white>). Get there before the last stand.</gold>";
        for (Player player : matchPlayers(session)) {
            player.showTitle(title);
            Messages.send(player, chat);
        }
    }

    public void tickLeftBehind(MatchSession session) {
        if (session.state() != GameState.LAST_STAND || session.extractionZone() == null) {
            return;
        }
        for (var entry : session.statuses().entrySet()) {
            if (entry.getValue() != PlayerStatus.ALIVE && entry.getValue() != PlayerStatus.LEFT_BEHIND) {
                continue;
            }
            Player player = plugin.getServer().getPlayer(entry.getKey());
            if (player == null || !session.inMatchWorld(player)) {
                continue;
            }
            boolean inside = session.extractionZone().contains(player.getLocation());
            if (inside) {
                if (session.leftBehind().remove(player.getUniqueId())) {
                    session.statuses().put(player.getUniqueId(), PlayerStatus.ALIVE);
                    for (PotionEffect effect : plugin.configs().plugin().missedEffects()) {
                        player.removePotionEffect(effect.getType());
                    }
                    Messages.send(player, "<green>You reached the rescue zone.</green>");
                }
            } else if (session.leftBehind().add(player.getUniqueId())) {
                session.statuses().put(player.getUniqueId(), PlayerStatus.LEFT_BEHIND);
                applyMissed(player);
                Messages.send(player, "<red>You missed the rescue. The horde is coming for you.</red>");
            } else {
                applyMissed(player);
            }
        }
    }

    public void launchFireworks(MatchSession session) {
        World world = session.world();
        if (!session.extractionActive() || session.extractionZone() == null || world == null) {
            return;
        }
        Location location = session.extractionZone().toLocation(world).add(0, 1, 0);
        world.spawn(location, Firework.class, firework -> {
            FireworkMeta meta = firework.getFireworkMeta();
            meta.addEffect(FireworkEffect.builder()
                    .with(FireworkEffect.Type.BALL_LARGE)
                    .withColor(Color.RED, Color.ORANGE, Color.YELLOW)
                    .withFlicker()
                    .trail(true)
                    .build());
            meta.setPower(1);
            firework.setFireworkMeta(meta);
        });
    }

    public boolean isInside(MatchSession session, Player player) {
        return session.extractionZone() != null
                && session.inMatchWorld(player)
                && session.extractionZone().contains(player.getLocation());
    }

    private void applyMissed(Player player) {
        for (PotionEffect effect : plugin.configs().plugin().missedEffects()) {
            player.addPotionEffect(effect);
        }
    }

    private List<Player> matchPlayers(MatchSession session) {
        List<Player> players = new ArrayList<>();
        for (Player player : plugin.players().participants(session)) {
            if (session.inMatchWorld(player)) {
                players.add(player);
            }
        }
        return players;
    }
}
