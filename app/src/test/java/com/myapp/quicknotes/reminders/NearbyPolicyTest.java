package com.myapp.quicknotes.reminders;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.SavedPlace;

import org.junit.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class NearbyPolicyTest {
    // Driving east along Boylston Street, Boston, at 13 m/s (about 47 km/h).
    private static final double LAT = 42.3500;
    private static final double LON = -71.0800;
    private static final float EAST = 90;
    private static final NearbyPolicy.Fix DRIVING_EAST = new NearbyPolicy.Fix(LAT, LON, EAST, 13f);
    // A Wednesday afternoon.
    private static final LocalDateTime WEDNESDAY_3PM = LocalDateTime.of(2026, 12, 2, 15, 0);
    private static final long NOW = 1_800_000_000_000L;

    private static final Reminder GIFT = reminder(1, "gift shop", "department store");
    private static final Reminder MEDICINE = reminder(2, "pharmacy");

    private static Reminder reminder(long id, String... kinds) {
        return Reminder.nearAny(10 + id, Arrays.asList(kinds)).withId(id);
    }

    // About `east` and `north` metres from the user.
    private static KindPlace place(String osmId, String kind, double east, double north,
                                   String hours) {
        double lat = LAT + north / 111_320.0;
        double lon = LON + east / (111_320.0 * Math.cos(Math.toRadians(LAT)));
        return new KindPlace(0, "846,-1422", kind, osmId, osmId, lat, lon, hours);
    }

    private static List<NearbyPolicy.Alert> choose(List<Reminder> waiting, List<KindPlace> entered,
                                                   List<NearbyAlert> history,
                                                   NearbyPolicy.Fix here) {
        return NearbyPolicy.choose(waiting, entered, history, here,
                Collections.emptyList(), WEDNESDAY_3PM, NOW);
    }

    @Test
    public void aPlaceAheadSetsTheReminderOff() {
        KindPlace ahead = place("n1", "gift shop", 250, 60, null);
        List<NearbyPolicy.Alert> alerts = choose(Collections.singletonList(GIFT),
                Collections.singletonList(ahead), Collections.emptyList(), DRIVING_EAST);
        assertEquals(1, alerts.size());
        assertEquals(GIFT, alerts.get(0).reminder);
        assertEquals(ahead, alerts.get(0).place);
        assertEquals(257, alerts.get(0).distanceMeters, 2);
    }

    @Test
    public void aPlaceBehindADriverDoesNot() {
        KindPlace behind = place("n1", "gift shop", -250, 60, null);
        KindPlace beside = place("n2", "gift shop", 0, 250, null);
        assertTrue(choose(Collections.singletonList(GIFT), Arrays.asList(behind, beside),
                Collections.emptyList(), DRIVING_EAST).isEmpty());
    }

    @Test
    public void directionIsIgnoredWhenWalkingOrUnknown() {
        KindPlace behind = place("n1", "gift shop", -250, 60, null);
        NearbyPolicy.Fix walking = new NearbyPolicy.Fix(LAT, LON, EAST, 1.4f);
        NearbyPolicy.Fix noBearing = new NearbyPolicy.Fix(LAT, LON, null, 13f);
        NearbyPolicy.Fix noSpeed = new NearbyPolicy.Fix(LAT, LON, EAST, null);
        for (NearbyPolicy.Fix fix : Arrays.asList(walking, noBearing, noSpeed)) {
            assertEquals(1, choose(Collections.singletonList(GIFT),
                    Collections.singletonList(behind), Collections.emptyList(), fix).size());
        }
    }

    @Test
    public void onlyKindsTheReminderWaitsFor() {
        KindPlace pharmacy = place("n1", "pharmacy", 200, 0, null);
        List<NearbyPolicy.Alert> alerts = choose(Arrays.asList(GIFT, MEDICINE),
                Collections.singletonList(pharmacy), Collections.emptyList(), DRIVING_EAST);
        assertEquals(1, alerts.size());
        assertEquals(MEDICINE, alerts.get(0).reminder);
    }

    @Test
    public void theNearestSuitablePlaceIsNamed() {
        KindPlace far = place("n1", "department store", 280, 0, null);
        KindPlace near = place("n2", "gift shop", 120, 0, null);
        List<NearbyPolicy.Alert> alerts = choose(Collections.singletonList(GIFT),
                Arrays.asList(far, near), Collections.emptyList(), DRIVING_EAST);
        assertEquals(near, alerts.get(0).place);
    }

    @Test
    public void staysQuietForTwoHoursAfterGoingOff() {
        KindPlace shop = place("n1", "gift shop", 200, 0, null);
        List<NearbyAlert> recently = Collections.singletonList(
                NearbyAlert.alerted(GIFT.getId(), "n9", NOW - TimeUnit.MINUTES.toMillis(30)));
        assertTrue(choose(Collections.singletonList(GIFT), Collections.singletonList(shop),
                recently, DRIVING_EAST).isEmpty());
        List<NearbyAlert> earlier = Collections.singletonList(
                NearbyAlert.alerted(GIFT.getId(), "n9", NOW - TimeUnit.HOURS.toMillis(3)));
        assertEquals(1, choose(Collections.singletonList(GIFT), Collections.singletonList(shop),
                earlier, DRIVING_EAST).size());
    }

    @Test
    public void anotherRemindersAlertDoesNotQuietThisOne() {
        KindPlace shop = place("n1", "gift shop", 200, 0, null);
        List<NearbyAlert> other = Collections.singletonList(
                NearbyAlert.alerted(MEDICINE.getId(), "n9", NOW - 1000));
        assertEquals(1, choose(Collections.singletonList(GIFT), Collections.singletonList(shop),
                other, DRIVING_EAST).size());
    }

    @Test
    public void notThisOneRulesOutThePlaceForThatReminderOnly() {
        KindPlace skippedShop = place("n1", "gift shop", 100, 0, null);
        KindPlace otherShop = place("n2", "gift shop", 250, 0, null);
        List<NearbyAlert> skipped = Collections.singletonList(
                NearbyAlert.skipped(GIFT.getId(), "n1", NOW - TimeUnit.DAYS.toMillis(5)));
        List<NearbyPolicy.Alert> alerts = choose(Collections.singletonList(GIFT),
                Arrays.asList(skippedShop, otherShop), skipped, DRIVING_EAST);
        assertEquals(otherShop, alerts.get(0).place);
        // A skip is not an alert: it doesn't keep the reminder quiet.
        assertTrue(choose(Collections.singletonList(GIFT),
                Collections.singletonList(skippedShop), skipped, DRIVING_EAST).isEmpty());
    }

    @Test
    public void closedPlacesAreLeftOutAndUnknownHoursCountAsOpen() {
        KindPlace closed = place("n1", "gift shop", 100, 0, "Mo-Tu 09:00-17:00");
        KindPlace open = place("n2", "gift shop", 200, 0, "Mo-Sa 10:00-20:00");
        KindPlace unknown = place("n3", "gift shop", 150, 0, "ask the owner");
        List<NearbyPolicy.Alert> alerts = choose(Collections.singletonList(GIFT),
                Arrays.asList(closed, open), Collections.emptyList(), DRIVING_EAST);
        assertEquals(open, alerts.get(0).place);
        alerts = choose(Collections.singletonList(GIFT), Arrays.asList(closed, open, unknown),
                Collections.emptyList(), DRIVING_EAST);
        assertEquals(unknown, alerts.get(0).place);
    }

    @Test
    public void nothingAtHome() {
        KindPlace nextDoor = place("n1", "pharmacy", 60, 0, null);
        List<SavedPlace> saved = Arrays.asList(new SavedPlace(1, "Work", 42.36, -71.06),
                new SavedPlace(2, " home ", LAT, LON));
        assertTrue(NearbyPolicy.choose(Collections.singletonList(MEDICINE),
                Collections.singletonList(nextDoor), Collections.emptyList(),
                new NearbyPolicy.Fix(LAT, LON, null, null), saved, WEDNESDAY_3PM, NOW)
                .isEmpty());
        NearbyPolicy.Fix out = new NearbyPolicy.Fix(LAT + 0.01, LON, null, null);
        assertFalse(NearbyPolicy.isAtHome(out, saved));
    }

    @Test
    public void watchesTheNearestWantedPlacesOnce() {
        KindPlace far = place("n1", "gift shop", 2000, 0, null);
        KindPlace near = place("n2", "pharmacy", 100, 0, null);
        KindPlace nearAsGift = place("n2", "gift shop", 100, 0, null);
        KindPlace unwanted = place("n3", "bakery", 50, 0, null);
        KindPlace middle = place("n4", "department store", 0, -500, null);
        List<KindPlace> watched = NearbyPolicy.placesToWatch(Arrays.asList(GIFT, MEDICINE),
                Arrays.asList(far, near, nearAsGift, unwanted, middle), Collections.emptyList(),
                DRIVING_EAST, 10);
        assertEquals(Arrays.asList(near, middle, far), watched);
        assertEquals(Collections.singletonList(near), NearbyPolicy.placesToWatch(
                Arrays.asList(GIFT, MEDICINE), Arrays.asList(far, near, middle),
                Collections.emptyList(), DRIVING_EAST, 1));
    }

    @Test
    public void aPlaceEveryReminderRuledOutIsNotWatched() {
        KindPlace shop = place("n1", "gift shop", 100, 0, null);
        List<NearbyAlert> history = new ArrayList<>();
        history.add(NearbyAlert.skipped(GIFT.getId(), "n1", NOW));
        assertTrue(NearbyPolicy.placesToWatch(Collections.singletonList(GIFT),
                Collections.singletonList(shop), history, DRIVING_EAST, 10).isEmpty());
        Reminder alsoGift = reminder(3, "gift shop");
        assertEquals(1, NearbyPolicy.placesToWatch(Arrays.asList(GIFT, alsoGift),
                Collections.singletonList(shop), history, DRIVING_EAST, 10).size());
    }

    @Test
    public void bearings() {
        assertEquals(0, NearbyPolicy.bearingDegrees(LAT, LON, LAT + 0.01, LON), 0.1);
        assertEquals(90, NearbyPolicy.bearingDegrees(LAT, LON, LAT, LON + 0.01), 0.1);
        assertEquals(180, NearbyPolicy.bearingDegrees(LAT, LON, LAT - 0.01, LON), 0.1);
        assertEquals(270, NearbyPolicy.bearingDegrees(LAT, LON, LAT, LON - 0.01), 0.1);
    }

    @Test
    public void aheadAcrossNorth() {
        NearbyPolicy.Fix northish = new NearbyPolicy.Fix(LAT, LON, 350f, 13f);
        assertTrue(NearbyPolicy.isAhead(northish, place("n1", "pharmacy", 50, 200, null)));
        assertFalse(NearbyPolicy.isAhead(northish, place("n1", "pharmacy", 50, -200, null)));
    }

    @Test
    public void customQuietZoneMutesAnySavedPlaceAndCanUnmuteHome() {
        KindPlace nextDoor = place("n1", "pharmacy", 60, 0, null);
        SavedPlace mutedWork = new SavedPlace(1, "Work", LAT, LON, true);
        assertTrue(NearbyPolicy.choose(Collections.singletonList(MEDICINE),
                Collections.singletonList(nextDoor), Collections.emptyList(),
                new NearbyPolicy.Fix(LAT, LON, null, null), Collections.singletonList(mutedWork),
                WEDNESDAY_3PM, NOW).isEmpty());

        SavedPlace unmutedHome = new SavedPlace(2, "Home", LAT, LON, false);
        assertEquals(1, NearbyPolicy.choose(Collections.singletonList(MEDICINE),
                Collections.singletonList(nextDoor), Collections.emptyList(),
                new NearbyPolicy.Fix(LAT, LON, null, null), Collections.singletonList(unmutedHome),
                WEDNESDAY_3PM, NOW).size());
    }

    @Test
    public void pausedForTodayAndCustomQuietWindowAreRespected() {
        KindPlace shop = place("n1", "gift shop", 200, 0, null);
        assertTrue(NearbyPolicy.choose(Collections.singletonList(GIFT),
                Collections.singletonList(shop), Collections.emptyList(), DRIVING_EAST,
                Collections.emptyList(), WEDNESDAY_3PM, NOW, NearbyPolicy.QUIET_MILLIS, true)
                .isEmpty());

        List<NearbyAlert> fortyMinAgo = Collections.singletonList(
                NearbyAlert.alerted(GIFT.getId(), "n9", NOW - TimeUnit.MINUTES.toMillis(40)));
        assertEquals(1, NearbyPolicy.choose(Collections.singletonList(GIFT),
                Collections.singletonList(shop), fortyMinAgo, DRIVING_EAST,
                Collections.emptyList(), WEDNESDAY_3PM, NOW, TimeUnit.MINUTES.toMillis(30), false)
                .size());
    }

    @Test
    public void timeWindowFiltersNearbyReminders() {
        KindPlace shop = place("n1", "pharmacy", 200, 0, null);
        Reminder eveningOnly = MEDICINE.withWindow(
                new com.myapp.quicknotes.data.TimeWindow(18 * 60, null,
                        com.myapp.quicknotes.data.DaysOfWeek.NONE));
        // WEDNESDAY_3PM is outside "after 6pm".
        assertTrue(choose(Collections.singletonList(eveningOnly),
                Collections.singletonList(shop), Collections.emptyList(), DRIVING_EAST).isEmpty());

        Reminder weekdayAfternoon = MEDICINE.withWindow(
                new com.myapp.quicknotes.data.TimeWindow(12 * 60, 17 * 60,
                        com.myapp.quicknotes.data.TimeWindow.WEEKDAYS));
        assertEquals(1, choose(Collections.singletonList(weekdayAfternoon),
                Collections.singletonList(shop), Collections.emptyList(), DRIVING_EAST).size());
    }
}
