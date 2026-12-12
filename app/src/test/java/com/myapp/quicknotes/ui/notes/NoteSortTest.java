package com.myapp.quicknotes.ui.notes;

import static org.junit.Assert.assertEquals;

import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.ui.settings.AppSettings;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class NoteSortTest {
    @Test
    public void pinnedNotesAlwaysComeFirstAcrossAllSortOrders() {
        Note zebraPinned = new Note(1, 1, "Zebra", "", 100, 100, true, null);
        Note alpha = new Note(2, 1, "Alpha", "", 300, 200, false, null);
        Note middle = new Note(3, 1, "Middle", "", 200, 500, false, null);
        List<Note> input = Arrays.asList(alpha, middle, zebraPinned);

        List<Note> byUpdated = NotesViewModel.sort(input, AppSettings.NoteSort.UPDATED);
        assertEquals("Zebra", byUpdated.get(0).getTitle());
        assertEquals("Middle", byUpdated.get(1).getTitle());
        assertEquals("Alpha", byUpdated.get(2).getTitle());

        List<Note> byTitle = NotesViewModel.sort(input, AppSettings.NoteSort.TITLE);
        assertEquals("Zebra", byTitle.get(0).getTitle());
        assertEquals("Alpha", byTitle.get(1).getTitle());
        assertEquals("Middle", byTitle.get(2).getTitle());

        List<Note> byCreated = NotesViewModel.sort(input, AppSettings.NoteSort.CREATED);
        assertEquals("Zebra", byCreated.get(0).getTitle());
        assertEquals("Alpha", byCreated.get(1).getTitle());
        assertEquals("Middle", byCreated.get(2).getTitle());
    }
}
