package com.hobby.blockingdead.hologram;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.util.Messages;
import org.bukkit.Color;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;

public final class KillHologramManager {
    private final BlockingDeadPlugin plugin;

    public KillHologramManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void update(MatchSession session, Player player) {
        int kills = session.humanKills().getOrDefault(player.getUniqueId(), 0);
        if (kills < plugin.configs().plugin().hologramFromKills()) {
            remove(session, player);
            return;
        }
        TextDisplay display = session.holograms().get(player.getUniqueId());
        if (display == null || !display.isValid()) {
            display = spawn(player, kills);
            session.holograms().put(player.getUniqueId(), display);
            return;
        }
        display.text(Messages.killsHologram(kills));
        if (!player.getPassengers().contains(display)) {
            player.addPassenger(display);
        }
    }

    public void remove(MatchSession session, Player player) {
        TextDisplay display = session.holograms().remove(player.getUniqueId());
        if (display != null && display.isValid()) {
            display.remove();
        }
    }

    public void removeAll(MatchSession session) {
        for (TextDisplay display : session.holograms().values()) {
            if (display != null && display.isValid()) {
                display.remove();
            }
        }
        session.holograms().clear();
    }

    private TextDisplay spawn(Player player, int kills) {
        TextDisplay display = player.getWorld().spawn(player.getLocation().add(0, 2.2, 0), TextDisplay.class, spawned -> {
            spawned.text(Messages.killsHologram(kills));
            spawned.setBillboard(Display.Billboard.CENTER);
            spawned.setSeeThrough(true);
            spawned.setShadowed(true);
            spawned.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            spawned.setAlignment(TextDisplay.TextAlignment.CENTER);
            spawned.setPersistent(false);
        });
        player.addPassenger(display);
        return display;
    }
}
