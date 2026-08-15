package com.hobby.blockingdead.listener;

import com.hobby.blockingdead.BlockingDeadPlugin;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityCombustByBlockEvent;
import org.bukkit.event.entity.EntityCombustByEntityEvent;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.plugin.RegisteredListener;

public final class ZombieSpawnListener implements Listener {
    private final BlockingDeadPlugin plugin;

    public ZombieSpawnListener(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = false)
    public void onCreatureSpawn(CreatureSpawnEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!plugin.zombies().isPendingOrTracked(zombie)) {
            return;
        }
        if (!event.isCancelled()) {
            return;
        }
        StringBuilder listeners = new StringBuilder();
        for (RegisteredListener listener : event.getHandlers().getRegisteredListeners()) {
            if (listeners.length() > 0) {
                listeners.append(", ");
            }
            listeners.append(listener.getPlugin().getName());
        }
        plugin.zombies().noteSpawnCancelled(
                "reason=" + event.getSpawnReason() + " listeners=[" + listeners + "]");
        plugin.debug("Zombie spawn CANCELLED " + event.getSpawnReason()
                + " at " + format(zombie)
                + " listeners=[" + listeners + "]");
    }

    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent event) {
        if (event instanceof EntityCombustByBlockEvent || event instanceof EntityCombustByEntityEvent) {
            return;
        }
        if (!plugin.zombies().isTaggedMatchZombie(event.getEntity())) {
            return;
        }
        event.setCancelled(true);
        event.getEntity().setFireTicks(0);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTransform(EntityTransformEvent event) {
        if (!plugin.zombies().isTaggedMatchZombie(event.getEntity())) {
            return;
        }
        if (event.getTransformReason() == EntityTransformEvent.TransformReason.DROWNED) {
            event.setCancelled(true);
            if (event.getEntity() instanceof Zombie zombie) {
                zombie.setConversionTime(-1);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!plugin.zombies().isTaggedMatchZombie(zombie)) {
            return;
        }
        if (isCombatHit(event)) {
            plugin.zombies().spawnBlood(zombie);
        }
        if (zombie.getHealth() - event.getFinalDamage() <= 0) {
            return;
        }
        plugin.zombies().play(zombie, Sound.ENTITY_ZOMBIE_HURT);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (!(event.getEntity() instanceof Zombie zombie)) {
            return;
        }
        if (!plugin.zombies().isTaggedMatchZombie(zombie) && !plugin.zombies().isPendingOrTracked(zombie)) {
            return;
        }
        event.getDrops().clear();
        event.setDroppedExp(0);
        plugin.zombies().spawnBlood(zombie);
        plugin.zombies().play(zombie, Sound.ENTITY_ZOMBIE_DEATH);
        Player killer = killerOf(zombie);
        if (killer != null) {
            plugin.players().creditZombieKill(killer);
        }
        if (plugin.configs().debug()) {
            plugin.debug("Zombie died " + zombie.getUniqueId()
                    + " cause=" + (zombie.getLastDamageCause() == null ? "unknown" : zombie.getLastDamageCause().getCause())
                    + " at " + format(zombie));
        }
    }

    private static Player killerOf(Zombie zombie) {
        Player killer = zombie.getKiller();
        if (killer != null) {
            return killer;
        }
        if (zombie.getLastDamageCause() instanceof EntityDamageByEntityEvent by) {
            return playerFrom(by.getDamager());
        }
        return null;
    }

    private static Player playerFrom(Entity damager) {
        if (damager instanceof Player player) {
            return player;
        }
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player player) {
            return player;
        }
        if (damager instanceof TNTPrimed tnt && tnt.getSource() instanceof Player player) {
            return player;
        }
        return null;
    }

    private static boolean isCombatHit(EntityDamageEvent event) {
        EntityDamageEvent.DamageCause cause = event.getCause();
        return switch (cause) {
            case FALL, DROWNING, FIRE, FIRE_TICK, LAVA, VOID, SUFFOCATION, STARVATION,
                 CONTACT, CRAMMING, DRYOUT, FREEZE, KILL, WORLD_BORDER, CAMPFIRE, HOT_FLOOR,
                 MELTING, POISON, WITHER, THORNS, SONIC_BOOM -> false;
            default -> {
                if (event instanceof EntityDamageByEntityEvent by) {
                    yield by.getDamager() instanceof Player || by.getDamager() instanceof Projectile;
                }
                yield cause == EntityDamageEvent.DamageCause.PROJECTILE
                        || cause == EntityDamageEvent.DamageCause.CUSTOM
                        || cause == EntityDamageEvent.DamageCause.ENTITY_ATTACK;
            }
        };
    }

    private static String format(Zombie zombie) {
        var location = zombie.getLocation();
        return location.getWorld().getName()
                + " " + location.getBlockX() + "," + location.getBlockY() + "," + location.getBlockZ();
    }
}
