package com.myapp.quicknotes.ui.reminders;

import static org.junit.Assert.assertEquals;

import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.PlaceTrigger;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.data.Repeat;

import org.junit.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ErrandPinsTest {
    private static final LocalDateTime WEDNESDAY_3PM = LocalDateTime.of(2026, 12, 2, 15, 0);

    @Test
    public void buildsLocationAndNearbyPinsWithOpenClosedStatusAndFilters() {
        Reminder loc = Reminder.atPlace(1, 42.35, -71.08, 200, "Home",
                PlaceTrigger.ARRIVING, Repeat.NONE).withId(10);
        Reminder nearby = Reminder.nearAny(2, Collections.singletonList("pharmacy")).withId(20);
        List<ReminderWithNote> upcoming = Arrays.asList(
                new ReminderWithNote(loc, "Keys"),
                new ReminderWithNote(nearby, "Prescription"));

        KindPlace open = new KindPlace(1, "t", "pharmacy", "n1", "CVS", 42.351, -71.08,
                "Mo-Sa 08:00-22:00");
        KindPlace closed = new KindPlace(2, "t", "pharmacy", "n2", "Old Apothecary", 42.352, -71.08,
                "Mo-Tu 09:00-17:00");
        KindPlace skipped = new KindPlace(3, "t", "pharmacy", "n3", "Skipped", 42.353, -71.08,
                null);

        List<NearbyAlert> alerts = Collections.singletonList(
                NearbyAlert.skipped(20, "n3", 1000L));

        List<ErrandPins.Pin> pins = ErrandPins.build(
                upcoming, Arrays.asList(open, closed, skipped), alerts,
                42.35, -71.08, WEDNESDAY_3PM, 60);

        assertEquals(3, pins.size());
        assertEquals(ErrandPins.PinType.LOCATION, pins.get(0).type);
        assertEquals(ErrandPins.OpenStatus.OPEN, pins.get(1).openStatus);
        assertEquals("CVS", pins.get(1).placeName);
        assertEquals(ErrandPins.OpenStatus.CLOSED, pins.get(2).openStatus);

        assertEquals(2, ErrandPins.filter(pins, ErrandPins.Filter.OPEN_ONLY).size());
        assertEquals(1, ErrandPins.filter(pins, ErrandPins.Filter.LOCATION_ONLY).size());
        assertEquals(2, ErrandPins.filter(pins, ErrandPins.Filter.NEARBY_ONLY).size());
    }
}
