package com.myapp.quicknotes.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.widget.RemoteViews;

import com.myapp.quicknotes.R;
import com.myapp.quicknotes.ui.MainActivity;

// Home-screen list widget showing upcoming time, location, and nearby reminders. Tapping a row
// opens that reminder's note; tapping the header opens Reminders; tapping the mic opens Quick Add.
public class RemindersWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(),
                    R.layout.widget_reminders);

            Intent serviceIntent = new Intent(context, RemindersWidgetService.class);
            serviceIntent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
            serviceIntent.setData(Uri.parse(serviceIntent.toUri(Intent.URI_INTENT_SCHEME)));
            views.setRemoteAdapter(R.id.widget_reminders_list, serviceIntent);
            views.setEmptyView(R.id.widget_reminders_list, R.id.widget_empty);

            // Header taps open Reminders; mic button opens Quick Add.
            Intent remindersIntent = new Intent(context, MainActivity.class)
                    .setAction(MainActivity.ACTION_REMINDERS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            views.setOnClickPendingIntent(R.id.widget_title,
                    PendingIntent.getActivity(context, 2001, remindersIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

            Intent quickAddIntent = new Intent(context, MainActivity.class)
                    .setAction(MainActivity.ACTION_QUICK_ADD)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            views.setOnClickPendingIntent(R.id.widget_quick_add_button,
                    PendingIntent.getActivity(context, 2002, quickAddIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));

            // Row taps fill in EXTRA_NOTE_ID on this template intent to open the note.
            Intent itemTemplate = new Intent(context, MainActivity.class)
                    .setAction(MainActivity.ACTION_OPEN_NOTE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            int templateFlags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                templateFlags |= PendingIntent.FLAG_MUTABLE;
            }
            views.setPendingIntentTemplate(R.id.widget_reminders_list,
                    PendingIntent.getActivity(context, 2003, itemTemplate, templateFlags));

            appWidgetManager.updateAppWidget(widgetId, views);
        }
    }

    // Asks Android to refresh every placed Upcoming Reminders widget after data changes.
    public static void notifyDataChanged(Context context) {
        AppWidgetManager manager = AppWidgetManager.getInstance(context);
        if (manager == null) {
            return;
        }
        int[] ids = manager.getAppWidgetIds(
                new ComponentName(context, RemindersWidgetProvider.class));
        if (ids != null && ids.length > 0) {
            manager.notifyAppWidgetViewDataChanged(ids, R.id.widget_reminders_list);
        }
    }
}
