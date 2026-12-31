package me.shini9000.gcjudge;

import me.shini9000.gcjudge.data.PlotRepository.Field;
import me.shini9000.gcjudge.gui.Menus;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static me.shini9000.gcjudge.GCJudge.error;

final class Commands implements TabExecutor {

    private final GCJudge plugin;
    private final Menus menus;

    Commands(GCJudge plugin, Menus menus) {
        this.plugin = plugin;
        this.menus = menus;
    }

    void register() {
        for (String name : List.of("submit", "judge", "plottitle", "plotlore", "plotcomment",
                "plotinfo", "plotaccept", "plotdeny")) {
            plugin.getCommand(name).setExecutor(this);
            plugin.getCommand(name).setTabCompleter(this);
        }
    }

    // Permissions are enforced by Bukkit from plugin.yml before this runs.
    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Only players can use this command.");
            return true;
        }
        switch (command.getName().toLowerCase(Locale.ROOT)) {
            case "submit" -> menus.main(p);
            case "judge" -> menus.judge(p);
            case "plottitle" -> {
                // Still accepts the old "/ptitle add <text>" form.
                int from = args.length > 1 && args[0].equalsIgnoreCase("add") ? 1 : 0;
                if (args.length == 0) menus.openOwnPlot(p);
                else ownPlot(p, id -> menus.save(p, id, Field.TITLE, limit(join(args, from), 40), () -> {}));
            }
            case "plotlore" -> {
                if (args.length < 2) menus.openOwnPlot(p);
                else ownPlot(p, id -> write(p, id, Field.LORE, args));
            }
            case "plotcomment" -> {
                if (args.length < 2) menus.review(p);
                else {
                    Plots.Here here = Plots.at(p);
                    if (here == null) error(p, "You must stand on a plot.");
                    else write(p, here.id(), Field.COMMENT, args);
                }
            }
            case "plotinfo" -> {
                Plots.Here here = Plots.at(p);
                if (here == null) error(p, "You must stand on a plot.");
                else menus.showInfo(p, here.id());
            }
            case "plotaccept" -> {
                if (args.length != 2) return false;
                Arrays.stream(Rank.values()).filter(r -> r.group().equalsIgnoreCase(args[1])).findFirst()
                        .ifPresentOrElse(r -> menus.accept(p, args[0], r), () -> error(p, "Unknown rank."));
            }
            case "plotdeny" -> {
                if (args.length != 1) return false;
                menus.deny(p, args[0]);
            }
            default -> { return false; }
        }
        return true;
    }

    private void ownPlot(Player p, java.util.function.Consumer<String> action) {
        Plots.Here here = Plots.at(p);
        if (here == null || !here.own()) {
            error(p, "You must stand on your own plot.");
            return;
        }
        // Make sure the row exists before writing to it; the database thread keeps the order.
        plugin.then(p, plugin.repository().claim(here.id(), p.getUniqueId(), p.getName()),
                s -> action.accept(here.id()));
    }

    private void write(Player p, String plotId, Field field, String[] args) {
        String text = limit(join(args, 1), 1000);
        if (args[0].equalsIgnoreCase("edit")) menus.save(p, plotId, field, text, () -> {});
        else if (args[0].equalsIgnoreCase("add")) menus.append(p, plotId, field, text);
        else error(p, "Use 'edit' or 'add'.");
    }

    private static String join(String[] args, int from) {
        return String.join(" ", Arrays.copyOfRange(args, from, args.length));
    }

    private static String limit(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String name = command.getName().toLowerCase(Locale.ROOT);
        Stream<String> options = Stream.empty();
        if (args.length == 1 && (name.equals("plotlore") || name.equals("plotcomment"))) {
            options = Stream.of("edit", "add");
        } else if (args.length == 2 && name.equals("plotaccept")) {
            options = Arrays.stream(Rank.values()).map(Rank::group);
        }
        String typed = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.filter(o -> o.startsWith(typed)).toList();
    }
}
