package com.hobby.blockingdead.loot;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.config.LootConfig;
import com.hobby.blockingdead.config.MapConfig;
import com.hobby.blockingdead.config.PluginConfig;
import com.hobby.blockingdead.game.GameState;
import com.hobby.blockingdead.game.MatchSession;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public final class LootManager {
    private final BlockingDeadPlugin plugin;

    public LootManager(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public void giveStarterKits(MatchSession session) {
        LootConfig loot = plugin.configs().loot();
        for (Player player : plugin.players().alivePlayers(session)) {
            if (!session.inMatchWorld(player)) {
                continue;
            }
            player.getInventory().clear();
            for (String weapon : loot.starterWeapons()) {
                plugin.weapons().generateWeapon(weapon).ifPresent(item -> player.getInventory().addItem(item));
            }
            for (LootConfig.LootEntry extra : loot.starterExtras()) {
                resolve(extra).ifPresent(item -> player.getInventory().addItem(item));
            }
        }
    }

    public void generateChests(MatchSession session) {
        generateChests(session, 0);
    }

    public void generateChests(MatchSession session, int attempt) {
        World world = session.world();
        if (world == null) {
            plugin.getLogger().warning("Skipped chest generation because the match world is not bound.");
            return;
        }
        PluginConfig.ChestAssignment assignment = plugin.configs().plugin().chestAssignment();
        int discovered = new ChestScanner(plugin).prepareMatchChests(session);
        List<MapConfig.ChestMarker> stillAir = new ArrayList<>();
        int filledThisPass = 0;
        for (MapConfig.ChestMarker marker : session.matchChests()) {
            world.getChunkAt(marker.x() >> 4, marker.z() >> 4);
            Block block = world.getBlockAt(marker.x(), marker.y(), marker.z());
            if (session.generatedChests().containsKey(block.getLocation())) {
                continue;
            }
            if (!(block.getState() instanceof Container container)) {
                if (block.getType() == Material.AIR) {
                    stillAir.add(marker);
                } else {
                    plugin.getLogger().warning("Configured chest at " + marker.x() + "," + marker.y() + "," + marker.z()
                            + " in world " + world.getName() + " is not a container (" + block.getType() + ").");
                }
                continue;
            }
            fillContainer(session, marker, block, container);
            filledThisPass++;
        }
        boolean expectingChests = !session.map().chests().isEmpty();
        boolean waitingForPaste = !stillAir.isEmpty()
                || (assignment == PluginConfig.ChestAssignment.RESCAN && discovered == 0 && expectingChests);
        if (waitingForPaste && attempt < 5) {
            plugin.getLogger().info("Waiting for map paste: " + stillAir.size() + " chest coords still AIR"
                    + (assignment == PluginConfig.ChestAssignment.RESCAN ? ", rescanned +" + discovered : "")
                    + " in " + world.getName() + ", retry " + (attempt + 1) + ".");
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                if (session.isEnding() || session.state() == GameState.ENDED || session.world() == null) {
                    return;
                }
                generateChests(session, attempt + 1);
            }, 1L);
            return;
        }
        for (MapConfig.ChestMarker marker : stillAir) {
            plugin.getLogger().warning("Configured chest at " + marker.x() + "," + marker.y() + "," + marker.z()
                    + " in world " + world.getName() + " is not a container (AIR).");
        }
        plugin.getLogger().info("Filled " + session.generatedChests().size() + "/" + session.matchChests().size()
                + " chests in world " + world.getName()
                + " (" + assignment.name().toLowerCase() + ")"
                + (filledThisPass > 0 && attempt > 0 ? " after " + attempt + " retries." : "."));
    }

    private void fillContainer(MatchSession session, MapConfig.ChestMarker marker, Block block, Container container) {
        if (container instanceof org.bukkit.loot.Lootable lootable) {
            lootable.setLootTable(null);
        }
        Inventory inventory = container.getSnapshotInventory();
        inventory.clear();
        scatter(inventory, roll(marker.category()));
        container.update(true, false);
        session.generatedChests().put(block.getLocation(), cloneContents(inventory.getContents()));
    }

    public List<ItemStack> roll(String category) {
        LootConfig.LootTable table = plugin.configs().loot().table(category);
        if (table == null) {
            plugin.getLogger().warning("Unknown loot category: " + category);
            return List.of();
        }
        List<ItemStack> items = new ArrayList<>();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<LootConfig.LootEntry> guns = new ArrayList<>();
        List<LootConfig.LootEntry> rest = new ArrayList<>();
        for (LootConfig.LootEntry entry : table.entries()) {
            if (entry.isGun()) {
                guns.add(entry);
            } else {
                rest.add(entry);
            }
        }
        int gunRolls = 0;
        if (!guns.isEmpty() && table.rolls() > 0) {
            int min = Math.min(table.minGuns(), table.rolls());
            int max = Math.min(Math.max(min, table.maxGuns()), table.rolls());
            gunRolls = min >= max ? min : random.nextInt(min, max + 1);
        }
        for (int i = 0; i < gunRolls; i++) {
            LootConfig.LootEntry entry = pickFrom(guns, random);
            if (entry != null) {
                items.addAll(resolveStacks(entry));
                items.addAll(matchingAmmo(entry, random));
            }
        }
        int remaining = Math.max(0, table.rolls() - gunRolls);
        if (!rest.isEmpty()) {
            for (int i = 0; i < remaining; i++) {
                LootConfig.LootEntry entry = pickFrom(rest, random);
                if (entry != null) {
                    items.addAll(resolveStacks(entry));
                }
            }
        }
        return items;
    }

    private static void scatter(Inventory inventory, List<ItemStack> items) {
        int size = inventory.getSize();
        if (size <= 0 || items.isEmpty()) {
            return;
        }
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            slots.add(i);
        }
        java.util.Collections.shuffle(slots, ThreadLocalRandom.current());
        ItemStack[] contents = new ItemStack[size];
        int count = Math.min(items.size(), slots.size());
        for (int i = 0; i < count; i++) {
            contents[slots.get(i)] = items.get(i);
        }
        inventory.setContents(contents);
    }

    private LootConfig.LootEntry pickFrom(List<LootConfig.LootEntry> pool, ThreadLocalRandom random) {
        if (pool.isEmpty()) {
            return null;
        }
        int total = 0;
        for (LootConfig.LootEntry entry : pool) {
            total += Math.max(0, entry.weight());
        }
        if (total <= 0) {
            return pool.get(random.nextInt(pool.size()));
        }
        int roll = random.nextInt(total);
        int cursor = 0;
        for (LootConfig.LootEntry entry : pool) {
            cursor += Math.max(0, entry.weight());
            if (roll < cursor) {
                return entry;
            }
        }
        return pool.getLast();
    }

    private List<ItemStack> matchingAmmo(LootConfig.LootEntry gun, ThreadLocalRandom random) {
        return plugin.configs().loot().ammoFor(gun.weapon()).map(spec -> {
            int amount = spec.min() >= spec.max() ? spec.min() : random.nextInt(spec.min(), spec.max() + 1);
            return plugin.weapons().generateAmmo(spec.ammo(), false)
                    .map(template -> splitAmount(template, amount))
                    .orElseGet(List::of);
        }).orElseGet(List::of);
    }

    private java.util.Optional<ItemStack> resolve(LootConfig.LootEntry entry) {
        List<ItemStack> stacks = resolveStacks(entry);
        if (stacks.isEmpty()) {
            return java.util.Optional.empty();
        }
        if (stacks.size() == 1) {
            return java.util.Optional.of(stacks.getFirst());
        }
        ItemStack merged = stacks.getFirst().clone();
        int total = 0;
        for (ItemStack stack : stacks) {
            total += stack.getAmount();
        }
        merged.setAmount(Math.min(total, Math.max(1, merged.getMaxStackSize())));
        return java.util.Optional.of(merged);
    }

    private List<ItemStack> resolveStacks(LootConfig.LootEntry entry) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int amount = entry.min() >= entry.max() ? entry.min() : random.nextInt(entry.min(), entry.max() + 1);
        return switch (entry.type()) {
            case EMPTY -> List.of();
            case VANILLA -> {
                if (entry.material() == Material.AIR || amount <= 0) {
                    yield List.of();
                }
                yield splitAmount(new ItemStack(entry.material(), 1), amount);
            }
            case WEAPONMECHANICS -> plugin.weapons().generateWeapon(entry.weapon()).stream().toList();
            case WEAPONMECHANICS_AMMO -> plugin.weapons().generateAmmo(entry.ammo(), entry.magazine())
                    .map(template -> splitAmount(template, amount))
                    .orElseGet(List::of);
        };
    }

    private static List<ItemStack> splitAmount(ItemStack template, int total) {
        if (total <= 0) {
            return List.of();
        }
        int max = Math.max(1, template.getMaxStackSize());
        List<ItemStack> stacks = new ArrayList<>();
        int remaining = total;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        while (remaining > 0) {
            int upper = Math.min(remaining, Math.min(max, 24));
            int chunk;
            if (remaining <= 5 || stacks.size() >= 10) {
                chunk = Math.min(remaining, max);
            } else {
                chunk = random.nextInt(1, upper + 1);
            }
            ItemStack stack = template.clone();
            stack.setAmount(chunk);
            stacks.add(stack);
            remaining -= chunk;
        }
        return stacks;
    }

    private static ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] clone = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            clone[i] = contents[i] == null ? null : contents[i].clone();
        }
        return clone;
    }
}
