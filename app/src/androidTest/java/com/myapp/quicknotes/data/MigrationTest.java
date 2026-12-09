package com.myapp.quicknotes.data;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import androidx.room.Room;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

@RunWith(AndroidJUnit4.class)
public class MigrationTest {
    private static final String TEST_DB = "migration-test.db";

    private final Context context = ApplicationProvider.getApplicationContext();
    private AppDatabase migrated;

    @Before
    public void deleteLeftovers() {
        context.deleteDatabase(TEST_DB);
    }

    @After
    public void cleanUp() {
        if (migrated != null) {
            migrated.close();
        }
        context.deleteDatabase(TEST_DB);
    }

    @Test
    public void version1TimeReminderSurvivesMigrationToTheCurrentVersion() throws Exception {
        SQLiteDatabase v1 = createDatabaseAtVersion(1);
        v1.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v1.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Dentist', 'Bring card', 100, 200)");
        v1.execSQL("INSERT INTO reminders (id, note_id, trigger_at) VALUES (3, 7, 123456789)");
        v1.close();

        Reminder reminder = openMigrated().reminderDao().getById(3);

        assertNotNull(reminder);
        assertEquals(7, reminder.getNoteId());
        assertEquals(ReminderType.TIME, reminder.getType());
        assertEquals(Long.valueOf(123456789), reminder.getTriggerAt());
        assertNull(reminder.getLatitude());
        assertEquals(Repeat.NONE, reminder.getRepeat());
        assertEquals(Long.valueOf(123456789), reminder.getFirstTriggerAt());
        assertNull(reminder.getFiredAt());

        // The link to the note still cascades after the table was rebuilt.
        migrated.noteDao().deleteById(7);
        assertNull(migrated.reminderDao().getById(3));
    }

    @Test
    public void version2LocationReminderSurvivesMigrationToTheCurrentVersion() throws Exception {
        SQLiteDatabase v2 = createDatabaseAtVersion(2);
        v2.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v2.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Milk', '', 100, 200)");
        v2.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, place_name) "
                + "VALUES (4, 7, 'LOCATION', 42.4, -71.0, 250, 'Shop')");
        v2.close();

        AppDatabase database = openMigrated();
        Reminder reminder = database.reminderDao().getById(4);

        assertNotNull(reminder);
        assertEquals(ReminderType.LOCATION, reminder.getType());
        assertEquals(Double.valueOf(42.4), reminder.getLatitude());
        assertEquals("Shop", reminder.getPlaceName());
        assertEquals(PlaceTrigger.ARRIVING, reminder.getPlaceTrigger());
        assertEquals(Repeat.NONE, reminder.getRepeat());
        assertNull(reminder.getFiredAt());
        // Still waiting, so it is among the reminders that get scheduled.
        assertEquals(1, database.reminderDao().getUpcoming().size());
    }

    @Test
    public void version3RepeatingReminderAndHistorySurviveMigrationToTheCurrentVersion()
            throws Exception {
        SQLiteDatabase v3 = createDatabaseAtVersion(3);
        v3.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v3.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Pills', '', 100, 200)");
        v3.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, trigger_at, repeat, first_trigger_at, fired_at) "
                + "VALUES (5, 7, 'TIME', 1000, 'DAILY', 1000, 1500)");
        v3.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, trigger_at, repeat, first_trigger_at) "
                + "VALUES (6, 7, 'TIME', 86401000, 'DAILY', 1000)");
        v3.close();

        AppDatabase database = openMigrated();
        Reminder fired = database.reminderDao().getById(5);
        Reminder waiting = database.reminderDao().getById(6);

        assertNotNull(fired);
        assertEquals(Long.valueOf(1500), fired.getFiredAt());
        assertNotNull(waiting);
        assertEquals(Repeat.DAILY, waiting.getRepeat());
        assertEquals(DaysOfWeek.NONE, waiting.getRepeatDays());
        assertEquals(Long.valueOf(1000), waiting.getFirstTriggerAt());
        assertEquals(1, database.reminderDao().getUpcoming().size());
    }

    @Test
    public void version4RemindersSurviveMigrationToTheCurrentVersion() throws Exception {
        SQLiteDatabase v4 = createDatabaseAtVersion(4);
        v4.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v4.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Gym', '', 100, 200)");
        v4.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, trigger_at, repeat, repeat_days, first_trigger_at) "
                + "VALUES (8, 7, 'TIME', 1000, 'DAYS_OF_WEEK', 21, 1000)");
        v4.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, place_name, repeat, "
                + "repeat_days) "
                + "VALUES (9, 7, 'LOCATION', 42.4, -71.0, 250, 'Gym', 'EVERY_ARRIVAL', 0)");
        v4.close();

        AppDatabase database = openMigrated();
        Reminder weekdays = database.reminderDao().getById(8);
        Reminder place = database.reminderDao().getById(9);

        assertNotNull(weekdays);
        assertEquals(Repeat.DAYS_OF_WEEK, weekdays.getRepeat());
        assertEquals(21, weekdays.getRepeatDays());
        // Every location reminder stored before version 5 fires on arriving.
        assertNotNull(place);
        assertEquals(PlaceTrigger.ARRIVING, place.getPlaceTrigger());
        assertEquals(Repeat.EVERY_ARRIVAL, place.getRepeat());
        assertEquals("Gym", place.getPlaceName());
        assertEquals(2, database.reminderDao().getUpcoming().size());
    }

    @Test
    public void version5NotesAreSearchableByWordsAfterMigration() throws Exception {
        SQLiteDatabase v5 = createDatabaseAtVersion(5);
        v5.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v5.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Plumber', 'Call about the kitchen faucet', 100, 200)");
        v5.close();

        AppDatabase database = openMigrated();
        SearchDao search = database.searchDao();

        // The full-text index was filled from the notes already stored...
        assertEquals(1, search.findNotesMatching("fauc*").size());
        // ...and is kept up to date from then on.
        Note note = database.noteDao().getById(7);
        assertNotNull(note);
        database.noteDao().update(note.edited("Plumber", "Call about the shower", 1));
        assertEquals(0, search.findNotesMatching("faucet").size());
        assertEquals(1, search.findNotesMatching("shower").size());
        // No passages yet: they are embedded when the app starts.
        assertEquals(0, search.getAllChunks().size());
    }

    @Test
    public void version6RemindersKeepWorkingAndGetPlaceTables() throws Exception {
        SQLiteDatabase v6 = createDatabaseAtVersion(6);
        v6.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v6.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Prescription', 'Pick it up', 100, 200)");
        v6.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, repeat, repeat_days, "
                + "place_trigger) "
                + "VALUES (9, 7, 'LOCATION', 42.35, -71.07, 200, 'NONE', 0, 'ARRIVING')");
        v6.close();

        AppDatabase database = openMigrated();
        Reminder reminder = database.reminderDao().getById(9);
        assertNotNull(reminder);
        PlaceDao places = database.placeDao();

        // Nothing looked up yet; the app does that when it starts.
        assertFalse(places.isLookedUp(reminder.placeKey()));
        places.saveLookup(new PlaceLookup(reminder.placeKey(), 1000), Arrays.asList(
                new NearbyPlace(0, reminder.placeKey(), "Walgreens", "pharmacy", 80)));
        assertTrue(places.isLookedUp(reminder.placeKey()));
        assertEquals(1, database.searchDao()
                .getNearbyPlaces(Collections.singletonList(reminder.placeKey())).size());
    }

    @Test
    public void version7RemindersKeepWorkingAndGetSavedPlaces() throws Exception {
        SQLiteDatabase v7 = createDatabaseAtVersion(7);
        v7.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v7.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Groceries', 'Milk', 100, 200)");
        v7.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, place_name, repeat, "
                + "repeat_days, place_trigger) "
                + "VALUES (9, 7, 'LOCATION', 42.35, -71.07, 200, 'Market', 'NONE', 0, 'ARRIVING')");
        v7.close();

        AppDatabase database = openMigrated();

        assertNotNull(database.reminderDao().getById(9));
        // The reminder's place is offered as a recent one.
        assertEquals("Market", database.reminderDao().getRecentPlaces(5).get(0).getName());
        assertTrue(database.savedPlaceDao().insert(new SavedPlace("Home", 42.35, -71.08)) > 0);
    }

    @Test
    public void version8RemindersKeepWorkingAndNearbyRemindersCanBeAdded() throws Exception {
        SQLiteDatabase v8 = createDatabaseAtVersion(8);
        v8.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v8.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Gift for Sara', '', 100, 200)");
        v8.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, place_name, repeat, "
                + "repeat_days, place_trigger) "
                + "VALUES (9, 7, 'LOCATION', 42.35, -71.07, 200, 'Market', 'NONE', 0, 'ARRIVING')");
        v8.close();

        AppDatabase database = openMigrated();

        Reminder old = database.reminderDao().getById(9);
        assertNotNull(old);
        assertNull(old.getPlaceKinds());
        assertTrue(old.getKinds().isEmpty());
        assertEquals(1, database.reminderDao().countWaitingLocation());
        long nearbyId = database.reminderDao().insert(
                Reminder.nearAny(7, Arrays.asList("gift shop", "mall")));
        assertEquals(Arrays.asList("gift shop", "mall"),
                database.reminderDao().getWaitingNearby().get(0).getKinds());
        KindPlaceDao kindPlaces = database.kindPlaceDao();
        kindPlaces.saveLookups(Collections.singletonList(new KindLookup("846,-1422", "mall", 1)),
                Collections.singletonList(new KindPlace(0, "846,-1422", "mall", "w1", "Prudential",
                        42.347, -71.082, null)));
        kindPlaces.insertAlerts(Collections.singletonList(NearbyAlert.alerted(nearbyId, "w1", 5)));
        assertEquals(1, kindPlaces.getAlerts(Collections.singletonList(nearbyId)).size());
    }

    @Test
    public void version9SavedPlacesMigrateMuteNearby() throws Exception {
        SQLiteDatabase v9 = createDatabaseAtVersion(9);
        v9.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v9.execSQL("INSERT INTO saved_places (id, name, latitude, longitude) "
                + "VALUES (1, ' Home ', 42.35, -71.08)");
        v9.execSQL("INSERT INTO saved_places (id, name, latitude, longitude) "
                + "VALUES (2, 'Work', 42.36, -71.06)");
        v9.close();

        AppDatabase database = openMigrated();
        java.util.List<SavedPlace> places = database.savedPlaceDao().getAll();
        assertEquals(2, places.size());
        assertTrue(places.get(0).isMuteNearby());
        assertFalse(places.get(1).isMuteNearby());

        database.savedPlaceDao().update(places.get(1).withMuteNearby(true));
        assertTrue(database.savedPlaceDao().getAll().get(1).isMuteNearby());
    }

    @Test
    public void version10MigratesPinsTrashAndTimeWindows() throws Exception {
        SQLiteDatabase v10 = createDatabaseAtVersion(10);
        v10.execSQL("INSERT INTO folders (id, name) VALUES (1, 'Unclassified')");
        v10.execSQL("INSERT INTO notes (id, folder_id, title, content, created_at, updated_at) "
                + "VALUES (7, 1, 'Errand', 'Pick up meds', 100, 200)");
        v10.execSQL("INSERT INTO reminders "
                + "(id, note_id, type, latitude, longitude, radius_meters, place_name, repeat, "
                + "repeat_days, place_trigger) "
                + "VALUES (9, 7, 'LOCATION', 42.35, -71.07, 200, 'Home', 'NONE', 0, 'ARRIVING')");
        v10.close();

        AppDatabase database = openMigrated();
        Note note = database.noteDao().getById(7);
        assertNotNull(note);
        assertFalse(note.isPinned());
        assertNull(note.getDeletedAt());
        database.noteDao().setPinned(7, true);
        assertTrue(database.noteDao().getById(7).isPinned());

        Reminder reminder = database.reminderDao().getById(9);
        assertNotNull(reminder);
        assertFalse(reminder.hasWindow());
        database.reminderDao().update(reminder.withWindow(
                new TimeWindow(18 * 60, null, TimeWindow.WEEKDAYS)));
        Reminder updated = database.reminderDao().getById(9);
        assertNotNull(updated);
        assertTrue(updated.hasWindow());
        assertEquals(Integer.valueOf(18 * 60), updated.getWindowStartMin());
        assertNull(updated.getWindowEndMin());
        assertEquals(TimeWindow.WEEKDAYS, updated.getWindowDays());
    }

    // Opening the database runs the migrations. Room then compares the resulting tables with the
    // current entities and throws if they differ.
    private AppDatabase openMigrated() {
        migrated = Room.databaseBuilder(context, AppDatabase.class, TEST_DB)
                .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3,
                        AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5,
                        AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7,
                        AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9,
                        AppDatabase.MIGRATION_9_10, AppDatabase.MIGRATION_10_11)
                .build();
        return migrated;
    }

    // Builds an empty database exactly as Room created it at the given version, from the schema
    // Room exported at the time (app/schemas, packaged into the test APK as assets).
    private SQLiteDatabase createDatabaseAtVersion(int version) throws Exception {
        JSONObject schema = new JSONObject(readTestAsset(
                AppDatabase.class.getName() + "/" + version + ".json")).getJSONObject("database");
        SQLiteDatabase db = SQLiteDatabase.openOrCreateDatabase(
                context.getDatabasePath(TEST_DB), null);
        JSONArray entities = schema.getJSONArray("entities");
        for (int i = 0; i < entities.length(); i++) {
            JSONObject entity = entities.getJSONObject(i);
            String table = entity.getString("tableName");
            db.execSQL(entity.getString("createSql").replace("${TABLE_NAME}", table));
            JSONArray indices = entity.optJSONArray("indices");
            for (int j = 0; indices != null && j < indices.length(); j++) {
                db.execSQL(indices.getJSONObject(j).getString("createSql")
                        .replace("${TABLE_NAME}", table));
            }
            // A full-text table's triggers that keep it in step with its content table.
            JSONArray triggers = entity.optJSONArray("contentSyncTriggers");
            for (int j = 0; triggers != null && j < triggers.length(); j++) {
                db.execSQL(triggers.getString(j));
            }
        }
        JSONArray setupQueries = schema.getJSONArray("setupQueries");
        for (int i = 0; i < setupQueries.length(); i++) {
            db.execSQL(setupQueries.getString(i));
        }
        db.setVersion(version);
        return db;
    }

    private static String readTestAsset(String path) throws Exception {
        try (InputStream in = InstrumentationRegistry.getInstrumentation().getContext()
                .getAssets().open(path)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
