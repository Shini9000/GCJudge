package me.shini9000.gcjudge;

import com.plotsquared.bukkit.util.BukkitUtil;
import com.plotsquared.core.plot.Plot;
import org.bukkit.entity.Player;

/** PlotSquared access. Main thread only. */
public final class Plots {

    private Plots() {}

    public record Here(String id, boolean own) {}

    /** The claimed plot the player is standing on, or null. Merged plots share one id. */
    public static Here at(Player player) {
        Plot plot = BukkitUtil.adapt(player).getCurrentPlot();
        if (plot == null || !plot.hasOwner()) return null;
        return new Here(plot.getBasePlot(false).getId().toString(), plot.isOwner(player.getUniqueId()));
    }
}
