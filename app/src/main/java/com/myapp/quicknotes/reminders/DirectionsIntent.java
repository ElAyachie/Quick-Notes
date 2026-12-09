package com.myapp.quicknotes.reminders;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import androidx.annotation.Nullable;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

// Builds an intent to open navigation or a map pin for a place, preferring turn-by-turn
// directions when a navigation app handles it and falling back to a generic geo: pin or web URL.
public final class DirectionsIntent {
    private DirectionsIntent() {
    }

    public static Intent forPlace(Context context, double latitude, double longitude,
                                  @Nullable String label) {
        PackageManager pm = context.getPackageManager();
        Intent nav = new Intent(Intent.ACTION_VIEW,
                Uri.parse(navigationUriString(latitude, longitude)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (nav.resolveActivity(pm) != null) {
            return nav;
        }
        Intent geo = new Intent(Intent.ACTION_VIEW,
                Uri.parse(geoUriString(latitude, longitude, label)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (geo.resolveActivity(pm) != null) {
            return geo;
        }
        return new Intent(Intent.ACTION_VIEW,
                Uri.parse(webDirectionsUrl(latitude, longitude)))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    public static String navigationUriString(double latitude, double longitude) {
        return String.format(Locale.US, "google.navigation:q=%.6f,%.6f", latitude, longitude);
    }

    public static String geoUriString(double latitude, double longitude, @Nullable String label) {
        String coords = String.format(Locale.US, "%.6f,%.6f", latitude, longitude);
        if (label == null || label.trim().isEmpty()) {
            return "geo:" + coords + "?q=" + coords;
        }
        try {
            String encoded = URLEncoder.encode(label.trim(), StandardCharsets.UTF_8.name());
            return "geo:" + coords + "?q=" + coords + "(" + encoded + ")";
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 is always available", e);
        }
    }

    public static String webDirectionsUrl(double latitude, double longitude) {
        return String.format(Locale.US,
                "https://www.google.com/maps/dir/?api=1&destination=%.6f,%.6f",
                latitude, longitude);
    }
}
