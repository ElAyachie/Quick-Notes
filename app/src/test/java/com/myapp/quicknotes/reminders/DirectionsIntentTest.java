package com.myapp.quicknotes.reminders;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DirectionsIntentTest {
    @Test
    public void formatsNavigationGeoAndWebUris() {
        assertEquals("google.navigation:q=42.350500,-71.076500",
                DirectionsIntent.navigationUriString(42.3505, -71.0765));
        assertEquals("geo:42.350500,-71.076500?q=42.350500,-71.076500(CVS+Pharmacy)",
                DirectionsIntent.geoUriString(42.3505, -71.0765, "CVS Pharmacy"));
        assertEquals("geo:42.350500,-71.076500?q=42.350500,-71.076500",
                DirectionsIntent.geoUriString(42.3505, -71.0765, null));
        assertTrue(DirectionsIntent.webDirectionsUrl(42.3505, -71.0765)
                .contains("destination=42.350500,-71.076500"));
    }
}
