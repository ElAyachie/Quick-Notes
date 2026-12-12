package com.myapp.quicknotes.ui.common;

import android.app.TimePickerDialog;
import android.content.Context;
import android.text.format.DateFormat;
import android.view.LayoutInflater;

import androidx.annotation.Nullable;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.DaysOfWeek;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.databinding.DialogTimeWindowBinding;

import java.time.DayOfWeek;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

// Lets the user constrain a location or nearby reminder to an optional time-of-day range and/or
// days of the week (e.g. "After 6:00 PM", "9:00 AM–5:00 PM · Weekdays").
public final class TimeWindowPicker {
    private TimeWindowPicker() {
    }

    public static void show(Context context, TimeWindow initial, Consumer<TimeWindow> onChosen) {
        DialogTimeWindowBinding form = DialogTimeWindowBinding.inflate(
                LayoutInflater.from(context));

        final Integer[] startMin = {initial.startMin};
        final Integer[] endMin = {initial.endMin};
        final int[] daysMask = {initial.daysMask};

        Runnable updateTimeButtons = () -> {
            form.startTimeButton.setText(startMin[0] != null
                    ? context.getString(R.string.time_window_from_value,
                    Formats.timeOfDay(startMin[0]))
                    : context.getString(R.string.time_window_from_any));
            form.endTimeButton.setText(endMin[0] != null
                    ? context.getString(R.string.time_window_until_value,
                    Formats.timeOfDay(endMin[0]))
                    : context.getString(R.string.time_window_until_any));
        };
        updateTimeButtons.run();

        form.startTimeButton.setOnClickListener(v -> pickClock(context, startMin[0], 9, 0,
                minutes -> {
                    startMin[0] = minutes;
                    updateTimeButtons.run();
                }));
        form.startTimeButton.setOnLongClickListener(v -> {
            startMin[0] = null;
            updateTimeButtons.run();
            return true;
        });

        form.endTimeButton.setOnClickListener(v -> pickClock(context, endMin[0], 18, 0,
                minutes -> {
                    endMin[0] = minutes;
                    updateTimeButtons.run();
                }));
        form.endTimeButton.setOnLongClickListener(v -> {
            endMin[0] = null;
            updateTimeButtons.run();
            return true;
        });

        List<DayOfWeek> week = ReminderText.weekInLocalOrder();
        List<Chip> dayChips = new ArrayList<>();
        for (DayOfWeek day : week) {
            Chip chip = new Chip(context);
            chip.setText(day.getDisplayName(TextStyle.SHORT, Locale.getDefault()));
            chip.setCheckable(true);
            chip.setChecked(DaysOfWeek.contains(daysMask[0], day));
            chip.setOnCheckedChangeListener((button, checked) ->
                    daysMask[0] = DaysOfWeek.with(daysMask[0], day, checked));
            dayChips.add(chip);
            form.dayChipsGroup.addView(chip);
        }

        Runnable syncDayChips = () -> {
            for (int i = 0; i < week.size(); i++) {
                dayChips.get(i).setChecked(DaysOfWeek.contains(daysMask[0], week.get(i)));
            }
        };
        form.chipEveryDay.setOnClickListener(v -> {
            daysMask[0] = DaysOfWeek.NONE;
            syncDayChips.run();
        });
        form.chipWeekdays.setOnClickListener(v -> {
            daysMask[0] = TimeWindow.WEEKDAYS;
            syncDayChips.run();
        });
        form.chipWeekends.setOnClickListener(v -> {
            daysMask[0] = TimeWindow.WEEKENDS;
            syncDayChips.run();
        });

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.time_window_title)
                .setView(form.getRoot())
                .setPositiveButton(R.string.save, (d, which) ->
                        onChosen.accept(new TimeWindow(startMin[0], endMin[0], daysMask[0])))
                .setNeutralButton(R.string.time_window_clear, (d, which) ->
                        onChosen.accept(TimeWindow.NONE))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private static void pickClock(Context context, @Nullable Integer currentMin,
                                  int defaultHour, int defaultMinute, Consumer<Integer> onPicked) {
        int hour = currentMin != null ? currentMin / 60 : defaultHour;
        int minute = currentMin != null ? currentMin % 60 : defaultMinute;
        new TimePickerDialog(context, (picker, h, m) ->
                onPicked.accept(TimeWindow.minutesOf(h, m)),
                hour, minute, DateFormat.is24HourFormat(context))
                .show();
    }
}
