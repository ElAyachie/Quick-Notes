package com.myapp.quicknotes.backup;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.PlaceTrigger;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.SavedPlace;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

// Serializes and parses Quick Notes full backups (JSON) and Markdown archives (ZIP).
// Kept free of Android framework types so every case can be tested on the JVM.
public final class BackupCodec {
    public static final int FORMAT_VERSION = 1;

    private BackupCodec() {
    }

    public static final class Snapshot {
        public final int version;
        public final long exportedAt;
        public final List<Folder> folders;
        public final List<Note> notes;
        public final List<SavedPlace> savedPlaces;
        public final List<Reminder> reminders;

        public Snapshot(int version, long exportedAt, List<Folder> folders, List<Note> notes,
                        List<SavedPlace> savedPlaces, List<Reminder> reminders) {
            this.version = version;
            this.exportedAt = exportedAt;
            this.folders = folders;
            this.notes = notes;
            this.savedPlaces = savedPlaces;
            this.reminders = reminders;
        }
    }

    public static String encodeJson(Snapshot snapshot) throws JSONException {
        JSONObject root = new JSONObject();
        root.put("app", "QuickNotes");
        root.put("version", snapshot.version);
        root.put("exported_at", snapshot.exportedAt);

        JSONArray foldersJson = new JSONArray();
        for (Folder f : snapshot.folders) {
            JSONObject obj = new JSONObject();
            obj.put("id", f.getId());
            obj.put("name", f.getName());
            foldersJson.put(obj);
        }
        root.put("folders", foldersJson);

        JSONArray notesJson = new JSONArray();
        for (Note n : snapshot.notes) {
            JSONObject obj = new JSONObject();
            obj.put("id", n.getId());
            obj.put("folder_id", n.getFolderId());
            obj.put("title", n.getTitle());
            obj.put("content", n.getContent());
            obj.put("created_at", n.getCreatedAt());
            obj.put("updated_at", n.getUpdatedAt());
            obj.put("pinned", n.isPinned());
            notesJson.put(obj);
        }
        root.put("notes", notesJson);

        JSONArray placesJson = new JSONArray();
        for (SavedPlace p : snapshot.savedPlaces) {
            JSONObject obj = new JSONObject();
            obj.put("name", p.getName());
            obj.put("latitude", p.getLatitude());
            obj.put("longitude", p.getLongitude());
            obj.put("mute_nearby", p.isMuteNearby());
            placesJson.put(obj);
        }
        root.put("saved_places", placesJson);

        JSONArray remindersJson = new JSONArray();
        for (Reminder r : snapshot.reminders) {
            JSONObject obj = new JSONObject();
            obj.put("note_id", r.getNoteId());
            obj.put("type", r.getType().name());
            putNullable(obj, "trigger_at", r.getTriggerAt());
            putNullable(obj, "latitude", r.getLatitude());
            putNullable(obj, "longitude", r.getLongitude());
            putNullable(obj, "radius_meters", r.getRadiusMeters());
            putNullable(obj, "place_name", r.getPlaceName());
            obj.put("place_trigger", r.getPlaceTrigger().name());
            obj.put("repeat", r.getRepeat().name());
            obj.put("repeat_days", r.getRepeatDays());
            putNullable(obj, "first_trigger_at", r.getFirstTriggerAt());
            putNullable(obj, "fired_at", r.getFiredAt());
            putNullable(obj, "place_kinds", r.getPlaceKinds());
            putNullable(obj, "window_start_min", r.getWindowStartMin());
            putNullable(obj, "window_end_min", r.getWindowEndMin());
            obj.put("window_days", r.getWindowDays());
            remindersJson.put(obj);
        }
        root.put("reminders", remindersJson);
        return root.toString(2);
    }

    public static Snapshot decodeJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        if (!"QuickNotes".equals(root.optString("app"))) {
            throw new JSONException("Not a Quick Notes backup");
        }
        int version = root.getInt("version");
        if (version < 1 || version > FORMAT_VERSION) {
            throw new JSONException("Unsupported backup version: " + version);
        }
        long exportedAt = root.optLong("exported_at", 0L);

        List<Folder> folders = new ArrayList<>();
        JSONArray foldersJson = root.getJSONArray("folders");
        for (int i = 0; i < foldersJson.length(); i++) {
            JSONObject o = foldersJson.getJSONObject(i);
            folders.add(new Folder(o.getLong("id"), o.getString("name")));
        }

        List<Note> notes = new ArrayList<>();
        JSONArray notesJson = root.getJSONArray("notes");
        for (int i = 0; i < notesJson.length(); i++) {
            JSONObject o = notesJson.getJSONObject(i);
            notes.add(new Note(
                    o.getLong("id"),
                    o.getLong("folder_id"),
                    o.getString("title"),
                    o.optString("content", ""),
                    o.optLong("created_at", 0L),
                    o.optLong("updated_at", 0L),
                    o.optBoolean("pinned", false),
                    null));
        }

        List<SavedPlace> places = new ArrayList<>();
        JSONArray placesJson = root.optJSONArray("saved_places");
        if (placesJson != null) {
            for (int i = 0; i < placesJson.length(); i++) {
                JSONObject o = placesJson.getJSONObject(i);
                places.add(new SavedPlace(0,
                        o.getString("name"),
                        o.getDouble("latitude"),
                        o.getDouble("longitude"),
                        o.optBoolean("mute_nearby", false)));
            }
        }

        List<Reminder> reminders = new ArrayList<>();
        JSONArray remindersJson = root.optJSONArray("reminders");
        if (remindersJson != null) {
            for (int i = 0; i < remindersJson.length(); i++) {
                JSONObject o = remindersJson.getJSONObject(i);
                reminders.add(new Reminder(
                        0,
                        o.getLong("note_id"),
                        ReminderType.valueOf(o.getString("type")),
                        optLongObj(o, "trigger_at"),
                        optDoubleObj(o, "latitude"),
                        optDoubleObj(o, "longitude"),
                        optFloatObj(o, "radius_meters"),
                        optStringNull(o, "place_name"),
                        PlaceTrigger.valueOf(o.optString("place_trigger",
                                PlaceTrigger.ARRIVING.name())),
                        Repeat.valueOf(o.optString("repeat", Repeat.NONE.name())),
                        o.optInt("repeat_days", DaysOfWeek.NONE),
                        optLongObj(o, "first_trigger_at"),
                        optLongObj(o, "fired_at"),
                        optStringNull(o, "place_kinds"),
                        optIntObj(o, "window_start_min"),
                        optIntObj(o, "window_end_min"),
                        o.optInt("window_days", DaysOfWeek.NONE)));
            }
        }

        return new Snapshot(version, exportedAt, folders, notes, places, reminders);
    }

    // Writes all active notes as "<Folder>/<Title>.md" inside a ZIP archive. Duplicate titles
    // inside the same folder are disambiguated with " (2)", " (3)", etc.
    public static int writeMarkdownZip(List<Folder> folders, List<Note> notes, OutputStream out)
            throws IOException {
        Map<Long, String> folderNames = new HashMap<>();
        for (Folder f : folders) {
            folderNames.put(f.getId(), sanitizeFileName(f.getName(), "Folder"));
        }
        Set<String> usedPaths = new HashSet<>();
        int written = 0;
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Note note : notes) {
                String folderName = folderNames.getOrDefault(note.getFolderId(),
                        Folder.DEFAULT_NAME);
                String baseName = sanitizeFileName(note.getTitle(), "Untitled");
                String entryPath = uniquePath(folderName, baseName, usedPaths);
                usedPaths.add(entryPath);

                StringBuilder md = new StringBuilder();
                md.append("# ").append(note.getTitle()).append("\n\n");
                if (!note.getContent().isEmpty()) {
                    md.append(note.getContent());
                    if (!note.getContent().endsWith("\n")) {
                        md.append("\n");
                    }
                }
                zip.putNextEntry(new ZipEntry(entryPath));
                zip.write(md.toString().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                written++;
            }
        }
        return written;
    }

    static String sanitizeFileName(@Nullable String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        String cleaned = raw.trim()
                .replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", "_")
                .replaceAll("\\s+", " ")
                .trim();
        while (cleaned.endsWith(".")) {
            cleaned = cleaned.substring(0, cleaned.length() - 1).trim();
        }
        if (cleaned.isEmpty()) {
            return fallback;
        }
        return cleaned.length() > 80 ? cleaned.substring(0, 80).trim() : cleaned;
    }

    private static String uniquePath(String folder, String base, Set<String> used) {
        String candidate = folder + "/" + base + ".md";
        int suffix = 2;
        while (used.contains(candidate)) {
            candidate = folder + "/" + base + " (" + suffix + ").md";
            suffix++;
        }
        return candidate;
    }

    private static void putNullable(JSONObject obj, String key, @Nullable Object value)
            throws JSONException {
        if (value != null) {
            obj.put(key, value);
        }
    }

    @Nullable
    private static Long optLongObj(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optLong(key) : null;
    }

    @Nullable
    private static Integer optIntObj(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optInt(key) : null;
    }

    @Nullable
    private static Double optDoubleObj(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optDouble(key) : null;
    }

    @Nullable
    private static Float optFloatObj(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? (float) o.optDouble(key) : null;
    }

    @Nullable
    private static String optStringNull(JSONObject o, String key) {
        return o.has(key) && !o.isNull(key) ? o.optString(key) : null;
    }
}
