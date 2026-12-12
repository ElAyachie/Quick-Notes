package com.myapp.quicknotes.places;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ReverseGeocoderTest {
    @Test
    public void formatsStreetAddressSkippingBareNumberFeatureName() {
        assertEquals("100 Boylston St",
                ReverseGeocoder.formatAddress("100", "100", "Boylston St", "Boston"));
        assertEquals("Boston Public Library",
                ReverseGeocoder.formatAddress("Boston Public Library", "700", "Boylston St",
                        "Boston"));
        assertEquals("Boylston St, Boston",
                ReverseGeocoder.formatAddress(null, null, "Boylston St", "Boston"));
        assertEquals("Boston",
                ReverseGeocoder.formatAddress(null, null, null, "Boston"));
        assertNull(ReverseGeocoder.formatAddress(null, null, null, null));
    }

    @Test
    public void parsesPhotonReverseJson() throws Exception {
        String json = "{\"features\":[{\"properties\":{\"housenumber\":\"230\","
                + "\"street\":\"Newbury St\",\"city\":\"Boston\"}}]}";
        assertEquals("230 Newbury St", ReverseGeocoder.parsePhotonReverse(json));
    }
}
