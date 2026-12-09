package com.myapp.quicknotes.data;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.DayOfWeek;
import java.time.LocalDateTime;

public class TimeWindowTest {
    // Monday 2026-10-26
    private static LocalDateTime mon(int hour, int min) {
        return LocalDateTime.of(2026, 10, 26, hour, min);
    }

    // Saturday 2026-10-31
    private static LocalDateTime sat(int hour, int min) {
        return LocalDateTime.of(2026, 10, 31, hour, min);
    }

    @Test
    public void emptyWindowIsAlwaysActive() {
        assertFalse(TimeWindow.NONE.isEmpty() == false);
        assertTrue(TimeWindow.isActive(null, null, DaysOfWeek.NONE, mon(3, 0)));
        assertTrue(TimeWindow.isActive(null, null, TimeWindow.ALL_DAYS, sat(23, 59)));
    }

    @Test
    public void afterOnlyWindow() {
        int sixPm = TimeWindow.minutesOf(18, 0);
        assertFalse(TimeWindow.isActive(sixPm, null, DaysOfWeek.NONE, mon(17, 59)));
        assertTrue(TimeWindow.isActive(sixPm, null, DaysOfWeek.NONE, mon(18, 0)));
        assertTrue(TimeWindow.isActive(sixPm, null, DaysOfWeek.NONE, mon(23, 30)));
    }

    @Test
    public void beforeOnlyWindow() {
        int fivePm = TimeWindow.minutesOf(17, 0);
        assertTrue(TimeWindow.isActive(null, fivePm, DaysOfWeek.NONE, mon(8, 0)));
        assertTrue(TimeWindow.isActive(null, fivePm, DaysOfWeek.NONE, mon(17, 0)));
        assertFalse(TimeWindow.isActive(null, fivePm, DaysOfWeek.NONE, mon(17, 1)));
    }

    @Test
    public void daytimeRangeWindow() {
        int nineAm = TimeWindow.minutesOf(9, 0);
        int fivePm = TimeWindow.minutesOf(17, 0);
        assertFalse(TimeWindow.isActive(nineAm, fivePm, DaysOfWeek.NONE, mon(8, 59)));
        assertTrue(TimeWindow.isActive(nineAm, fivePm, DaysOfWeek.NONE, mon(12, 30)));
        assertFalse(TimeWindow.isActive(nineAm, fivePm, DaysOfWeek.NONE, mon(17, 1)));
    }

    @Test
    public void overnightRangeWindowWrapsPastMidnight() {
        int tenPm = TimeWindow.minutesOf(22, 0);
        int sixAm = TimeWindow.minutesOf(6, 0);
        assertTrue(TimeWindow.isActive(tenPm, sixAm, DaysOfWeek.NONE, mon(23, 15)));
        assertTrue(TimeWindow.isActive(tenPm, sixAm, DaysOfWeek.NONE, mon(2, 0)));
        assertFalse(TimeWindow.isActive(tenPm, sixAm, DaysOfWeek.NONE, mon(12, 0)));
    }

    @Test
    public void dayMaskFiltersByDayOfWeek() {
        int nineAm = TimeWindow.minutesOf(9, 0);
        assertTrue(TimeWindow.isActive(nineAm, null, TimeWindow.WEEKDAYS, mon(10, 0)));
        assertFalse(TimeWindow.isActive(nineAm, null, TimeWindow.WEEKDAYS, sat(10, 0)));
        assertTrue(TimeWindow.isActive(null, null, TimeWindow.WEEKENDS, sat(10, 0)));
        assertFalse(TimeWindow.isActive(null, null, TimeWindow.WEEKENDS, mon(10, 0)));
        int monOnly = DaysOfWeek.of(DayOfWeek.MONDAY);
        assertTrue(TimeWindow.isActive(null, null, monOnly, mon(10, 0)));
        assertFalse(TimeWindow.isActive(null, null, monOnly, sat(10, 0)));
    }
}
