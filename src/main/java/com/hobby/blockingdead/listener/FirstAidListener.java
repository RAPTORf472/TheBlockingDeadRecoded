package com.hobby.blockingdead.listener;

import com.hobby.blockingdead.BlockingDeadPlugin;
import com.hobby.blockingdead.game.MatchSession;
import com.hobby.blockingdead.loot.FirstAidKit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShearEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FirstAidListener implements Listener {
    private final BlockingDeadPlugin plugin;
    private final Map<UUID, Long> nextHealAt = new HashMap<>();

    public FirstAidListener(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getScheduler().runTaskTimer(plugin, this::tick, 5L, 5L);
    }

    private void tick() {
        long now = System.currentTimeMillis();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (!holdingKit(player)) {
                nextHealAt.remove(player.getUniqueId());
                continue;
            }
            MatchSession session = plugin.getGameManager().session(player);
            if (session == null || !session.isAlive(player.getUniqueId()) || !session.inMatchWorld(player)) {
                nextHealAt.remove(player.getUniqueId());
                continue;
            }
            Long next = nextHealAt.get(player.getUniqueId());
            if (next == null) {
                nextHealAt.put(player.getUniqueId(), now + 1000L);
                continue;
            }
            if (now < next) {
                continue;
            }
            nextHealAt.put(player.getUniqueId(), now + 1000L);
            apply(player);
        }
    }

    private void apply(Player player) {
        ItemStack item = player.getInventory().getItemInMainHand();
        if (!FirstAidKit.isKit(plugin, item)) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable damageable) || !damageable.hasMaxDamage() || damageable.getMaxDamage() <= 0) {
            return;
        }
        heal(player, FirstAidKit.HEAL_PER_TICK);
        int damage = damageable.getDamage() + 1;
        boolean finished = damage >= damageable.getMaxDamage();
        if (finished) {
            heal(player, FirstAidKit.HEAL_ON_FINISH);
            player.getInventory().setItemInMainHand(null);
            nextHealAt.remove(player.getUniqueId());
            player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.2, 0), 6, 0.3, 0.4, 0.3, 0.02);
            player.playSound(player.getLocation(), Sound.ITEM_HONEY_BOTTLE_DRINK, 0.8f, 1.35f);
            return;
        }
        damageable.setDamage(damage);
        item.setItemMeta(meta);
        player.getInventory().setItemInMainHand(item);
        player.getWorld().spawnParticle(Particle.HEART, player.getLocation().add(0, 1.2, 0), 2, 0.2, 0.3, 0.2, 0.01);
        player.playSound(player.getLocation(), Sound.BLOCK_HONEY_BLOCK_PLACE, 0.4f, 1.6f);
    }

    private static void heal(Player player, double amount) {
        var attribute = player.getAttribute(Attribute.MAX_HEALTH);
        double max = attribute == null ? 20.0 : attribute.getValue();
        player.setHealth(Math.min(max, player.getHealth() + amount));
    }

    private boolean holdingKit(Player player) {
        return FirstAidKit.isKit(plugin, player.getInventory().getItemInMainHand());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        if (FirstAidKit.isKit(plugin, event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (FirstAidKit.isKit(plugin, event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onShear(PlayerShearEntityEvent event) {
        if (FirstAidKit.isKit(plugin, event.getItem())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        nextHealAt.remove(event.getPlayer().getUniqueId());
    }
}
