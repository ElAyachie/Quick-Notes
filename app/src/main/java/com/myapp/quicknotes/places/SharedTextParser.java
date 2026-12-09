package com.myapp.quicknotes.places;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Reads text shared into Quick Notes via Android's Share Sheet (ACTION_SEND), recognizing Google
// Maps links and geo: coordinates so the place picker can pre-drop the pin.
public final class SharedTextParser {
    private static final Pattern AT_COORDS =
            Pattern.compile("@(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)");
    private static final Pattern QUERY_COORDS =
            Pattern.compile("[?&](?:q|query|ll|destination)=(-?\\d+\\.\\d+),\\s*(-?\\d+\\.\\d+)");
    private static final Pattern DATA_COORDS =
            Pattern.compile("!3d(-?\\d+\\.\\d+)!4d(-?\\d+\\.\\d+)");
    private static final Pattern GEO_COORDS =
            Pattern.compile("geo:(-?\\d+\\.\\d+),(-?\\d+\\.\\d+)");
    private static final Pattern MAPS_PLACE_NAME =
            Pattern.compile("/maps/place/([^/@?]+)");
    private static final Pattern SHORT_MAPS_URL =
            Pattern.compile("https?://(?:maps\\.app\\.goo\\.gl|goo\\.gl/maps)/\\S+");
    private static final Pattern ANY_MAPS_URL =
            Pattern.compile("https?://(?:(?:www\\.)?google\\.[^/\\s]+/maps\\S*|maps\\.google\\.[^/\\s]+\\S*|maps\\.app\\.goo\\.gl/\\S+|goo\\.gl/maps/\\S+)");
    private static final int REDIRECT_TIMEOUT_MS = 5_000;

    public static final class Parsed {
        public final String title;
        public final String content;
        @Nullable
        public final Double latitude;
        @Nullable
        public final Double longitude;
        @Nullable
        public final String placeName;
        @Nullable
        public final String shortMapsUrl;

        public Parsed(String title, String content, @Nullable Double latitude,
                      @Nullable Double longitude, @Nullable String placeName,
                      @Nullable String shortMapsUrl) {
            this.title = title;
            this.content = content;
            this.latitude = latitude;
            this.longitude = longitude;
            this.placeName = placeName;
            this.shortMapsUrl = shortMapsUrl;
        }

        public boolean hasCoordinates() {
            return latitude != null && longitude != null;
        }

        public Parsed withCoordinates(double lat, double lon, @Nullable String resolvedName) {
            String bestName = placeName != null && !placeName.isEmpty() ? placeName : resolvedName;
            String bestTitle = !title.isEmpty() ? title : (bestName != null ? bestName : "");
            return new Parsed(bestTitle, content, lat, lon, bestName, shortMapsUrl);
        }
    }

    private SharedTextParser() {
    }

    public static Parsed parse(@Nullable String subject, @Nullable String text) {
        String cleanSubject = subject != null ? subject.trim() : "";
        String cleanText = text != null ? text.trim() : "";
        double[] coords = parseCoordinates(cleanText);
        if (coords == null && !cleanSubject.isEmpty()) {
            coords = parseCoordinates(cleanSubject);
        }
        String shortUrl = null;
        if (coords == null) {
            Matcher shortMatcher = SHORT_MAPS_URL.matcher(cleanText);
            if (shortMatcher.find()) {
                shortUrl = trimTrailingPunctuation(shortMatcher.group());
            }
        }
        boolean isMapShare = coords != null || shortUrl != null
                || ANY_MAPS_URL.matcher(cleanText).find();

        String placeName = isMapShare ? extractPlaceName(cleanSubject, cleanText) : null;
        String title;
        String content;
        if (isMapShare) {
            title = placeName != null ? placeName : cleanSubject;
            content = cleanText;
        } else if (!cleanSubject.isEmpty()) {
            title = cleanSubject;
            content = cleanText;
        } else {
            String[] lines = cleanText.split("\n", 2);
            if (lines.length == 2 && !lines[0].trim().isEmpty()
                    && lines[0].trim().length() <= 60
                    && !lines[0].trim().startsWith("http")) {
                title = lines[0].trim();
                content = lines[1].trim();
            } else {
                title = "";
                content = cleanText;
            }
        }
        return new Parsed(title, content,
                coords != null ? coords[0] : null,
                coords != null ? coords[1] : null,
                placeName, shortUrl);
    }

    @Nullable
    public static double[] parseCoordinates(@Nullable String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        // Prefer !3d...!4d... (exact pin) over @lat,lon (camera center) when both exist.
        Pattern[] patterns = {DATA_COORDS, QUERY_COORDS, GEO_COORDS, AT_COORDS};
        for (Pattern pattern : patterns) {
            Matcher m = pattern.matcher(text);
            if (m.find()) {
                try {
                    double lat = Double.parseDouble(m.group(1));
                    double lon = Double.parseDouble(m.group(2));
                    if (Math.abs(lat) <= 90.0 && Math.abs(lon) <= 180.0) {
                        return new double[]{lat, lon};
                    }
                } catch (NumberFormatException ignored) {
                    // Try the next pattern.
                }
            }
        }
        return null;
    }

    @Nullable
    public static String extractPlaceNameFromUrl(@Nullable String url) {
        if (url == null || url.isEmpty()) {
            return null;
        }
        Matcher m = MAPS_PLACE_NAME.matcher(url);
        if (!m.find()) {
            return null;
        }
        try {
            String decoded = URLDecoder.decode(
                    m.group(1).replace('+', ' '), StandardCharsets.UTF_8.name()).trim();
            return decoded.isEmpty() ? null : decoded;
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return null;
        }
    }

    // Follows a short Google Maps redirect (e.g. maps.app.goo.gl) to recover the full URL holding
    // coordinates. Returns null if offline or unreachable.
    @Nullable
    public static String resolveRedirectUrl(String shortUrl) {
        HttpURLConnection connection = null;
        try {
            URL current = new URL(shortUrl);
            for (int hops = 0; hops < 5; hops++) {
                connection = (HttpURLConnection) current.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(REDIRECT_TIMEOUT_MS);
                connection.setReadTimeout(REDIRECT_TIMEOUT_MS);
                connection.setRequestMethod("GET");
                int status = connection.getResponseCode();
                String location = connection.getHeaderField("Location");
                connection.disconnect();
                connection = null;
                if (status >= 300 && status < 400 && location != null && !location.isEmpty()) {
                    current = new URL(current, location);
                    if (parseCoordinates(current.toString()) != null) {
                        return current.toString();
                    }
                } else {
                    return current.toString();
                }
            }
            return current.toString();
        } catch (IOException e) {
            return null;
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    @Nullable
    private static String extractPlaceName(String subject, String text) {
        if (!subject.isEmpty() && !subject.startsWith("http")) {
            return subject;
        }
        String fromUrl = extractPlaceNameFromUrl(text);
        if (fromUrl != null) {
            return fromUrl;
        }
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("http") && !trimmed.startsWith("geo:")) {
                return trimmed;
            }
        }
        return null;
    }

    private static String trimTrailingPunctuation(String url) {
        int end = url.length();
        while (end > 0 && ".,);]".indexOf(url.charAt(end - 1)) >= 0) {
            end--;
        }
        return url.substring(0, end);
    }
}
