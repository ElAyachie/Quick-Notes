package com.myapp.quicknotes.ui.reminders;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.SavedStateHandle;
import androidx.lifecycle.Transformations;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderRepository;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.reminders.ReminderHealth;
import com.myapp.quicknotes.reminders.ReminderNotifier;
import com.myapp.quicknotes.reminders.ReminderScheduler;

import java.util.ArrayList;
import java.util.List;

import androidx.annotation.Nullable;

public class RemindersViewModel extends AndroidViewModel {
    private static final String STATE_SHOWING_HISTORY = "showingHistory";

    private final ReminderRepository reminders;
    private final ReminderNotifier notifier;
    private final ReminderScheduler scheduler;
    private final SavedStateHandle state;
    private final LiveData<List<ReminderWithNote>> upcoming;
    private final LiveData<List<ReminderWithNote>> shownReminders;

    public RemindersViewModel(@NonNull Application application, @NonNull SavedStateHandle state) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        this.reminders = container.reminderRepository();
        this.notifier = container.reminderNotifier();
        this.scheduler = container.reminderScheduler();
        this.state = state;
        this.upcoming = reminders.observeUpcoming();
        this.shownReminders = Transformations.switchMap(
                state.getLiveData(STATE_SHOWING_HISTORY, false),
                history -> history ? reminders.observeHistory() : upcoming);
    }

    public LiveData<List<ReminderWithNote>> getUpcoming() {
        return upcoming;
    }

    @Nullable
    public ReminderHealth.Issue checkHealth(List<ReminderWithNote> waitingItems) {
        List<Reminder> waiting = new ArrayList<>(waitingItems.size());
        for (ReminderWithNote item : waitingItems) {
            waiting.add(item.getReminder());
        }
        return ReminderHealth.check(getApplication(), waiting, notifier, scheduler);
    }

    // The reminders of the list being shown: those still waiting, or those that have fired.
    public LiveData<List<ReminderWithNote>> getReminders() {
        return shownReminders;
    }

    public boolean isShowingHistory() {
        return Boolean.TRUE.equals(state.get(STATE_SHOWING_HISTORY));
    }

    public void setShowingHistory(boolean showingHistory) {
        state.set(STATE_SHOWING_HISTORY, showingHistory);
    }

    public void rescheduleReminder(Reminder reminder, long triggerAt, Repeat repeat,
                                   int repeatDays) {
        reminders.updateReminder(reminder.rescheduled(triggerAt, repeat, repeatDays));
    }

    public void changeKinds(Reminder reminder, List<String> kinds, TimeWindow window) {
        reminders.updateReminder(reminder.withKinds(kinds, window));
    }

    public void addTimeReminder(long noteId, long triggerAt, Repeat repeat, int repeatDays) {
        reminders.addTimeReminder(noteId, triggerAt, repeat, repeatDays);
    }

    public void addNearbyReminder(long noteId, List<String> kinds, TimeWindow window) {
        reminders.addNearbyReminder(noteId, kinds, window);
    }

    public void markNearbyDone(Reminder reminder) {
        reminders.markNearbyDoneLater(reminder.getId());
    }

    public void deleteReminder(Reminder reminder) {
        reminders.deleteReminder(reminder);
    }

    public void clearHistory() {
        reminders.clearHistory();
    }
}
