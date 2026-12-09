package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Transaction;
import androidx.room.Update;

import java.util.List;

@Dao
public interface ReminderDao {
    // Reminders still waiting to fire: time reminders first, soonest at the top; then location
    // reminders, oldest first. Excludes notes in Trash.
    @Query("SELECT reminders.*, notes.title AS note_title FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NULL AND notes.deleted_at IS NULL "
            + "ORDER BY reminders.trigger_at IS NULL, reminders.trigger_at, reminders.id")
    LiveData<List<ReminderWithNote>> observeUpcoming();

    // Reminders that have fired, most recent first. Excludes notes in Trash.
    @Query("SELECT reminders.*, notes.title AS note_title FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NOT NULL AND notes.deleted_at IS NULL "
            + "ORDER BY reminders.fired_at DESC, reminders.id DESC")
    LiveData<List<ReminderWithNote>> observeHistory();

    @Query("SELECT reminders.* FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NULL AND notes.deleted_at IS NULL")
    List<Reminder> getUpcoming();

    @Query("SELECT reminders.*, notes.title AS note_title FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NULL AND notes.deleted_at IS NULL "
            + "ORDER BY reminders.trigger_at IS NULL, reminders.trigger_at, reminders.id")
    List<ReminderWithNote> getUpcomingWithNotes();

    @Query("SELECT * FROM reminders WHERE note_id = :noteId AND fired_at IS NULL "
            + "ORDER BY trigger_at IS NULL, trigger_at, id")
    LiveData<List<Reminder>> observeUpcomingForNote(long noteId);

    @Query("SELECT reminders.* FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE notes.folder_id = :folderId AND notes.deleted_at IS NULL "
            + "AND reminders.fired_at IS NULL "
            + "ORDER BY reminders.trigger_at IS NULL, reminders.trigger_at, reminders.id")
    LiveData<List<Reminder>> observeUpcomingInFolder(long folderId);

    @Query("SELECT reminders.* FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NULL AND reminders.type = 'NEARBY' "
            + "AND notes.deleted_at IS NULL ORDER BY reminders.id")
    List<Reminder> getWaitingNearby();

    // Each of these has a watched place of its own.
    @Query("SELECT COUNT(*) FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE reminders.fired_at IS NULL AND reminders.type = 'LOCATION' "
            + "AND notes.deleted_at IS NULL")
    int countWaitingLocation();

    @Query("SELECT reminders.* FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE notes.deleted_at IS NULL ORDER BY reminders.id")
    List<Reminder> getAllForActiveNotes();

    @Nullable
    @Query("SELECT * FROM reminders WHERE id = :id")
    Reminder getById(long id);

    @Query("SELECT * FROM reminders WHERE note_id = :noteId ORDER BY id")
    List<Reminder> getForNote(long noteId);

    @Query("SELECT reminders.* FROM reminders "
            + "INNER JOIN notes ON notes.id = reminders.note_id "
            + "WHERE notes.folder_id = :folderId ORDER BY reminders.id")
    List<Reminder> getForFolder(long folderId);

    // Named places where location reminders were set, fired or not, one row per place, the most
    // recently used first. Unnamed ones are left out: a bare pin means nothing in a list.
    @Query("SELECT place_name AS name, latitude, longitude, MAX(id) AS last_reminder_id "
            + "FROM reminders WHERE type = 'LOCATION' AND TRIM(IFNULL(place_name, '')) != '' "
            + "GROUP BY latitude, longitude ORDER BY last_reminder_id DESC LIMIT :limit")
    List<RecentPlace> getRecentPlaces(int limit);

    @Insert
    long insert(Reminder reminder);

    @Update
    void update(Reminder reminder);

    @Query("UPDATE reminders SET fired_at = :firedAt WHERE id = :id")
    void markFired(long id, long firedAt);

    // Moves a repeating reminder to history and stores its next occurrence in one step, so the
    // series can't be cut short by the app being killed in between. Returns the new row's id.
    @Transaction
    default long markFiredAndInsertNext(long firedId, long firedAt, Reminder next) {
        markFired(firedId, firedAt);
        return insert(next);
    }

    @Query("DELETE FROM reminders WHERE id = :id")
    void deleteById(long id);

    @Query("DELETE FROM reminders WHERE fired_at IS NOT NULL")
    void deleteHistory();
}
