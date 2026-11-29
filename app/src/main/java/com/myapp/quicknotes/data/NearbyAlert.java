package com.myapp.quicknotes.data;

import androidx.annotation.NonNull;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

// What happened between a nearby reminder and one place: the reminder went off near it, or the
// user said "Not this one" so it never goes off there again. The latest alert also keeps the
// reminder quiet for a while (reminders.NearbyPolicy). Deleting the reminder deletes these.
@Entity(
        tableName = "nearby_alerts",
        foreignKeys = @ForeignKey(
                entity = Reminder.class,
                parentColumns = "id",
                childColumns = "reminder_id",
                onDelete = ForeignKey.CASCADE),
        indices = @Index("reminder_id"))
public class NearbyAlert {
    @PrimaryKey(autoGenerate = true)
    private final long id;
    @ColumnInfo(name = "reminder_id")
    private final long reminderId;
    // The place, by OpenStreetMap's id (KindPlace.getOsmId).
    @ColumnInfo(name = "osm_id")
    @NonNull
    private final String osmId;
    private final long at;
    // True for "Not this one"; false for the reminder having gone off there.
    private final boolean skipped;

    public NearbyAlert(long id, long reminderId, @NonNull String osmId, long at, boolean skipped) {
        this.id = id;
        this.reminderId = reminderId;
        this.osmId = osmId;
        this.at = at;
        this.skipped = skipped;
    }

    public static NearbyAlert alerted(long reminderId, String osmId, long at) {
        return new NearbyAlert(0, reminderId, osmId, at, false);
    }

    public static NearbyAlert skipped(long reminderId, String osmId, long at) {
        return new NearbyAlert(0, reminderId, osmId, at, true);
    }

    public long getId() {
        return id;
    }

    public long getReminderId() {
        return reminderId;
    }

    @NonNull
    public String getOsmId() {
        return osmId;
    }

    public long getAt() {
        return at;
    }

    public boolean isSkipped() {
        return skipped;
    }
}
