package com.myapp.quicknotes.reminders;

import android.content.Context;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;

import java.util.List;

// Checks whether anything on the device currently blocks waiting reminders from firing, so the
// Reminders screen can show a banner only when there is a real problem to fix.
public final class ReminderHealth {
    public enum Issue {
        NOTIFICATIONS_OFF,
        LOCATION_OFF,
        LOCATION_PERMISSION_MISSING,
        EXACT_ALARMS_OFF,
    }

    private ReminderHealth() {
    }

    @Nullable
    public static Issue check(Context context, List<Reminder> waiting,
                              ReminderNotifier notifier, ReminderScheduler scheduler) {
        boolean hasTime = false;
        boolean hasLocationOrNearby = false;
        for (Reminder reminder : waiting) {
            if (reminder.hasFired()) {
                continue;
            }
            if (reminder.getType() == ReminderType.TIME) {
                hasTime = true;
            } else {
                hasLocationOrNearby = true;
            }
        }
        boolean hasAny = hasTime || hasLocationOrNearby;
        return evaluate(hasAny, hasTime, hasLocationOrNearby,
                notifier.canNotify(),
                LocationAccess.isLocationOn(context),
                LocationAccess.canWatchPlaces(context),
                scheduler.canScheduleExactAlarms());
    }

    @Nullable
    static Issue evaluate(boolean hasAnyWaiting, boolean hasWaitingTime,
                          boolean hasWaitingLocationOrNearby, boolean canNotify,
                          boolean locationOn, boolean canWatchPlaces,
                          boolean canScheduleExactAlarms) {
        if (!hasAnyWaiting) {
            return null;
        }
        if (!canNotify) {
            return Issue.NOTIFICATIONS_OFF;
        }
        if (hasWaitingLocationOrNearby && !locationOn) {
            return Issue.LOCATION_OFF;
        }
        if (hasWaitingLocationOrNearby && !canWatchPlaces) {
            return Issue.LOCATION_PERMISSION_MISSING;
        }
        if (hasWaitingTime && !canScheduleExactAlarms) {
            return Issue.EXACT_ALARMS_OFF;
        }
        return null;
    }
}
