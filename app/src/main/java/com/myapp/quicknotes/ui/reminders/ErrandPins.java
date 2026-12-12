package com.myapp.quicknotes.ui.reminders;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.places.OpeningHours;
import com.myapp.quicknotes.places.OverpassParser;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Builds and filters map pins for the "Errands near me" screen from waiting location and nearby
// reminders plus cached OpenStreetMap places, without Android dependencies so it is unit-tested.
public final class ErrandPins {
    public enum PinType {
        LOCATION,
        NEARBY,
    }

    public enum OpenStatus {
        OPEN,
        CLOSED,
        UNKNOWN,
    }

    public enum Filter {
        ALL,
        OPEN_ONLY,
        LOCATION_ONLY,
        NEARBY_ONLY,
    }

    public static final class Pin {
        public final PinType type;
        public final long primaryReminderId;
        public final long primaryNoteId;
        public final String primaryNoteTitle;
        @Nullable
        public final String placeName;
        @Nullable
        public final String placeKind;
        public final double latitude;
        public final double longitude;
        @Nullable
        public final Float radiusMeters;
        public final OpenStatus openStatus;
        public final List<Long> reminderIds;
        public final List<String> noteTitles;
        @Nullable
        public final Integer distanceMeters;

        public Pin(PinType type, long primaryReminderId, long primaryNoteId,
                   String primaryNoteTitle, @Nullable String placeName, @Nullable String placeKind,
                   double latitude, double longitude, @Nullable Float radiusMeters,
                   OpenStatus openStatus, List<Long> reminderIds, List<String> noteTitles,
                   @Nullable Integer distanceMeters) {
            this.type = type;
            this.primaryReminderId = primaryReminderId;
            this.primaryNoteId = primaryNoteId;
            this.primaryNoteTitle = primaryNoteTitle;
            this.placeName = placeName;
            this.placeKind = placeKind;
            this.latitude = latitude;
            this.longitude = longitude;
            this.radiusMeters = radiusMeters;
            this.openStatus = openStatus;
            this.reminderIds = Collections.unmodifiableList(new ArrayList<>(reminderIds));
            this.noteTitles = Collections.unmodifiableList(new ArrayList<>(noteTitles));
            this.distanceMeters = distanceMeters;
        }
    }

    private ErrandPins() {
    }

    public static List<Pin> build(List<ReminderWithNote> upcoming, List<KindPlace> nearbyPlaces,
                                  List<NearbyAlert> alerts, @Nullable Double userLat,
                                  @Nullable Double userLon, LocalDateTime localNow,
                                  int maxNearbyPins) {
        List<Pin> pins = new ArrayList<>();
        List<ReminderWithNote> nearbyReminders = new ArrayList<>();

        for (ReminderWithNote item : upcoming) {
            Reminder reminder = item.getReminder();
            if (reminder.hasFired()) {
                continue;
            }
            if (reminder.getType() == ReminderType.LOCATION
                    && reminder.getLatitude() != null && reminder.getLongitude() != null) {
                Integer distance = distanceOrNull(userLat, userLon,
                        reminder.getLatitude(), reminder.getLongitude());
                pins.add(new Pin(
                        PinType.LOCATION,
                        reminder.getId(),
                        reminder.getNoteId(),
                        item.getNoteTitle(),
                        reminder.getPlaceName(),
                        null,
                        reminder.getLatitude(),
                        reminder.getLongitude(),
                        reminder.getRadiusMeters(),
                        OpenStatus.UNKNOWN,
                        Collections.singletonList(reminder.getId()),
                        Collections.singletonList(item.getNoteTitle()),
                        distance));
            } else if (reminder.getType() == ReminderType.NEARBY) {
                nearbyReminders.add(item);
            }
        }

        if (nearbyReminders.isEmpty() || nearbyPlaces.isEmpty()) {
            return pins;
        }

        Map<Long, Set<String>> skipped = new HashMap<>();
        for (NearbyAlert alert : alerts) {
            if (alert.isSkipped()) {
                skipped.computeIfAbsent(alert.getReminderId(), id -> new HashSet<>())
                        .add(alert.getOsmId());
            }
        }

        // Group matching nearby reminders per OSM place so one store doesn't stack duplicate pins.
        Map<String, KindPlace> placeByOsmId = new LinkedHashMap<>();
        Map<String, List<ReminderWithNote>> matchesByOsmId = new LinkedHashMap<>();
        for (KindPlace place : nearbyPlaces) {
            for (ReminderWithNote item : nearbyReminders) {
                Reminder reminder = item.getReminder();
                Set<String> ruledOut = skipped.get(reminder.getId());
                if (reminder.getKinds().contains(place.getKind())
                        && (ruledOut == null || !ruledOut.contains(place.getOsmId()))) {
                    placeByOsmId.putIfAbsent(place.getOsmId(), place);
                    List<ReminderWithNote> list = matchesByOsmId.computeIfAbsent(
                            place.getOsmId(), id -> new ArrayList<>());
                    if (!containsReminder(list, reminder.getId())) {
                        list.add(item);
                    }
                }
            }
        }

        List<Pin> nearbyPins = new ArrayList<>();
        for (Map.Entry<String, KindPlace> entry : placeByOsmId.entrySet()) {
            KindPlace place = entry.getValue();
            List<ReminderWithNote> matched = matchesByOsmId.get(entry.getKey());
            if (matched == null || matched.isEmpty()) {
                continue;
            }
            List<Long> ids = new ArrayList<>(matched.size());
            List<String> titles = new ArrayList<>(matched.size());
            for (ReminderWithNote item : matched) {
                ids.add(item.getReminder().getId());
                titles.add(item.getNoteTitle());
            }
            Boolean open = OpeningHours.isOpen(place.getOpeningHours(), localNow);
            OpenStatus status = Boolean.TRUE.equals(open) ? OpenStatus.OPEN
                    : (Boolean.FALSE.equals(open) ? OpenStatus.CLOSED : OpenStatus.UNKNOWN);
            Integer distance = distanceOrNull(userLat, userLon,
                    place.getLatitude(), place.getLongitude());
            ReminderWithNote first = matched.get(0);
            nearbyPins.add(new Pin(
                    PinType.NEARBY,
                    first.getReminder().getId(),
                    first.getReminder().getNoteId(),
                    first.getNoteTitle(),
                    place.getName(),
                    place.getKind(),
                    place.getLatitude(),
                    place.getLongitude(),
                    null,
                    status,
                    ids,
                    titles,
                    distance));
        }

        nearbyPins.sort((a, b) -> {
            if (a.distanceMeters != null && b.distanceMeters != null) {
                return Integer.compare(a.distanceMeters, b.distanceMeters);
            }
            return Long.compare(a.primaryReminderId, b.primaryReminderId);
        });
        if (nearbyPins.size() > maxNearbyPins) {
            nearbyPins = new ArrayList<>(nearbyPins.subList(0, maxNearbyPins));
        }
        pins.addAll(nearbyPins);
        return pins;
    }

    public static List<Pin> filter(List<Pin> pins, Filter filter) {
        if (filter == Filter.ALL) {
            return pins;
        }
        List<Pin> result = new ArrayList<>();
        for (Pin pin : pins) {
            if (filter == Filter.OPEN_ONLY && pin.openStatus != OpenStatus.CLOSED) {
                result.add(pin);
            } else if (filter == Filter.LOCATION_ONLY && pin.type == PinType.LOCATION) {
                result.add(pin);
            } else if (filter == Filter.NEARBY_ONLY && pin.type == PinType.NEARBY) {
                result.add(pin);
            }
        }
        return result;
    }

    private static boolean containsReminder(List<ReminderWithNote> list, long reminderId) {
        for (ReminderWithNote item : list) {
            if (item.getReminder().getId() == reminderId) {
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Integer distanceOrNull(@Nullable Double userLat, @Nullable Double userLon,
                                          double lat, double lon) {
        if (userLat == null || userLon == null) {
            return null;
        }
        return (int) Math.round(OverpassParser.distanceMeters(userLat, userLon, lat, lon));
    }
}
