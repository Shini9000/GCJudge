package me.shini9000.gcjudge;

import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;

/** Ranks judges can award, lowest first. The name is the LuckPerms group. */
public enum Rank {
    BOILERKEEPER(Material.ORANGE_BANNER, NamedTextColor.GOLD),
    BLACKSMITH(Material.BLUE_BANNER, NamedTextColor.BLUE),
    HATMAKER(Material.GREEN_BANNER, NamedTextColor.GREEN),
    GUARDIAN(Material.CYAN_BANNER, NamedTextColor.AQUA),
    SHISHIGAMI(Material.PURPLE_BANNER, NamedTextColor.DARK_PURPLE);

    public final Material icon;
    public final NamedTextColor color;

    Rank(Material icon, NamedTextColor color) {
        this.icon = icon;
        this.color = color;
    }

    public String group() { return name().toLowerCase(java.util.Locale.ROOT); }
}
