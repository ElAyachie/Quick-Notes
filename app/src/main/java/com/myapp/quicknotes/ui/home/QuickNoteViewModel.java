package com.myapp.quicknotes.ui.home;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.NoteRepository;
import com.myapp.quicknotes.data.ReminderRepository;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.reminders.ReminderNotifier;

import java.util.List;
import java.util.function.Consumer;

// Holds the "Make Note" tab's state, including draft persistence across tab switches and app
// restarts, and optional Time or Nearby reminders queued to be attached on save.
public class QuickNoteViewModel extends AndroidViewModel {
    private static final String DRAFT_PREFS = "quick_note_draft";
    private static final String KEY_TITLE = "title";
    private static final String KEY_CONTENT = "content";
    private static final String KEY_FOLDER_ID = "folder_id";

    public static final class PendingTime {
        public final long triggerAt;
        public final Repeat repeat;
        public final int repeatDays;

        public PendingTime(long triggerAt, Repeat repeat, int repeatDays) {
            this.triggerAt = triggerAt;
            this.repeat = repeat;
            this.repeatDays = repeatDays;
        }
    }

    public static final class PendingNearby {
        public final List<String> kinds;
        public final TimeWindow window;

        public PendingNearby(List<String> kinds, TimeWindow window) {
            this.kinds = kinds;
            this.window = window;
        }
    }

    private final NoteRepository notes;
    private final ReminderRepository reminders;
    private final ReminderNotifier notifier;
    private final SharedPreferences draftPrefs;
    private final LiveData<List<Folder>> folders;
    private long selectedFolderId;
    @Nullable
    private PendingTime pendingTime;
    @Nullable
    private PendingNearby pendingNearby;

    public QuickNoteViewModel(@NonNull Application application) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        notes = container.noteRepository();
        reminders = container.reminderRepository();
        notifier = container.reminderNotifier();
        draftPrefs = application.getSharedPreferences(DRAFT_PREFS, Context.MODE_PRIVATE);
        folders = container.folderRepository().observeFolders();
        selectedFolderId = draftPrefs.getLong(KEY_FOLDER_ID, Folder.DEFAULT_ID);
    }

    public LiveData<List<Folder>> getFolders() {
        return folders;
    }

    public long getSelectedFolderId() {
        return selectedFolderId;
    }

    public void setSelectedFolderId(long folderId) {
        selectedFolderId = folderId;
        draftPrefs.edit().putLong(KEY_FOLDER_ID, folderId).apply();
    }

    public String getDraftTitle() {
        return draftPrefs.getString(KEY_TITLE, "");
    }

    public String getDraftContent() {
        return draftPrefs.getString(KEY_CONTENT, "");
    }

    public void saveDraft(String title, String content) {
        draftPrefs.edit()
                .putString(KEY_TITLE, title)
                .putString(KEY_CONTENT, content)
                .putLong(KEY_FOLDER_ID, selectedFolderId)
                .apply();
    }

    public void clearDraft() {
        pendingTime = null;
        pendingNearby = null;
        draftPrefs.edit().remove(KEY_TITLE).remove(KEY_CONTENT).apply();
    }

    @Nullable
    public PendingTime getPendingTime() {
        return pendingTime;
    }

    public void setPendingTime(@Nullable PendingTime pendingTime) {
        this.pendingTime = pendingTime;
    }

    @Nullable
    public PendingNearby getPendingNearby() {
        return pendingNearby;
    }

    public void setPendingNearby(@Nullable PendingNearby pendingNearby) {
        this.pendingNearby = pendingNearby;
    }

    public boolean hasPendingReminder() {
        return pendingTime != null || pendingNearby != null;
    }

    public boolean canShowNotifications() {
        return notifier.canNotify();
    }

    public void saveNote(String title, String content, Consumer<Long> onSaved) {
        Note note = Note.blank(selectedFolderId).edited(title, content, selectedFolderId);
        PendingTime time = pendingTime;
        PendingNearby nearby = pendingNearby;
        notes.saveNote(note, saved -> {
            if (time != null) {
                reminders.addTimeReminder(saved.getId(), time.triggerAt, time.repeat,
                        time.repeatDays);
            }
            if (nearby != null) {
                reminders.addNearbyReminder(saved.getId(), nearby.kinds, nearby.window);
            }
            clearDraft();
            onSaved.accept(saved.getId());
        });
    }
}
