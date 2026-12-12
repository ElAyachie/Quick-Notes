package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.reminders.NearbyWatcher;
import com.myapp.quicknotes.reminders.ReminderScheduler;
import com.myapp.quicknotes.search.SearchRepository;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public class NoteRepository {
    public static final long TRASH_RETENTION_MILLIS = TimeUnit.DAYS.toMillis(30);

    private final NoteDao noteDao;
    private final ReminderDao reminderDao;
    private final ReminderScheduler scheduler;
    private final NearbyWatcher nearbyWatcher;
    private final SearchRepository search;
    private final AppExecutors executors;
    @Nullable
    private final Runnable onWidgetsChanged;

    public NoteRepository(NoteDao noteDao, ReminderDao reminderDao, ReminderScheduler scheduler,
                          NearbyWatcher nearbyWatcher, SearchRepository search,
                          AppExecutors executors) {
        this(noteDao, reminderDao, scheduler, nearbyWatcher, search, executors, null);
    }

    public NoteRepository(NoteDao noteDao, ReminderDao reminderDao, ReminderScheduler scheduler,
                          NearbyWatcher nearbyWatcher, SearchRepository search,
                          AppExecutors executors, @Nullable Runnable onWidgetsChanged) {
        this.noteDao = noteDao;
        this.reminderDao = reminderDao;
        this.scheduler = scheduler;
        this.nearbyWatcher = nearbyWatcher;
        this.search = search;
        this.executors = executors;
        this.onWidgetsChanged = onWidgetsChanged;
    }

    public LiveData<List<Note>> observeNotesInFolder(long folderId) {
        return noteDao.observeInFolder(folderId);
    }

    public LiveData<List<Note>> observeTrash() {
        return noteDao.observeTrash();
    }

    public LiveData<Integer> observeTrashCount() {
        return noteDao.observeTrashCount();
    }

    // Reports null when the note no longer exists.
    public void loadNote(long noteId, Consumer<Note> onLoaded) {
        executors.io().execute(() -> {
            Note note = noteDao.getById(noteId);
            executors.runOnMain(() -> onLoaded.accept(note));
        });
    }

    // Inserts a new note or updates an existing one, and reports the note as stored.
    public void saveNote(Note note, Consumer<Note> onSaved) {
        executors.io().execute(() -> {
            Note saved;
            if (note.isNew()) {
                saved = note.withId(noteDao.insert(note));
            } else {
                noteDao.update(note);
                saved = note;
            }
            search.indexNote(saved);
            notifyWidgets();
            executors.runOnMain(() -> onSaved.accept(saved));
        });
    }

    public void setPinned(long noteId, boolean pinned) {
        executors.io().execute(() -> noteDao.setPinned(noteId, pinned));
    }

    // Moves a note to the 30-day Trash and suspends any waiting reminders until restored.
    public void deleteNote(long noteId) {
        trashNote(noteId);
    }

    public void trashNote(long noteId) {
        executors.io().execute(() -> {
            boolean hadNearby = false;
            for (Reminder reminder : reminderDao.getForNote(noteId)) {
                scheduler.cancel(reminder);
                if (reminder.getType() == ReminderType.NEARBY && !reminder.hasFired()) {
                    hadNearby = true;
                }
            }
            noteDao.softDeleteById(noteId, System.currentTimeMillis());
            if (hadNearby) {
                nearbyWatcher.requestRefresh(null, false);
            }
            notifyWidgets();
        });
    }

    // Restores a note from Trash, re-indexes it for search, and reschedules its waiting reminders.
    public void restoreNote(long noteId) {
        executors.io().execute(() -> {
            noteDao.restoreById(noteId);
            Note restored = noteDao.getById(noteId);
            if (restored != null) {
                search.indexNote(restored);
            }
            boolean hasNearby = false;
            for (Reminder reminder : reminderDao.getForNote(noteId)) {
                if (!reminder.hasFired()) {
                    scheduler.schedule(reminder);
                    if (reminder.getType() == ReminderType.NEARBY) {
                        hasNearby = true;
                    }
                }
            }
            if (hasNearby) {
                nearbyWatcher.requestRefresh(null, false);
            }
            notifyWidgets();
        });
    }

    public void deleteNotePermanently(long noteId) {
        executors.io().execute(() -> {
            for (Reminder reminder : reminderDao.getForNote(noteId)) {
                scheduler.cancel(reminder);
            }
            noteDao.deleteById(noteId);
            notifyWidgets();
        });
    }

    public void emptyTrash() {
        executors.io().execute(noteDao::purgeAllDeleted);
    }

    @WorkerThread
    public void purgeExpiredTrash() {
        noteDao.purgeDeletedBefore(System.currentTimeMillis() - TRASH_RETENTION_MILLIS);
    }

    private void notifyWidgets() {
        if (onWidgetsChanged != null) {
            onWidgetsChanged.run();
        }
    }
}
