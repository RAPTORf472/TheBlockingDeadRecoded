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
import org.battleplugins.arena.competition.LiveCompetition;
import org.battleplugins.arena.competition.phase.CompetitionPhaseType;
import org.battleplugins.arena.event.player.ArenaLeaveEvent;
import org.battleplugins.arena.resolver.ResolverKeys;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.time.Duration;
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
        ItemStack item = new ItemStack(woolMaterial(status));
        ItemMeta meta = item.getItemMeta();
        NamedTextColor color = woolColor(status);
        meta.displayName(Component.text(pretty(mapName), color, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        List<Component> lore = new ArrayList<>();
        lore.add(Component.empty());
        lore.add(Component.text(status.online() + "/" + status.max() + " players", NamedTextColor.GRAY)
                .decoration(TextDecoration.ITALIC, false));
        lore.add(Component.text(phaseLabel(status), color)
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

    private static Material woolMaterial(Status status) {
        if (status.kind() == PhaseKind.STARTING) {
            return Material.YELLOW_WOOL;
        }
        return status.joinable() ? Material.LIME_WOOL : Material.RED_WOOL;
    }

    private static NamedTextColor woolColor(Status status) {
        if (status.kind() == PhaseKind.STARTING) {
            return NamedTextColor.YELLOW;
        }
        return status.joinable() ? NamedTextColor.GREEN : NamedTextColor.RED;
    }

    private static String phaseLabel(Status status) {
        return switch (status.kind()) {
            case WAITING -> "Waiting";
            case STARTING -> status.startSeconds() > 0
                    ? "Starting in " + status.startSeconds() + "s"
                    : "Starting";
            case IN_GAME -> "In game";
            case ENDING -> "Ending";
        };
    }

    private Status status(String mapName) {
        Arena arena = BattleArenaApi.get().getArena("BlockingDead");
        int max = Math.max(1, plugin.configs().plugin().maxPlayers());
        if (arena == null) {
            return new Status(true, 0, max, PhaseKind.WAITING, 0);
        }
        List<Competition<?>> competitions = BattleArenaApi.get().getCompetitions(arena, mapName);
        if (competitions.isEmpty()) {
            return new Status(true, 0, max, PhaseKind.WAITING, 0);
        }
        boolean joinable = false;
        int online = 0;
        int capacity = max;
        PhaseKind kind = PhaseKind.WAITING;
        int startSeconds = 0;
        for (Competition<?> competition : competitions) {
            capacity = Math.max(1, competition.getMaxPlayers());
            online = Math.max(online, competition.getAlivePlayerCount());
            CompetitionPhaseType<?, ?> phase = competition.getPhase();
            boolean openPhase = CompetitionPhaseType.WAITING.equals(phase)
                    || CompetitionPhaseType.COUNTDOWN.equals(phase);
            if (openPhase && competition.getAlivePlayerCount() < capacity) {
                joinable = true;
            }
            PhaseKind next = kindOf(phase);
            if (next.ordinal() >= kind.ordinal()) {
                kind = next;
                if (next == PhaseKind.STARTING) {
                    startSeconds = remainingStartSeconds(competition);
                }
            }
        }
        return new Status(joinable, online, capacity, kind, startSeconds);
    }

    private static PhaseKind kindOf(CompetitionPhaseType<?, ?> phase) {
        if (phase == null || CompetitionPhaseType.WAITING.equals(phase)) {
            return PhaseKind.WAITING;
        }
        if (CompetitionPhaseType.COUNTDOWN.equals(phase)) {
            return PhaseKind.STARTING;
        }
        if (CompetitionPhaseType.VICTORY.equals(phase)) {
            return PhaseKind.ENDING;
        }
        return PhaseKind.IN_GAME;
    }

    private static int remainingStartSeconds(Competition<?> competition) {
        if (!(competition instanceof LiveCompetition<?> live)) {
            return 0;
        }
        var resolver = live.resolve();
        if (!resolver.has(ResolverKeys.REMAINING_START_TIME)) {
            return 0;
        }
        Duration remaining = resolver.resolve(ResolverKeys.REMAINING_START_TIME);
        if (remaining == null || remaining.isNegative()) {
            return 0;
        }
        return (int) remaining.toSeconds();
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

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> giveLobbyCompass(player), 1L);
    }

    @EventHandler
    public void onArenaLeave(ArenaLeaveEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> giveLobbyCompass(player), 2L);
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Action action = event.getAction();
        if (action != Action.RIGHT_CLICK_AIR && action != Action.RIGHT_CLICK_BLOCK) {
            return;
        }
        if (!isMenuCompass(event.getItem())) {
            return;
        }
        event.setCancelled(true);
        if (inMatchOrArena(event.getPlayer())) {
            return;
        }
        open(event.getPlayer());
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isMenuCompass(event.getItemDrop().getItemStack())) {
            event.setCancelled(true);
        }
    }

    public void giveLobbyCompass(Player player) {
        if (player == null || !player.isOnline() || inMatchOrArena(player) || hasMenuCompass(player)) {
            return;
        }
        ItemStack compass = menuCompass();
        PlayerInventory inventory = player.getInventory();
        for (int slot = 0; slot < 9; slot++) {
            ItemStack existing = inventory.getItem(slot);
            if (existing == null || existing.getType().isAir()) {
                inventory.setItem(slot, compass);
                return;
            }
        }
        inventory.addItem(compass);
    }

    private boolean inMatchOrArena(Player player) {
        return plugin.getGameManager().session(player) != null || BattleArenaApi.get().isInArena(player);
    }

    private boolean hasMenuCompass(Player player) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (isMenuCompass(item)) {
                return true;
            }
        }
        return false;
    }

    private boolean isMenuCompass(ItemStack item) {
        if (item == null || item.getType() != Material.COMPASS || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(plugin.keys().menuCompass, PersistentDataType.BYTE);
    }

    private ItemStack menuCompass() {
        ItemStack item = new ItemStack(Material.COMPASS);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("Blocking Dead", NamedTextColor.GREEN, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.empty(),
                Component.text("Right-click to choose a map", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.getPersistentDataContainer().set(plugin.keys().menuCompass, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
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

    private record Status(boolean joinable, int online, int max, PhaseKind kind, int startSeconds) {
    }

    private enum PhaseKind {
        WAITING,
        STARTING,
        IN_GAME,
        ENDING
    }
}
