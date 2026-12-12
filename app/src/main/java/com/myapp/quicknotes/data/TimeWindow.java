package com.myapp.quicknotes.data;

import androidx.annotation.Nullable;

import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.LocalTime;

// Optional active hours and days of the week for a location or nearby reminder, e.g.
// "after 6:00 PM", "9:00 AM–5:00 PM", "Weekdays", or both combined.
// startMin and endMin are minutes since midnight [0, 1439]; null means open-ended on that side.
// daysMask is a DaysOfWeek bitmask; DaysOfWeek.NONE (0) means every day.
public final class TimeWindow {
    public static final int WEEKDAYS = DaysOfWeek.of(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY);
    public static final int WEEKENDS = DaysOfWeek.of(
            DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);
    public static final int ALL_DAYS = DaysOfWeek.of(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY);

    @Nullable
    public final Integer startMin;
    @Nullable
    public final Integer endMin;
    public final int daysMask;

    public TimeWindow(@Nullable Integer startMin, @Nullable Integer endMin, int daysMask) {
        this.startMin = normalizeMinutes(startMin);
        this.endMin = normalizeMinutes(endMin);
        this.daysMask = daysMask == ALL_DAYS ? DaysOfWeek.NONE : daysMask;
    }

    public static final TimeWindow NONE = new TimeWindow(null, null, DaysOfWeek.NONE);

    public boolean isEmpty() {
        return !hasWindow(startMin, endMin, daysMask);
    }

    public static boolean hasWindow(@Nullable Integer startMin, @Nullable Integer endMin,
                                    int daysMask) {
        return startMin != null || endMin != null
                || (daysMask != DaysOfWeek.NONE && daysMask != ALL_DAYS);
    }

    public static int minutesOf(int hour, int minute) {
        return Math.max(0, Math.min(23, hour)) * 60 + Math.max(0, Math.min(59, minute));
    }

    public static LocalTime localTimeOf(int minutes) {
        int clamped = Math.max(0, Math.min(23 * 60 + 59, minutes));
        return LocalTime.of(clamped / 60, clamped % 60);
    }

    // True when `now` falls within the configured days and time range (or when no window is set).
    public static boolean isActive(@Nullable Integer startMin, @Nullable Integer endMin,
                                   int daysMask, LocalDateTime now) {
        if (daysMask != DaysOfWeek.NONE && daysMask != ALL_DAYS
                && !DaysOfWeek.contains(daysMask, now.getDayOfWeek())) {
            return false;
        }
        if (startMin == null && endMin == null) {
            return true;
        }
        int nowMin = now.getHour() * 60 + now.getMinute();
        if (startMin != null && endMin != null) {
            if (startMin <= endMin) {
                return nowMin >= startMin && nowMin <= endMin;
            }
            // Overnight range, e.g. 22:00 to 06:00.
            return nowMin >= startMin || nowMin <= endMin;
        }
        if (startMin != null) {
            return nowMin >= startMin;
        }
        return nowMin <= endMin;
    }

    @Nullable
    private static Integer normalizeMinutes(@Nullable Integer minutes) {
        if (minutes == null) {
            return null;
        }
        return Math.max(0, Math.min(23 * 60 + 59, minutes));
    }
}
