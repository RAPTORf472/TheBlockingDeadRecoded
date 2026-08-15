package com.hobby.blockingdead.command;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.util.Messages;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public final class MapPickerCommand implements CommandExecutor {
    private final BlockingDeadPlugin plugin;

    public MapPickerCommand(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Messages.parse("<red>This command must be used in-game.</red>"));
            return true;
        }
        plugin.mapPicker().open(player);
        return true;
    }
}
