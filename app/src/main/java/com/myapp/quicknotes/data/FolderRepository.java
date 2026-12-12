package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.reminders.NearbyWatcher;
import com.myapp.quicknotes.reminders.ReminderScheduler;

import java.util.List;
import java.util.function.Consumer;

public class FolderRepository {
    private final FolderDao folderDao;
    private final NoteDao noteDao;
    private final ReminderDao reminderDao;
    private final ReminderScheduler scheduler;
    private final NearbyWatcher nearbyWatcher;
    private final AppExecutors executors;
    @Nullable
    private final Runnable onWidgetsChanged;

    public FolderRepository(FolderDao folderDao, NoteDao noteDao, ReminderDao reminderDao,
                            ReminderScheduler scheduler, NearbyWatcher nearbyWatcher,
                            AppExecutors executors, @Nullable Runnable onWidgetsChanged) {
        this.folderDao = folderDao;
        this.noteDao = noteDao;
        this.reminderDao = reminderDao;
        this.scheduler = scheduler;
        this.nearbyWatcher = nearbyWatcher;
        this.executors = executors;
        this.onWidgetsChanged = onWidgetsChanged;
    }

    public LiveData<List<Folder>> observeFolders() {
        return folderDao.observeAll();
    }

    public LiveData<List<FolderWithNoteCount>> observeFoldersWithNoteCounts() {
        return folderDao.observeAllWithNoteCounts();
    }

    // Reports false, without creating anything, when a folder with this name already exists.
    public void createFolder(String name, Consumer<Boolean> onResult) {
        executors.io().execute(() -> {
            boolean available = folderDao.countByName(name) == 0;
            if (available) {
                folderDao.insert(new Folder(name));
            }
            executors.runOnMain(() -> onResult.accept(available));
        });
    }

    // Renames a non-default folder. Reports false when another folder already uses that name.
    public void renameFolder(Folder folder, String newName, Consumer<Boolean> onResult) {
        if (folder.isDefault()) {
            executors.runOnMain(() -> onResult.accept(false));
            return;
        }
        executors.io().execute(() -> {
            boolean available = folderDao.countByNameExcluding(newName, folder.getId()) == 0;
            if (available) {
                folderDao.rename(folder.getId(), newName);
            }
            executors.runOnMain(() -> onResult.accept(available));
        });
    }

    // Moves all notes (active and trashed) to Unclassified, then deletes the folder.
    public void deleteFolderMovingNotes(Folder folder) {
        if (folder.isDefault()) {
            return;
        }
        executors.io().execute(() -> {
            noteDao.moveAllNotes(folder.getId(), Folder.DEFAULT_ID);
            folderDao.deleteById(folder.getId());
        });
    }

    // Moves active notes to the 30-day Trash (re-homed to Unclassified so they survive the
    // folder's deletion), cancels their reminders, and deletes the folder.
    public void deleteFolder(Folder folder) {
        if (folder.isDefault()) {
            return;
        }
        executors.io().execute(() -> {
            boolean hadNearby = false;
            for (Reminder reminder : reminderDao.getForFolder(folder.getId())) {
                scheduler.cancel(reminder);
                if (reminder.getType() == ReminderType.NEARBY && !reminder.hasFired()) {
                    hadNearby = true;
                }
            }
            long now = System.currentTimeMillis();
            noteDao.trashAndMoveActiveNotes(folder.getId(), Folder.DEFAULT_ID, now);
            noteDao.moveAllNotes(folder.getId(), Folder.DEFAULT_ID);
            folderDao.deleteById(folder.getId());
            if (hadNearby) {
                nearbyWatcher.requestRefresh(null, false);
            }
            if (onWidgetsChanged != null) {
                onWidgetsChanged.run();
            }
        });
    }
}
