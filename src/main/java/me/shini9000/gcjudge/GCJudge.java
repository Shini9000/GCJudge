package me.shini9000.gcjudge;

import me.shini9000.gcjudge.data.PlotRepository;
import me.shini9000.gcjudge.gui.Menu;
import me.shini9000.gcjudge.gui.MenuListener;
import me.shini9000.gcjudge.gui.Menus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.luckperms.api.LuckPerms;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;

public final class GCJudge extends JavaPlugin {

    private PlotRepository repository;

    @Override
    public void onEnable() {
        getDataFolder().mkdirs();
        LuckPerms luckPerms = getServer().getServicesManager().load(LuckPerms.class);
        repository = new PlotRepository(new File(getDataFolder(), "gcjudge.db"));
        try {
            repository.init().join(); // the one deliberate wait: startup, before any player is on
        } catch (RuntimeException e) {
            getLogger().log(Level.SEVERE, "Could not open the database, disabling", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        Menus menus = new Menus(this, repository, new Ranks(luckPerms));
        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
        new Commands(this, menus).register();
    }

    @Override
    public void onDisable() {
        for (Player p : getServer().getOnlinePlayers()) {
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof Menu) p.closeInventory();
        }
        if (repository != null) repository.close();
    }

    PlotRepository repository() { return repository; }

    /** Waits for async work without blocking, then continues on the main thread. */
    public <T> void then(Player player, CompletableFuture<T> future, Consumer<T> action) {
        future.whenComplete((value, error) -> {
            if (error != null) getLogger().log(Level.SEVERE, "GCJudge task failed", error);
            if (!isEnabled()) return;
            getServer().getScheduler().runTask(this, () -> {
                if (!player.isOnline()) return;
                if (error != null) error(player, "Something went wrong, check the console.");
                else action.accept(value);
            });
        });
    }

    public static void info(Player p, String message) {
        p.sendMessage(Component.text(message, NamedTextColor.GOLD));
    }

    public static void error(Player p, String message) {
        p.sendMessage(Component.text(message, NamedTextColor.RED));
    }
}
