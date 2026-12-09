package com.myapp.quicknotes.ui.reminders;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.AppExecutors;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderRepository;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.places.KindPlacesRepository;
import com.myapp.quicknotes.places.Tiles;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ErrandsMapViewModel extends AndroidViewModel {
    private static final int MAX_NEARBY_PINS = 60;

    public static final class MapState {
        public final List<ErrandPins.Pin> pins;
        public final boolean loading;
        public final boolean hasNearbyPins;

        public MapState(List<ErrandPins.Pin> pins, boolean loading, boolean hasNearbyPins) {
            this.pins = pins;
            this.loading = loading;
            this.hasNearbyPins = hasNearbyPins;
        }
    }

    private final ReminderRepository reminders;
    private final KindPlacesRepository kindPlaces;
    private final AppExecutors executors;
    private final MutableLiveData<MapState> state =
            new MutableLiveData<>(new MapState(Collections.emptyList(), false, false));

    public ErrandsMapViewModel(@NonNull Application application) {
        super(application);
        AppContainer container = QuickNotesApp.container(application);
        this.reminders = container.reminderRepository();
        this.kindPlaces = container.kindPlacesRepository();
        this.executors = container.executors();
    }

    public LiveData<MapState> getState() {
        return state;
    }

    // Reads waiting reminders and already-cached nearby places on the fast database thread so pins
    // appear immediately, even if NearbyRefreshJob is currently waiting on Overpass on the nearby
    // thread. Any missing tiles are fetched afterwards on the nearby thread.
    public void load(@Nullable Double userLat, @Nullable Double userLon) {
        reminders.loadUpcomingWithNotes(upcoming -> executors.io().execute(() -> {
            Set<String> kinds = new HashSet<>();
            List<Long> nearbyIds = new ArrayList<>();
            for (ReminderWithNote item : upcoming) {
                Reminder r = item.getReminder();
                if (r.getType() == ReminderType.NEARBY) {
                    kinds.addAll(r.getKinds());
                    nearbyIds.add(r.getId());
                }
            }

            List<String> tiles = (userLat != null && userLon != null)
                    ? Tiles.around(userLat, userLon) : Collections.emptyList();
            List<NearbyAlert> alerts = kindPlaces.alertsFor(nearbyIds);
            List<KindPlace> cachedPlaces = Collections.emptyList();
            boolean needsFetch = false;
            if (!kinds.isEmpty()) {
                if (!tiles.isEmpty()) {
                    cachedPlaces = kindPlaces.placesIn(tiles, kinds);
                    needsFetch = !kindPlaces.hasAll(tiles, kinds);
                } else {
                    cachedPlaces = kindPlaces.allPlacesFor(kinds);
                }
            }

            publish(upcoming, cachedPlaces, alerts, userLat, userLon, needsFetch);

            if (needsFetch) {
                executors.nearby().execute(() -> {
                    kindPlaces.lookUpMissing(tiles, kinds);
                    List<KindPlace> updatedPlaces = kindPlaces.placesIn(tiles, kinds);
                    publish(upcoming, updatedPlaces, alerts, userLat, userLon, false);
                });
            }
        }));
    }

    private void publish(List<ReminderWithNote> upcoming, List<KindPlace> places,
                         List<NearbyAlert> alerts, @Nullable Double userLat,
                         @Nullable Double userLon, boolean loading) {
        List<ErrandPins.Pin> pins = ErrandPins.build(
                upcoming, places, alerts, userLat, userLon,
                LocalDateTime.now(), MAX_NEARBY_PINS);
        boolean hasNearby = false;
        for (ErrandPins.Pin pin : pins) {
            if (pin.type == ErrandPins.PinType.NEARBY) {
                hasNearby = true;
                break;
            }
        }
        boolean finalHasNearby = hasNearby;
        executors.runOnMain(() -> state.setValue(new MapState(pins, loading, finalHasNearby)));
    }

    public void markNearbyDone(List<Long> reminderIds, Runnable onDone) {
        executors.io().execute(() -> {
            for (long id : reminderIds) {
                reminders.markNearbyDone(id);
            }
            executors.runOnMain(onDone);
        });
    }
}
