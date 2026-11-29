package com.myapp.quicknotes.places;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.KindPlace;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

// Asks OpenStreetMap's Overpass servers for every place of some kinds in some tiles, and reads
// the answer. Only the tiles' edges and the kinds are sent: a few kilometres around the user,
// never their exact position or any note text.
public final class KindPlacesParser {
    private KindPlacesParser() {
    }

    // The query for places of these kinds within the box around these tiles. Each place comes
    // once, with its tags and (for a building or an area) its centre.
    public static String query(Collection<String> tiles, Collection<String> kinds) {
        double south = Double.MAX_VALUE;
        double west = Double.MAX_VALUE;
        double north = -Double.MAX_VALUE;
        double east = -Double.MAX_VALUE;
        for (String tile : tiles) {
            double[] edges = Tiles.bounds(tile);
            south = Math.min(south, edges[0]);
            west = Math.min(west, edges[1]);
            north = Math.max(north, edges[2]);
            east = Math.max(east, edges[3]);
        }
        String box = String.format(Locale.US, "(%.5f,%.5f,%.5f,%.5f)", south, west, north, east);
        StringBuilder query = new StringBuilder("[out:json][timeout:90];(");
        for (String tag : tagsOf(kinds)) {
            String[] keyValue = tag.split("=", 2);
            query.append("nwr[\"").append(keyValue[0]).append("\"=\"").append(keyValue[1])
                    .append("\"]").append(box).append(';');
        }
        return query.append(");out center tags;").toString();
    }

    // The places in the answer that lie in one of the tiles, once for each of the kinds it is.
    public static List<KindPlace> parse(String json, Collection<String> tiles,
                                        Collection<String> kinds) throws JSONException {
        Map<String, List<String>> tagsByKind = new HashMap<>();
        for (String kind : kinds) {
            tagsByKind.put(kind, PlaceKinds.tagsFor(kind));
        }
        List<KindPlace> places = new ArrayList<>();
        JSONArray elements = new JSONObject(json).getJSONArray("elements");
        for (int i = 0; i < elements.length(); i++) {
            JSONObject element = elements.getJSONObject(i);
            JSONObject point = element.has("lat") ? element : element.optJSONObject("center");
            String osmId = osmId(element);
            if (point == null || osmId == null) {
                continue;
            }
            double latitude = point.getDouble("lat");
            double longitude = point.getDouble("lon");
            String tile = Tiles.of(latitude, longitude);
            if (!tiles.contains(tile)) {
                continue;
            }
            Map<String, String> tags = tags(element.optJSONObject("tags"));
            for (Map.Entry<String, List<String>> kind : tagsByKind.entrySet()) {
                if (hasAnyTag(tags, kind.getValue())) {
                    places.add(new KindPlace(0, tile, kind.getKey(), osmId, nameOf(tags),
                            latitude, longitude, blankToNull(tags.get("opening_hours"))));
                }
            }
        }
        return places;
    }

    // Sorted, so the same kinds always make the same query.
    private static Set<String> tagsOf(Collection<String> kinds) {
        Set<String> tags = new TreeSet<>();
        for (String kind : kinds) {
            tags.addAll(PlaceKinds.tagsFor(kind));
        }
        return tags;
    }

    private static boolean hasAnyTag(Map<String, String> tags, List<String> wanted) {
        for (String tag : wanted) {
            String[] keyValue = tag.split("=", 2);
            if (keyValue[1].equals(tags.get(keyValue[0]))) {
                return true;
            }
        }
        return false;
    }

    // "n123", "w45", "r6".
    @Nullable
    private static String osmId(JSONObject element) {
        String type = element.optString("type");
        long id = element.optLong("id", -1);
        if (type.isEmpty() || id < 0) {
            return null;
        }
        return type.charAt(0) + String.valueOf(id);
    }

    // A chain's branch often has only its brand ("CVS Pharmacy").
    @Nullable
    private static String nameOf(Map<String, String> tags) {
        String name = blankToNull(tags.get("name"));
        return name != null ? name : blankToNull(tags.get("brand"));
    }

    @Nullable
    private static String blankToNull(@Nullable String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static Map<String, String> tags(@Nullable JSONObject json) throws JSONException {
        Map<String, String> tags = new HashMap<>();
        if (json != null) {
            Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                tags.put(key, json.getString(key));
            }
        }
        return tags;
    }
}
