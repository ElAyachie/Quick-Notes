package com.myapp.quicknotes.reminders;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.os.Build;
import android.util.Log;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofenceStatusCodes;
import com.google.android.gms.location.GeofencingEvent;
import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;

import java.util.ArrayList;
import java.util.List;

// Runs when the device arrives at, or leaves, the place of one or more location reminders, and
// when it comes near a place a nearby reminder waits for or leaves the area those are watched in
// (see NearbyWatcher, whose circles have ids of their own).
public class GeofenceReceiver extends BroadcastReceiver {
    private static final String TAG = "GeofenceReceiver";

    // A geofence is registered under the id of its reminder.
    static String geofenceId(long reminderId) {
        return String.valueOf(reminderId);
    }

    // One intent serves every geofence; the event it delivers says which ones were crossed.
    // Play services writes that event into the intent, so the intent has to be mutable.
    static PendingIntent pendingIntent(Context context) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        return PendingIntent.getBroadcast(context, 0,
                new Intent(context, GeofenceReceiver.class), flags);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        GeofencingEvent event = GeofencingEvent.fromIntent(intent);
        if (event == null) {
            return;
        }
        if (event.hasError()) {
            // Typically location was switched off, which also drops every watched place. They are
            // registered again the next time the app starts.
            Log.w(TAG, "Geofence error: "
                    + GeofenceStatusCodes.getStatusCodeString(event.getErrorCode()));
            return;
        }
        // Each place is watched only for the crossing its reminder waits for (see
        // ReminderScheduler), so every geofence reported here is a reminder that has come due.
        List<Geofence> crossed = event.getTriggeringGeofences();
        int transition = event.getGeofenceTransition();
        if (crossed == null || (transition != Geofence.GEOFENCE_TRANSITION_ENTER
                && transition != Geofence.GEOFENCE_TRANSITION_EXIT)) {
            return;
        }
        AppContainer container = QuickNotesApp.container(context);
        Location where = event.getTriggeringLocation();
        List<Long> reminderIds = new ArrayList<>();
        List<String> nearbyPlaces = new ArrayList<>();
        for (Geofence geofence : crossed) {
            String id = geofence.getRequestId();
            if (id.equals(NearbyWatcher.AREA_ID)) {
                // Moved on: watch the places around where the user is now, and check the ones
                // they are already beside.
                container.nearbyWatcher().requestRefresh(where, true);
            } else if (NearbyWatcher.isPlaceId(id)) {
                nearbyPlaces.add(NearbyWatcher.osmIdOf(id));
            } else {
                reminderIds.add(Long.parseLong(id));
            }
        }
        if (reminderIds.isEmpty() && nearbyPlaces.isEmpty()) {
            return;
        }
        PendingResult result = goAsync();
        container.executors().io().execute(() -> {
            try {
                for (long reminderId : reminderIds) {
                    container.reminderRepository().fire(reminderId);
                }
                if (!nearbyPlaces.isEmpty()) {
                    container.nearbyWatcher().onEntered(nearbyPlaces,
                            NearbyWatcher.fixOf(where));
                }
            } finally {
                result.finish();
            }
        });
    }
}
