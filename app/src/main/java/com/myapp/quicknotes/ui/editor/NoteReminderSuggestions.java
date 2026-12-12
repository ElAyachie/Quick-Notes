package com.myapp.quicknotes.ui.editor;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.command.SpokenTime;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.places.ErrandGuess;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// Inspects a note's title and text while typing to offer subtle, one-tap reminder pills
// (e.g., "Remind tomorrow 9:00 AM?" or "Remind near any pharmacy?"), skipping anything already
// covered by an active reminder on the note.
public final class NoteReminderSuggestions {
    private static final int MAX_SUGGESTED_KINDS = 2;
    private static final long DUPLICATE_TIME_WINDOW_MS = TimeUnit.MINUTES.toMillis(5);

    public static final class TimeSuggestion {
        public final long triggerAt;
        public final Repeat repeat;
        public final int repeatDays;

        public TimeSuggestion(long triggerAt, Repeat repeat, int repeatDays) {
            this.triggerAt = triggerAt;
            this.repeat = repeat;
            this.repeatDays = repeatDays;
        }
    }

    public static final class NearbySuggestion {
        public final List<String> kinds;

        public NearbySuggestion(List<String> kinds) {
            this.kinds = Collections.unmodifiableList(new ArrayList<>(kinds));
        }
    }

    public static final class Result {
        @Nullable
        public final TimeSuggestion time;
        @Nullable
        public final NearbySuggestion nearby;

        public Result(@Nullable TimeSuggestion time, @Nullable NearbySuggestion nearby) {
            this.time = time;
            this.nearby = nearby;
        }

        public boolean isEmpty() {
            return time == null && nearby == null;
        }
    }

    private NoteReminderSuggestions() {
    }

    public static Result analyze(String text, long now, ZoneId zone,
                                 List<Reminder> activeReminders) {
        if (text == null || text.trim().isEmpty()) {
            return new Result(null, null);
        }
        TimeSuggestion timeSuggestion = suggestTime(text, now, zone, activeReminders);
        NearbySuggestion nearbySuggestion = suggestNearby(text, activeReminders);
        return new Result(timeSuggestion, nearbySuggestion);
    }

    @Nullable
    private static TimeSuggestion suggestTime(String text, long now, ZoneId zone,
                                              List<Reminder> activeReminders) {
        SpokenTime.Found found = SpokenTime.find(text, now, zone);
        if (found.triggerAt == null || found.triggerAt <= now) {
            return null;
        }
        for (Reminder reminder : activeReminders) {
            if (reminder.getType() == ReminderType.TIME && reminder.getTriggerAt() != null
                    && Math.abs(reminder.getTriggerAt() - found.triggerAt)
                    <= DUPLICATE_TIME_WINDOW_MS
                    && reminder.getRepeat() == found.repeat
                    && reminder.getRepeatDays() == found.repeatDays) {
                return null;
            }
        }
        return new TimeSuggestion(found.triggerAt, found.repeat, found.repeatDays);
    }

    @Nullable
    private static NearbySuggestion suggestNearby(String text, List<Reminder> activeReminders) {
        List<String> guessed = ErrandGuess.kindsFor(text);
        if (guessed.isEmpty()) {
            return null;
        }
        List<String> top = guessed.size() > MAX_SUGGESTED_KINDS
                ? guessed.subList(0, MAX_SUGGESTED_KINDS) : guessed;
        Set<String> coveredKinds = new HashSet<>();
        for (Reminder reminder : activeReminders) {
            if (reminder.getType() == ReminderType.NEARBY) {
                coveredKinds.addAll(reminder.getKinds());
            }
        }
        if (coveredKinds.containsAll(top)) {
            return null;
        }
        return new NearbySuggestion(top);
    }
}
