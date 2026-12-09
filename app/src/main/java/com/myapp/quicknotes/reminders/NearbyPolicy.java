package com.myapp.quicknotes.reminders;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.SavedPlace;
import com.myapp.quicknotes.places.OpeningHours;
import com.myapp.quicknotes.places.OverpassParser;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

// When a nearby reminder goes off, decided without Android so it can be tested on its own. A
// reminder that goes off too often gets switched off, so it stays quiet unless the place is
// likely useful right now:
//  - the place is of a kind the reminder waits for, and the user hasn't said "Not this one";
//  - it isn't closed, as far as its opening hours say;
//  - it is ahead of the user, when they are moving fast enough for their direction to mean
//    something (a shop just passed is no use to a driver);
//  - the reminder hasn't gone off in the last two hours;
//  - the user isn't at home, where the shop next door is no news.
public final class NearbyPolicy {
    static final long QUIET_MILLIS = TimeUnit.HOURS.toMillis(2);
    // Either side of the direction of travel. A shop beside the road is about 55° off it when its
    // 300 m circle is entered from 250 m away.
    static final double AHEAD_DEGREES = 70;
    // About 9 km/h. Slower than that, someone is walking or standing, and the reported direction
    // swings about.
    static final float DIRECTION_SPEED_METERS_PER_SECOND = 2.5f;
    static final double HOME_METERS = 150;

    private NearbyPolicy() {
    }

    // Where the user is, and where they are heading if the location says.
    public static final class Fix {
        public final double latitude;
        public final double longitude;
        // Degrees clockwise from north.
        @Nullable
        public final Float bearing;
        @Nullable
        public final Float speedMetersPerSecond;

        public Fix(double latitude, double longitude, @Nullable Float bearing,
                   @Nullable Float speedMetersPerSecond) {
            this.latitude = latitude;
            this.longitude = longitude;
            this.bearing = bearing;
            this.speedMetersPerSecond = speedMetersPerSecond;
        }

        public boolean isMoving() {
            return speedMetersPerSecond != null
                    && speedMetersPerSecond >= DIRECTION_SPEED_METERS_PER_SECOND;
        }

        double distanceTo(KindPlace place) {
            return OverpassParser.distanceMeters(latitude, longitude, place.getLatitude(),
                    place.getLongitude());
        }
    }

    // A reminder to show, with the place that set it off.
    public static final class Alert {
        public final Reminder reminder;
        public final KindPlace place;
        public final int distanceMeters;

        Alert(Reminder reminder, KindPlace place, int distanceMeters) {
            this.reminder = reminder;
            this.place = place;
            this.distanceMeters = distanceMeters;
        }
    }

    // The reminders to show now that the user has come near these places, each with the nearest
    // place that suits it. `history` is what the waiting reminders did before.
    public static List<Alert> choose(List<Reminder> waiting, List<KindPlace> entered,
                                     List<NearbyAlert> history, Fix here,
                                     List<SavedPlace> savedPlaces, LocalDateTime localNow,
                                     long now) {
        return choose(waiting, entered, history, here, savedPlaces, localNow, now,
                QUIET_MILLIS, false);
    }

    // Overload taking the user's configured quiet window and whether nearby alerts are paused
    // for today.
    public static List<Alert> choose(List<Reminder> waiting, List<KindPlace> entered,
                                     List<NearbyAlert> history, Fix here,
                                     List<SavedPlace> savedPlaces, LocalDateTime localNow,
                                     long now, long quietMillis, boolean paused) {
        List<Alert> alerts = new ArrayList<>();
        if (paused || isInQuietZone(here, savedPlaces)) {
            return alerts;
        }
        Map<Long, Set<String>> skipped = skippedPlaces(history);
        Map<Long, Long> lastAlerts = lastAlerts(history);
        for (Reminder reminder : waiting) {
            if (!reminder.isWithinWindow(localNow)) {
                continue;
            }
            Long last = lastAlerts.get(reminder.getId());
            if (last != null && now - last < quietMillis) {
                continue;
            }
            KindPlace best = null;
            double bestDistance = Double.MAX_VALUE;
            for (KindPlace place : entered) {
                if (!suits(reminder, place, skipped)
                        || Boolean.FALSE.equals(OpeningHours.isOpen(place.getOpeningHours(),
                        localNow))
                        || !isAhead(here, place)) {
                    continue;
                }
                double distance = here.distanceTo(place);
                if (distance < bestDistance) {
                    best = place;
                    bestDistance = distance;
                }
            }
            if (best != null) {
                alerts.add(new Alert(reminder, best, (int) Math.round(bestDistance)));
            }
        }
        return alerts;
    }

    // The places worth watching from here: of a kind some waiting reminder wants and hasn't
    // ruled out, nearest first, each once, at most `max`. Opening hours and direction are left to
    // the moment the place is reached.
    public static List<KindPlace> placesToWatch(List<Reminder> waiting, List<KindPlace> places,
                                                List<NearbyAlert> history, Fix here, int max) {
        Map<Long, Set<String>> skipped = skippedPlaces(history);
        List<KindPlace> wanted = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (KindPlace place : places) {
            if (seen.contains(place.getOsmId())) {
                continue;
            }
            for (Reminder reminder : waiting) {
                if (suits(reminder, place, skipped)) {
                    wanted.add(place);
                    seen.add(place.getOsmId());
                    break;
                }
            }
        }
        wanted.sort((a, b) -> Double.compare(here.distanceTo(a), here.distanceTo(b)));
        return wanted.size() > max ? new ArrayList<>(wanted.subList(0, max)) : wanted;
    }

    // True when the place lies within AHEAD_DEGREES of the direction of travel, or when the
    // direction isn't known well enough to tell.
    static boolean isAhead(Fix here, KindPlace place) {
        if (!here.isMoving() || here.bearing == null) {
            return true;
        }
        double toPlace = bearingDegrees(here.latitude, here.longitude, place.getLatitude(),
                place.getLongitude());
        double off = Math.abs(((toPlace - here.bearing) % 360 + 540) % 360 - 180);
        return off <= AHEAD_DEGREES;
    }

    // The direction from one point to another, in degrees clockwise from north.
    static double bearingDegrees(double lat1, double lon1, double lat2, double lon2) {
        double phi1 = Math.toRadians(lat1);
        double phi2 = Math.toRadians(lat2);
        double dLambda = Math.toRadians(lon2 - lon1);
        double y = Math.sin(dLambda) * Math.cos(phi2);
        double x = Math.cos(phi1) * Math.sin(phi2)
                - Math.sin(phi1) * Math.cos(phi2) * Math.cos(dLambda);
        return (Math.toDegrees(Math.atan2(y, x)) + 360) % 360;
    }

    // Within HOME_METERS of any saved place marked to mute nearby errands (such as Home or Work).
    static boolean isInQuietZone(Fix here, List<SavedPlace> savedPlaces) {
        for (SavedPlace place : savedPlaces) {
            if (place.isMuteNearby()
                    && OverpassParser.distanceMeters(here.latitude, here.longitude,
                    place.getLatitude(), place.getLongitude()) <= HOME_METERS) {
                return true;
            }
        }
        return false;
    }

    static boolean isAtHome(Fix here, List<SavedPlace> savedPlaces) {
        return isInQuietZone(here, savedPlaces);
    }

    private static boolean suits(Reminder reminder, KindPlace place,
                                 Map<Long, Set<String>> skipped) {
        Set<String> ruledOut = skipped.get(reminder.getId());
        return reminder.getKinds().contains(place.getKind())
                && (ruledOut == null || !ruledOut.contains(place.getOsmId()));
    }

    private static Map<Long, Set<String>> skippedPlaces(List<NearbyAlert> history) {
        Map<Long, Set<String>> skipped = new HashMap<>();
        for (NearbyAlert alert : history) {
            if (alert.isSkipped()) {
                skipped.computeIfAbsent(alert.getReminderId(), id -> new HashSet<>())
                        .add(alert.getOsmId());
            }
        }
        return skipped;
    }

    private static Map<Long, Long> lastAlerts(List<NearbyAlert> history) {
        Map<Long, Long> last = new HashMap<>();
        for (NearbyAlert alert : history) {
            if (!alert.isSkipped()) {
                last.merge(alert.getReminderId(), alert.getAt(), Math::max);
            }
        }
        return last;
    }
}
