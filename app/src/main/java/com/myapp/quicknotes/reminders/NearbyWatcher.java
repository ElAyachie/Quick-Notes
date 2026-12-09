package com.myapp.quicknotes.reminders;

import android.annotation.SuppressLint;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.os.Build;
import android.os.PersistableBundle;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.WorkerThread;

import com.google.android.gms.location.CurrentLocationRequest;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.KindPlaceDao;
import com.myapp.quicknotes.data.NearbyAlert;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.NoteDao;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderDao;
import com.myapp.quicknotes.data.SavedPlaceDao;
import com.myapp.quicknotes.places.KindPlacesRepository;
import com.myapp.quicknotes.places.Tiles;
import com.myapp.quicknotes.ui.settings.AppSettings;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

// Watches for the user coming near a place a nearby reminder waits for, without following them.
// There are too many shops to watch them all, and Android allows an app 100 watched places, so
// only the nearest few dozen are watched, each a circle Play services reports entering, plus one
// larger circle around the user. Leaving that one means they have moved on: the places around
// the new position are looked up (from what is stored, or OpenStreetMap for tiles not seen
// before) and watched instead. The phone's location hardware is left to Play services, which
// watches circles at little cost.
//
// The work runs in NearbyRefreshJob, since looking places up can take a minute and a broadcast
// may not; refresh() and the rest are called on the nearby thread or another background thread.
public class NearbyWatcher {
    private static final String TAG = "NearbyWatcher";
    static final String PLACE_PREFIX = "nearby:";
    static final String AREA_ID = "nearby-area";
    // Entering this close to a place sets a reminder off: a few minutes' walk, or 20 seconds'
    // warning at city speed.
    static final float PLACE_RADIUS_METERS = 300;
    private static final int MAX_PLACES = 60;
    // Android's limit, less the area circle and some room to spare.
    private static final int GEOFENCE_LIMIT = 100 - 1 - 4;
    private static final float MIN_AREA_METERS = 500;
    private static final float MAX_AREA_METERS = 3000;
    private static final long PLAY_SERVICES_TIMEOUT_SECONDS = 20;
    private static final int JOB_REFRESH = 4201;
    // The same refresh, waiting for a connection after OpenStreetMap couldn't be reached.
    private static final int JOB_REFRESH_ONLINE = 4202;
    private static final long RETRY_DELAY_MILLIS = TimeUnit.MINUTES.toMillis(10);
    private static final String PREFS = "nearby_watcher";
    private static final String PREF_WATCHED = "watched";

    private final Context context;
    private final ReminderDao reminderDao;
    private final NoteDao noteDao;
    private final KindPlaceDao kindPlaceDao;
    private final SavedPlaceDao savedPlaceDao;
    private final KindPlacesRepository places;
    private final ReminderNotifier notifier;
    private final GeofencingClient geofencingClient;
    private final FusedLocationProviderClient locationClient;
    private final SharedPreferences prefs;

    public NearbyWatcher(Context context, ReminderDao reminderDao, NoteDao noteDao,
                         KindPlaceDao kindPlaceDao, SavedPlaceDao savedPlaceDao,
                         KindPlacesRepository places, ReminderNotifier notifier) {
        this.context = context.getApplicationContext();
        this.reminderDao = reminderDao;
        this.noteDao = noteDao;
        this.kindPlaceDao = kindPlaceDao;
        this.savedPlaceDao = savedPlaceDao;
        this.places = places;
        this.notifier = notifier;
        this.geofencingClient = LocationServices.getGeofencingClient(this.context);
        this.locationClient = LocationServices.getFusedLocationProviderClient(this.context);
        this.prefs = this.context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isPlaceId(String geofenceId) {
        return geofenceId.startsWith(PLACE_PREFIX);
    }

    static String osmIdOf(String geofenceId) {
        return geofenceId.substring(PLACE_PREFIX.length());
    }

    // Asks for the watched places to be brought up to date soon: after a nearby reminder was
    // added, changed or put away, at app start, and when the user leaves the area circle (with
    // where they were then, and whether to check the places they are already beside). A request
    // replaces one not yet run, so a burst of changes costs one refresh.
    public void requestRefresh(@Nullable Location from, boolean checkInside) {
        schedule(JOB_REFRESH, from, checkInside, false);
    }

    private void schedule(int jobId, @Nullable Location from, boolean checkInside,
                          boolean needsNetwork) {
        PersistableBundle extras = NearbyRefreshJob.extras(from, checkInside);
        JobInfo.Builder job = new JobInfo.Builder(jobId,
                new ComponentName(context, NearbyRefreshJob.class))
                .setExtras(extras);
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (needsNetwork) {
            // Not straight away either: the servers may be down rather than the phone offline.
            job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setMinimumLatency(RETRY_DELAY_MILLIS);
            scheduler.schedule(job.build());
            return;
        }
        // An expedited job runs within seconds, which matters while driving; the system allows
        // an app a few of them, so an ordinary one is the fallback.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            job.setExpedited(true);
            if (scheduler.schedule(job.build()) == JobScheduler.RESULT_SUCCESS) {
                return;
            }
            job.setExpedited(false);
        }
        scheduler.schedule(job.build());
    }

    // Watches the places nearest `from` (or, when null, wherever the user is now). Returns false
    // when places that should be watched couldn't be looked up; a refresh then waits for a
    // connection to try again.
    @WorkerThread
    boolean refresh(@Nullable NearbyPolicy.Fix from, boolean checkInside) {
        List<Reminder> waiting = reminderDao.getWaitingNearby();
        Set<String> kinds = kindsOf(waiting);
        places.forgetAllBut(kinds);
        if (waiting.isEmpty() || !LocationAccess.canWatchPlaces(context)) {
            unwatchAll();
            return true;
        }
        NearbyPolicy.Fix here = from != null ? from : currentFix();
        if (here == null) {
            // Location is off or unknown; whatever is watched stays until the next refresh.
            Log.i(TAG, "No location; nearby places not refreshed");
            return true;
        }
        List<String> tiles = Tiles.around(here.latitude, here.longitude);
        boolean complete = places.lookUpMissing(tiles, kinds);
        if (!complete) {
            schedule(JOB_REFRESH_ONLINE, null, false, true);
        }
        List<NearbyAlert> history = kindPlaceDao.getAlerts(idsOf(waiting));
        int room = Math.min(MAX_PLACES, GEOFENCE_LIMIT - reminderDao.countWaitingLocation());
        List<KindPlace> nearest = NearbyPolicy.placesToWatch(waiting,
                places.placesIn(tiles, kinds), history, here, Math.max(room, 0));
        float placeRadius = AppSettings.nearbyAlertRadiusMeters(context);
        watch(nearest, here, placeRadius);
        if (checkInside && here.isMoving()) {
            // A place already this close was never entered as far as Play services knows, so
            // it is checked now rather than missed.
            List<String> beside = new ArrayList<>();
            for (KindPlace place : nearest) {
                if (here.distanceTo(place) <= placeRadius) {
                    beside.add(place.getOsmId());
                }
            }
            if (!beside.isEmpty()) {
                onEntered(beside, here);
            }
        }
        return complete;
    }

    // The user has come within reach of these places; shows the reminders that should go off.
    @WorkerThread
    void onEntered(Collection<String> osmIds, @Nullable NearbyPolicy.Fix here) {
        List<Reminder> waiting = reminderDao.getWaitingNearby();
        if (waiting.isEmpty() || here == null) {
            return;
        }
        long now = System.currentTimeMillis();
        List<NearbyPolicy.Alert> alerts = NearbyPolicy.choose(waiting,
                places.placesByOsmId(osmIds), kindPlaceDao.getAlerts(idsOf(waiting)), here,
                savedPlaceDao.getAll(), LocalDateTime.now(), now,
                AppSettings.nearbyQuietMillis(context), AppSettings.isNearbyPaused(context, now));
        List<NearbyAlert> shown = new ArrayList<>();
        for (NearbyPolicy.Alert alert : alerts) {
            Note note = noteDao.getById(alert.reminder.getNoteId());
            if (note == null) {
                continue;
            }
            shown.add(NearbyAlert.alerted(alert.reminder.getId(), alert.place.getOsmId(), now));
            notifier.showNearby(alert.reminder.getId(), note, alert.place, alert.distanceMeters);
        }
        if (!shown.isEmpty()) {
            kindPlaceDao.insertAlerts(shown);
        }
    }

    // "Not this one": the reminder never goes off near this place again.
    @WorkerThread
    public void skip(long reminderId, String osmId) {
        List<NearbyAlert> skip = new ArrayList<>();
        skip.add(NearbyAlert.skipped(reminderId, osmId, System.currentTimeMillis()));
        kindPlaceDao.insertAlerts(skip);
    }

    // Replaces whatever was watched before with these places and an area circle around `here`
    // reaching most of the way to the farthest of them, so the user leaves it, and gets new
    // places, before running out of watched ones.
    @SuppressLint("MissingPermission")
    private void watch(List<KindPlace> nearest, NearbyPolicy.Fix here, float placeRadius) {
        unwatchAll();
        float area = MAX_AREA_METERS;
        if (!nearest.isEmpty()) {
            double farthest = here.distanceTo(nearest.get(nearest.size() - 1));
            area = (float) Math.max(MIN_AREA_METERS, Math.min(MAX_AREA_METERS, farthest * 0.75));
        }
        GeofencingRequest.Builder request = new GeofencingRequest.Builder()
                .setInitialTrigger(0)
                .addGeofence(new Geofence.Builder()
                        .setRequestId(AREA_ID)
                        .setCircularRegion(here.latitude, here.longitude, area)
                        .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT)
                        .setExpirationDuration(Geofence.NEVER_EXPIRE)
                        .build());
        Set<String> ids = new LinkedHashSet<>();
        ids.add(AREA_ID);
        for (KindPlace place : nearest) {
            String id = PLACE_PREFIX + place.getOsmId();
            ids.add(id);
            request.addGeofence(new Geofence.Builder()
                    .setRequestId(id)
                    .setCircularRegion(place.getLatitude(), place.getLongitude(),
                            placeRadius)
                    .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER)
                    .setExpirationDuration(Geofence.NEVER_EXPIRE)
                    .build());
        }
        if (await(geofencingClient.addGeofences(request.build(),
                GeofenceReceiver.pendingIntent(context)), "watch nearby places")) {
            prefs.edit().putStringSet(PREF_WATCHED, ids).apply();
            Log.i(TAG, "Watching " + nearest.size() + " places, area " + Math.round(area) + " m");
        }
    }

    private void unwatchAll() {
        Set<String> watched = prefs.getStringSet(PREF_WATCHED, null);
        if (watched == null || watched.isEmpty()) {
            return;
        }
        await(geofencingClient.removeGeofences(new ArrayList<>(watched)), "stop watching");
        prefs.edit().remove(PREF_WATCHED).apply();
    }

    @SuppressLint("MissingPermission")
    @Nullable
    private NearbyPolicy.Fix currentFix() {
        try {
            Location location = Tasks.await(locationClient.getCurrentLocation(
                            new CurrentLocationRequest.Builder()
                                    .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
                                    .setMaxUpdateAgeMillis(TimeUnit.MINUTES.toMillis(2))
                                    .setDurationMillis(TimeUnit.SECONDS.toMillis(15))
                                    .build(), null),
                    PLAY_SERVICES_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (location == null) {
                location = Tasks.await(locationClient.getLastLocation(),
                        PLAY_SERVICES_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            }
            return fixOf(location);
        } catch (ExecutionException | TimeoutException | SecurityException e) {
            Log.w(TAG, "Could not get the location", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return null;
    }

    @Nullable
    static NearbyPolicy.Fix fixOf(@Nullable Location location) {
        if (location == null) {
            return null;
        }
        return new NearbyPolicy.Fix(location.getLatitude(), location.getLongitude(),
                location.hasBearing() ? location.getBearing() : null,
                location.hasSpeed() ? location.getSpeed() : null);
    }

    private boolean await(Task<Void> request, String action) {
        try {
            Tasks.await(request, PLAY_SERVICES_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return true;
        } catch (ExecutionException | TimeoutException e) {
            // Location switched off, among other reasons. The next refresh tries again.
            Log.w(TAG, "Could not " + action, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return false;
    }

    private static Set<String> kindsOf(List<Reminder> reminders) {
        Set<String> kinds = new HashSet<>();
        for (Reminder reminder : reminders) {
            kinds.addAll(reminder.getKinds());
        }
        return kinds;
    }

    private static List<Long> idsOf(List<Reminder> reminders) {
        List<Long> ids = new ArrayList<>();
        for (Reminder reminder : reminders) {
            ids.add(reminder.getId());
        }
        return ids;
    }
}
