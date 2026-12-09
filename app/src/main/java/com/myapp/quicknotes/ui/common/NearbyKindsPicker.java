package com.myapp.quicknotes.ui.common;

import android.content.Context;
import android.widget.Toast;

import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.places.PlaceKinds;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

// Asks which kinds of place a nearby reminder should go off near, with an optional active time/day
// window. The kinds already chosen, or those the note suggests, come ticked and first in the list,
// so the usual answer is one tap.
public final class NearbyKindsPicker {
    private NearbyKindsPicker() {
    }

    public static void show(Context context, List<String> ticked, Consumer<List<String>> onChosen) {
        show(context, ticked, R.string.set_reminder, TimeWindow.NONE,
                (kinds, window) -> onChosen.accept(kinds));
    }

    public static void show(Context context, List<String> ticked, @StringRes int confirmLabel,
                            Consumer<List<String>> onChosen) {
        show(context, ticked, confirmLabel, TimeWindow.NONE,
                (kinds, window) -> onChosen.accept(kinds));
    }

    public static void show(Context context, List<String> ticked, @StringRes int confirmLabel,
                            TimeWindow initialWindow, BiConsumer<List<String>, TimeWindow> onChosen) {
        List<String> kinds = new ArrayList<>(ticked);
        for (String kind : PlaceKinds.errandKinds()) {
            if (!kinds.contains(kind)) {
                kinds.add(kind);
            }
        }
        String[] labels = new String[kinds.size()];
        boolean[] checked = new boolean[kinds.size()];
        for (int i = 0; i < kinds.size(); i++) {
            labels[i] = Formats.capitalized(kinds.get(i));
            checked[i] = ticked.contains(kinds.get(i));
        }
        final TimeWindow[] window = {initialWindow != null ? initialWindow : TimeWindow.NONE};
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.nearby_kinds_title)
                .setMultiChoiceItems(labels, checked, (d, which, isChecked) ->
                        checked[which] = isChecked)
                .setPositiveButton(confirmLabel, null)
                .setNeutralButton(windowButtonLabel(context, window[0]), null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        // Set here rather than above, so pressing confirm with nothing ticked (or opening the time
        // window picker) doesn't close the list.
        dialog.setOnShowListener(shown -> {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                List<String> chosen = new ArrayList<>();
                for (int i = 0; i < kinds.size(); i++) {
                    if (checked[i]) {
                        chosen.add(kinds.get(i));
                    }
                }
                if (chosen.isEmpty()) {
                    Toast.makeText(context, R.string.nearby_kinds_none, Toast.LENGTH_SHORT)
                            .show();
                    return;
                }
                dialog.dismiss();
                onChosen.accept(chosen, window[0]);
            });
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(button ->
                    TimeWindowPicker.show(context, window[0], picked -> {
                        window[0] = picked;
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                                .setText(windowButtonLabel(context, picked));
                    }));
        });
        dialog.show();
    }

    private static String windowButtonLabel(Context context, TimeWindow window) {
        return window.isEmpty()
                ? context.getString(R.string.time_window_button)
                : ReminderText.windowLabel(context, window);
    }
}
