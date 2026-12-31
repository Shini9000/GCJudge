package me.shini9000.gcjudge.gui;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.shini9000.gcjudge.GCJudge;
import me.shini9000.gcjudge.Plots;
import me.shini9000.gcjudge.Rank;
import me.shini9000.gcjudge.Ranks;
import me.shini9000.gcjudge.data.PlotRepository;
import me.shini9000.gcjudge.data.PlotRepository.Field;
import me.shini9000.gcjudge.data.Status;
import me.shini9000.gcjudge.data.Submission;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

import static me.shini9000.gcjudge.GCJudge.error;
import static me.shini9000.gcjudge.GCJudge.info;
import static me.shini9000.gcjudge.gui.Menu.item;

/** Every screen. All methods are called on the main thread. */
public final class Menus {

    public static final String JUDGE_PERMISSION = "gcjudge.command.judge";
    private static final int PAGE_SIZE = 45;

    private final GCJudge plugin;
    private final PlotRepository repo;
    private final Ranks ranks;

    public Menus(GCJudge plugin, PlotRepository repo, Ranks ranks) {
        this.plugin = plugin;
        this.repo = repo;
        this.ranks = ranks;
    }

    // ---------------------------------------------------------------- players

    public void main(Player p) {
        Plots.Here here = Plots.at(p);
        Menu menu = new Menu(3, "Plot Submissions")
                .button(15, item(Material.WRITABLE_BOOK, "My plots", NamedTextColor.YELLOW,
                        "All your plots and their status"), () -> myPlots(p, 0));
        if (here != null && here.own()) {
            menu.button(11, item(Material.GRASS_BLOCK, "This plot", NamedTextColor.GREEN,
                    "Plot " + here.id(), "Edit the title and lore, then submit"), () -> openOwnPlot(p));
        } else {
            menu.icon(11, item(Material.BARRIER, "This plot", NamedTextColor.RED,
                    "Stand on your own plot to submit it"));
        }
        menu.open(p);
    }

    /** Re-checks ownership, because the player may have moved since the menu opened. */
    public void openOwnPlot(Player p) {
        Plots.Here here = Plots.at(p);
        if (here == null || !here.own()) {
            error(p, "You must stand on your own plot.");
            return;
        }
        plugin.then(p, repo.claim(here.id(), p.getUniqueId(), p.getName()), s -> ownPlot(p, s));
    }

    private void ownPlot(Player p, Submission s) {
        Menu menu = new Menu(3, "Plot " + s.plotId())
                .icon(4, summary(s))
                .button(11, item(Material.OAK_SIGN, "Edit title", NamedTextColor.GOLD, or(s.title())),
                        () -> editor(p, "Plot title", s.title(), 40, false,
                                text -> save(p, s.plotId(), Field.TITLE, text, () -> openOwnPlot(p))))
                .button(13, item(Material.WRITABLE_BOOK, "Edit lore", NamedTextColor.GOLD, or(s.lore())),
                        () -> editor(p, "Plot lore", s.lore(), 1000, true,
                                text -> save(p, s.plotId(), Field.LORE, text, () -> openOwnPlot(p))))
                .button(22, item(Material.ARROW, "Back", NamedTextColor.GRAY), () -> main(p));

        if (s.status() == Status.NOT_SUBMITTED || s.status() == Status.DENIED) {
            menu.button(15, item(Material.LIME_CONCRETE, "Submit plot", NamedTextColor.GREEN,
                    "Send this plot to the judges"), () -> confirm(p, "Submit this plot?",
                    () -> plugin.then(p, repo.transition(s.plotId(), s.status(), Status.PENDING), ok -> {
                        if (ok) info(p, "Plot submitted!");
                        else error(p, "This plot's status changed, try again.");
                        p.closeInventory();
                    }),
                    () -> openOwnPlot(p)));
        }
        menu.open(p);
    }

    public void myPlots(Player p, int page) {
        plugin.then(p, repo.ownedBy(p.getUniqueId(), p.getName(), page, PAGE_SIZE), result ->
                list(p, "My plots", result, page, n -> myPlots(p, n), () -> main(p),
                        s -> p.performCommand("plot visit " + s.plotId())));
    }

    // ---------------------------------------------------------------- judges

    public void judge(Player p) {
        Plots.Here here = Plots.at(p);
        new Menu(3, "Judge Panel")
                .button(11, item(Material.CHEST, "Waiting for review", NamedTextColor.YELLOW), () -> pending(p, 0))
                .button(15, item(Material.SPYGLASS, "Review this plot", NamedTextColor.AQUA,
                        here == null ? "Stand on a submitted plot" : "Plot " + here.id()), () -> review(p))
                .open(p);
    }

    public void pending(Player p, int page) {
        if (!isJudge(p)) return;
        plugin.then(p, repo.pending(page, PAGE_SIZE), result ->
                list(p, "Waiting for review", result, page, n -> pending(p, n), () -> judge(p), s -> {
                    p.closeInventory();
                    p.performCommand("plot visit " + s.plotId());
                    info(p, "Run /judge when you're ready to review it.");
                }));
    }

    /** Review screen for the plot the judge is standing on. */
    public void review(Player p) {
        if (!isJudge(p)) return;
        Plots.Here here = Plots.at(p);
        if (here == null) {
            error(p, "You must stand on a submitted plot.");
            return;
        }
        plugin.then(p, repo.find(here.id()), found -> {
            if (found.isEmpty() || found.get().status() == Status.NOT_SUBMITTED) {
                error(p, "This plot has not been submitted.");
                return;
            }
            Submission s = found.get();
            plugin.then(p, ranks.current(s), rank -> reviewMenu(p, s, rank));
        });
    }

    private void reviewMenu(Player p, Submission s, String rank) {
        Menu menu = new Menu(3, "Review " + s.plotId())
                .icon(4, summary(s, "Current rank: " + rank))
                .icon(12, item(Material.BOOK, "Lore", NamedTextColor.GOLD, or(s.lore())))
                .button(14, item(Material.PAPER, "Comment", NamedTextColor.GOLD, or(s.comment()), "Click to edit"),
                        () -> editor(p, "Judge comment", s.comment(), 1000, true,
                                text -> save(p, s.plotId(), Field.COMMENT, text, () -> review(p))))
                .button(22, item(Material.ARROW, "Back", NamedTextColor.GRAY), () -> judge(p));
        if (s.status() == Status.PENDING) {
            menu.button(10, item(Material.LIME_CONCRETE, "Accept", NamedTextColor.GREEN, "Choose a rank"),
                            () -> rankMenu(p, s))
                    .button(16, item(Material.RED_CONCRETE, "Deny", NamedTextColor.RED),
                            () -> confirm(p, "Deny this plot?", () -> {
                                p.closeInventory();
                                deny(p, s.plotId());
                            }, () -> review(p)));
        }
        menu.open(p);
    }

    private void rankMenu(Player p, Submission s) {
        Menu menu = new Menu(3, "Choose a rank");
        int slot = 11;
        for (Rank rank : Rank.values()) {
            menu.button(slot++, item(rank.icon, rank.group(), rank.color), () -> confirm(p,
                    "Give " + s.ownerName() + " " + rank.group() + "?", () -> {
                        p.closeInventory();
                        accept(p, s.plotId(), rank);
                    }, () -> rankMenu(p, s)));
        }
        menu.button(22, item(Material.ARROW, "Back", NamedTextColor.GRAY), () -> review(p)).open(p);
    }

    public void accept(Player judge, String plotId, Rank rank) {
        if (!ranks.exists(rank)) {
            error(judge, "LuckPerms group '" + rank.group() + "' does not exist.");
            return;
        }
        plugin.then(judge, repo.find(plotId), found -> {
            if (found.isEmpty()) {
                error(judge, "No submission for plot " + plotId);
                return;
            }
            Submission s = found.get();
            // Claim the plot first so two judges can't both hand out a rank. This chain stays off
            // the main thread, so it still finishes if the judge logs out halfway through.
            var accepted = repo.transition(plotId, Status.PENDING, Status.ACCEPTED).thenCompose(claimed -> {
                if (!claimed) return CompletableFuture.completedFuture(false);
                return ranks.grant(s, rank).handle((v, failure) -> failure).thenCompose(failure -> {
                    if (failure == null) return CompletableFuture.completedFuture(true);
                    return repo.transition(plotId, Status.ACCEPTED, Status.PENDING)
                            .thenCompose(x -> CompletableFuture.<Boolean>failedFuture(failure));
                });
            });
            plugin.then(judge, accepted, ok -> {
                if (ok) info(judge, "Accepted! " + s.ownerName() + " is now " + rank.group() + ".");
                else error(judge, "That plot is not waiting for review.");
            });
        });
    }

    public void deny(Player judge, String plotId) {
        plugin.then(judge, repo.transition(plotId, Status.PENDING, Status.DENIED), ok -> {
            if (ok) info(judge, "Plot denied.");
            else error(judge, "That plot is not waiting for review.");
        });
    }

    // ---------------------------------------------------------------- shared

    public void showInfo(Player p, String plotId) {
        plugin.then(p, repo.find(plotId), found -> {
            if (found.isEmpty()) {
                error(p, "No submission for this plot.");
                return;
            }
            Submission s = found.get();
            info(p, "Plot " + s.plotId() + " by " + s.ownerName() + " [" + s.status().db() + "]");
            info(p, "Title: " + or(s.title()));
            info(p, "Lore: " + or(s.lore()));
            info(p, "Comment: " + or(s.comment()));
        });
    }

    public void save(Player p, String plotId, Field field, String text, Runnable after) {
        saved(p, repo.set(plotId, field, text.strip()), after);
    }

    public void append(Player p, String plotId, Field field, String text) {
        saved(p, repo.append(plotId, field, text.strip()), () -> {});
    }

    private void saved(Player p, CompletableFuture<Boolean> write, Runnable after) {
        plugin.then(p, write, ok -> {
            if (!ok) {
                error(p, "No submission for this plot.");
                return;
            }
            info(p, "Saved.");
            after.run();
        });
    }

    private boolean isJudge(Player p) {
        if (p.hasPermission(JUDGE_PERMISSION)) return true;
        error(p, "You don't have permission to judge.");
        return false;
    }

    private void list(Player p, String title, PlotRepository.Page result, int page,
                      Consumer<Integer> turn, Runnable back, Consumer<Submission> click) {
        int pages = Math.max(1, (result.total() + PAGE_SIZE - 1) / PAGE_SIZE);
        Menu menu = new Menu(6, title + " (" + (page + 1) + "/" + pages + ")");
        List<Submission> items = result.items();
        for (int i = 0; i < items.size(); i++) {
            Submission s = items.get(i);
            menu.button(i, head(s), () -> click.accept(s));
        }
        for (int i = items.size(); i < PAGE_SIZE; i++) menu.icon(i, new ItemStack(Material.AIR));
        if (page > 0) menu.button(48, item(Material.ARROW, "Previous", NamedTextColor.GREEN), () -> turn.accept(page - 1));
        menu.button(49, item(Material.BARRIER, "Back", NamedTextColor.RED), back);
        if (page + 1 < pages) menu.button(50, item(Material.ARROW, "Next", NamedTextColor.GREEN), () -> turn.accept(page + 1));
        menu.open(p);
    }

    private static ItemStack summary(Submission s, String... extra) {
        NamedTextColor color = switch (s.status()) {
            case ACCEPTED -> NamedTextColor.GREEN;
            case PENDING -> NamedTextColor.YELLOW;
            case DENIED -> NamedTextColor.RED;
            case NOT_SUBMITTED -> NamedTextColor.GRAY;
        };
        String[] lore = new String[extra.length + 3];
        lore[0] = "Owner: " + s.ownerName();
        lore[1] = "Title: " + or(s.title());
        lore[2] = "Plot: " + s.plotId();
        System.arraycopy(extra, 0, lore, 3, extra.length);
        return item(Material.NAME_TAG, s.status().db(), color, lore);
    }

    private static ItemStack head(Submission s) {
        ItemStack stack = item(Material.PLAYER_HEAD, s.ownerName(), NamedTextColor.GREEN,
                "Plot: " + s.plotId(), "Title: " + or(s.title()), "Status: " + s.status().db(),
                "Comment: " + or(s.comment()), "Click to visit");
        // Only by UUID: looking a player up by name can block the server on a web request.
        if (s.ownerId() != null && stack.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(Bukkit.getOfflinePlayer(s.ownerId()));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private static String or(String text) {
        return text.isEmpty() ? "(none)" : text;
    }

    private void confirm(Player p, String question, Runnable yes, Runnable no) {
        new Menu(3, question)
                .button(11, item(Material.LIME_CONCRETE, "Confirm", NamedTextColor.GREEN), yes)
                .button(15, item(Material.RED_CONCRETE, "Cancel", NamedTextColor.RED), no)
                .open(p);
    }

    /** A real text box, using Paper's dialog API. */
    private void editor(Player p, String title, String initial, int maxLength, boolean multiline,
                        Consumer<String> onSave) {
        TextDialogInput.Builder input = DialogInput.text("text", Component.text(title))
                .width(300)
                .maxLength(Math.max(maxLength, Math.max(1, initial.length())))
                .initial(initial);
        if (multiline) input.multiline(TextDialogInput.MultilineOptions.create(12, 120));

        ActionButton save = ActionButton.builder(Component.text("Save", NamedTextColor.GREEN))
                .action(DialogAction.customClick((view, audience) -> {
                    String text = view.getText("text");
                    if (text != null) plugin.getServer().getScheduler().runTask(plugin, () -> onSave.accept(text));
                }, ClickCallback.Options.builder().build()))
                .build();
        ActionButton cancel = ActionButton.builder(Component.text("Cancel")).build();

        p.closeInventory();
        p.showDialog(Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(Component.text(title)).inputs(List.of(input.build())).build())
                .type(DialogType.confirmation(save, cancel))));
    }
}
