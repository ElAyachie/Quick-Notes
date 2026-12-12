package com.myapp.quicknotes.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

import com.myapp.quicknotes.R;
import com.myapp.quicknotes.ui.MainActivity;

// Compact home-screen capture bar: one tap to voice/typed Quick Add, New Note, or Search.
public class QuickAddWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(),
                    R.layout.widget_quick_add);
            views.setOnClickPendingIntent(R.id.widget_quick_add_bar,
                    actionIntent(context, MainActivity.ACTION_QUICK_ADD, 1001));
            views.setOnClickPendingIntent(R.id.widget_new_note_button,
                    actionIntent(context, MainActivity.ACTION_NEW_NOTE, 1002));
            views.setOnClickPendingIntent(R.id.widget_search_button,
                    actionIntent(context, MainActivity.ACTION_SEARCH, 1003));
            appWidgetManager.updateAppWidget(widgetId, views);
        }
    }

    private static PendingIntent actionIntent(Context context, String action, int requestCode) {
        Intent intent = new Intent(context, MainActivity.class)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
