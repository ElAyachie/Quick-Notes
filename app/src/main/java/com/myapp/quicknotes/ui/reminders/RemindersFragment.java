package com.myapp.quicknotes.ui.reminders;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.ReminderWithNote;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.databinding.FragmentRemindersBinding;
import com.myapp.quicknotes.reminders.ReminderHealth;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.common.NearbyKindsPicker;
import com.myapp.quicknotes.ui.common.ReminderText;
import com.myapp.quicknotes.ui.common.ReminderTimePicker;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.editor.NoteEditorViewModel;
import com.myapp.quicknotes.ui.placepicker.PlacePickerViewModel;
import com.myapp.quicknotes.ui.settings.AppSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

// Two lists: "Upcoming" holds the reminders still waiting to fire (time reminders soonest first,
// then location reminders); "History" holds the ones that have fired, most recent first.
// Tapping a waiting reminder offers to edit it, open its note or delete it; tapping a history
// entry opens its note. Long press offers to delete either.
public class RemindersFragment extends Fragment {
    private static final int TAB_UPCOMING = 0;
    private static final int TAB_HISTORY = 1;

    private FragmentRemindersBinding binding;
    private RemindersViewModel viewModel;
    private List<ReminderWithNote> latestUpcoming = new ArrayList<>();
    private boolean hasHistoryItems;
    @Nullable
    private ReminderHealth.Issue currentIssue;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentRemindersBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(RemindersViewModel.class);

        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.tab_upcoming));
        binding.tabs.addTab(binding.tabs.newTab().setText(R.string.tab_history));
        binding.tabs.selectTab(binding.tabs.getTabAt(
                viewModel.isShowingHistory() ? TAB_HISTORY : TAB_UPCOMING));
        binding.tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                viewModel.setShowingHistory(tab.getPosition() == TAB_HISTORY);
                updateBanners();
                requireActivity().invalidateMenu();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {
            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {
            }
        });

        binding.healthFixButton.setOnClickListener(button -> fixHealthIssue());
        binding.pauseNearbySwitch.setOnCheckedChangeListener((button, checked) -> {
            if (button.isPressed()) {
                AppSettings.setNearbyPausedForToday(requireContext(), checked);
                updatePauseLabel(checked);
            }
        });

        ReminderAdapter adapter = new ReminderAdapter(this::onReminderTapped, this::confirmDelete);
        binding.reminderList.setAdapter(adapter);
        viewModel.getUpcoming().observe(getViewLifecycleOwner(), upcoming -> {
            latestUpcoming = upcoming;
            updateBanners();
        });
        viewModel.getReminders().observe(getViewLifecycleOwner(), reminders -> {
            adapter.submitList(reminders);
            if (viewModel.isShowingHistory()) {
                hasHistoryItems = !reminders.isEmpty();
                requireActivity().invalidateMenu();
            }
            binding.emptyText.setText(viewModel.isShowingHistory()
                    ? R.string.no_history : R.string.no_reminders);
            binding.emptyState.setVisibility(reminders.isEmpty() ? View.VISIBLE : View.GONE);
        });

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.reminders, menu);
            }

            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                MenuItem clear = menu.findItem(R.id.action_clear_history);
                if (clear != null) {
                    clear.setVisible(viewModel.isShowingHistory() && hasHistoryItems);
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() == R.id.action_errands_map) {
                    Screens.open(RemindersFragment.this, R.id.remindersFragment,
                            R.id.errandsMapFragment, null);
                    return true;
                }
                if (item.getItemId() == R.id.action_clear_history) {
                    confirmClearHistory();
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onResume() {
        super.onResume();
        updateBanners();
    }

    private void updateBanners() {
        if (binding == null) {
            return;
        }
        if (viewModel.isShowingHistory()) {
            binding.healthBanner.setVisibility(View.GONE);
            binding.pauseNearbyBar.setVisibility(View.GONE);
            return;
        }
        currentIssue = viewModel.checkHealth(latestUpcoming);
        if (currentIssue == null) {
            binding.healthBanner.setVisibility(View.GONE);
        } else {
            binding.healthBanner.setVisibility(View.VISIBLE);
            binding.healthMessage.setText(healthMessageFor(currentIssue));
        }
        boolean hasNearby = false;
        for (ReminderWithNote item : latestUpcoming) {
            if (item.getReminder().getType() == ReminderType.NEARBY) {
                hasNearby = true;
                break;
            }
        }
        if (hasNearby) {
            binding.pauseNearbyBar.setVisibility(View.VISIBLE);
            boolean paused = AppSettings.isNearbyPaused(
                    requireContext(), System.currentTimeMillis());
            binding.pauseNearbySwitch.setChecked(paused);
            updatePauseLabel(paused);
        } else {
            binding.pauseNearbyBar.setVisibility(View.GONE);
        }
    }

    private void updatePauseLabel(boolean paused) {
        binding.pauseNearbySwitch.setText(paused
                ? R.string.nearby_paused_until_tomorrow : R.string.pause_nearby_for_today);
    }

    private int healthMessageFor(ReminderHealth.Issue issue) {
        switch (issue) {
            case NOTIFICATIONS_OFF:
                return R.string.reminder_health_notifications_off;
            case LOCATION_OFF:
                return R.string.reminder_health_location_off;
            case LOCATION_PERMISSION_MISSING:
                return R.string.reminder_health_location_permission;
            default:
                return R.string.reminder_health_exact_alarms;
        }
    }

    private void fixHealthIssue() {
        if (currentIssue == null) {
            return;
        }
        String pkg = requireContext().getPackageName();
        Intent intent;
        switch (currentIssue) {
            case NOTIFICATIONS_OFF:
                intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, pkg);
                break;
            case LOCATION_OFF:
                intent = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
                break;
            case LOCATION_PERMISSION_MISSING:
                intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + pkg));
                break;
            default:
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    intent = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:" + pkg));
                } else {
                    intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + pkg));
                }
                break;
        }
        startActivity(intent);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void onReminderTapped(ReminderWithNote item) {
        if (item.getReminder().hasFired()) {
            showHistoryActions(item);
            return;
        }
        // A nearby reminder waits until it is put away, which can be done from here too.
        boolean nearby = item.getReminder().getType() == ReminderType.NEARBY;
        List<String> actions = new ArrayList<>();
        List<Runnable> handlers = new ArrayList<>();
        actions.add(getString(R.string.edit_reminder));
        handlers.add(() -> edit(item.getReminder()));
        if (nearby) {
            actions.add(getString(R.string.mark_done));
            handlers.add(() -> viewModel.markNearbyDone(item.getReminder()));
        }
        actions.add(getString(R.string.open_note));
        handlers.add(() -> openNote(item));
        actions.add(getString(R.string.delete));
        handlers.add(() -> confirmDelete(item));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(item.getNoteTitle())
                .setItems(actions.toArray(new String[0]),
                        (dialog, which) -> handlers.get(which).run())
                .show();
    }

    private void showHistoryActions(ReminderWithNote item) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(item.getNoteTitle())
                .setItems(new CharSequence[]{
                                getString(R.string.remind_again),
                                getString(R.string.open_note),
                                getString(R.string.remove_from_history)},
                        (dialog, which) -> {
                            if (which == 0) {
                                remindAgain(item.getReminder());
                            } else if (which == 1) {
                                openNote(item);
                            } else {
                                confirmDelete(item);
                            }
                        })
                .show();
    }

    private void remindAgain(Reminder past) {
        if (past.getType() == ReminderType.TIME) {
            ReminderTimePicker.showForNewReminder(requireContext(),
                    (triggerAt, repeat, repeatDays) -> {
                        viewModel.addTimeReminder(past.getNoteId(), triggerAt, repeat, repeatDays);
                        String message = repeat == Repeat.NONE
                                ? getString(R.string.reminder_set, Formats.dateTime(triggerAt))
                                : getString(R.string.reminder_set_repeating,
                                Formats.dateTime(triggerAt),
                                ReminderText.repeatLabel(requireContext(), repeat, repeatDays));
                        Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
                    });
        } else if (past.getType() == ReminderType.NEARBY) {
            NearbyKindsPicker.show(requireContext(), past.getKinds(), R.string.set_reminder,
                    past.getTimeWindow(), (kinds, window) -> {
                        viewModel.addNearbyReminder(past.getNoteId(), kinds, window);
                        Toast.makeText(requireContext(),
                                getString(R.string.nearby_reminder_set,
                                        Formats.kinds(requireContext(), kinds)),
                                Toast.LENGTH_LONG).show();
                    });
        } else {
            Screens.open(this, R.id.remindersFragment, R.id.placePickerFragment,
                    PlacePickerViewModel.argsForCopy(past));
        }
    }

    private void confirmClearHistory() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.clear_history_title)
                .setMessage(R.string.clear_history_message)
                .setPositiveButton(R.string.clear_history, (dialog, which) -> {
                    viewModel.clearHistory();
                    Toast.makeText(requireContext(), R.string.history_cleared,
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // A time reminder is changed through the same questions that set it; a location
    // reminder goes back to the map; a nearby one shows its kinds of place again.
    private void edit(Reminder reminder) {
        if (reminder.getType() == ReminderType.NEARBY) {
            NearbyKindsPicker.show(requireContext(), reminder.getKinds(), R.string.save_changes,
                    reminder.getTimeWindow(), (kinds, window) -> {
                        viewModel.changeKinds(reminder, kinds, window);
                        Toast.makeText(requireContext(), R.string.reminder_updated,
                                Toast.LENGTH_SHORT).show();
                    });
        } else if (reminder.getType() == ReminderType.TIME) {
            ReminderTimePicker.show(requireContext(),
                    Objects.requireNonNull(reminder.getTriggerAt()), reminder.getRepeat(),
                    reminder.getRepeatDays(),
                    (triggerAt, repeat, repeatDays) -> {
                        viewModel.rescheduleReminder(reminder, triggerAt, repeat, repeatDays);
                        Toast.makeText(requireContext(), R.string.reminder_updated,
                                Toast.LENGTH_SHORT).show();
                    });
        } else {
            Screens.open(this, R.id.remindersFragment, R.id.placePickerFragment,
                    PlacePickerViewModel.argsForEditing(reminder));
        }
    }

    private void openNote(ReminderWithNote item) {
        // The folder argument only matters for new notes; the editor reads this note's own folder.
        Screens.open(this, R.id.remindersFragment, R.id.noteEditorFragment,
                NoteEditorViewModel.args(item.getReminder().getNoteId(), Folder.DEFAULT_ID));
    }

    private void confirmDelete(ReminderWithNote item) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(item.getReminder().hasFired()
                        ? R.string.remove_from_history_title : R.string.delete_reminder_title)
                .setMessage(getString(R.string.delete_reminder_message, item.getNoteTitle()))
                .setPositiveButton(R.string.delete,
                        (dialog, which) -> viewModel.deleteReminder(item.getReminder()))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
