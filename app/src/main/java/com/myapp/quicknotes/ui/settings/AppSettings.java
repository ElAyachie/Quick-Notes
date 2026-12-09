package com.myapp.quicknotes.ui.settings;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.preference.PreferenceManager;

import com.myapp.quicknotes.R;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.TimeUnit;

// User-configurable reminder and nearby-errand defaults, stored in the app's default preferences
// so SettingsFragment manages them directly.
public final class AppSettings {
    public static final String KEY_SNOOZE_SHORT_MINUTES = "snooze_short_minutes";
    public static final String KEY_SNOOZE_LONG_MINUTES = "snooze_long_minutes";
    public static final String KEY_DEFAULT_GEOFENCE_RADIUS = "default_geofence_radius";
    public static final String KEY_NEARBY_QUIET_MINUTES = "nearby_quiet_minutes";
    public static final String KEY_NEARBY_ALERT_RADIUS = "nearby_alert_radius";
    public static final String KEY_NEARBY_PAUSED_UNTIL = "nearby_paused_until";
    public static final String KEY_NEARBY_PAUSED_TODAY = "nearby_paused_today";
    public static final String KEY_NOTE_SORT = "note_sort_order";

    public enum NoteSort {
        UPDATED,
        TITLE,
        CREATED,
    }

    public static final int DEFAULT_SNOOZE_SHORT_MINUTES = 10;
    public static final int DEFAULT_SNOOZE_LONG_MINUTES = 60;
    public static final float DEFAULT_GEOFENCE_RADIUS_METERS = 200f;
    public static final int DEFAULT_NEARBY_QUIET_MINUTES = 120;
    public static final float DEFAULT_NEARBY_ALERT_RADIUS_METERS = 300f;

    private AppSettings() {
    }

    public static int shortSnoozeMinutes(Context context) {
        return readInt(context, KEY_SNOOZE_SHORT_MINUTES, DEFAULT_SNOOZE_SHORT_MINUTES);
    }

    public static long shortSnoozeMillis(Context context) {
        return TimeUnit.MINUTES.toMillis(shortSnoozeMinutes(context));
    }

    public static int longSnoozeMinutes(Context context) {
        return readInt(context, KEY_SNOOZE_LONG_MINUTES, DEFAULT_SNOOZE_LONG_MINUTES);
    }

    public static long longSnoozeMillis(Context context) {
        return TimeUnit.MINUTES.toMillis(longSnoozeMinutes(context));
    }

    public static float defaultGeofenceRadiusMeters(Context context) {
        int value = readInt(context, KEY_DEFAULT_GEOFENCE_RADIUS,
                Math.round(DEFAULT_GEOFENCE_RADIUS_METERS));
        return Math.max(100f, Math.min(2000f, value));
    }

    public static long nearbyQuietMillis(Context context) {
        return TimeUnit.MINUTES.toMillis(
                readInt(context, KEY_NEARBY_QUIET_MINUTES, DEFAULT_NEARBY_QUIET_MINUTES));
    }

    public static float nearbyAlertRadiusMeters(Context context) {
        int value = readInt(context, KEY_NEARBY_ALERT_RADIUS,
                Math.round(DEFAULT_NEARBY_ALERT_RADIUS_METERS));
        return Math.max(100f, Math.min(1000f, value));
    }

    public static boolean isNearbyPaused(Context context, long now) {
        return prefs(context).getLong(KEY_NEARBY_PAUSED_UNTIL, 0L) > now;
    }

    public static void setNearbyPausedForToday(Context context, boolean paused) {
        long until = paused
                ? tomorrowMidnightMillis(System.currentTimeMillis(), ZoneId.systemDefault())
                : 0L;
        prefs(context).edit()
                .putLong(KEY_NEARBY_PAUSED_UNTIL, until)
                .putBoolean(KEY_NEARBY_PAUSED_TODAY, paused)
                .apply();
    }

    // The start of tomorrow in local time, so "Pause for today" resumes automatically the next
    // morning.
    public static long tomorrowMidnightMillis(long now, ZoneId zone) {
        LocalDate tomorrow = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().plusDays(1);
        return tomorrow.atStartOfDay(zone).toInstant().toEpochMilli();
    }

    // Notification button label for a snooze duration, e.g. "In 10 min", "In 1 hour", "In 2 hours".
    public static String snoozeLabel(Context context, int minutes) {
        if (minutes >= 60 && minutes % 60 == 0) {
            int hours = minutes / 60;
            return context.getResources().getQuantityString(R.plurals.snooze_in_hours, hours,
                    hours);
        }
        return context.getString(R.string.snooze_in_minutes, minutes);
    }

    public static NoteSort noteSort(Context context) {
        String raw = prefs(context).getString(KEY_NOTE_SORT, NoteSort.UPDATED.name());
        try {
            return NoteSort.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return NoteSort.UPDATED;
        }
    }

    public static void setNoteSort(Context context, NoteSort sort) {
        prefs(context).edit().putString(KEY_NOTE_SORT, sort.name()).apply();
    }

    private static int readInt(Context context, String key, int fallback) {
        String raw = prefs(context).getString(key, null);
        if (raw == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static SharedPreferences prefs(Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context);
    }
}
