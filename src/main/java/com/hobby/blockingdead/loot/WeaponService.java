package com.hobby.blockingdead.loot;

import com.hobby.blockingdead.BlockingDeadPlugin;
import me.deecaad.weaponmechanics.WeaponMechanicsAPI;
import org.bukkit.Bukkit;
import org.bukkit.inventory.ItemStack;

import java.util.Optional;
import java.util.logging.Level;

public final class WeaponService {
    private final BlockingDeadPlugin plugin;

    public WeaponService(BlockingDeadPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean available() {
        return Bukkit.getPluginManager().isPluginEnabled("WeaponMechanics");
    }

    public Optional<ItemStack> generateWeapon(String title) {
        if (!available() || title == null || title.isBlank()) {
            return Optional.empty();
        }
        try {
            return Optional.of(WeaponMechanicsAPI.generateWeapon(title));
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not generate WeaponMechanics weapon '" + title + "'", exception);
            return Optional.empty();
        }
    }

    public Optional<ItemStack> generateAmmo(String title, boolean magazine) {
        if (!available() || title == null || title.isBlank()) {
            return Optional.empty();
        }
        try {
            ItemStack ammo = WeaponMechanicsAPI.generateAmmo(title, magazine);
            return Optional.ofNullable(ammo);
        } catch (RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Could not generate WeaponMechanics ammo '" + title + "'", exception);
            return Optional.empty();
        }
    }
}
