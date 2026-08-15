package com.hobby.blockingdead.gui;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.arena.BattleArenaMaps;
import com.hobby.blockingdead.util.Messages;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.battleplugins.arena.Arena;
import org.battleplugins.arena.BattleArenaApi;
import org.battleplugins.arena.competition.Competition;
import org.battleplugins.arena.competition.phase.CompetitionPhaseType;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class MapPicker implements Listener {
    private static final int SIZE = 27;
    private static final int[] INNER = {10, 11, 12, 13, 14, 15, 16};
    private static final int[] CORNERS = {0, 8, 18, 26};
    private static final int[] FRAME = {1, 2, 3, 4, 5, 6, 7, 9, 17, 19, 20, 21, 22, 23, 24, 25};

    private final BlockingDeadPlugin plugin;

    public MapPicker(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        Holder holder = new Holder();
        Inventory inventory = Bukkit.createInventory(holder, SIZE, Component.text("Blocking Dead"));
        holder.inventory = inventory;
        paintFrame(inventory);
        List<String> maps = mapNames();
        refreshMaps(inventory, maps);
        player.openInventory(inventory);
        if (maps.isEmpty()) {
            Messages.send(player, "<gray>No BattleArena maps found. Create one with <white>/bdgame create</white>.</gray>");
        }
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 0.6f, 1.1f);
        holder.refresh = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != holder) {
                holder.stopRefresh();
                return;
            }
            refreshMaps(inventory, mapNames());
        }, 20L, 20L);
    }

    private void paintFrame(Inventory inventory) {
        ItemStack corner = pane(Material.RED_STAINED_GLASS_PANE);
        ItemStack frame = pane(Material.GRAY_STAINED_GLASS_PANE);
        for (int slot : CORNERS) {
            inventory.setItem(slot, corner);
        }
        for (int slot : FRAME) {
            inventory.setItem(slot, frame);
        }
    }

    private void refreshMaps(Inventory inventory, List<String> maps) {
        for (int slot : INNER) {
            inventory.setItem(slot, null);
        }
        int count = Math.min(maps.size(), INNER.length);
        for (int i = 0; i < count; i++) {
            inventory.setItem(INNER[i], wool(maps.get(i)));
        }
    }

    private List<String> mapNames() {
        Arena arena = BattleArenaApi.get().getArena("BlockingDead");
        if (arena != null) {
            List<String> names = BattleArenaApi.get().getMaps(arena).stream()
                    .map(map -> map.getName())
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
            if (!names.isEmpty()) {
                return names;
            }
        }
        List<String> files = new BattleArenaMaps(plugin).mapNames();
        files.sort(String.CASE_INSENSITIVE_ORDER);
        return files;
    }

    private ItemStack wool(String mapName) {
        Status status = status(mapName);
        ItemStack item = new ItemStack(status.joinable() ? Material.LIME_WOOL : Material.RED_WOOL);
        ItemMeta meta = item.getItemMeta();
        NamedTextColor color = status.joinable() ? NamedTextColor.GREEN : NamedTextColor.RED;
        meta.displayName(Component.text(pretty(mapName), color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        lore.add(Component.text(status.online() + "/" + status.max() + " players", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(status.joinable() ? "Available" : "Full", color)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.empty());
        if (status.joinable()) {
            lore.add(Component.text("Click to join", NamedTextColor.YELLOW)
                    .decoration(TextDecoration.ITALIC, false));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(plugin.keys().mapId, PersistentDataType.STRING, mapName);
        meta.getPersistentDataContainer().set(plugin.keys().joinable, PersistentDataType.BOOLEAN, status.joinable());
        item.setItemMeta(meta);
        return item;
    }

    private Status status(String mapName) {
        Arena arena = BattleArenaApi.get().getArena("BlockingDead");
        int max = Math.max(1, plugin.configs().plugin().maxPlayers());
        if (arena == null) {
            return new Status(true, 0, max);
        }
        List<Competition<?>> competitions = BattleArenaApi.get().getCompetitions(arena, mapName);
        if (competitions.isEmpty()) {
            return new Status(true, 0, max);
        }
        boolean joinable = false;
        int online = 0;
        int capacity = max;
        for (Competition<?> competition : competitions) {
            capacity = Math.max(1, competition.getMaxPlayers());
            online = Math.max(online, competition.getAlivePlayerCount());
            CompetitionPhaseType<?, ?> phase = competition.getPhase();
            boolean openPhase = CompetitionPhaseType.WAITING.equals(phase)
                    || CompetitionPhaseType.COUNTDOWN.equals(phase);
            if (openPhase && competition.getAlivePlayerCount() < capacity) {
                joinable = true;
            }
        }
        return new Status(joinable, online, capacity);
    }

    private void join(Player player, String mapName, boolean joinable) {
        if (!joinable) {
            Messages.send(player, "<red>" + pretty(mapName) + " is full.</red>");
            player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.7f, 0.8f);
            return;
        }
        player.closeInventory();
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.2f);
        player.performCommand("bdgame join " + mapName);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Holder)) {
            return;
        }
        event.setCancelled(true);
        if (!(event.getClickedInventory() != null && event.getClickedInventory().getHolder() instanceof Holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        ItemStack item = event.getCurrentItem();
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        String map = item.getItemMeta().getPersistentDataContainer().get(plugin.keys().mapId, PersistentDataType.STRING);
        if (map == null || map.isBlank()) {
            return;
        }
        Boolean joinable = item.getItemMeta().getPersistentDataContainer().get(plugin.keys().joinable, PersistentDataType.BOOLEAN);
        join(player, map, Boolean.TRUE.equals(joinable));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (event.getInventory().getHolder() instanceof Holder holder) {
            holder.stopRefresh();
        }
    }

    private static ItemStack pane(Material material) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text(" ").decoration(TextDecoration.ITALIC, false));
        item.setItemMeta(meta);
        return item;
    }

    static String pretty(String id) {
        if (id == null || id.isBlank()) {
            return "Unknown";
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

    static final class Holder implements InventoryHolder {
        private Inventory inventory;
        private BukkitTask refresh;

        @Override
        public Inventory getInventory() {
            return inventory;
        }

        void stopRefresh() {
            if (refresh != null) {
                refresh.cancel();
                refresh = null;
            }
        }
    }

    private record Status(boolean joinable, int online, int max) {
    }
}
