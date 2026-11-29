package com.myapp.quicknotes.places;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.myapp.quicknotes.data.KindPlace;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class KindPlacesParserTest {
    // The tile Copley Square, Boston, lies in. The fixture is OpenStreetMap's answer for
    // pharmacies and gift shops there, fetched with KindPlacesParser.query on 2026-11-29.
    private static final String BACK_BAY = "846,-1422";
    private static final List<String> KINDS = Arrays.asList("pharmacy", "gift shop");

    private static String fixture() throws Exception {
        try (InputStream in = KindPlacesParserTest.class.getClassLoader()
                .getResourceAsStream("overpass_kinds_back_bay.json")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static Map<String, KindPlace> byOsmId(List<KindPlace> places) {
        Map<String, KindPlace> map = new HashMap<>();
        for (KindPlace place : places) {
            map.put(place.getOsmId() + " " + place.getKind(), place);
        }
        return map;
    }

    @Test
    public void queryAsksForEveryTagOfEachKindWithinTheTiles() {
        String query = KindPlacesParser.query(Collections.singletonList(BACK_BAY), KINDS);
        String box = "(42.30000,-71.10000,42.35000,-71.05000)";
        assertEquals("[out:json][timeout:90];("
                + "nwr[\"amenity\"=\"pharmacy\"]" + box + ";"
                + "nwr[\"shop\"=\"chemist\"]" + box + ";"
                + "nwr[\"shop\"=\"gift\"]" + box + ";"
                + ");out center tags;", query);
    }

    @Test
    public void queryCoversTheBoxAroundSeveralTiles() {
        String query = KindPlacesParser.query(Arrays.asList("846,-1422", "847,-1421"),
                Collections.singletonList("florist"));
        assertTrue(query, query.contains(
                "nwr[\"shop\"=\"florist\"](42.30000,-71.10000,42.40000,-71.00000);"));
    }

    @Test
    public void readsEveryPlaceInTheTile() throws Exception {
        List<KindPlace> places = KindPlacesParser.parse(fixture(),
                Collections.singletonList(BACK_BAY), KINDS);
        assertEquals(21, places.size());
        Map<String, KindPlace> byId = byOsmId(places);

        KindPlace walgreens = byId.get("n4454436307 pharmacy");
        assertEquals("Walgreens", walgreens.getName());
        assertEquals(BACK_BAY, walgreens.getTile());
        assertEquals(42.3488862, walgreens.getLatitude(), 1e-7);
        assertEquals(-71.0827823, walgreens.getLongitude(), 1e-7);
        assertEquals("24/7", walgreens.getOpeningHours());

        // shop=chemist is a pharmacy too.
        assertEquals("pharmacy", byId.get("n7774760033 pharmacy").getKind());
        assertEquals("Mo-Su 07:00-22:00", byId.get("n7774760033 pharmacy").getOpeningHours());
        // A building is placed at its centre.
        assertEquals(42.3087995, byId.get("w29616925 pharmacy").getLatitude(), 1e-7);
        assertEquals("Newbury Comics", byId.get("n7483491318 gift shop").getName());
        assertNull(byId.get("n6434513885 gift shop").getOpeningHours());
    }

    @Test
    public void leavesOutPlacesInOtherTilesAndKindsNotAskedFor() throws Exception {
        assertTrue(KindPlacesParser.parse(fixture(), Collections.singletonList("846,-1421"),
                KINDS).isEmpty());
        List<KindPlace> gifts = KindPlacesParser.parse(fixture(),
                Collections.singletonList(BACK_BAY), Collections.singletonList("gift shop"));
        assertEquals(6, gifts.size());
    }

    @Test
    public void aPlaceOfTwoKindsIsKeptForEachAndABrandNamesAnUnnamedBranch() throws Exception {
        String json = "{\"elements\":[{\"type\":\"node\",\"id\":5,\"lat\":42.31,\"lon\":-71.09,"
                + "\"tags\":{\"shop\":\"gift\",\"amenity\":\"pharmacy\",\"brand\":\"CVS\"}}]}";
        List<KindPlace> places = KindPlacesParser.parse(json,
                Collections.singletonList(BACK_BAY), KINDS);
        assertEquals(2, places.size());
        Map<String, KindPlace> byId = byOsmId(places);
        assertEquals("CVS", byId.get("n5 pharmacy").getName());
        assertEquals("CVS", byId.get("n5 gift shop").getName());
    }
}
