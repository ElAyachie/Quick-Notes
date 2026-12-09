package com.myapp.quicknotes.backup;

import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.data.AppDatabase;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderRepository;
import com.myapp.quicknotes.data.SavedPlace;
import com.myapp.quicknotes.places.OverpassParser;
import com.myapp.quicknotes.search.SearchRepository;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

// Exports and imports full backups and Markdown ZIPs on the background database thread.
public class BackupRepository {
    public static final class ExportResult {
        public final boolean ok;
        public final int notesCount;
        public final int remindersCount;

        ExportResult(boolean ok, int notesCount, int remindersCount) {
            this.ok = ok;
            this.notesCount = notesCount;
            this.remindersCount = remindersCount;
        }
    }

    public static final class RestoreResult {
        public final boolean ok;
        public final int notesAdded;
        public final int remindersAdded;
        public final int placesAdded;

        RestoreResult(boolean ok, int notesAdded, int remindersAdded, int placesAdded) {
            this.ok = ok;
            this.notesAdded = notesAdded;
            this.remindersAdded = remindersAdded;
            this.placesAdded = placesAdded;
        }
    }

    private final AppDatabase database;
    private final ReminderRepository reminderRepository;
    private final SearchRepository searchRepository;
    private final AppExecutors executors;

    public BackupRepository(AppDatabase database, ReminderRepository reminderRepository,
                            SearchRepository searchRepository, AppExecutors executors) {
        this.database = database;
        this.reminderRepository = reminderRepository;
        this.searchRepository = searchRepository;
        this.executors = executors;
    }

    public void exportJsonTo(OutputStream out, Consumer<ExportResult> onDone) {
        executors.io().execute(() -> {
            ExportResult result;
            try (OutputStream stream = out) {
                BackupCodec.Snapshot snapshot = new BackupCodec.Snapshot(
                        BackupCodec.FORMAT_VERSION,
                        System.currentTimeMillis(),
                        database.folderDao().getAll(),
                        database.noteDao().getAllActive(),
                        database.savedPlaceDao().getAll(),
                        database.reminderDao().getAllForActiveNotes());
                String json = BackupCodec.encodeJson(snapshot);
                stream.write(json.getBytes(StandardCharsets.UTF_8));
                stream.flush();
                result = new ExportResult(true, snapshot.notes.size(), snapshot.reminders.size());
            } catch (Exception e) {
                result = new ExportResult(false, 0, 0);
            }
            ExportResult finalResult = result;
            executors.runOnMain(() -> onDone.accept(finalResult));
        });
    }

    public void exportMarkdownZipTo(OutputStream out, Consumer<ExportResult> onDone) {
        executors.io().execute(() -> {
            ExportResult result;
            try (OutputStream stream = out) {
                int count = BackupCodec.writeMarkdownZip(
                        database.folderDao().getAll(),
                        database.noteDao().getAllActive(),
                        stream);
                result = new ExportResult(true, count, 0);
            } catch (Exception e) {
                result = new ExportResult(false, 0, 0);
            }
            ExportResult finalResult = result;
            executors.runOnMain(() -> onDone.accept(finalResult));
        });
    }

    public void readSnapshot(InputStream in, Consumer<BackupCodec.Snapshot> onParsed) {
        executors.io().execute(() -> {
            BackupCodec.Snapshot parsed = null;
            try (InputStream stream = in) {
                String json = readUtf8(stream);
                parsed = BackupCodec.decodeJson(json);
            } catch (Exception ignored) {
                // Reported as null to the caller.
            }
            BackupCodec.Snapshot finalParsed = parsed;
            executors.runOnMain(() -> onParsed.accept(finalParsed));
        });
    }

    // Merges a parsed snapshot into the local database without overwriting existing notes,
    // skipping exact duplicates so importing the same file twice is safe.
    public void importSnapshot(BackupCodec.Snapshot snapshot, Consumer<RestoreResult> onDone) {
        executors.io().execute(() -> {
            int[] counts = new int[3]; // notes, reminders, places
            boolean ok;
            try {
                database.runInTransaction(() -> {
                    Map<Long, Long> folderIdMap = new HashMap<>();
                    folderIdMap.put(Folder.DEFAULT_ID, Folder.DEFAULT_ID);
                    for (Folder incoming : snapshot.folders) {
                        if (incoming.isDefault()
                                || Folder.DEFAULT_NAME.equals(incoming.getName())) {
                            folderIdMap.put(incoming.getId(), Folder.DEFAULT_ID);
                            continue;
                        }
                        Folder existing = database.folderDao().getByName(incoming.getName());
                        if (existing != null) {
                            folderIdMap.put(incoming.getId(), existing.getId());
                        } else {
                            long newId = database.folderDao().insert(
                                    new Folder(incoming.getName()));
                            folderIdMap.put(incoming.getId(), newId);
                        }
                    }

                    List<Note> existingNotes = database.noteDao().getAllActive();
                    Map<Long, Long> noteIdMap = new HashMap<>();
                    for (Note incoming : snapshot.notes) {
                        long targetFolder = folderIdMap.getOrDefault(
                                incoming.getFolderId(), Folder.DEFAULT_ID);
                        Note match = findDuplicateNote(existingNotes, targetFolder, incoming);
                        if (match != null) {
                            noteIdMap.put(incoming.getId(), match.getId());
                        } else {
                            Note copy = new Note(0, targetFolder, incoming.getTitle(),
                                    incoming.getContent(), incoming.getCreatedAt(),
                                    incoming.getUpdatedAt(), incoming.isPinned(), null);
                            long newId = database.noteDao().insert(copy);
                            noteIdMap.put(incoming.getId(), newId);
                            existingNotes.add(copy.withId(newId));
                            counts[0]++;
                        }
                    }

                    List<SavedPlace> existingPlaces = database.savedPlaceDao().getAll();
                    for (SavedPlace incoming : snapshot.savedPlaces) {
                        if (!hasSimilarPlace(existingPlaces, incoming)) {
                            long id = database.savedPlaceDao().insert(new SavedPlace(0,
                                    incoming.getName(), incoming.getLatitude(),
                                    incoming.getLongitude(), incoming.isMuteNearby()));
                            existingPlaces.add(new SavedPlace(id, incoming.getName(),
                                    incoming.getLatitude(), incoming.getLongitude(),
                                    incoming.isMuteNearby()));
                            counts[2]++;
                        }
                    }

                    List<Reminder> existingReminders = database.reminderDao()
                            .getAllForActiveNotes();
                    for (Reminder incoming : snapshot.reminders) {
                        Long targetNoteId = noteIdMap.get(incoming.getNoteId());
                        if (targetNoteId == null) {
                            continue;
                        }
                        Reminder copy = new Reminder(0, targetNoteId, incoming.getType(),
                                incoming.getTriggerAt(), incoming.getLatitude(),
                                incoming.getLongitude(), incoming.getRadiusMeters(),
                                incoming.getPlaceName(), incoming.getPlaceTrigger(),
                                incoming.getRepeat(), incoming.getRepeatDays(),
                                incoming.getFirstTriggerAt(), incoming.getFiredAt(),
                                incoming.getPlaceKinds(), incoming.getWindowStartMin(),
                                incoming.getWindowEndMin(), incoming.getWindowDays());
                        if (!hasDuplicateReminder(existingReminders, copy)) {
                            long id = database.reminderDao().insert(copy);
                            existingReminders.add(copy.withId(id));
                            counts[1]++;
                        }
                    }
                });
                reminderRepository.rescheduleAll();
                searchRepository.indexAllNotes();
                ok = true;
            } catch (Exception e) {
                ok = false;
            }
            RestoreResult result = new RestoreResult(ok, counts[0], counts[1], counts[2]);
            executors.runOnMain(() -> onDone.accept(result));
        });
    }

    private static Note findDuplicateNote(List<Note> existing, long targetFolder, Note incoming) {
        for (Note n : existing) {
            if (n.getFolderId() == targetFolder
                    && n.getCreatedAt() == incoming.getCreatedAt()
                    && n.getTitle().equals(incoming.getTitle())
                    && n.getContent().equals(incoming.getContent())) {
                return n;
            }
        }
        return null;
    }

    private static boolean hasSimilarPlace(List<SavedPlace> existing, SavedPlace incoming) {
        for (SavedPlace p : existing) {
            if (p.getName().equalsIgnoreCase(incoming.getName())
                    && OverpassParser.distanceMeters(p.getLatitude(), p.getLongitude(),
                    incoming.getLatitude(), incoming.getLongitude()) < 25) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasDuplicateReminder(List<Reminder> existing, Reminder candidate) {
        for (Reminder r : existing) {
            if (r.getNoteId() == candidate.getNoteId()
                    && r.getType() == candidate.getType()
                    && Objects.equals(r.getTriggerAt(), candidate.getTriggerAt())
                    && Objects.equals(r.getLatitude(), candidate.getLatitude())
                    && Objects.equals(r.getLongitude(), candidate.getLongitude())
                    && Objects.equals(r.getPlaceKinds(), candidate.getPlaceKinds())
                    && Objects.equals(r.getFiredAt(), candidate.getFiredAt())
                    && Objects.equals(r.getWindowStartMin(), candidate.getWindowStartMin())
                    && Objects.equals(r.getWindowEndMin(), candidate.getWindowEndMin())
                    && r.getWindowDays() == candidate.getWindowDays()) {
                return true;
            }
        }
        return false;
    }

    private static String readUtf8(InputStream stream) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int read;
        while ((read = stream.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
        return out.toString(StandardCharsets.UTF_8.name());
    }
}
