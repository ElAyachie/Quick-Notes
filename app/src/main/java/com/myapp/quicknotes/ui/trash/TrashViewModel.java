package com.myapp.quicknotes.ui.trash;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.NoteRepository;

import java.util.List;

public class TrashViewModel extends AndroidViewModel {
    private final NoteRepository notes;
    private final LiveData<List<Note>> trashedNotes;

    public TrashViewModel(@NonNull Application application) {
        super(application);
        notes = QuickNotesApp.container(application).noteRepository();
        trashedNotes = notes.observeTrash();
    }

    public LiveData<List<Note>> getTrashedNotes() {
        return trashedNotes;
    }

    public void restore(Note note) {
        notes.restoreNote(note.getId());
    }

    public void deletePermanently(Note note) {
        notes.deleteNotePermanently(note.getId());
    }

    public void emptyTrash() {
        notes.emptyTrash();
    }
}
