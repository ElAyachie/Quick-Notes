package com.myapp.quicknotes;

import android.app.Application;
import android.content.Context;

import com.myapp.quicknotes.ui.settings.ThemeSettings;

public class QuickNotesApp extends Application {
    private AppContainer container;

    @Override
    public void onCreate() {
        super.onCreate();
        container = new AppContainer(this);
        ThemeSettings.apply(this);
        container.reminderNotifier().createChannel();
        // Covers reminders dropped while the app was force-stopped, restored from a backup, or
        // (for places) while location was switched off. Also purges Trash items older than 30 days.
        container.executors().io().execute(() -> {
            container.noteRepository().purgeExpiredTrash();
            container.reminderRepository().rescheduleAll();
        });
        // Notes saved before search existed, or before an update changed the search model.
        container.searchRepository().indexAllNotes();
        // Surroundings of location reminders not looked up yet: set while offline, or before
        // this was added.
        container.nearbyPlacesRepository().lookUpMissing();
    }

    public static AppContainer container(Context context) {
        return ((QuickNotesApp) context.getApplicationContext()).container;
    }
}
