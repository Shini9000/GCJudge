package me.shini9000.gcjudge.data;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;

/**
 * All SQL lives here. Every query runs on one dedicated thread, which is the only
 * thread that touches the connection. Nothing in this class may call Bukkit.
 */
public final class PlotRepository implements AutoCloseable {

    public enum Field {
        TITLE("PLOTTITLE"), LORE("PLOTLORE"), COMMENT("COMMENT");
        private final String column;
        Field(String column) { this.column = column; }
    }

    public record Page(List<Submission> items, int total) {}

    private interface Query<T> { T run() throws SQLException; }

    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(r -> new Thread(r, "GCJudge-DB"));
    private final String url;
    private Connection connection;

    public PlotRepository(File file) {
        this.url = "jdbc:sqlite:" + file.getAbsolutePath();
    }

    private <T> CompletableFuture<T> async(Query<T> query) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return query.run();
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, executor);
    }

    /** Opens the database and upgrades the old table in place. */
    public CompletableFuture<Void> init() {
        return async(() -> {
            connection = DriverManager.getConnection(url);
            try (Statement s = connection.createStatement()) {
                s.execute("PRAGMA journal_mode=WAL");
                s.execute("PRAGMA busy_timeout=5000");
                s.execute("CREATE TABLE IF NOT EXISTS plotsubmit (NAME VARCHAR(100),UUID VARCHAR(100),"
                        + "PLOTID VARCHAR(100),PLOTTITLE VARCHAR(100),PLOTLORE VARCHAR(6000),"
                        + "STATUS VARCHAR(50),COMMENT VARCHAR(6000),PRIMARY KEY(PLOTID))");
                boolean hasOwner = false;
                try (ResultSet rs = s.executeQuery("PRAGMA table_info(plotsubmit)")) {
                    while (rs.next()) hasOwner |= "OWNER_UUID".equalsIgnoreCase(rs.getString("name"));
                }
                if (!hasOwner) s.execute("ALTER TABLE plotsubmit ADD COLUMN OWNER_UUID VARCHAR(36)");
                s.execute("CREATE INDEX IF NOT EXISTS idx_plotsubmit_status ON plotsubmit(STATUS)");
            }
            return null;
        });
    }

    public CompletableFuture<Optional<Submission>> find(String plotId) {
        return async(() -> select(plotId));
    }

    /** Returns the owner's row, creating it if needed. A new owner starts with a blank row. */
    public CompletableFuture<Submission> claim(String plotId, UUID ownerId, String ownerName) {
        return async(() -> {
            Optional<Submission> old = select(plotId);
            if (old.isPresent() && old.get().ownerId() != null && !old.get().ownerId().equals(ownerId)) {
                update("DELETE FROM plotsubmit WHERE PLOTID=?", plotId);
            }
            // The UUID column is a hash of the plot id (old format), not the player's UUID.
            String legacyKey = UUID.nameUUIDFromBytes(plotId.getBytes(StandardCharsets.UTF_8)).toString();
            update("INSERT OR IGNORE INTO plotsubmit (NAME,UUID,PLOTID,PLOTTITLE,PLOTLORE,STATUS,COMMENT) "
                    + "VALUES (?,?,?,'EMPTY','EMPTY','NOT SUBMITTED','EMPTY')", ownerName, legacyKey, plotId);
            update("UPDATE plotsubmit SET NAME=?, OWNER_UUID=? WHERE PLOTID=?", ownerName, ownerId.toString(), plotId);
            return select(plotId).orElseThrow();
        });
    }

    public CompletableFuture<Boolean> set(String plotId, Field field, String value) {
        return async(() -> update("UPDATE plotsubmit SET " + field.column + "=? WHERE PLOTID=?", value, plotId) > 0);
    }

    public CompletableFuture<Boolean> append(String plotId, Field field, String value) {
        String c = field.column;
        return async(() -> update("UPDATE plotsubmit SET " + c + "=CASE WHEN " + c + " IS NULL OR " + c
                + "='EMPTY' THEN ? ELSE " + c + " || ' ' || ? END WHERE PLOTID=?", value, value, plotId) > 0);
    }

    /** Changes status only if it is still {@code from}, so two judges can't both act on one plot. */
    public CompletableFuture<Boolean> transition(String plotId, Status from, Status to) {
        return async(() -> update("UPDATE plotsubmit SET STATUS=? WHERE PLOTID=? AND STATUS=?",
                to.db(), plotId, from.db()) > 0);
    }

    public CompletableFuture<Page> pending(int page, int size) {
        return page("STATUS=?", page, size, Status.PENDING.db());
    }

    public CompletableFuture<Page> ownedBy(UUID ownerId, String name, int page, int size) {
        return page("(OWNER_UUID=? OR (OWNER_UUID IS NULL AND NAME=?))", page, size, ownerId.toString(), name);
    }

    private CompletableFuture<Page> page(String where, int page, int size, String... args) {
        return async(() -> {
            int total;
            try (PreparedStatement ps = prepare("SELECT COUNT(*) FROM plotsubmit WHERE " + where, args);
                 ResultSet rs = ps.executeQuery()) {
                total = rs.next() ? rs.getInt(1) : 0;
            }
            List<Submission> items = new ArrayList<>();
            String sql = "SELECT * FROM plotsubmit WHERE " + where
                    + " ORDER BY rowid LIMIT " + size + " OFFSET " + (page * size);
            try (PreparedStatement ps = prepare(sql, args); ResultSet rs = ps.executeQuery()) {
                while (rs.next()) items.add(read(rs));
            }
            return new Page(items, total);
        });
    }

    private Optional<Submission> select(String plotId) throws SQLException {
        try (PreparedStatement ps = prepare("SELECT * FROM plotsubmit WHERE PLOTID=?", plotId);
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? Optional.of(read(rs)) : Optional.empty();
        }
    }

    private int update(String sql, String... args) throws SQLException {
        try (PreparedStatement ps = prepare(sql, args)) {
            return ps.executeUpdate();
        }
    }

    private PreparedStatement prepare(String sql, String... args) throws SQLException {
        PreparedStatement ps = connection.prepareStatement(sql);
        for (int i = 0; i < args.length; i++) ps.setString(i + 1, args[i]);
        return ps;
    }

    private static Submission read(ResultSet rs) throws SQLException {
        String owner = rs.getString("OWNER_UUID");
        return new Submission(rs.getString("PLOTID"), owner == null ? null : UUID.fromString(owner),
                rs.getString("NAME"), text(rs.getString("PLOTTITLE")), text(rs.getString("PLOTLORE")),
                Status.fromDb(rs.getString("STATUS")), text(rs.getString("COMMENT")));
    }

    private static String text(String value) {
        return value == null || value.equals("EMPTY") ? "" : value;
    }

    /** Finishes queued writes, then closes. Called once, on shutdown. */
    @Override
    public void close() {
        executor.execute(() -> {
            try {
                if (connection != null) connection.close();
            } catch (SQLException e) {
                e.printStackTrace();
            }
        });
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) executor.shutdownNow();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
