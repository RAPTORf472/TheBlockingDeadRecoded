package com.hobby.blockingdead.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;

import java.util.Collection;

public final class Messages {
    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final String PREFIX = "<dark_gray>[<red>BD</red>]</dark_gray> ";

    private Messages() {
    }

    public static Component parse(String miniMessage) {
        return MM.deserialize(PREFIX + miniMessage);
    }

    public static void send(Player player, String miniMessage) {
        player.sendMessage(parse(miniMessage));
    }

    public static void broadcast(Collection<? extends Player> players, String miniMessage) {
        Component message = parse(miniMessage);
        for (Player player : players) {
            player.sendMessage(message);
        }
    }

    public static Component killsHologram(int kills) {
        String label = kills == 1 ? "human kill" : "human kills";
        return MM.deserialize("<red><bold>" + kills + "</bold></red> <gray>" + label + "</gray>");
    }

    public static Component humanKillAnnounce(String killer, String victim, int kills) {
        return MM.deserialize(
                PREFIX + "<white><killer></white> <gray>killed</gray> <white><victim></white>"
                        + "  <dark_gray>•</dark_gray>  <white><killer></white> <gray>now has</gray> <red><kills></red> <gray>human kills</gray>",
                Placeholder.unparsed("killer", killer),
                Placeholder.unparsed("victim", victim),
                Placeholder.unparsed("kills", String.valueOf(kills))
        );
    }
}
