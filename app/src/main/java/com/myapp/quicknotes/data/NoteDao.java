package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

@Dao
public interface NoteDao {
    @Query("SELECT * FROM notes WHERE folder_id = :folderId AND deleted_at IS NULL "
            + "ORDER BY pinned DESC, updated_at DESC")
    LiveData<List<Note>> observeInFolder(long folderId);

    @Query("SELECT * FROM notes WHERE deleted_at IS NOT NULL ORDER BY deleted_at DESC")
    LiveData<List<Note>> observeTrash();

    @Query("SELECT COUNT(*) FROM notes WHERE deleted_at IS NOT NULL")
    LiveData<Integer> observeTrashCount();

    @Query("SELECT * FROM notes WHERE deleted_at IS NULL ORDER BY folder_id, id")
    List<Note> getAllActive();

    @Query("SELECT * FROM notes WHERE folder_id = :folderId AND deleted_at IS NULL")
    List<Note> getActiveInFolder(long folderId);

    @Nullable
    @Query("SELECT * FROM notes WHERE id = :id")
    Note getById(long id);

    @Insert
    long insert(Note note);

    @Update
    void update(Note note);

    @Query("UPDATE notes SET pinned = :pinned WHERE id = :id")
    void setPinned(long id, boolean pinned);

    @Query("UPDATE notes SET deleted_at = :deletedAt WHERE id = :id")
    void softDeleteById(long id, long deletedAt);

    @Query("UPDATE notes SET deleted_at = NULL WHERE id = :id")
    void restoreById(long id);

    @Query("UPDATE notes SET folder_id = :targetFolderId WHERE folder_id = :sourceFolderId")
    void moveAllNotes(long sourceFolderId, long targetFolderId);

    @Query("UPDATE notes SET folder_id = :targetFolderId, deleted_at = :deletedAt "
            + "WHERE folder_id = :sourceFolderId AND deleted_at IS NULL")
    void trashAndMoveActiveNotes(long sourceFolderId, long targetFolderId, long deletedAt);

    @Query("DELETE FROM notes WHERE deleted_at IS NOT NULL AND deleted_at < :cutoffMillis")
    void purgeDeletedBefore(long cutoffMillis);

    @Query("DELETE FROM notes WHERE deleted_at IS NOT NULL")
    void purgeAllDeleted();

    @Query("DELETE FROM notes WHERE id = :id")
    void deleteById(long id);
}
