package com.myapp.quicknotes.reminders;

import android.app.job.JobParameters;
import android.app.job.JobService;
import android.location.Location;
import android.os.PersistableBundle;

import androidx.annotation.Nullable;

import com.myapp.quicknotes.AppContainer;
import com.myapp.quicknotes.QuickNotesApp;

// Brings the places nearby reminders watch up to date (NearbyWatcher.refresh). A job rather than
// work inside a broadcast, because looking places up on OpenStreetMap can take a minute.
public class NearbyRefreshJob extends JobService {
    private static final String EXTRA_HAS_FIX = "hasFix";
    private static final String EXTRA_LATITUDE = "latitude";
    private static final String EXTRA_LONGITUDE = "longitude";
    private static final String EXTRA_BEARING = "bearing";
    private static final String EXTRA_SPEED = "speed";
    private static final String EXTRA_CHECK_INSIDE = "checkInside";

    // Where the refresh should be centred (or null for wherever the user is when it runs).
    static PersistableBundle extras(@Nullable Location from, boolean checkInside) {
        PersistableBundle extras = new PersistableBundle();
        extras.putBoolean(EXTRA_HAS_FIX, from != null);
        extras.putBoolean(EXTRA_CHECK_INSIDE, checkInside);
        if (from != null) {
            extras.putDouble(EXTRA_LATITUDE, from.getLatitude());
            extras.putDouble(EXTRA_LONGITUDE, from.getLongitude());
            extras.putDouble(EXTRA_BEARING, from.hasBearing() ? from.getBearing() : -1);
            extras.putDouble(EXTRA_SPEED, from.hasSpeed() ? from.getSpeed() : -1);
        }
        return extras;
    }

    @Override
    public boolean onStartJob(JobParameters params) {
        PersistableBundle extras = params.getExtras();
        NearbyPolicy.Fix from = null;
        if (extras.getBoolean(EXTRA_HAS_FIX)) {
            double bearing = extras.getDouble(EXTRA_BEARING, -1);
            double speed = extras.getDouble(EXTRA_SPEED, -1);
            from = new NearbyPolicy.Fix(extras.getDouble(EXTRA_LATITUDE),
                    extras.getDouble(EXTRA_LONGITUDE),
                    bearing >= 0 ? (float) bearing : null,
                    speed >= 0 ? (float) speed : null);
        }
        boolean checkInside = extras.getBoolean(EXTRA_CHECK_INSIDE);
        NearbyPolicy.Fix start = from;
        AppContainer container = QuickNotesApp.container(this);
        container.executors().nearby().execute(() -> {
            try {
                container.nearbyWatcher().refresh(start, checkInside);
            } finally {
                jobFinished(params, false);
            }
        });
        return true;
    }

    // Stopped by the system (the connection went, say). The next refresh request starts over.
    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
