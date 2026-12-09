package com.myapp.quicknotes.ui.home;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.FolderRepository;
import com.myapp.quicknotes.data.FolderWithNoteCount;
import com.myapp.quicknotes.data.NoteRepository;

import java.util.List;
import java.util.function.Consumer;

public class FoldersViewModel extends AndroidViewModel {
    private final FolderRepository folders;
    private final NoteRepository notes;

    public FoldersViewModel(@NonNull Application application) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        folders = container.folderRepository();
        notes = container.noteRepository();
    }

    public LiveData<List<FolderWithNoteCount>> getFolders() {
        return folders.observeFoldersWithNoteCounts();
    }

    public LiveData<Integer> getTrashCount() {
        return notes.observeTrashCount();
    }

    public void createFolder(String name, Consumer<Boolean> onResult) {
        folders.createFolder(name, onResult);
    }

    public void renameFolder(Folder folder, String newName, Consumer<Boolean> onResult) {
        folders.renameFolder(folder, newName, onResult);
    }

    public void deleteFolderMovingNotes(Folder folder) {
        folders.deleteFolderMovingNotes(folder);
    }

    public void deleteFolderTrashingNotes(Folder folder) {
        folders.deleteFolder(folder);
    }
}
