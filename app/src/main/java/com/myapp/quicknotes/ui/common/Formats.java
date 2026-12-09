package com.myapp.quicknotes.ui.common;

import android.content.Context;

import com.myapp.quicknotes.R;

import java.text.DateFormat;
import java.text.DecimalFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

// Dates and times as shown to the user, following the device's locale.
public final class Formats {
    private Formats() {
    }

    public static String date(long millis) {
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(millis));
    }

    public static String dateTime(long millis) {
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(new Date(millis));
    }

    public static String time(long millis) {
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(new Date(millis));
    }

    // Formats minutes-since-midnight [0..1439] in the device's short time format, e.g. "6:00 PM".
    public static String timeOfDay(int minutesSinceMidnight) {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.set(java.util.Calendar.HOUR_OF_DAY, minutesSinceMidnight / 60);
        cal.set(java.util.Calendar.MINUTE, minutesSinceMidnight % 60);
        cal.set(java.util.Calendar.SECOND, 0);
        return DateFormat.getTimeInstance(DateFormat.SHORT).format(cal.getTime());
    }

    // "250 m" below a kilometre, "1.5 km" from there on.
    public static String distance(Context context, float meters) {
        if (meters < 1000) {
            return context.getString(R.string.distance_meters, Math.round(meters));
        }
        return context.getString(R.string.distance_kilometers,
                new DecimalFormat("0.#").format(meters / 1000));
    }

    // "gift shop" → "Gift shop".
    public static String capitalized(String text) {
        if (text.isEmpty()) {
            return text;
        }
        return text.substring(0, 1).toUpperCase(Locale.getDefault()) + text.substring(1);
    }

    // Kinds of place as a list in words: "pharmacy", "pharmacy or supermarket",
    // "gift shop, department store or mall".
    public static String kinds(Context context, List<String> kinds) {
        if (kinds.size() <= 1) {
            return kinds.isEmpty() ? "" : kinds.get(0);
        }
        String allButLast = String.join(", ", kinds.subList(0, kinds.size() - 1));
        return context.getString(R.string.kinds_or, allButLast, kinds.get(kinds.size() - 1));
    }
}
