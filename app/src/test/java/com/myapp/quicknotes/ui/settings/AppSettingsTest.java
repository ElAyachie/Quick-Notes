package com.myapp.quicknotes.ui.settings;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

public class AppSettingsTest {
    @Test
    public void tomorrowMidnightLandsAtNextLocalMidnight() {
        ZoneId zone = ZoneId.of("America/New_York");
        long now = ZonedDateTime.of(2026, 12, 8, 15, 30, 0, 0, zone).toInstant().toEpochMilli();
        long expected = ZonedDateTime.of(2026, 12, 9, 0, 0, 0, 0, zone).toInstant().toEpochMilli();
        assertEquals(expected, AppSettings.tomorrowMidnightMillis(now, zone));
    }
}
