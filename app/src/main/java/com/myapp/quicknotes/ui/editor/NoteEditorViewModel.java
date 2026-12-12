package com.myapp.quicknotes.ui.editor;

import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.NoteRepository;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderRepository;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.reminders.ReminderNotifier;
import com.myapp.quicknotes.reminders.ReminderScheduler;
import com.myapp.quicknotes.search.SearchRepository;

import java.util.Collections;
import java.util.List;

public class NoteEditorViewModel extends AndroidViewModel {
    // Navigation arguments; the names match nav_graph.xml. A note id of 0 means a new note.
    public static final String ARG_NOTE_ID = "noteId";
    public static final String ARG_FOLDER_ID = "folderId";
    public static final String ARG_INITIAL_TITLE = "initialTitle";
    public static final String ARG_INITIAL_CONTENT = "initialContent";
    public static final String ARG_SHARED_LAT = "sharedLatitude";
    public static final String ARG_SHARED_LON = "sharedLongitude";
    public static final String ARG_SHARED_PLACE_NAME = "sharedPlaceName";
    // Editor state that has to survive the app being killed in the background.
    private static final String STATE_SELECTED_FOLDER_ID = "selectedFolderId";
    private static final String STATE_FORM_FILLED = "formFilled";
    private static final String STATE_PENDING_REMINDER_TYPE = "pendingReminderType";
    private static final String STATE_CHECKLIST_MODE = "checklistMode";
    private static final int MAX_RELATED_NOTES = 4;

    private final NoteRepository notes;
    private final ReminderRepository reminders;
    private final SearchRepository search;
    private final ReminderScheduler scheduler;
    private final ReminderNotifier notifier;
    private final SavedStateHandle state;
    private final LiveData<List<Folder>> folders;
    // The note as it is stored. For a new note, an empty note that has not been saved yet.
    private final MutableLiveData<Note> note = new MutableLiveData<>();
    private final MutableLiveData<Boolean> noteMissing = new MutableLiveData<>(false);
    private final LiveData<List<Reminder>> activeReminders;
    private final MutableLiveData<List<SearchRepository.RelatedNote>> relatedNotes =
            new MutableLiveData<>(Collections.emptyList());

    public NoteEditorViewModel(@NonNull Application application, @NonNull SavedStateHandle state) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        this.notes = container.noteRepository();
        this.reminders = container.reminderRepository();
        this.search = container.searchRepository();
        this.scheduler = container.reminderScheduler();
        this.notifier = container.reminderNotifier();
        this.folders = container.folderRepository().observeFolders();
        this.state = state;

        this.activeReminders = Transformations.switchMap(note, current -> {
            if (current == null || current.isNew()) {
                return new MutableLiveData<>(Collections.emptyList());
            }
            return reminders.observeUpcomingForNote(current.getId());
        });

        long noteId = longState(ARG_NOTE_ID, 0);
        if (noteId == 0) {
            long folderId = longState(ARG_FOLDER_ID, Folder.DEFAULT_ID);
            if (!state.contains(STATE_SELECTED_FOLDER_ID)) {
                state.set(STATE_SELECTED_FOLDER_ID, folderId);
            }
            note.setValue(Note.blank(folderId));
        } else {
            notes.loadNote(noteId, loaded -> {
                if (loaded == null) {
                    noteMissing.setValue(true);
                    return;
                }
                if (!isFormFilled()) {
                    state.set(STATE_SELECTED_FOLDER_ID, loaded.getFolderId());
                }
                note.setValue(loaded);
                refreshRelatedNotes(loaded.getId());
            });
        }
    }

    public static Bundle args(long noteId, long folderId) {
        Bundle args = new Bundle();
        args.putLong(ARG_NOTE_ID, noteId);
        args.putLong(ARG_FOLDER_ID, folderId);
        return args;
    }

    public static Bundle argsForShared(String title, String content,
                                       @Nullable Double latitude, @Nullable Double longitude,
                                       @Nullable String placeName) {
        Bundle args = args(0, Folder.DEFAULT_ID);
        args.putString(ARG_INITIAL_TITLE, title);
        args.putString(ARG_INITIAL_CONTENT, content);
        if (latitude != null && longitude != null) {
            args.putDouble(ARG_SHARED_LAT, latitude);
            args.putDouble(ARG_SHARED_LON, longitude);
        }
        if (placeName != null) {
            args.putString(ARG_SHARED_PLACE_NAME, placeName);
        }
        return args;
    }

    public LiveData<Note> getNote() {
        return note;
    }

    public LiveData<List<Reminder>> getActiveReminders() {
        return activeReminders;
    }

    public LiveData<List<SearchRepository.RelatedNote>> getRelatedNotes() {
        return relatedNotes;
    }

    // True when the editor was opened on a note that has since been deleted.
    public LiveData<Boolean> isNoteMissing() {
        return noteMissing;
    }

    public LiveData<List<Folder>> getFolders() {
        return folders;
    }

    public boolean isNewNote() {
        Note current = note.getValue();
        return current == null || current.isNew();
    }

    public long getSelectedFolderId() {
        return longState(STATE_SELECTED_FOLDER_ID, Folder.DEFAULT_ID);
    }

    public void setSelectedFolderId(long folderId) {
        state.set(STATE_SELECTED_FOLDER_ID, folderId);
    }

    @Nullable
    public String getInitialTitle() {
        return state.get(ARG_INITIAL_TITLE);
    }

    @Nullable
    public String getInitialContent() {
        return state.get(ARG_INITIAL_CONTENT);
    }

    public boolean hasSharedLocation() {
        return state.contains(ARG_SHARED_LAT) && state.contains(ARG_SHARED_LON);
    }

    @Nullable
    public Double getSharedLatitude() {
        return state.get(ARG_SHARED_LAT);
    }

    @Nullable
    public Double getSharedLongitude() {
        return state.get(ARG_SHARED_LON);
    }

    @Nullable
    public String getSharedPlaceName() {
        return state.get(ARG_SHARED_PLACE_NAME);
    }

    public void clearSharedLocation() {
        state.remove(ARG_SHARED_LAT);
        state.remove(ARG_SHARED_LON);
        state.remove(ARG_SHARED_PLACE_NAME);
    }

    public boolean isChecklistMode() {
        return Boolean.TRUE.equals(state.get(STATE_CHECKLIST_MODE));
    }

    public void setChecklistMode(boolean enabled) {
        state.set(STATE_CHECKLIST_MODE, enabled);
    }

    // The form is filled from the stored note only once; after that the text fields hold what the
    // user typed, and refilling them (after a rotation, say) would throw that away.
    public boolean isFormFilled() {
        return Boolean.TRUE.equals(state.get(STATE_FORM_FILLED));
    }

    public void markFormFilled() {
        state.set(STATE_FORM_FILLED, true);
    }

    public boolean hasUnsavedChanges(String title, String content) {
        Note stored = note.getValue();
        return stored != null
                && (!stored.getTitle().equals(title)
                || !stored.getContent().equals(content)
                || stored.getFolderId() != getSelectedFolderId());
    }

    public void save(String title, String content, Runnable onSaved) {
        Note stored = note.getValue();
        if (stored == null) {
            return;
        }
        notes.saveNote(stored.edited(title, content, getSelectedFolderId()), saved -> {
            // A new note has an id now; remember it so a restored editor reopens this note.
            state.set(ARG_NOTE_ID, saved.getId());
            note.setValue(saved);
            refreshRelatedNotes(saved.getId());
            onSaved.run();
        });
    }

    public void delete() {
        Note stored = note.getValue();
        if (stored != null && !stored.isNew()) {
            notes.deleteNote(stored.getId());
        }
    }

    // Only a saved note can have a reminder, because the reminder refers to the note by id.
    public void addTimeReminder(long triggerAt, Repeat repeat, int repeatDays) {
        Note stored = note.getValue();
        if (stored != null && !stored.isNew()) {
            reminders.addTimeReminder(stored.getId(), triggerAt, repeat, repeatDays);
        }
    }

    public void addNearbyReminder(List<String> kinds) {
        addNearbyReminder(kinds, TimeWindow.NONE);
    }

    public void addNearbyReminder(List<String> kinds, TimeWindow window) {
        Note stored = note.getValue();
        if (stored != null && !stored.isNew()) {
            reminders.addNearbyReminder(stored.getId(), kinds, window);
        }
    }

    public void rescheduleReminder(Reminder reminder, long triggerAt, Repeat repeat,
                                   int repeatDays) {
        reminders.updateReminder(reminder.rescheduled(triggerAt, repeat, repeatDays));
    }

    public void changeKinds(Reminder reminder, List<String> kinds, TimeWindow window) {
        reminders.updateReminder(reminder.withKinds(kinds, window));
    }

    public void markNearbyDone(Reminder reminder) {
        reminders.markNearbyDoneLater(reminder.getId());
    }

    public void deleteReminder(Reminder reminder) {
        reminders.deleteReminder(reminder);
    }

    // Setting a reminder can take several steps (saving the note, permission prompts). This is
    // the kind of reminder those steps are leading up to.
    public ReminderType getPendingReminderType() {
        ReminderType type = state.get(STATE_PENDING_REMINDER_TYPE);
        return type != null ? type : ReminderType.TIME;
    }

    public void setPendingReminderType(ReminderType type) {
        state.set(STATE_PENDING_REMINDER_TYPE, type);
    }

    public long getNoteId() {
        Note stored = note.getValue();
        return stored != null ? stored.getId() : 0;
    }

    public boolean canShowNotifications() {
        return notifier.canNotify();
    }

    public boolean canScheduleExactAlarms() {
        return scheduler.canScheduleExactAlarms();
    }

    private void refreshRelatedNotes(long noteId) {
        if (noteId <= 0) {
            relatedNotes.setValue(Collections.emptyList());
            return;
        }
        search.findRelatedNotes(noteId, MAX_RELATED_NOTES, relatedNotes::setValue);
    }

    private long longState(String key, long fallback) {
        Long value = state.get(key);
        return value != null ? value : fallback;
    }
}
