package com.myapp.quicknotes.places;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

// The pieces nearby reminders are built from: kinds of place, the map's tiles, opening hours and
// the kinds a note suggests.
public class NearbyPlacesSupportTest {
    // Monday 30 November 2026.
    private static final LocalDateTime MONDAY_10AM = LocalDateTime.of(2026, 11, 30, 10, 0);

    @Test
    public void everyKindOfferedCanBeLookedUp() {
        for (String kind : PlaceKinds.errandKinds()) {
            assertFalse(kind, PlaceKinds.tagsFor(kind).isEmpty());
        }
        assertEquals(Arrays.asList("amenity=pharmacy", "shop=chemist"),
                PlaceKinds.tagsFor("pharmacy"));
        assertEquals(Arrays.asList("shop=doityourself", "shop=hardware"),
                PlaceKinds.tagsFor("hardware store"));
    }

    @Test
    public void kindsByAnyOfTheirNames() {
        assertEquals("pharmacy", PlaceKinds.errandKindNamed("pharmacy"));
        assertEquals("pharmacy", PlaceKinds.errandKindNamed("Drugstores"));
        assertEquals("pharmacy", PlaceKinds.errandKindNamed("pharmacies"));
        assertEquals("gift shop", PlaceKinds.errandKindNamed("gift  shops"));
        assertEquals("café", PlaceKinds.errandKindNamed("cafe"));
        assertEquals("grocery store", PlaceKinds.errandKindNamed("grocery stores"));
        assertEquals("supermarket", PlaceKinds.errandKindNamed("supermarket"));
        assertEquals("cash machine", PlaceKinds.errandKindNamed("ATMs"));
        // Not somewhere one goes on an errand.
        assertNull(PlaceKinds.errandKindNamed("school"));
        assertNull(PlaceKinds.errandKindNamed("Walgreens"));
    }

    @Test
    public void tiles() {
        assertEquals("847,-1422", Tiles.of(42.3500, -71.0786));
        assertEquals("846,-1422", Tiles.of(42.3497, -71.0786));
        assertEquals("-678,3024", Tiles.of(-33.87, 151.2093));
        List<String> around = Tiles.around(42.3497, -71.0786);
        assertEquals(9, new HashSet<>(around).size());
        assertTrue(around.contains("846,-1422"));
        assertTrue(around.contains("845,-1423"));
        assertTrue(around.contains("847,-1421"));
        double[] edges = Tiles.bounds("846,-1422");
        assertEquals(42.30, edges[0], 1e-9);
        assertEquals(-71.10, edges[1], 1e-9);
        assertEquals(42.35, edges[2], 1e-9);
        assertEquals(-71.05, edges[3], 1e-9);
    }

    @Test
    public void openingHours() {
        assertEquals(Boolean.TRUE, OpeningHours.isOpen("24/7", MONDAY_10AM));
        assertEquals(Boolean.TRUE, OpeningHours.isOpen("Mo-Fr 09:00-17:00", MONDAY_10AM));
        assertEquals(Boolean.FALSE, OpeningHours.isOpen("Mo-Fr 09:00-17:00",
                MONDAY_10AM.withHour(18)));
        assertEquals(Boolean.FALSE, OpeningHours.isOpen("Mo-Fr 09:00-17:00",
                MONDAY_10AM.minusDays(1)));
        assertEquals(Boolean.TRUE, OpeningHours.isOpen("Su 11:00-19:00; Mo-Sa 11:00-20:00",
                MONDAY_10AM.withHour(19).withMinute(30)));
        assertEquals(Boolean.FALSE, OpeningHours.isOpen("Mo-Sa 08:00-21:00; Su off",
                MONDAY_10AM.minusDays(1)));
        // Past midnight the evaluator can't tell, so it isn't taken as closed.
        assertNull(OpeningHours.isOpen("Mo-Su 18:00-02:00", MONDAY_10AM.withHour(1)));
        assertEquals(Boolean.TRUE, OpeningHours.isOpen("Mo-Su 18:00-02:00",
                MONDAY_10AM.withHour(23)));
        assertNull(OpeningHours.isOpen(null, MONDAY_10AM));
        assertNull(OpeningHours.isOpen(" ", MONDAY_10AM));
        assertNull(OpeningHours.isOpen("by appointment", MONDAY_10AM));
    }

    @Test
    public void kindsANoteSuggests() {
        assertEquals(Arrays.asList("gift shop", "department store", "mall"),
                ErrandGuess.kindsFor("Get a gift for Sara"));
        assertEquals(Arrays.asList("pharmacy"),
                ErrandGuess.kindsFor("Pick up the prescription"));
        // A kind the note names comes first.
        assertEquals(Arrays.asList("bakery", "supermarket", "grocery store", "convenience store"),
                ErrandGuess.kindsFor("Bakery: bread, and milk"));
        assertEquals(Arrays.asList("post office"), ErrandGuess.kindsFor("Mail the packages"));
        // Whole words only.
        assertTrue(ErrandGuess.kindsFor("Finish the presentation").isEmpty());
        assertTrue(ErrandGuess.kindsFor("Check the oil").isEmpty());
        assertTrue(ErrandGuess.kindsFor("").isEmpty());
    }
}
