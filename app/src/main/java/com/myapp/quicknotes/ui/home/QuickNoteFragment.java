package com.myapp.quicknotes.ui.home;

import android.Manifest;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.chip.Chip;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.databinding.NoteFormBinding;
import com.myapp.quicknotes.places.ErrandGuess;
import com.myapp.quicknotes.ui.common.FolderPicker;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.common.NearbyKindsPicker;
import com.myapp.quicknotes.ui.common.ReminderTimePicker;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.placepicker.LocationPermissionRequest;
import com.myapp.quicknotes.ui.placepicker.PlacePickerViewModel;

// The "Make Note" tab: write a note with draft preservation and quick Time / Place / Nearby
// reminder pills, then save without leaving the start screen.
public class QuickNoteFragment extends Fragment {
    private NoteFormBinding form;
    private QuickNoteViewModel viewModel;
    private boolean restoringDraft;
    @Nullable
    private Runnable afterNotificationPermission;

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    Toast.makeText(requireContext(), R.string.notifications_denied,
                            Toast.LENGTH_LONG).show();
                }
                Runnable next = afterNotificationPermission;
                afterNotificationPermission = null;
                if (next != null) {
                    next.run();
                }
            });

    private final LocationPermissionRequest placeLocationPermission =
            new LocationPermissionRequest(this, this::saveAndOpenPlacePicker);
    private final LocationPermissionRequest nearbyLocationPermission =
            new LocationPermissionRequest(this, R.string.nearby_background_location_message,
                    this::pickNearbyKinds);

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        form = NoteFormBinding.inflate(inflater, container, false);
        return form.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(QuickNoteViewModel.class);
        FolderPicker folderPicker = new FolderPicker(form.folderSpinner,
                viewModel.getSelectedFolderId(), viewModel::setSelectedFolderId);
        viewModel.getFolders().observe(getViewLifecycleOwner(), folderPicker::setFolders);

        if (savedInstanceState == null) {
            restoringDraft = true;
            form.titleInput.setText(viewModel.getDraftTitle());
            form.contentInput.setText(viewModel.getDraftContent());
            restoringDraft = false;
        }

        TextWatcher draftWatcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (!restoringDraft && form != null) {
                    viewModel.saveDraft(
                            String.valueOf(form.titleInput.getText()),
                            String.valueOf(form.contentInput.getText()));
                }
            }
        };
        form.titleInput.addTextChangedListener(draftWatcher);
        form.contentInput.addTextChangedListener(draftWatcher);

        form.quickReminderScroll.setVisibility(View.VISIBLE);
        renderQuickReminderPills();
        form.saveButton.setOnClickListener(button -> save());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        form = null;
    }

    private void renderQuickReminderPills() {
        if (form == null) {
            return;
        }
        form.quickReminderChips.removeAllViews();

        // Time pill.
        QuickNoteViewModel.PendingTime pendingTime = viewModel.getPendingTime();
        Chip timeChip = inflateChip();
        timeChip.setChipIconResource(R.drawable.ic_schedule);
        if (pendingTime != null) {
            timeChip.setText(Formats.dateTime(pendingTime.triggerAt));
            timeChip.setCloseIconVisible(true);
            timeChip.setOnCloseIconClickListener(v -> {
                viewModel.setPendingTime(null);
                renderQuickReminderPills();
            });
        } else {
            timeChip.setText(R.string.quick_pill_time);
        }
        timeChip.setOnClickListener(v -> whenNotificationsAsked(this::pickTime));
        form.quickReminderChips.addView(timeChip);

        // Place pill (saves the draft and opens the map picker).
        Chip placeChip = inflateChip();
        placeChip.setChipIconResource(R.drawable.ic_place);
        placeChip.setText(R.string.quick_pill_place);
        placeChip.setOnClickListener(v -> startPlaceReminder());
        form.quickReminderChips.addView(placeChip);

        // Nearby pill.
        QuickNoteViewModel.PendingNearby pendingNearby = viewModel.getPendingNearby();
        Chip nearbyChip = inflateChip();
        nearbyChip.setChipIconResource(R.drawable.ic_store);
        if (pendingNearby != null) {
            nearbyChip.setText(Formats.capitalized(
                    Formats.kinds(requireContext(), pendingNearby.kinds)));
            nearbyChip.setCloseIconVisible(true);
            nearbyChip.setOnCloseIconClickListener(v -> {
                viewModel.setPendingNearby(null);
                renderQuickReminderPills();
            });
        } else {
            nearbyChip.setText(R.string.quick_pill_nearby);
        }
        nearbyChip.setOnClickListener(v ->
                whenNotificationsAsked(nearbyLocationPermission::start));
        form.quickReminderChips.addView(nearbyChip);
    }

    private Chip inflateChip() {
        return (Chip) getLayoutInflater().inflate(
                R.layout.chip_editor, form.quickReminderChips, false);
    }

    private void pickTime() {
        ReminderTimePicker.showForNewReminder(requireContext(), (triggerAt, repeat, repeatDays) -> {
            viewModel.setPendingTime(
                    new QuickNoteViewModel.PendingTime(triggerAt, repeat, repeatDays));
            renderQuickReminderPills();
        });
    }

    private void pickNearbyKinds() {
        if (form == null) {
            return;
        }
        QuickNoteViewModel.PendingNearby current = viewModel.getPendingNearby();
        String text = String.valueOf(form.titleInput.getText()) + " "
                + String.valueOf(form.contentInput.getText());
        NearbyKindsPicker.show(requireContext(),
                current != null ? current.kinds : ErrandGuess.kindsFor(text),
                android.R.string.ok,
                current != null ? current.window : TimeWindow.NONE,
                (kinds, window) -> {
                    viewModel.setPendingNearby(new QuickNoteViewModel.PendingNearby(kinds, window));
                    renderQuickReminderPills();
                });
    }

    private void startPlaceReminder() {
        String title = String.valueOf(form.titleInput.getText()).trim();
        if (title.isEmpty()) {
            form.titleInput.setError(getString(R.string.error_enter_title));
            return;
        }
        whenNotificationsAsked(placeLocationPermission::start);
    }

    private void saveAndOpenPlacePicker() {
        if (form == null) {
            return;
        }
        String title = String.valueOf(form.titleInput.getText()).trim();
        if (title.isEmpty()) {
            form.titleInput.setError(getString(R.string.error_enter_title));
            return;
        }
        String content = String.valueOf(form.contentInput.getText());
        viewModel.saveNote(title, content, noteId -> {
            if (form == null) {
                return;
            }
            clearFormFields();
            Screens.open(this, R.id.homeFragment, R.id.placePickerFragment,
                    PlacePickerViewModel.argsForNewReminder(noteId));
        });
    }

    private void save() {
        String title = String.valueOf(form.titleInput.getText()).trim();
        if (title.isEmpty()) {
            form.titleInput.setError(getString(R.string.error_enter_title));
            return;
        }
        boolean hadReminder = viewModel.hasPendingReminder();
        viewModel.saveNote(title, String.valueOf(form.contentInput.getText()), noteId -> {
            if (form == null) {
                return;
            }
            clearFormFields();
            Toast.makeText(requireContext(),
                    hadReminder ? R.string.note_and_reminder_saved : R.string.note_saved,
                    Toast.LENGTH_SHORT).show();
        });
    }

    private void clearFormFields() {
        restoringDraft = true;
        form.titleInput.setText("");
        form.contentInput.setText("");
        restoringDraft = false;
        renderQuickReminderPills();
    }

    private void whenNotificationsAsked(Runnable next) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !viewModel.canShowNotifications()) {
            afterNotificationPermission = next;
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            next.run();
        }
    }
}
