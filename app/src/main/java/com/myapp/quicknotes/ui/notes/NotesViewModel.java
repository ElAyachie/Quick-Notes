package com.myapp.quicknotes.ui.notes;

import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MediatorLiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.NoteRepository;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.ui.settings.AppSettings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NotesViewModel extends AndroidViewModel {
    // Navigation arguments; the names match nav_graph.xml.
    private static final String ARG_FOLDER_ID = "folderId";
    private static final String ARG_FOLDER_NAME = "folderName";

    private final NoteRepository notes;
    private final long folderId;
    private final MutableLiveData<AppSettings.NoteSort> sortOrder = new MutableLiveData<>();
    private final MediatorLiveData<List<Note>> sortedNotes = new MediatorLiveData<>();
    private final LiveData<Map<Long, List<Reminder>>> remindersByNote;
    private List<Note> rawNotes = new ArrayList<>();

    public NotesViewModel(@NonNull Application application, @NonNull SavedStateHandle state) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        notes = container.noteRepository();
        Long folderIdArg = state.get(ARG_FOLDER_ID);
        folderId = folderIdArg != null ? folderIdArg : 0;
        sortOrder.setValue(AppSettings.noteSort(application));

        LiveData<List<Note>> source = notes.observeNotesInFolder(folderId);
        sortedNotes.addSource(source, list -> {
            rawNotes = list != null ? list : new ArrayList<>();
            publishSorted();
        });
        sortedNotes.addSource(sortOrder, order -> publishSorted());

        remindersByNote = Transformations.map(
                container.reminderRepository().observeUpcomingInFolder(folderId),
                reminders -> {
                    Map<Long, List<Reminder>> map = new HashMap<>();
                    for (Reminder reminder : reminders) {
                        map.computeIfAbsent(reminder.getNoteId(), id -> new ArrayList<>())
                                .add(reminder);
                    }
                    return map;
                });
    }

    public static Bundle args(long folderId, String folderName) {
        Bundle args = new Bundle();
        args.putLong(ARG_FOLDER_ID, folderId);
        args.putString(ARG_FOLDER_NAME, folderName);
        return args;
    }

    public long getFolderId() {
        return folderId;
    }

    public LiveData<List<Note>> getNotes() {
        return sortedNotes;
    }

    public LiveData<Map<Long, List<Reminder>>> getRemindersByNote() {
        return remindersByNote;
    }

    public AppSettings.NoteSort getSortOrder() {
        AppSettings.NoteSort value = sortOrder.getValue();
        return value != null ? value : AppSettings.NoteSort.UPDATED;
    }

    public void setSortOrder(AppSettings.NoteSort order) {
        AppSettings.setNoteSort(getApplication(), order);
        sortOrder.setValue(order);
    }

    public void setPinned(Note note, boolean pinned) {
        notes.setPinned(note.getId(), pinned);
    }

    public void deleteNote(Note note) {
        notes.trashNote(note.getId());
    }

    public void restoreNote(Note note) {
        notes.restoreNote(note.getId());
    }

    // Pinned notes always come first; within each group, apply the user's chosen sort order.
    public static List<Note> sort(List<Note> list, AppSettings.NoteSort order) {
        List<Note> copy = new ArrayList<>(list);
        Comparator<Note> comparator = (a, b) -> {
            if (a.isPinned() != b.isPinned()) {
                return a.isPinned() ? -1 : 1;
            }
            switch (order) {
                case TITLE:
                    int cmp = a.getTitle().compareToIgnoreCase(b.getTitle());
                    return cmp != 0 ? cmp : Long.compare(b.getUpdatedAt(), a.getUpdatedAt());
                case CREATED:
                    return Long.compare(b.getCreatedAt(), a.getCreatedAt());
                default:
                    return Long.compare(b.getUpdatedAt(), a.getUpdatedAt());
            }
        };
        copy.sort(comparator);
        return copy;
    }

    private void publishSorted() {
        sortedNotes.setValue(sort(rawNotes, getSortOrder()));
    }
}
