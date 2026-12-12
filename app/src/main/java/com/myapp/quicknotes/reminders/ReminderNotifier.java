package com.myapp.quicknotes.reminders;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import androidx.navigation.NavDeepLinkBuilder;

import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.KindPlace;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.MainActivity;
import com.myapp.quicknotes.ui.editor.NoteEditorViewModel;
import com.myapp.quicknotes.ui.settings.AppSettings;

// Shows the notification for a reminder that has come due.
public class ReminderNotifier {
    private static final String CHANNEL_ID = "note_reminders";

    private final Context context;

    public ReminderNotifier(Context context) {
        this.context = context.getApplicationContext();
    }

    public void createChannel() {
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.reminder_channel_name),
                NotificationManager.IMPORTANCE_HIGH);
        channel.enableVibration(true);
        context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    public boolean canNotify() {
        boolean permitted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
                || ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED;
        return permitted && NotificationManagerCompat.from(context).areNotificationsEnabled();
    }

    // Tapping the notification opens the note. Its buttons put it away without opening the app:
    // "Done" for good, the other two to be reminded again later (see ReminderActionReceiver).
    // Each reminder gets its own notification.
    public void show(long reminderId, Note note) {
        if (!canNotify()) {
            return;
        }
        String shortSnooze = AppSettings.snoozeLabel(context,
                AppSettings.shortSnoozeMinutes(context));
        String longSnooze = AppSettings.snoozeLabel(context,
                AppSettings.longSnoozeMinutes(context));
        NotificationCompat.Builder notification = builder(note, note.getContent(),
                note.getContent())
                .addAction(0, context.getString(R.string.reminder_done),
                        ReminderActionReceiver.done(context, reminderId, note.getId()))
                .addAction(0, shortSnooze,
                        ReminderActionReceiver.snoozeShort(context, reminderId, note.getId()))
                .addAction(0, longSnooze,
                        ReminderActionReceiver.snoozeLong(context, reminderId, note.getId()));
        post(reminderId, notification);
    }

    // A nearby reminder, with the place that set it off: "CVS (pharmacy) · 250 m away". Its
    // buttons are "Done", which puts the reminder away for good, and "Not this one", which keeps
    // it from going off near this place again. Left alone, it waits for the next place.
    public void showNearby(long reminderId, Note note, KindPlace place, int distanceMeters) {
        if (!canNotify()) {
            return;
        }
        String distance = Formats.distance(context, distanceMeters);
        String where = place.getName() != null
                ? context.getString(R.string.nearby_notification_named, place.getName(),
                place.getKind(), distance)
                : context.getString(R.string.nearby_notification_unnamed,
                Formats.capitalized(place.getKind()), distance);
        String details = note.getContent().trim().isEmpty() ? where
                : where + "\n" + note.getContent();
        PendingIntent directions = PendingIntent.getActivity(
                context,
                ((int) reminderId) ^ 0x4D4150,
                DirectionsIntent.forPlace(context, place.getLatitude(), place.getLongitude(),
                        place.getName()),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder notification = builder(note, where, details)
                .setSubText(context.getString(R.string.nearby_osm_credit))
                .addAction(0, context.getString(R.string.nearby_directions), directions)
                .addAction(0, context.getString(R.string.reminder_done),
                        ReminderActionReceiver.nearbyDone(context, reminderId, note.getId()))
                .addAction(0, context.getString(R.string.nearby_not_this_one),
                        ReminderActionReceiver.nearbySkip(context, reminderId, note.getId(),
                                place.getOsmId()));
        post(reminderId, notification);
    }

    // `text` is the line shown folded, `details` what shows when the notification is expanded.
    private NotificationCompat.Builder builder(Note note, String text, String details) {
        Bundle editorArgs = new Bundle();
        editorArgs.putLong(NoteEditorViewModel.ARG_NOTE_ID, note.getId());
        editorArgs.putLong(NoteEditorViewModel.ARG_FOLDER_ID, note.getFolderId());
        PendingIntent openNote = new NavDeepLinkBuilder(context)
                .setComponentName(MainActivity.class)
                .setGraph(R.navigation.nav_graph)
                .setDestination(R.id.noteEditorFragment)
                .setArguments(editorArgs)
                .createPendingIntent();
        return new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(context.getString(R.string.reminder_notification_title,
                        note.getTitle()))
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(details))
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(openNote)
                .setAutoCancel(true);
    }

    private void post(long reminderId, NotificationCompat.Builder notification) {
        try {
            NotificationManagerCompat.from(context).notify((int) reminderId, notification.build());
        } catch (SecurityException e) {
            // The notification permission was revoked between the check and the call.
        }
    }

    // Puts a reminder's notification away, if it is still showing.
    public void dismiss(long reminderId) {
        NotificationManagerCompat.from(context).cancel((int) reminderId);
    }
}
