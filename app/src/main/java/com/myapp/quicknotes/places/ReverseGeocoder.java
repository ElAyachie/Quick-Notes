package com.myapp.quicknotes.places;

import android.content.Context;
import android.location.Address;
import android.location.Geocoder;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.myapp.quicknotes.AppExecutors;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

// Turns a dropped map pin's coordinates into a concise human-readable label (e.g. "100 Boylston
// St") using Android's Geocoder first and Photon's reverse endpoint as a fallback.
public final class ReverseGeocoder {
    private static final String PHOTON_REVERSE_URL = "https://photon.komoot.io/reverse";
    private static final int CONNECT_TIMEOUT_MS = 6_000;
    private static final int READ_TIMEOUT_MS = 8_000;

    private ReverseGeocoder() {
    }

    public static void lookup(Context context, double latitude, double longitude,
                              AppExecutors executors, Consumer<String> onName) {
        Context appContext = context.getApplicationContext();
        executors.placeSearch().execute(() -> {
            String name = lookupNow(appContext, latitude, longitude);
            executors.runOnMain(() -> onName.accept(name));
        });
    }

    @WorkerThread
    @Nullable
    private static String lookupNow(Context context, double latitude, double longitude) {
        String name = lookupWithAndroidGeocoder(context, latitude, longitude);
        if (name != null) {
            return name;
        }
        return lookupWithPhoton(latitude, longitude);
    }

    @WorkerThread
    @Nullable
    @SuppressWarnings("deprecation")
    private static String lookupWithAndroidGeocoder(Context context, double latitude,
                                                    double longitude) {
        if (!Geocoder.isPresent()) {
            return null;
        }
        try {
            Geocoder geocoder = new Geocoder(context, Locale.getDefault());
            List<Address> addresses = geocoder.getFromLocation(latitude, longitude, 1);
            if (addresses == null || addresses.isEmpty()) {
                return null;
            }
            Address address = addresses.get(0);
            return formatAddress(address.getFeatureName(), address.getSubThoroughfare(),
                    address.getThoroughfare(), address.getLocality());
        } catch (IOException | IllegalArgumentException e) {
            return null;
        }
    }

    @WorkerThread
    @Nullable
    private static String lookupWithPhoton(double latitude, double longitude) {
        try {
            String url = String.format(Locale.US, "%s?lat=%.6f&lon=%.6f&limit=1",
                    PHOTON_REVERSE_URL, latitude, longitude);
            String json = Http.get(url, Http.noHeaders(), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
            return parsePhotonReverse(json);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    @Nullable
    public static String parsePhotonReverse(String json) throws JSONException {
        JSONArray features = new JSONObject(json).optJSONArray("features");
        if (features == null || features.length() == 0) {
            return null;
        }
        JSONObject props = features.getJSONObject(0).optJSONObject("properties");
        if (props == null) {
            return null;
        }
        return formatAddress(
                optTrimmed(props, "name"),
                optTrimmed(props, "housenumber"),
                optTrimmed(props, "street"),
                optTrimmed(props, "city"));
    }

    // Builds a short label for a dropped pin: a named place if distinct from a bare street number,
    // else "100 Boylston St", else the street or town name.
    @Nullable
    public static String formatAddress(@Nullable String featureName,
                                       @Nullable String houseNumber,
                                       @Nullable String street,
                                       @Nullable String city) {
        String feature = clean(featureName);
        String number = clean(houseNumber);
        String road = clean(street);
        String town = clean(city);

        if (feature != null && !feature.equals(number) && !looksNumericOnly(feature)) {
            return feature;
        }
        if (number != null && road != null) {
            return number + " " + road;
        }
        if (road != null) {
            return town != null ? road + ", " + town : road;
        }
        return town;
    }

    @Nullable
    private static String optTrimmed(JSONObject obj, String key) {
        if (!obj.has(key) || obj.isNull(key)) {
            return null;
        }
        return clean(obj.optString(key, null));
    }

    @Nullable
    private static String clean(@Nullable String s) {
        if (s == null) {
            return null;
        }
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean looksNumericOnly(String value) {
        return value.matches("[\\d\\s.,+-]+");
    }
}
