package me.shini9000.gcjudge.data;

/** The strings match what the old plugin stored, so existing databases keep working. */
public enum Status {
    NOT_SUBMITTED("NOT SUBMITTED"), PENDING("PENDING"), ACCEPTED("ACCEPTED"), DENIED("DENIED");

    private final String db;

    Status(String db) { this.db = db; }

    public String db() { return db; }

    public static Status fromDb(String value) {
        for (Status s : values()) if (s.db.equals(value)) return s;
        return NOT_SUBMITTED;
    }
}
