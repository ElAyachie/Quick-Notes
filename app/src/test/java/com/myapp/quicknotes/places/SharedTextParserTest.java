package com.myapp.quicknotes.places;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SharedTextParserTest {
    @Test
    public void parsesGoogleMapsPlaceUrl() {
        String url = "https://www.google.com/maps/place/Walgreens/@42.3505,-71.0765,17z/data=!3d42.3509!4d-71.0761";
        SharedTextParser.Parsed parsed = SharedTextParser.parse(null, url);
        assertTrue(parsed.hasCoordinates());
        // Exact pin (!3d...!4d...) wins over camera center (@lat,lon).
        assertEquals(42.3509, parsed.latitude, 0.0001);
        assertEquals(-71.0761, parsed.longitude, 0.0001);
        assertEquals("Walgreens", parsed.placeName);
        assertEquals("Walgreens", parsed.title);
    }

    @Test
    public void parsesShortGoogleMapsShareWithPlaceName() {
        String shared = "Copley Square\nhttps://maps.app.goo.gl/abc123XYZ";
        SharedTextParser.Parsed parsed = SharedTextParser.parse(null, shared);
        assertFalse(parsed.hasCoordinates());
        assertEquals("https://maps.app.goo.gl/abc123XYZ", parsed.shortMapsUrl);
        assertEquals("Copley Square", parsed.placeName);
        assertEquals("Copley Square", parsed.title);
    }

    @Test
    public void parsesGeoAndQueryCoords() {
        double[] geo = SharedTextParser.parseCoordinates("geo:42.3500,-71.0800?q=42.3500,-71.0800");
        assertNotNull(geo);
        assertEquals(42.35, geo[0], 0.0001);
        assertEquals(-71.08, geo[1], 0.0001);

        double[] query = SharedTextParser.parseCoordinates(
                "https://maps.google.com/?q=40.7128,-74.0060");
        assertNotNull(query);
        assertEquals(40.7128, query[0], 0.0001);
        assertEquals(-74.0060, query[1], 0.0001);
    }

    @Test
    public void parsesPlainTextShare() {
        SharedTextParser.Parsed parsed = SharedTextParser.parse(
                "Packing list", "Passport and charger");
        assertFalse(parsed.hasCoordinates());
        assertNull(parsed.shortMapsUrl);
        assertEquals("Packing list", parsed.title);
        assertEquals("Passport and charger", parsed.content);
    }
}
