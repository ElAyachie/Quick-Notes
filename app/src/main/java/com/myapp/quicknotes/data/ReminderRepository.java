package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;
import androidx.lifecycle.LiveData;

import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.places.NearbyPlacesRepository;
import com.myapp.quicknotes.reminders.NearbyWatcher;
import com.myapp.quicknotes.reminders.ReminderNotifier;
import com.myapp.quicknotes.reminders.ReminderScheduler;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Consumer;

public class ReminderRepository {
    private final ReminderDao reminderDao;
    private final NoteDao noteDao;
    private final ReminderScheduler scheduler;
    private final ReminderNotifier notifier;
    private final NearbyPlacesRepository nearbyPlaces;
    private final NearbyWatcher nearbyWatcher;
    private final AppExecutors executors;
    @Nullable
    private final Runnable onWidgetsChanged;

    public ReminderRepository(ReminderDao reminderDao, NoteDao noteDao, ReminderScheduler scheduler,
                              ReminderNotifier notifier, NearbyPlacesRepository nearbyPlaces,
                              NearbyWatcher nearbyWatcher, AppExecutors executors) {
        this(reminderDao, noteDao, scheduler, notifier, nearbyPlaces, nearbyWatcher, executors,
                null);
    }

    public ReminderRepository(ReminderDao reminderDao, NoteDao noteDao, ReminderScheduler scheduler,
                              ReminderNotifier notifier, NearbyPlacesRepository nearbyPlaces,
                              NearbyWatcher nearbyWatcher, AppExecutors executors,
                              @Nullable Runnable onWidgetsChanged) {
        this.reminderDao = reminderDao;
        this.noteDao = noteDao;
        this.scheduler = scheduler;
        this.notifier = notifier;
        this.nearbyPlaces = nearbyPlaces;
        this.nearbyWatcher = nearbyWatcher;
        this.executors = executors;
        this.onWidgetsChanged = onWidgetsChanged;
    }

    public LiveData<List<ReminderWithNote>> observeUpcoming() {
        return reminderDao.observeUpcoming();
    }

    public LiveData<List<ReminderWithNote>> observeHistory() {
        return reminderDao.observeHistory();
    }

    public LiveData<List<Reminder>> observeUpcomingForNote(long noteId) {
        return reminderDao.observeUpcomingForNote(noteId);
    }

    public LiveData<List<Reminder>> observeUpcomingInFolder(long folderId) {
        return reminderDao.observeUpcomingInFolder(folderId);
    }

    public void loadUpcomingWithNotes(Consumer<List<ReminderWithNote>> onLoaded) {
        executors.io().execute(() -> {
            List<ReminderWithNote> list = reminderDao.getUpcomingWithNotes();
            executors.runOnMain(() -> onLoaded.accept(list));
        });
    }

    public void loadRecentPlaces(int limit, Consumer<List<RecentPlace>> onLoaded) {
        executors.io().execute(() -> {
            List<RecentPlace> places = reminderDao.getRecentPlaces(limit);
            executors.runOnMain(() -> onLoaded.accept(places));
        });
    }

    public void addTimeReminder(long noteId, long triggerAt, Repeat repeat, int repeatDays) {
        add(Reminder.atTime(noteId, triggerAt, repeat, repeatDays));
    }

    public void addLocationReminder(long noteId, double latitude, double longitude,
                                    float radiusMeters, @Nullable String placeName,
                                    PlaceTrigger placeTrigger, Repeat repeat) {
        addLocationReminder(noteId, latitude, longitude, radiusMeters, placeName, placeTrigger,
                repeat, TimeWindow.NONE);
    }

    public void addLocationReminder(long noteId, double latitude, double longitude,
                                    float radiusMeters, @Nullable String placeName,
                                    PlaceTrigger placeTrigger, Repeat repeat, TimeWindow window) {
        add(Reminder.atPlace(noteId, latitude, longitude, radiusMeters, placeName, placeTrigger,
                repeat, window));
    }

    // Fires near any place of these kinds while the user is out, until marked done.
    public void addNearbyReminder(long noteId, List<String> kinds) {
        addNearbyReminder(noteId, kinds, TimeWindow.NONE);
    }

    public void addNearbyReminder(long noteId, List<String> kinds, TimeWindow window) {
        add(Reminder.nearAny(noteId, kinds, window));
    }

    private void add(Reminder reminder) {
        executors.io().execute(() -> {
            scheduler.schedule(reminder.withId(reminderDao.insert(reminder)));
            refreshNearbyIfNeeded(reminder);
            notifyWidgets();
        });
        nearbyPlaces.lookUpAround(reminder);
    }

    // Nearby reminders are watched all together, from the places their kinds have around the
    // user, so any change to one brings the watched places up to date.
    private void refreshNearbyIfNeeded(Reminder changed) {
        if (changed.getType() == ReminderType.NEARBY) {
            nearbyWatcher.requestRefresh(null, false);
        }
    }

    // Reports null when the reminder no longer exists.
    public void loadReminder(long reminderId, Consumer<Reminder> onLoaded) {
        executors.io().execute(() -> {
            Reminder reminder = reminderDao.getById(reminderId);
            executors.runOnMain(() -> onLoaded.accept(reminder));
        });
    }

    // Stores a waiting reminder's new time or place. Scheduling it again under the same id
    // replaces the alarm or watched place it had before.
    public void updateReminder(Reminder updated) {
        executors.io().execute(() -> {
            reminderDao.update(updated);
            scheduler.schedule(updated);
            refreshNearbyIfNeeded(updated);
            notifyWidgets();
        });
        nearbyPlaces.lookUpAround(updated);
    }

    // Deleting a waiting reminder stops it (and, if it repeats, the whole series). Deleting a
    // fired one only removes it from history.
    public void deleteReminder(Reminder reminder) {
        executors.io().execute(() -> {
            scheduler.cancel(reminder);
            reminderDao.deleteById(reminder.getId());
            refreshNearbyIfNeeded(reminder);
            notifyWidgets();
        });
    }

    public void clearHistory() {
        executors.io().execute(reminderDao::deleteHistory);
    }

    // As below, from the main thread.
    public void markNearbyDoneLater(long reminderId) {
        executors.io().execute(() -> markNearbyDone(reminderId));
    }

    // A nearby reminder's "Done": it stops waiting and moves to history.
    @WorkerThread
    public void markNearbyDone(long reminderId) {
        Reminder reminder = reminderDao.getById(reminderId);
        if (reminder == null || reminder.hasFired()) {
            return;
        }
        reminderDao.markFired(reminderId, System.currentTimeMillis());
        refreshNearbyIfNeeded(reminder);
        notifyWidgets();
    }

    // Shows the notification for a reminder that has come due, moves the reminder to history
    // and, if it repeats, schedules its next occurrence.
    @WorkerThread
    public void fire(long reminderId) {
        Reminder reminder = reminderDao.getById(reminderId);
        // A nearby reminder goes off through NearbyWatcher and isn't used up doing so.
        if (reminder == null || reminder.hasFired()
                || reminder.getType() == ReminderType.NEARBY) {
            return;
        }
        // Location reminders with an active time/day window wait quietly outside their window.
        if (reminder.getType() == ReminderType.LOCATION
                && !reminder.isWithinWindow(LocalDateTime.now())) {
            return;
        }
        Note note = noteDao.getById(reminder.getNoteId());
        if (note != null && note.isDeleted()) {
            scheduler.cancel(reminder);
            return;
        }
        // An occurrence fires once. A place keeps being watched until told otherwise.
        scheduler.cancel(reminder);
        long now = System.currentTimeMillis();
        Reminder next = reminder.nextOccurrence(now, ZoneId.systemDefault());
        if (next == null) {
            reminderDao.markFired(reminderId, now);
        } else {
            scheduler.schedule(next.withId(
                    reminderDao.markFiredAndInsertNext(reminderId, now, next)));
        }
        if (note != null) {
            notifier.show(reminderId, note);
        }
        notifyWidgets();
    }

    // Brings a note's reminder back at a later time, as a new one-off time reminder. Whatever
    // set the first one off, and whether it repeats, is left as it is. Does nothing when the
    // note has been deleted since.
    @WorkerThread
    public void snooze(long noteId, long triggerAt) {
        Note note = noteDao.getById(noteId);
        if (note == null || note.isDeleted()) {
            return;
        }
        Reminder snoozed = Reminder.atTime(noteId, triggerAt, Repeat.NONE);
        scheduler.schedule(snoozed.withId(reminderDao.insert(snoozed)));
        notifyWidgets();
    }

    // Alarms and watched places don't survive a reboot or an app update, so every reminder that
    // is still waiting is scheduled again. A time reminder that came due in the meantime fires
    // straight away.
    @WorkerThread
    public void rescheduleAll() {
        for (Reminder reminder : reminderDao.getUpcoming()) {
            scheduler.schedule(reminder);
        }
        nearbyWatcher.requestRefresh(null, false);
        notifyWidgets();
    }

    private void notifyWidgets() {
        if (onWidgetsChanged != null) {
            onWidgetsChanged.run();
        }
    }
}
