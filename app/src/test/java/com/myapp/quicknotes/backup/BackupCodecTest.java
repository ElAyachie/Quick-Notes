package com.myapp.quicknotes.backup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.PlaceTrigger;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.SavedPlace;
import com.myapp.quicknotes.data.TimeWindow;

import org.json.JSONException;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public class BackupCodecTest {
    @Test
    public void jsonRoundTripPreservesFoldersNotesPlacesAndRemindersWithWindows() throws Exception {
        List<Folder> folders = Arrays.asList(
                new Folder(1, "Unclassified"),
                new Folder(2, "Errands"));
        List<Note> notes = Arrays.asList(
                new Note(10, 1, "Shopping", "- [ ] Milk\n- [x] Bread", 1000, 2000, true, null),
                new Note(11, 2, "Pharmacy", "Pick up prescription", 3000, 4000, false, null));
        List<SavedPlace> places = Collections.singletonList(
                new SavedPlace(1, "Home", 42.35, -71.08, true));
        List<Reminder> reminders = Arrays.asList(
                Reminder.atTime(10, 50000L, Repeat.WEEKLY, DaysOfWeek.NONE),
                Reminder.atPlace(10, 42.35, -71.08, 200f, "Home", PlaceTrigger.ARRIVING,
                        Repeat.EVERY_ARRIVAL, new TimeWindow(18 * 60, null, TimeWindow.WEEKDAYS)),
                Reminder.nearAny(11, Arrays.asList("pharmacy", "drugstore"),
                        new TimeWindow(9 * 60, 17 * 60, TimeWindow.WEEKDAYS)));

        BackupCodec.Snapshot original = new BackupCodec.Snapshot(
                BackupCodec.FORMAT_VERSION, 99999L, folders, notes, places, reminders);
        String encoded = BackupCodec.encodeJson(original);
        BackupCodec.Snapshot decoded = BackupCodec.decodeJson(encoded);

        assertEquals(2, decoded.folders.size());
        assertEquals("Errands", decoded.folders.get(1).getName());
        assertEquals(2, decoded.notes.size());
        assertTrue(decoded.notes.get(0).isPinned());
        assertFalse(decoded.notes.get(1).isPinned());
        assertEquals("- [ ] Milk\n- [x] Bread", decoded.notes.get(0).getContent());
        assertEquals(1, decoded.savedPlaces.size());
        assertTrue(decoded.savedPlaces.get(0).isMuteNearby());
        assertEquals(3, decoded.reminders.size());
        Reminder loc = decoded.reminders.get(1);
        assertEquals(ReminderType.LOCATION, loc.getType());
        assertEquals(Integer.valueOf(18 * 60), loc.getWindowStartMin());
        assertEquals(TimeWindow.WEEKDAYS, loc.getWindowDays());
        Reminder nearby = decoded.reminders.get(2);
        assertEquals(ReminderType.NEARBY, nearby.getType());
        assertEquals(Arrays.asList("pharmacy", "drugstore"), nearby.getKinds());
        assertEquals(Integer.valueOf(17 * 60), nearby.getWindowEndMin());
    }

    @Test(expected = JSONException.class)
    public void rejectsNonQuickNotesJson() throws Exception {
        BackupCodec.decodeJson("{\"hello\":\"world\"}");
    }

    @Test
    public void markdownZipWritesFolderHierarchyAndDisambiguatesDuplicates() throws Exception {
        List<Folder> folders = Arrays.asList(
                new Folder(1, "Unclassified"),
                new Folder(2, "Work / Ideas"));
        List<Note> notes = Arrays.asList(
                new Note(1, 2, "Meeting: Q4", "Line 1", 0, 0, false, null),
                new Note(2, 2, "Meeting: Q4", "Line 2", 0, 0, false, null),
                new Note(3, 1, "List", "- [ ] Eggs", 0, 0, false, null));

        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int count = BackupCodec.writeMarkdownZip(folders, notes, bytes);
        assertEquals(3, count);

        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                ByteArrayOutputStream content = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int n;
                while ((n = zip.read(buf)) != -1) {
                    content.write(buf, 0, n);
                }
                entries.put(entry.getName(), content.toString(StandardCharsets.UTF_8.name()));
            }
        }

        assertEquals(3, entries.size());
        assertTrue(entries.containsKey("Work _ Ideas/Meeting_ Q4.md"));
        assertTrue(entries.containsKey("Work _ Ideas/Meeting_ Q4 (2).md"));
        assertTrue(entries.get("Unclassified/List.md").contains("- [ ] Eggs"));
    }
}
