package me.shini9000.gcjudge.data;

import java.util.UUID;

/** One row of the database. ownerId is null for rows written by the old plugin. */
public record Submission(String plotId, UUID ownerId, String ownerName,
                         String title, String lore, Status status, String comment) {
}
