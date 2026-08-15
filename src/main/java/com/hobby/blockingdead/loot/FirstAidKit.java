package com.hobby.blockingdead.loot;

import com.hobby.blockingdead.BlockingDeadPlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;

public final class FirstAidKit {
    public static final int USES = 4;
    public static final double HEAL_PER_TICK = 2.0;
    public static final double HEAL_ON_FINISH = 2.0;

    private FirstAidKit() {
    }

    public static ItemStack create(BlockingDeadPlugin plugin) {
        ItemStack item = new ItemStack(Material.SHEARS, 1);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(Component.text("First Aid Kit", NamedTextColor.RED, TextDecoration.BOLD)
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.of(
                Component.empty(),
                Component.text("Hold to bandage", NamedTextColor.GRAY)
                        .decoration(TextDecoration.ITALIC, false),
                Component.text("Heals 5 hearts", NamedTextColor.DARK_RED)
                        .decoration(TextDecoration.ITALIC, false)
        ));
        meta.setMaxStackSize(1);
        if (meta instanceof Damageable damageable) {
            damageable.setMaxDamage(USES);
            damageable.setDamage(0);
        }
        meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES);
        meta.getPersistentDataContainer().set(plugin.keys().firstAid, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public static boolean isKit(BlockingDeadPlugin plugin, ItemStack item) {
        if (item == null || item.getType() != Material.SHEARS || !item.hasItemMeta()) {
            return false;
        }
        return item.getItemMeta().getPersistentDataContainer().has(plugin.keys().firstAid, PersistentDataType.BYTE);
    }
}
