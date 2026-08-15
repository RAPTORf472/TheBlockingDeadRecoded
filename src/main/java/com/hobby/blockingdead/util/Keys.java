package com.hobby.blockingdead.util;

import com.hobby.blockingdead.BlockingDeadPlugin;
import org.bukkit.NamespacedKey;

public final class Keys {
    public final NamespacedKey session;
    public final NamespacedKey hunter;
    public final NamespacedKey mapId;
    public final NamespacedKey joinable;
    public final NamespacedKey menuCompass;
    public final NamespacedKey firstAid;

    public Keys(BlockingDeadPlugin plugin) {
        this.session = new NamespacedKey(plugin, "session");
        this.hunter = new NamespacedKey(plugin, "hunter");
        this.mapId = new NamespacedKey(plugin, "map-id");
        this.joinable = new NamespacedKey(plugin, "joinable");
        this.menuCompass = new NamespacedKey(plugin, "menu-compass");
        this.firstAid = new NamespacedKey(plugin, "first-aid");
    }
}
