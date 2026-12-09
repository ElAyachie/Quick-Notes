package com.myapp.quicknotes.widget;

import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;
import android.widget.RemoteViewsService;

import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.ui.MainActivity;
import com.myapp.quicknotes.ui.common.ReminderText;

import java.util.ArrayList;
import java.util.List;

// Binds waiting reminders from Room into the Upcoming Reminders home-screen widget.
public class RemindersWidgetService extends RemoteViewsService {
    @Override
    public RemoteViewsFactory onGetViewFactory(Intent intent) {
        return new Factory(getApplicationContext());
    }

    private static final class Factory implements RemoteViewsFactory {
        private static final int MAX_ITEMS = 20;

        private final Context context;
        private List<ReminderWithNote> items = new ArrayList<>();

        Factory(Context context) {
            this.context = context;
        }

        @Override
        public void onCreate() {
        }

        @Override
        public void onDataSetChanged() {
            List<ReminderWithNote> upcoming = QuickNotesApp.container(context)
                    .database().reminderDao().getUpcomingWithNotes();
            items = upcoming.size() > MAX_ITEMS
                    ? new ArrayList<>(upcoming.subList(0, MAX_ITEMS))
                    : new ArrayList<>(upcoming);
        }

        @Override
        public void onDestroy() {
            items.clear();
        }

        @Override
        public int getCount() {
            return items.size();
        }

        @Override
        public RemoteViews getViewAt(int position) {
            if (position < 0 || position >= items.size()) {
                return null;
            }
            ReminderWithNote item = items.get(position);
            RemoteViews row = new RemoteViews(context.getPackageName(),
                    R.layout.widget_reminder_item);
            row.setTextViewText(R.id.widget_item_title, item.getNoteTitle());
            row.setTextViewText(R.id.widget_item_trigger,
                    ReminderText.trigger(context, item.getReminder()));

            Intent fillIn = new Intent()
                    .putExtra(MainActivity.EXTRA_NOTE_ID, item.getReminder().getNoteId());
            row.setOnClickFillInIntent(R.id.widget_item_root, fillIn);
            return row;
        }

        @Override
        public RemoteViews getLoadingView() {
            return null;
        }

        @Override
        public int getViewTypeCount() {
            return 1;
        }

        @Override
        public long getItemId(int position) {
            return position < items.size() ? items.get(position).getReminder().getId() : position;
        }

        @Override
        public boolean hasStableIds() {
            return true;
        }
    }
}
