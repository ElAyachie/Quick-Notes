package com.myapp.quicknotes.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@RunWith(AndroidJUnit4.class)
public class AppDatabaseTest {
    private AppDatabase database;
    private FolderDao folders;
    private NoteDao notes;
    private ReminderDao reminders;

    @Before
    public void createDatabase() {
        database = AppDatabase.createInMemory(ApplicationProvider.getApplicationContext());
        folders = database.folderDao();
        notes = database.noteDao();
        reminders = database.reminderDao();
    }

    @After
    public void closeDatabase() {
        database.close();
    }

    @Test
    public void lookingATileUpAgainReplacesItsPlaces() {
        KindPlaceDao kindPlaces = database.kindPlaceDao();
        List<String> tile = Arrays.asList("846,-1422");
        List<String> pharmacy = Arrays.asList("pharmacy");
        kindPlaces.saveLookups(Arrays.asList(new KindLookup("846,-1422", "pharmacy", 1000)),
                Arrays.asList(place("n1", "pharmacy"), place("n2", "pharmacy")));
        kindPlaces.saveLookups(Arrays.asList(new KindLookup("846,-1422", "gift shop", 1000)),
                Arrays.asList(place("n3", "gift shop")));
        assertEquals(2, kindPlaces.getPlaces(tile, pharmacy).size());

        kindPlaces.saveLookups(Arrays.asList(new KindLookup("846,-1422", "pharmacy", 2000)),
                Arrays.asList(place("n2", "pharmacy")));

        assertEquals(1, kindPlaces.getPlaces(tile, pharmacy).size());
        assertEquals(1, kindPlaces.getPlaces(tile, Arrays.asList("gift shop")).size());
        assertEquals(2000, kindPlaces.getLookups(tile, pharmacy, 0).get(0).getLookedUpAt());
        // Too old to count as looked up.
        assertTrue(kindPlaces.getLookups(tile, pharmacy, 3000).isEmpty());
        // Kinds no reminder wants go, with their places.
        kindPlaces.deleteLookupsExcept(Arrays.asList("gift shop"), 0);
        assertTrue(kindPlaces.getPlaces(tile, pharmacy).isEmpty());
        assertEquals(1, kindPlaces.getPlacesByOsmId(Arrays.asList("n3")).size());
    }

    @Test
    public void deletingANearbyReminderDeletesWhatItDidNearPlaces() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Gift", "", Folder.DEFAULT_ID));
        long reminderId = reminders.insert(Reminder.nearAny(noteId, Arrays.asList("gift shop")));
        reminders.insert(Reminder.atPlace(noteId, 42.35, -71.08, 200, "Gym", Repeat.NONE));
        assertEquals(1, reminders.getWaitingNearby().size());
        assertEquals(1, reminders.countWaitingLocation());
        KindPlaceDao kindPlaces = database.kindPlaceDao();
        kindPlaces.insertAlerts(Arrays.asList(NearbyAlert.alerted(reminderId, "n1", 10),
                NearbyAlert.skipped(reminderId, "n2", 20)));
        assertEquals(2, kindPlaces.getAlerts(Arrays.asList(reminderId)).size());

        reminders.deleteById(reminderId);

        assertTrue(kindPlaces.getAlerts(Arrays.asList(reminderId)).isEmpty());
        assertTrue(reminders.getWaitingNearby().isEmpty());
    }

    private static KindPlace place(String osmId, String kind) {
        return new KindPlace(0, "846,-1422", kind, osmId, osmId, 42.34, -71.08, null);
    }

    @Test
    public void recentPlacesAreNamedPlacesOncePerSpotNewestFirst() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Errands", "", Folder.DEFAULT_ID));
        reminders.insert(Reminder.atPlace(noteId, 42.35, -71.08, 200, "Gym", Repeat.NONE));
        // A repeating reminder continues as new rows at the same spot.
        reminders.insert(Reminder.atPlace(noteId, 42.36, -71.06, 200, "Pharmacy", Repeat.NONE));
        reminders.insert(Reminder.atPlace(noteId, 42.36, -71.06, 200, "Pharmacy", Repeat.NONE));
        // A pin without a name, and a time reminder, aren't places to offer.
        reminders.insert(Reminder.atPlace(noteId, 42.37, -71.05, 200, null, Repeat.NONE));
        reminders.insert(Reminder.atPlace(noteId, 42.38, -71.04, 200, "  ", Repeat.NONE));
        reminders.insert(Reminder.atTime(noteId, 1000, Repeat.NONE));
        reminders.insert(Reminder.atPlace(noteId, 42.39, -71.03, 200, "Library", Repeat.NONE));

        List<RecentPlace> recent = reminders.getRecentPlaces(5);

        assertEquals(3, recent.size());
        assertEquals("Library", recent.get(0).getName());
        assertEquals("Pharmacy", recent.get(1).getName());
        assertEquals(42.36, recent.get(1).getLatitude(), 1e-9);
        assertEquals("Gym", recent.get(2).getName());
        assertEquals(2, reminders.getRecentPlaces(2).size());
    }

    @Test
    public void deletingANoteDeletesItsSearchPassages() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Vet", "Shots", Folder.DEFAULT_ID));
        SearchDao search = database.searchDao();
        search.insertChunks(Arrays.asList(
                new NoteChunk(0, noteId, 0, 5, "model", "hash", new byte[]{1, 2, 3, 4}),
                new NoteChunk(0, noteId, 6, 9, "model", "hash", new byte[]{5, 6, 7, 8})));
        assertEquals(1, search.getIndexedNotes().size());

        notes.deleteById(noteId);

        assertEquals(0, search.getAllChunks().size());
    }

    @Test
    public void replacingPassagesKeepsOnlyTheNewOnes() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Vet", "Shots", Folder.DEFAULT_ID));
        SearchDao search = database.searchDao();
        search.insertChunks(Arrays.asList(
                new NoteChunk(0, noteId, 0, 5, "old model", "old", new byte[]{1, 2, 3, 4})));

        search.replaceChunksOfNote(noteId, Arrays.asList(
                new NoteChunk(0, noteId, 0, 5, "new model", "new", new byte[]{5, 6, 7, 8})));

        List<IndexedNote> indexed = search.getIndexedNotes();
        assertEquals(1, search.getAllChunks().size());
        assertEquals("new model", indexed.get(0).getModelId());
        assertEquals("new", indexed.get(0).getSourceHash());
    }

    @Test
    public void fullTextSearchFollowsNoteChangesAndCarriesTheFolderName() {
        long folderId = folders.insert(new Folder("Health"));
        long noteId = notes.insert(Note.blank(folderId).edited("Dentist", "Café on the corner", folderId));
        SearchDao search = database.searchDao();

        // Prefixes match, and case and accents don't matter.
        assertEquals(1, search.findNotesMatching("DENT*").size());
        assertEquals(1, search.findNotesMatching("cafe").size());

        List<NoteWithFolder> found = search.getNotesWithFolder(Arrays.asList(noteId));
        assertEquals("Health", found.get(0).getFolderName());

        notes.deleteById(noteId);
        assertEquals(0, search.findNotesMatching("dent*").size());
    }

    @Test
    public void aNewLookupReplacesThePlacesFoundBefore() {
        PlaceDao places = database.placeDao();
        String key = PlaceLookup.keyOf(42.35, -71.07, 200);
        places.saveLookup(new PlaceLookup(key, 1), Arrays.asList(
                new NearbyPlace(0, key, "Old cafe", "café", 50)));

        places.saveLookup(new PlaceLookup(key, 2), Arrays.asList(
                new NearbyPlace(0, key, "Walgreens", "pharmacy", 80),
                new NearbyPlace(0, key, "Back Bay", "neighbourhood", 0)));

        List<NearbyPlace> found = places.getNearby(Arrays.asList(key));
        assertEquals(2, found.size());
        // Nearest first.
        assertEquals("Back Bay", found.get(0).getName());
    }

    @Test
    public void lookupsNoReminderUsesAreForgottenWithTheirPlaces() {
        PlaceDao places = database.placeDao();
        String kept = PlaceLookup.keyOf(42.35, -71.07, 200);
        String unused = PlaceLookup.keyOf(40.71, -74.0, 500);
        places.saveLookup(new PlaceLookup(kept, 1),
                Arrays.asList(new NearbyPlace(0, kept, "Walgreens", "pharmacy", 80)));
        places.saveLookup(new PlaceLookup(unused, 1),
                Arrays.asList(new NearbyPlace(0, unused, "Deli", "fast food", 30)));

        places.deleteLookupsExcept(Arrays.asList(kept));

        assertTrue(places.isLookedUp(kept));
        assertFalse(places.isLookedUp(unused));
        assertEquals(0, places.getNearby(Arrays.asList(unused)).size());
    }

    @Test
    public void newDatabaseContainsTheDefaultFolder() {
        assertEquals(1, folders.countByName(Folder.DEFAULT_NAME));
    }

    @Test
    public void noteKeepsItsIdWhenRenamedAndMoved() {
        long folderId = folders.insert(new Folder("Work"));
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Draft", "text", Folder.DEFAULT_ID));

        Note stored = notes.getById(noteId);
        assertNotNull(stored);
        notes.update(stored.edited("Final", "text", folderId));

        Note updated = notes.getById(noteId);
        assertNotNull(updated);
        assertEquals("Final", updated.getTitle());
        assertEquals(folderId, updated.getFolderId());
    }

    @Test
    public void twoNotesInOneFolderMayShareATitle() {
        long first = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Shopping", "milk", Folder.DEFAULT_ID));
        long second = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Shopping", "eggs", Folder.DEFAULT_ID));

        assertTrue(first != second);
        assertNotNull(notes.getById(first));
        assertNotNull(notes.getById(second));
    }

    @Test
    public void deletingANoteDeletesItsReminders() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Call", "", Folder.DEFAULT_ID));
        long reminderId = reminders.insert(Reminder.atTime(noteId, 1_000, Repeat.NONE));

        notes.deleteById(noteId);

        assertNull(reminders.getById(reminderId));
    }

    @Test
    public void deletingAFolderDeletesItsNotesAndTheirReminders() {
        long folderId = folders.insert(new Folder("Trips"));
        long noteId = notes.insert(Note.blank(folderId).edited("Pack", "", folderId));
        long reminderId = reminders.insert(Reminder.atTime(noteId, 1_000, Repeat.NONE));

        folders.deleteById(folderId);

        assertNull(notes.getById(noteId));
        assertNull(reminders.getById(reminderId));
    }

    @Test
    public void remindersForAFolderCoverOnlyThatFoldersNotes() {
        long folderId = folders.insert(new Folder("Trips"));
        long inFolder = notes.insert(Note.blank(folderId).edited("Pack", "", folderId));
        long elsewhere = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Call", "", Folder.DEFAULT_ID));
        long first = reminders.insert(Reminder.atTime(inFolder, 1_000, Repeat.NONE));
        long second = reminders.insert(Reminder.atPlace(inFolder, 48.8584, 2.2945, 200, "Tower", Repeat.NONE));
        reminders.insert(Reminder.atTime(elsewhere, 3_000, Repeat.NONE));

        List<Long> ids = new ArrayList<>();
        for (Reminder reminder : reminders.getForFolder(folderId)) {
            ids.add(reminder.getId());
        }

        assertEquals(Arrays.asList(first, second), ids);
    }

    @Test
    public void locationReminderKeepsItsPlace() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Milk", "", Folder.DEFAULT_ID));
        long reminderId = reminders.insert(Reminder.atPlace(noteId, 48.8584, 2.2945, 350, "Shop", Repeat.EVERY_ARRIVAL));

        Reminder stored = reminders.getById(reminderId);

        assertNotNull(stored);
        assertEquals(ReminderType.LOCATION, stored.getType());
        assertNull(stored.getTriggerAt());
        assertEquals(48.8584, stored.getLatitude(), 0.0);
        assertEquals(2.2945, stored.getLongitude(), 0.0);
        assertEquals(350f, stored.getRadiusMeters(), 0f);
        assertEquals("Shop", stored.getPlaceName());
        assertEquals(PlaceTrigger.ARRIVING, stored.getPlaceTrigger());
        assertEquals(Repeat.EVERY_ARRIVAL, stored.getRepeat());
    }

    @Test
    public void leavingReminderStaysALeavingReminder() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Badge", "", Folder.DEFAULT_ID));
        long reminderId = reminders.insert(Reminder.atPlace(noteId, 48.8584, 2.2945, 350, "Work",
                PlaceTrigger.LEAVING, Repeat.NONE));

        Reminder stored = reminders.getById(reminderId);

        assertNotNull(stored);
        assertEquals(PlaceTrigger.LEAVING, stored.getPlaceTrigger());
    }

    @Test
    public void firedReminderLeavesTheUpcomingList() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Call", "", Folder.DEFAULT_ID));
        long firedId = reminders.insert(Reminder.atTime(noteId, 1_000, Repeat.NONE));
        long waitingId = reminders.insert(Reminder.atTime(noteId, 2_000, Repeat.NONE));

        reminders.markFired(firedId, 1_500);

        List<Reminder> upcoming = reminders.getUpcoming();
        assertEquals(1, upcoming.size());
        assertEquals(waitingId, upcoming.get(0).getId());
        Reminder fired = reminders.getById(firedId);
        assertNotNull(fired);
        assertEquals(Long.valueOf(1_500), fired.getFiredAt());
    }

    @Test
    public void firingARepeatingReminderKeepsItAsHistoryAndStoresTheNextOccurrence() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Pills", "", Folder.DEFAULT_ID));
        Reminder daily = Reminder.atTime(noteId, 1_000, Repeat.DAILY);
        long firedId = reminders.insert(daily);
        Reminder next = daily.withId(firedId).nextOccurrence(1_500, java.time.ZoneOffset.UTC);
        assertNotNull(next);

        long nextId = reminders.markFiredAndInsertNext(firedId, 1_500, next);

        Reminder fired = reminders.getById(firedId);
        assertNotNull(fired);
        assertTrue(fired.hasFired());
        List<Reminder> upcoming = reminders.getUpcoming();
        assertEquals(1, upcoming.size());
        assertEquals(nextId, upcoming.get(0).getId());
        assertEquals(Long.valueOf(1_000 + 24 * 60 * 60 * 1_000), upcoming.get(0).getTriggerAt());
    }

    @Test
    public void editedReminderKeepsItsId() {
        long noteId = notes.insert(Note.blank(Folder.DEFAULT_ID).edited("Call", "", Folder.DEFAULT_ID));
        long reminderId = reminders.insert(Reminder.atTime(noteId, 1_000, Repeat.NONE));
        Reminder stored = reminders.getById(reminderId);
        assertNotNull(stored);

        int tuesdayAndThursday = DaysOfWeek.of(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY);
        reminders.update(stored.rescheduled(9_000, Repeat.DAYS_OF_WEEK, tuesdayAndThursday));

        Reminder edited = reminders.getById(reminderId);
        assertNotNull(edited);
        assertEquals(Long.valueOf(9_000), edited.getTriggerAt());
        assertEquals(Repeat.DAYS_OF_WEEK, edited.getRepeat());
        assertEquals(tuesdayAndThursday, edited.getRepeatDays());
        assertEquals(1, reminders.getUpcoming().size());
    }
}
