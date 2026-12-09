package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface FolderDao {
    // Oldest first, which keeps the default folder at the top.
    @Query("SELECT * FROM folders ORDER BY id")
    LiveData<List<Folder>> observeAll();

    @Query("SELECT * FROM folders ORDER BY id")
    List<Folder> getAll();

    @Nullable
    @Query("SELECT * FROM folders WHERE name = :name LIMIT 1")
    Folder getByName(String name);

    @Query("SELECT folders.*, COUNT(notes.id) AS note_count FROM folders "
            + "LEFT JOIN notes ON notes.folder_id = folders.id AND notes.deleted_at IS NULL "
            + "GROUP BY folders.id ORDER BY folders.id")
    LiveData<List<FolderWithNoteCount>> observeAllWithNoteCounts();

    @Query("SELECT COUNT(*) FROM folders WHERE name = :name")
    int countByName(String name);

    @Query("SELECT COUNT(*) FROM folders WHERE name = :name AND id != :excludeId")
    int countByNameExcluding(String name, long excludeId);

    @Query("UPDATE folders SET name = :name WHERE id = :id")
    void rename(long id, String name);

    @Insert
    long insert(Folder folder);

    @Query("DELETE FROM folders WHERE id = :id")
    void deleteById(long id);
}
