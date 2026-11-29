package com.myapp.quicknotes.places;

import androidx.annotation.Nullable;

import java.io.StringReader;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ch.poole.openinghoursparser.OpeningHoursParser;
import ch.poole.openinghoursparser.ParseException;
import io.leonard.OpeningHoursEvaluator;

// Whether a place is open, from the opening hours OpenStreetMap records for it
// ("Mo-Fr 08:00-20:00; Sa 09:00-18:00; Su off").
public final class OpeningHours {
    private OpeningHours() {
    }

    // True or false when the hours say; null when there are none or they can't be read, so the
    // place is treated as possibly open. Public holidays ("PH off") aren't known to the reader and
    // count as ordinary days.
    @Nullable
    public static Boolean isOpen(@Nullable String hours, LocalDateTime at) {
        if (hours == null || hours.trim().isEmpty()) {
            return null;
        }
        try {
            // Not strict: OpenStreetMap is written by hand, and small slips are common.
            boolean open = OpeningHoursEvaluator.isOpenAt(at,
                    new OpeningHoursParser(new StringReader(hours)).rules(false));
            // The evaluator doesn't carry the evening's hours past midnight ("18:00-02:00" reads
            // as closed at 1 am), so with such hours "closed" isn't to be trusted.
            if (!open && runsPastMidnight(hours)) {
                return null;
            }
            return open;
        } catch (ParseException | RuntimeException e) {
            return null;
        }
    }

    private static boolean runsPastMidnight(String hours) {
        Matcher range = TIME_RANGE.matcher(hours);
        while (range.find()) {
            int from = Integer.parseInt(range.group(1)) * 60 + Integer.parseInt(range.group(2));
            int to = Integer.parseInt(range.group(3)) * 60 + Integer.parseInt(range.group(4));
            if (to <= from || to > 24 * 60) {
                return true;
            }
        }
        return false;
    }

    private static final Pattern TIME_RANGE =
            Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})");
}
