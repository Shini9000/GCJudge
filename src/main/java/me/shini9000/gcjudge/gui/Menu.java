package me.shini9000.gcjudge.gui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A chest menu where each button carries its own click action. */
public final class Menu implements InventoryHolder {

    private final Inventory inventory;
    private final Map<Integer, Runnable> actions = new HashMap<>();

    public Menu(int rows, String title) {
        inventory = Bukkit.createInventory(this, rows * 9, Component.text(title));
        ItemStack filler = item(Material.GRAY_STAINED_GLASS_PANE, " ", NamedTextColor.GRAY);
        for (int i = 0; i < inventory.getSize(); i++) inventory.setItem(i, filler);
    }

    public Menu button(int slot, ItemStack item, Runnable action) {
        inventory.setItem(slot, item);
        if (action != null) actions.put(slot, action);
        return this;
    }

    public Menu icon(int slot, ItemStack item) {
        return button(slot, item, null);
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    Runnable action(int slot) { return actions.get(slot); }

    @Override
    public Inventory getInventory() { return inventory; }

    public static ItemStack item(Material material, String name, TextColor color, String... lore) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        meta.displayName(line(name, color));
        List<Component> lines = new ArrayList<>();
        for (String paragraph : lore) {
            for (String part : wrap(paragraph)) lines.add(line(part, NamedTextColor.GRAY));
        }
        meta.lore(lines);
        stack.setItemMeta(meta);
        return stack;
    }

    private static Component line(String text, TextColor color) {
        return Component.text(text, color).decoration(TextDecoration.ITALIC, false);
    }

    /** Wraps at 40 characters and caps the tooltip so long lore stays on screen. */
    private static List<String> wrap(String text) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : text.split("\\s+")) {
            if (!current.isEmpty() && current.length() + word.length() >= 40) {
                lines.add(current.toString());
                current.setLength(0);
            }
            if (!current.isEmpty()) current.append(' ');
            current.append(word);
        }
        lines.add(current.toString());
        if (lines.size() > 10) {
            lines = new ArrayList<>(lines.subList(0, 10));
            lines.add("...");
        }
        return lines;
    }
}
