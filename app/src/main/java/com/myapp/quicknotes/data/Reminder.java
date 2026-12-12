package com.myapp.quicknotes.data;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Ignore;
import androidx.room.Index;
import androidx.room.PrimaryKey;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

// A reminder points at a note instead of copying its text, so the notification always shows the
// note as it is when the reminder fires. Deleting the note deletes its reminders.
//
// A TIME reminder has a trigger time and no place; a LOCATION reminder has a place (latitude,
// longitude, radius, optional name) and no trigger time, and says whether it fires on arriving
// at the place or on leaving it.
//
// A NEARBY reminder has neither: it names kinds of place ("pharmacy", "gift shop") and fires near
// any place of those kinds while the user is out (see reminders.NearbyWatcher). It doesn't use
// itself up when it fires, since the user may well drive past; it waits until marked done.
//
// A reminder repeating on chosen days of the week (Repeat.DAYS_OF_WEEK) also stores which days.
//
// A row is one occurrence. It fires once and is then kept, stamped with the moment it fired, as
// history. A repeating reminder continues as a new row for its next occurrence.
@Entity(
        tableName = "reminders",
        foreignKeys = @ForeignKey(
                entity = Note.class,
                parentColumns = "id",
                childColumns = "note_id",
                onDelete = ForeignKey.CASCADE),
        indices = @Index("note_id"))
public class Reminder {
    @PrimaryKey(autoGenerate = true)
    private final long id;
    @ColumnInfo(name = "note_id")
    private final long noteId;
    @NonNull
    private final ReminderType type;
    @ColumnInfo(name = "trigger_at")
    @Nullable
    private final Long triggerAt;
    @Nullable
    private final Double latitude;
    @Nullable
    private final Double longitude;
    @ColumnInfo(name = "radius_meters")
    @Nullable
    private final Float radiusMeters;
    @ColumnInfo(name = "place_name")
    @Nullable
    private final String placeName;
    @ColumnInfo(name = "place_trigger", defaultValue = "ARRIVING")
    @NonNull
    private final PlaceTrigger placeTrigger;
    @ColumnInfo(defaultValue = "NONE")
    @NonNull
    private final Repeat repeat;
    @ColumnInfo(name = "repeat_days", defaultValue = "0")
    private final int repeatDays;
    @ColumnInfo(name = "first_trigger_at")
    @Nullable
    private final Long firstTriggerAt;
    @ColumnInfo(name = "fired_at")
    @Nullable
    private final Long firedAt;
    // For a NEARBY reminder, the kinds of place it fires near (PlaceKinds' words), separated by
    // KIND_SEPARATOR; null for other reminders.
    @ColumnInfo(name = "place_kinds")
    @Nullable
    private final String placeKinds;
    // Optional active time/day window for LOCATION and NEARBY reminders (minutes since midnight
    // [0..1439], null = open-ended; windowDays = DaysOfWeek bitmask, 0 = every day).
    @ColumnInfo(name = "window_start_min")
    @Nullable
    private final Integer windowStartMin;
    @ColumnInfo(name = "window_end_min")
    @Nullable
    private final Integer windowEndMin;
    @ColumnInfo(name = "window_days", defaultValue = "0")
    private final int windowDays;

    private static final String KIND_SEPARATOR = "|";

    public Reminder(long id, long noteId, @NonNull ReminderType type, @Nullable Long triggerAt,
                    @Nullable Double latitude, @Nullable Double longitude,
                    @Nullable Float radiusMeters, @Nullable String placeName,
                    @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat, int repeatDays,
                    @Nullable Long firstTriggerAt, @Nullable Long firedAt,
                    @Nullable String placeKinds, @Nullable Integer windowStartMin,
                    @Nullable Integer windowEndMin, int windowDays) {
        this.id = id;
        this.noteId = noteId;
        this.type = type;
        this.triggerAt = triggerAt;
        this.latitude = latitude;
        this.longitude = longitude;
        this.radiusMeters = radiusMeters;
        this.placeName = placeName;
        this.placeTrigger = placeTrigger;
        this.repeat = repeat;
        this.repeatDays = repeatDays;
        this.firstTriggerAt = firstTriggerAt;
        this.firedAt = firedAt;
        this.placeKinds = placeKinds;
        this.windowStartMin = windowStartMin;
        this.windowEndMin = windowEndMin;
        this.windowDays = windowDays == TimeWindow.ALL_DAYS ? DaysOfWeek.NONE : windowDays;
    }

    // repeat is NONE or one of the fixed intervals (DAILY, WEEKLY, MONTHLY, YEARLY).
    @Ignore
    public static Reminder atTime(long noteId, long triggerAt, @NonNull Repeat repeat) {
        return atTime(noteId, triggerAt, repeat, DaysOfWeek.NONE);
    }

    // As above, or repeat is DAYS_OF_WEEK and repeatDays says which days.
    @Ignore
    public static Reminder atTime(long noteId, long triggerAt, @NonNull Repeat repeat,
                                  int repeatDays) {
        return new Reminder(0, noteId, ReminderType.TIME, triggerAt, null, null, null, null,
                PlaceTrigger.ARRIVING, repeat, repeatDays, triggerAt, null, null,
                null, null, DaysOfWeek.NONE);
    }

    // Fires on arriving at the place. repeat is NONE or EVERY_ARRIVAL.
    @Ignore
    public static Reminder atPlace(long noteId, double latitude, double longitude,
                                   float radiusMeters, @Nullable String placeName,
                                   @NonNull Repeat repeat) {
        return atPlace(noteId, latitude, longitude, radiusMeters, placeName,
                PlaceTrigger.ARRIVING, repeat);
    }

    // As above, on arriving at the place or on leaving it.
    @Ignore
    public static Reminder atPlace(long noteId, double latitude, double longitude,
                                   float radiusMeters, @Nullable String placeName,
                                   @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat) {
        return atPlace(noteId, latitude, longitude, radiusMeters, placeName, placeTrigger, repeat,
                TimeWindow.NONE);
    }

    // Location reminder with an optional active time/day window.
    @Ignore
    public static Reminder atPlace(long noteId, double latitude, double longitude,
                                   float radiusMeters, @Nullable String placeName,
                                   @NonNull PlaceTrigger placeTrigger, @NonNull Repeat repeat,
                                   @NonNull TimeWindow window) {
        return new Reminder(0, noteId, ReminderType.LOCATION, null, latitude, longitude,
                radiusMeters, placeName, placeTrigger, repeat, DaysOfWeek.NONE, null, null, null,
                window.startMin, window.endMin, window.daysMask);
    }

    // Fires near any place of these kinds; there must be at least one.
    @Ignore
    public static Reminder nearAny(long noteId, @NonNull List<String> kinds) {
        return nearAny(noteId, kinds, TimeWindow.NONE);
    }

    // Fires near any place of these kinds within an optional active time/day window.
    @Ignore
    public static Reminder nearAny(long noteId, @NonNull List<String> kinds,
                                   @NonNull TimeWindow window) {
        return new Reminder(0, noteId, ReminderType.NEARBY, null, null, null, null, null,
                PlaceTrigger.ARRIVING, Repeat.NONE, DaysOfWeek.NONE, null, null, joinKinds(kinds),
                window.startMin, window.endMin, window.daysMask);
    }

    public Reminder withId(long id) {
        return new Reminder(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, firedAt, placeKinds,
                windowStartMin, windowEndMin, windowDays);
    }

    public Reminder withWindow(@NonNull TimeWindow window) {
        return new Reminder(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, firedAt, placeKinds,
                window.startMin, window.endMin, window.daysMask);
    }

    // This reminder moved to another time. The series of a repeating reminder starts over from
    // the new time.
    public Reminder rescheduled(long triggerAt, @NonNull Repeat repeat, int repeatDays) {
        return new Reminder(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, triggerAt, firedAt, placeKinds,
                windowStartMin, windowEndMin, windowDays);
    }

    // This reminder moved to another place, or changed between arriving and leaving.
    public Reminder moved(double latitude, double longitude, float radiusMeters,
                          @Nullable String placeName, @NonNull PlaceTrigger placeTrigger,
                          @NonNull Repeat repeat) {
        return moved(latitude, longitude, radiusMeters, placeName, placeTrigger, repeat,
                getTimeWindow());
    }

    public Reminder moved(double latitude, double longitude, float radiusMeters,
                          @Nullable String placeName, @NonNull PlaceTrigger placeTrigger,
                          @NonNull Repeat repeat, @NonNull TimeWindow window) {
        return new Reminder(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, firedAt, placeKinds,
                window.startMin, window.endMin, window.daysMask);
    }

    // A NEARBY reminder that fires near other kinds of place.
    public Reminder withKinds(@NonNull List<String> kinds) {
        return withKinds(kinds, getTimeWindow());
    }

    public Reminder withKinds(@NonNull List<String> kinds, @NonNull TimeWindow window) {
        return new Reminder(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, firedAt,
                joinKinds(kinds), window.startMin, window.endMin, window.daysMask);
    }

    // The occurrence that follows this one, not yet stored; null when this reminder doesn't
    // repeat. A time reminder moves on to its next due time; a location reminder waits for the
    // next arrival at the same place, or the next time it is left.
    @Nullable
    public Reminder nextOccurrence(long now, ZoneId zone) {
        if (repeat == Repeat.NONE) {
            return null;
        }
        Long nextTriggerAt = null;
        if (type == ReminderType.TIME) {
            long previous = Objects.requireNonNull(triggerAt);
            long first = firstTriggerAt != null ? firstTriggerAt : previous;
            nextTriggerAt = repeat == Repeat.DAYS_OF_WEEK
                    ? DaysOfWeek.nextAfter(repeatDays, first, Math.max(previous, now), zone)
                    : repeat.nextAfter(first, previous, now, zone);
        }
        return new Reminder(0, noteId, type, nextTriggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, null, placeKinds,
                windowStartMin, windowEndMin, windowDays);
    }

    public long getId() {
        return id;
    }

    public long getNoteId() {
        return noteId;
    }

    @NonNull
    public ReminderType getType() {
        return type;
    }

    // When a TIME reminder fires, in milliseconds since the epoch.
    @Nullable
    public Long getTriggerAt() {
        return triggerAt;
    }

    @Nullable
    public Double getLatitude() {
        return latitude;
    }

    @Nullable
    public Double getLongitude() {
        return longitude;
    }

    // How close to the place counts as being there: arriving is coming within this distance,
    // leaving is going beyond it.
    @Nullable
    public Float getRadiusMeters() {
        return radiusMeters;
    }

    // What the user called the place, if they named it.
    @Nullable
    public String getPlaceName() {
        return placeName;
    }

    // Whether a LOCATION reminder fires on arriving at its place or on leaving it. Means nothing
    // for a TIME reminder.
    @NonNull
    public PlaceTrigger getPlaceTrigger() {
        return placeTrigger;
    }

    @NonNull
    public Repeat getRepeat() {
        return repeat;
    }

    // The days a DAYS_OF_WEEK reminder repeats on, as a DaysOfWeek set; empty otherwise.
    public int getRepeatDays() {
        return repeatDays;
    }

    // The trigger time of the first occurrence of a repeating time reminder; later occurrences
    // are counted from it.
    @Nullable
    public Long getFirstTriggerAt() {
        return firstTriggerAt;
    }

    // When the reminder fired, in milliseconds since the epoch; null while it is still waiting.
    @Nullable
    public Long getFiredAt() {
        return firedAt;
    }

    public boolean hasFired() {
        return firedAt != null;
    }

    // As stored; see getKinds.
    @Nullable
    public String getPlaceKinds() {
        return placeKinds;
    }

    @Nullable
    public Integer getWindowStartMin() {
        return windowStartMin;
    }

    @Nullable
    public Integer getWindowEndMin() {
        return windowEndMin;
    }

    public int getWindowDays() {
        return windowDays;
    }

    @NonNull
    public TimeWindow getTimeWindow() {
        return new TimeWindow(windowStartMin, windowEndMin, windowDays);
    }

    public boolean hasWindow() {
        return TimeWindow.hasWindow(windowStartMin, windowEndMin, windowDays);
    }

    public boolean isWithinWindow(LocalDateTime now) {
        return TimeWindow.isActive(windowStartMin, windowEndMin, windowDays, now);
    }

    // The kinds of place a NEARBY reminder fires near; empty for other reminders.
    @NonNull
    public List<String> getKinds() {
        if (placeKinds == null || placeKinds.isEmpty()) {
            return Collections.emptyList();
        }
        return Arrays.asList(placeKinds.split(Pattern.quote(KIND_SEPARATOR)));
    }

    private static String joinKinds(List<String> kinds) {
        if (kinds.isEmpty()) {
            throw new IllegalArgumentException("A nearby reminder needs a kind of place");
        }
        return String.join(KIND_SEPARATOR, kinds);
    }

    // For a LOCATION reminder, the key its place's surroundings are stored under (PlaceLookup).
    @NonNull
    public String placeKey() {
        if (type != ReminderType.LOCATION) {
            throw new IllegalStateException("Only a location reminder has a place");
        }
        return PlaceLookup.keyOf(Objects.requireNonNull(latitude),
                Objects.requireNonNull(longitude), Objects.requireNonNull(radiusMeters));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Reminder)) return false;
        Reminder other = (Reminder) o;
        return id == other.id
                && noteId == other.noteId
                && type == other.type
                && placeTrigger == other.placeTrigger
                && repeat == other.repeat
                && repeatDays == other.repeatDays
                && windowDays == other.windowDays
                && Objects.equals(triggerAt, other.triggerAt)
                && Objects.equals(latitude, other.latitude)
                && Objects.equals(longitude, other.longitude)
                && Objects.equals(radiusMeters, other.radiusMeters)
                && Objects.equals(placeName, other.placeName)
                && Objects.equals(firstTriggerAt, other.firstTriggerAt)
                && Objects.equals(firedAt, other.firedAt)
                && Objects.equals(placeKinds, other.placeKinds)
                && Objects.equals(windowStartMin, other.windowStartMin)
                && Objects.equals(windowEndMin, other.windowEndMin);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, noteId, type, triggerAt, latitude, longitude, radiusMeters,
                placeName, placeTrigger, repeat, repeatDays, firstTriggerAt, firedAt, placeKinds,
                windowStartMin, windowEndMin, windowDays);
    }
}
