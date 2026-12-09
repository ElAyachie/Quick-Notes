package com.myapp.quicknotes.command;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.TimeWindow;

import java.time.DayOfWeek;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Reads an optional active time/day window attached to a place or nearby request:
// "after 6pm", "before 9:30 pm", "between 9am and 5pm", "from 8am to 6pm",
// "on weekdays", "on weekends", "on Mondays and Fridays", "in the evening".
// Only called by RuleCommandReader when the sentence names a place or nearby kind.
public final class SpokenWindow {
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Map<String, DayOfWeek> WEEKDAYS = new HashMap<>();

    static {
        for (DayOfWeek day : DayOfWeek.values()) {
            WEEKDAYS.put(day.name().toLowerCase(Locale.ROOT), day);
        }
        WEEKDAYS.put("tues", DayOfWeek.TUESDAY);
        WEEKDAYS.put("weds", DayOfWeek.WEDNESDAY);
        WEEKDAYS.put("thurs", DayOfWeek.THURSDAY);
    }

    private static final String CLOCK = "(?:(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?\\s?m\\.?|"
            + "(\\d{1,2}):(\\d{2})|"
            + "(noon|midday|midnight)|"
            + "(\\d{1,2})\\s*o'?\\s?clock)";
    private static final String WEEKDAY = "(monday|tuesday|wednesday|thursday|friday|saturday|"
            + "sunday|tues|weds|thurs)";

    private static final Pattern BETWEEN = Pattern.compile(
            "\\b(?:between\\s+" + CLOCK + "\\s+and\\s+" + CLOCK
                    + "|from\\s+" + CLOCK + "\\s+(?:to|until|til|-)\\s+" + CLOCK + ")\\b",
            FLAGS);
    private static final Pattern AFTER = Pattern.compile("\\bafter\\s+" + CLOCK + "\\b", FLAGS);
    private static final Pattern BEFORE = Pattern.compile(
            "\\b(?:before|until|by)\\s+" + CLOCK + "\\b", FLAGS);
    private static final Pattern WEEKDAYS_PATTERN = Pattern.compile(
            "\\b(?:on\\s+)?weekdays\\b", FLAGS);
    private static final Pattern WEEKENDS_PATTERN = Pattern.compile(
            "\\b(?:on\\s+)?weekends\\b", FLAGS);
    private static final Pattern SPECIFIC_DAYS = Pattern.compile(
            "\\bon\\s+" + WEEKDAY + "s?(?:\\s*(?:,\\s*and|,|and|&)\\s*" + WEEKDAY + "s?)*\\b",
            FLAGS);
    private static final Pattern PART_WINDOW = Pattern.compile(
            "\\b(?:in\\s+the\\s+(morning|afternoon|evening)|at\\s+(night))\\b", FLAGS);

    private SpokenWindow() {
    }

    public static final class Found {
        public final TimeWindow window;
        public final String rest;

        Found(TimeWindow window, String rest) {
            this.window = window;
            this.rest = rest;
        }
    }

    public static Found find(String input) {
        String text = input;
        Integer startMin = null;
        Integer endMin = null;
        int days = DaysOfWeek.NONE;

        Matcher m = BETWEEN.matcher(text);
        if (m.find()) {
            // Two pairs of CLOCK (each CLOCK has 7 capture groups).
            if (m.group(1) != null || m.group(4) != null || m.group(6) != null
                    || m.group(7) != null) {
                startMin = parseClock(m, 1);
                endMin = parseClock(m, 8);
            } else {
                startMin = parseClock(m, 15);
                endMin = parseClock(m, 22);
            }
            text = remove(text, m);
        } else {
            m = AFTER.matcher(text);
            if (m.find()) {
                startMin = parseClock(m, 1);
                text = remove(text, m);
            }
            m = BEFORE.matcher(text);
            if (m.find()) {
                endMin = parseClock(m, 1);
                text = remove(text, m);
            }
        }

        if (startMin == null && endMin == null) {
            m = PART_WINDOW.matcher(text);
            if (m.find()) {
                String part = (m.group(1) != null ? m.group(1) : m.group(2))
                        .toLowerCase(Locale.ROOT);
                switch (part) {
                    case "morning":
                        startMin = TimeWindow.minutesOf(6, 0);
                        endMin = TimeWindow.minutesOf(12, 0);
                        break;
                    case "afternoon":
                        startMin = TimeWindow.minutesOf(12, 0);
                        endMin = TimeWindow.minutesOf(17, 0);
                        break;
                    case "evening":
                        startMin = TimeWindow.minutesOf(17, 0);
                        endMin = TimeWindow.minutesOf(22, 0);
                        break;
                    default:
                        startMin = TimeWindow.minutesOf(20, 0);
                        endMin = TimeWindow.minutesOf(6, 0);
                        break;
                }
                text = remove(text, m);
            }
        }

        m = WEEKDAYS_PATTERN.matcher(text);
        if (m.find()) {
            days |= TimeWindow.WEEKDAYS;
            text = remove(text, m);
        }
        m = WEEKENDS_PATTERN.matcher(text);
        if (m.find()) {
            days |= TimeWindow.WEEKENDS;
            text = remove(text, m);
        }
        m = SPECIFIC_DAYS.matcher(text);
        if (m.find()) {
            Matcher day = Pattern.compile(WEEKDAY, FLAGS).matcher(m.group());
            while (day.find()) {
                DayOfWeek dow = WEEKDAYS.get(day.group(1).toLowerCase(Locale.ROOT));
                if (dow != null) {
                    days = DaysOfWeek.with(days, dow, true);
                }
            }
            text = remove(text, m);
        }

        return new Found(new TimeWindow(startMin, endMin, days),
                text.replaceAll("\\s+", " ").trim());
    }

    @Nullable
    private static Integer parseClock(Matcher m, int offset) {
        if (m.group(offset) != null) {
            int hour = Integer.parseInt(m.group(offset)) % 12;
            if (m.group(offset + 2).equalsIgnoreCase("p")) {
                hour += 12;
            }
            int minute = m.group(offset + 1) != null ? Integer.parseInt(m.group(offset + 1)) : 0;
            return TimeWindow.minutesOf(hour, minute);
        }
        if (m.group(offset + 3) != null) {
            int hour = Integer.parseInt(m.group(offset + 3));
            int minute = Integer.parseInt(m.group(offset + 4));
            return TimeWindow.minutesOf(hour, minute);
        }
        if (m.group(offset + 5) != null) {
            return m.group(offset + 5).equalsIgnoreCase("midnight")
                    ? TimeWindow.minutesOf(23, 59) : TimeWindow.minutesOf(12, 0);
        }
        if (m.group(offset + 6) != null) {
            int hour = Integer.parseInt(m.group(offset + 6));
            if (hour >= 1 && hour <= 6) {
                hour += 12;
            }
            return TimeWindow.minutesOf(hour, 0);
        }
        return null;
    }

    private static String remove(String text, Matcher m) {
        return text.substring(0, m.start()) + " " + text.substring(m.end());
    }
}
