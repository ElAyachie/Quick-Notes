package com.myapp.quicknotes.data;

import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.reminders.NearbyWatcher;
import com.myapp.quicknotes.reminders.ReminderScheduler;
import com.myapp.quicknotes.search.SearchRepository;

import java.util.List;
import java.util.function.Consumer;

public class NoteRepository {
    private final NoteDao noteDao;
    private final ReminderDao reminderDao;
    private final ReminderScheduler scheduler;
    private final NearbyWatcher nearbyWatcher;
    private final SearchRepository search;
    private final AppExecutors executors;

    public NoteRepository(NoteDao noteDao, ReminderDao reminderDao, ReminderScheduler scheduler,
                          NearbyWatcher nearbyWatcher, SearchRepository search,
                          AppExecutors executors) {
        this.noteDao = noteDao;
        this.reminderDao = reminderDao;
        this.scheduler = scheduler;
        this.nearbyWatcher = nearbyWatcher;
        this.search = search;
        this.executors = executors;
    }

    public LiveData<List<Note>> observeNotesInFolder(long folderId) {
        return noteDao.observeInFolder(folderId);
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
            executors.runOnMain(() -> onSaved.accept(saved));
        });
    }

    public void deleteNote(long noteId) {
        executors.io().execute(() -> {
            boolean hadNearby = false;
            for (Reminder reminder : reminderDao.getForNote(noteId)) {
                scheduler.cancel(reminder);
                if (reminder.getType() == ReminderType.NEARBY && !reminder.hasFired()) {
                    hadNearby = true;
                }
            }
            noteDao.deleteById(noteId);
            if (hadNearby) {
                nearbyWatcher.requestRefresh(null, false);
            }
        });
    }
}
