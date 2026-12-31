package me.shini9000.gcjudge;

import me.shini9000.gcjudge.data.Submission;
import net.luckperms.api.LuckPerms;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.node.types.InheritanceNode;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/** LuckPerms access. Everything here is async. */
public final class Ranks {

    private final LuckPerms lp;

    public Ranks(LuckPerms lp) { this.lp = lp; }

    public boolean exists(Rank rank) {
        return lp.getGroupManager().getGroup(rank.group()) != null;
    }

    private CompletableFuture<UUID> ownerId(Submission s) {
        return s.ownerId() != null
                ? CompletableFuture.completedFuture(s.ownerId())
                : lp.getUserManager().lookupUniqueId(s.ownerName());
    }

    public CompletableFuture<Void> grant(Submission s, Rank rank) {
        return ownerId(s).thenCompose(id -> {
            if (id == null) throw new IllegalStateException("Unknown player " + s.ownerName());
            Set<String> judgeGroups = java.util.Arrays.stream(Rank.values())
                    .map(Rank::group).collect(Collectors.toSet());
            return lp.getUserManager().modifyUser(id, user -> {
                user.data().clear(net.luckperms.api.node.NodeType.INHERITANCE
                        .predicate(n -> judgeGroups.contains(n.getGroupName())));
                user.data().add(InheritanceNode.builder(rank.group()).build());
            });
        });
    }

    /** The highest judge rank the owner has, or "none". */
    public CompletableFuture<String> current(Submission s) {
        return ownerId(s).thenCompose(id -> {
            if (id == null) return CompletableFuture.completedFuture("unknown");
            return lp.getUserManager().loadUser(id).thenApply(user -> {
                Set<String> groups = user.getInheritedGroups(user.getQueryOptions()).stream()
                        .map(Group::getName).collect(Collectors.toSet());
                String best = "none";
                for (Rank r : Rank.values()) if (groups.contains(r.group())) best = r.group();
                return best;
            });
        });
    }
}
