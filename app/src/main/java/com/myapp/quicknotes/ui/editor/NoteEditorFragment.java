package com.myapp.quicknotes.ui.editor;

import android.Manifest;
import android.content.Intent;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuProvider;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import androidx.navigation.fragment.NavHostFragment;

import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.data.Repeat;
import com.myapp.quicknotes.data.TimeWindow;
import com.myapp.quicknotes.databinding.ItemChecklistRowBinding;
import com.myapp.quicknotes.databinding.NoteFormBinding;
import com.myapp.quicknotes.places.ErrandGuess;
import com.myapp.quicknotes.reminders.LocationAccess;
import com.myapp.quicknotes.search.SearchRepository;
import com.myapp.quicknotes.ui.common.FolderPicker;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.common.NearbyKindsPicker;
import com.myapp.quicknotes.ui.common.ReminderText;
import com.myapp.quicknotes.ui.common.ReminderTimePicker;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.notes.NoteAdapter;
import com.myapp.quicknotes.ui.placepicker.LocationPermissionRequest;
import com.myapp.quicknotes.ui.placepicker.PlacePickerViewModel;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

// Edits one note: its title, folder and text (or interactive checklist). Also shows active
// reminders on the note, offers one-tap reminder suggestions while typing, and links related notes.
public class NoteEditorFragment extends Fragment {
    private static final long SUGGESTION_DEBOUNCE_MS = 400;

    private NoteFormBinding form;
    private NoteEditorViewModel viewModel;
    private FolderPicker folderPicker;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refreshSuggestionsTask = this::refreshSuggestions;

    private List<Reminder> activeReminders = Collections.emptyList();
    private List<Checklist.Line> checklistLines = new ArrayList<>();
    private boolean dismissedTimeSuggestion;
    private boolean dismissedNearbySuggestion;
    @Nullable
    private NoteReminderSuggestions.TimeSuggestion pendingQuickTime;
    @Nullable
    private NoteReminderSuggestions.NearbySuggestion pendingQuickNearby;

    // Asked just before the first reminder is set. The reminder is set either way; without the
    // permission it simply stays silent, and the user is told so.
    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (!granted) {
                    Toast.makeText(requireContext(), R.string.notifications_denied,
                            Toast.LENGTH_LONG).show();
                }
                chooseWhenOrWhere();
            });

    private final LocationPermissionRequest locationPermission =
            new LocationPermissionRequest(this, this::openPlacePicker);
    private final LocationPermissionRequest nearbyLocationPermission =
            new LocationPermissionRequest(this, R.string.nearby_background_location_message,
                    this::afterNearbyPermission);

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        form = NoteFormBinding.inflate(inflater, container, false);
        return form.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(NoteEditorViewModel.class);
        folderPicker = new FolderPicker(form.folderSpinner, viewModel.getSelectedFolderId(),
                viewModel::setSelectedFolderId);
        viewModel.getFolders().observe(getViewLifecycleOwner(), folderPicker::setFolders);
        viewModel.getNote().observe(getViewLifecycleOwner(), this::showNote);
        viewModel.getActiveReminders().observe(getViewLifecycleOwner(), reminders -> {
            activeReminders = reminders != null ? reminders : Collections.emptyList();
            showActiveReminders();
            scheduleSuggestionsRefresh();
        });
        viewModel.getRelatedNotes().observe(getViewLifecycleOwner(), this::showRelatedNotes);
        viewModel.isNoteMissing().observe(getViewLifecycleOwner(), missing -> {
            if (missing) {
                Toast.makeText(requireContext(), R.string.note_no_longer_exists,
                        Toast.LENGTH_LONG).show();
                close();
            }
        });

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                scheduleSuggestionsRefresh();
            }
        };
        form.titleInput.addTextChangedListener(watcher);
        form.contentInput.addTextChangedListener(watcher);

        form.addChecklistItemButton.setOnClickListener(button -> {
            checklistLines.add(Checklist.Line.task(false, ""));
            renderChecklist(checklistLines.size() - 1);
            syncContentFromChecklist();
        });

        form.saveButton.setOnClickListener(button -> save(null));

        requireActivity().addMenuProvider(new EditorMenu(), getViewLifecycleOwner(),
                Lifecycle.State.RESUMED);
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(),
                new OnBackPressedCallback(true) {
                    @Override
                    public void handleOnBackPressed() {
                        leave();
                    }
                });
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        handler.removeCallbacks(refreshSuggestionsTask);
        form = null;
        folderPicker = null;
    }

    private void showNote(Note note) {
        if (!viewModel.isFormFilled()) {
            String initialTitle = note.isNew() && viewModel.getInitialTitle() != null
                    ? viewModel.getInitialTitle() : note.getTitle();
            String initialContent = note.isNew() && viewModel.getInitialContent() != null
                    ? viewModel.getInitialContent() : note.getContent();
            form.titleInput.setText(initialTitle);
            form.contentInput.setText(initialContent);
            folderPicker.select(viewModel.getSelectedFolderId());
            if (Checklist.hasChecklist(initialContent)) {
                viewModel.setChecklistMode(true);
            }
            viewModel.markFormFilled();
        }
        applyBodyMode();
        if (note.isNew()) {
            form.dateText.setVisibility(View.GONE);
        } else {
            form.dateText.setText(getString(R.string.last_edited, Formats.date(note.getUpdatedAt())));
            form.dateText.setVisibility(View.VISIBLE);
        }
        scheduleSuggestionsRefresh();
        // "Delete note" only makes sense once the note is stored.
        requireActivity().invalidateMenu();
    }

    private void applyBodyMode() {
        if (form == null) {
            return;
        }
        if (viewModel.isChecklistMode()) {
            checklistLines = Checklist.parse(String.valueOf(form.contentInput.getText()));
            if (checklistLines.isEmpty()) {
                checklistLines.add(Checklist.Line.task(false, ""));
                syncContentFromChecklist();
            }
            form.contentInput.setVisibility(View.GONE);
            form.checklistScroll.setVisibility(View.VISIBLE);
            renderChecklist(-1);
        } else {
            form.checklistScroll.setVisibility(View.GONE);
            form.contentInput.setVisibility(View.VISIBLE);
        }
    }

    private void toggleChecklistMode() {
        if (viewModel.isChecklistMode()) {
            syncContentFromChecklist();
            viewModel.setChecklistMode(false);
            applyBodyMode();
        } else {
            String current = String.valueOf(form.contentInput.getText());
            String converted = Checklist.hasChecklist(current)
                    ? current : Checklist.convertTextToChecklist(current);
            form.contentInput.setText(converted);
            viewModel.setChecklistMode(true);
            applyBodyMode();
        }
    }

    private void renderChecklist(int focusIndex) {
        if (form == null) {
            return;
        }
        form.checklistContainer.removeAllViews();
        LayoutInflater inflater = LayoutInflater.from(requireContext());
        for (int i = 0; i < checklistLines.size(); i++) {
            final int index = i;
            Checklist.Line line = checklistLines.get(i);
            ItemChecklistRowBinding row = ItemChecklistRowBinding.inflate(
                    inflater, form.checklistContainer, false);
            row.itemCheckbox.setVisibility(line.task ? View.VISIBLE : View.INVISIBLE);
            row.itemCheckbox.setChecked(line.checked);
            row.itemText.setText(line.text);
            styleChecklistText(row.itemText, line.task && line.checked);

            row.itemCheckbox.setOnCheckedChangeListener((button, checked) -> {
                boolean wasAllChecked = Checklist.allChecked(Checklist.serialize(checklistLines));
                checklistLines.set(index, checklistLines.get(index).withChecked(checked));
                styleChecklistText(row.itemText, checked);
                syncContentFromChecklist();
                autoSaveChecklistToggle();
                if (!wasAllChecked && checked
                        && Checklist.allChecked(Checklist.serialize(checklistLines))) {
                    offerCompleteNearbyReminder();
                }
            });

            row.itemText.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    if (index < checklistLines.size()) {
                        checklistLines.set(index,
                                checklistLines.get(index).withText(s.toString()));
                        syncContentFromChecklist();
                    }
                }
            });

            row.itemText.setOnEditorActionListener((v, actionId, event) -> {
                if (actionId == EditorInfo.IME_ACTION_NEXT
                        || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER
                        && event.getAction() == KeyEvent.ACTION_DOWN)) {
                    checklistLines.add(index + 1, Checklist.Line.task(false, ""));
                    renderChecklist(index + 1);
                    syncContentFromChecklist();
                    return true;
                }
                return false;
            });

            row.itemRemove.setOnClickListener(button -> {
                checklistLines.remove(index);
                if (checklistLines.isEmpty()) {
                    checklistLines.add(Checklist.Line.task(false, ""));
                }
                renderChecklist(-1);
                syncContentFromChecklist();
            });

            form.checklistContainer.addView(row.getRoot());
            if (index == focusIndex) {
                row.itemText.requestFocus();
                row.itemText.setSelection(row.itemText.length());
            }
        }
    }

    private void styleChecklistText(EditText text, boolean checked) {
        if (checked) {
            text.setPaintFlags(text.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            text.setAlpha(0.55f);
        } else {
            text.setPaintFlags(text.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            text.setAlpha(1.0f);
        }
    }

    private void syncContentFromChecklist() {
        if (form == null) {
            return;
        }
        String serialized = Checklist.serialize(checklistLines);
        if (!serialized.equals(String.valueOf(form.contentInput.getText()))) {
            form.contentInput.setText(serialized);
        }
    }

    // Checking items off on an already-saved note persists right away so errands don't require
    // an extra Save tap.
    private void autoSaveChecklistToggle() {
        if (!viewModel.isNewNote() && !title().isEmpty()) {
            viewModel.save(title(), content(), () -> {
            });
        }
    }

    // When the last item of a checklist is checked off and a nearby reminder is waiting on this
    // note, offer one-tap completion.
    private void offerCompleteNearbyReminder() {
        List<Reminder> waitingNearby = new ArrayList<>();
        for (Reminder reminder : activeReminders) {
            if (reminder.getType() == ReminderType.NEARBY) {
                waitingNearby.add(reminder);
            }
        }
        if (waitingNearby.isEmpty() || form == null) {
            return;
        }
        Snackbar.make(form.getRoot(), R.string.checklist_all_done_prompt, Snackbar.LENGTH_LONG)
                .setAction(R.string.mark_reminder_done, button -> {
                    for (Reminder reminder : waitingNearby) {
                        viewModel.markNearbyDone(reminder);
                    }
                    Toast.makeText(requireContext(), R.string.nearby_reminder_completed,
                            Toast.LENGTH_SHORT).show();
                })
                .show();
    }

    private void showActiveReminders() {
        if (form == null) {
            return;
        }
        form.activeRemindersChips.removeAllViews();
        for (Reminder reminder : activeReminders) {
            Chip chip = (Chip) getLayoutInflater().inflate(
                    R.layout.chip_editor, form.activeRemindersChips, false);
            chip.setText(ReminderText.trigger(requireContext(), reminder));
            chip.setChipIconResource(NoteAdapter.iconFor(reminder.getType()));
            chip.setOnClickListener(v -> onActiveReminderTapped(reminder));
            form.activeRemindersChips.addView(chip);
        }
        form.activeRemindersScroll.setVisibility(
                activeReminders.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void onActiveReminderTapped(Reminder reminder) {
        boolean nearby = reminder.getType() == ReminderType.NEARBY;
        List<String> actions = new ArrayList<>();
        List<Runnable> handlers = new ArrayList<>();
        actions.add(getString(R.string.edit_reminder));
        handlers.add(() -> editReminder(reminder));
        if (nearby) {
            actions.add(getString(R.string.mark_done));
            handlers.add(() -> viewModel.markNearbyDone(reminder));
        }
        actions.add(getString(R.string.delete));
        handlers.add(() -> viewModel.deleteReminder(reminder));
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(ReminderText.trigger(requireContext(), reminder))
                .setItems(actions.toArray(new String[0]),
                        (dialog, which) -> handlers.get(which).run())
                .show();
    }

    private void editReminder(Reminder reminder) {
        if (reminder.getType() == ReminderType.NEARBY) {
            NearbyKindsPicker.show(requireContext(), reminder.getKinds(), R.string.save_changes,
                    reminder.getTimeWindow(),
                    (kinds, window) -> {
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
            Screens.open(this, R.id.noteEditorFragment, R.id.placePickerFragment,
                    PlacePickerViewModel.argsForEditing(reminder));
        }
    }

    private void scheduleSuggestionsRefresh() {
        handler.removeCallbacks(refreshSuggestionsTask);
        handler.postDelayed(refreshSuggestionsTask, SUGGESTION_DEBOUNCE_MS);
    }

    private void refreshSuggestions() {
        if (form == null) {
            return;
        }
        form.suggestionChips.removeAllViews();

        // If this note was opened by sharing a Google Maps link, offer one-tap pinning.
        if (viewModel.hasSharedLocation()) {
            Chip pinChip = (Chip) getLayoutInflater().inflate(
                    R.layout.chip_editor, form.suggestionChips, false);
            String placeLabel = viewModel.getSharedPlaceName();
            pinChip.setText(placeLabel != null && !placeLabel.isEmpty()
                    ? getString(R.string.shared_place_pin_named, placeLabel)
                    : getString(R.string.shared_place_pin));
            pinChip.setChipIconResource(R.drawable.ic_place);
            pinChip.setCloseIconVisible(true);
            pinChip.setOnCloseIconClickListener(v -> {
                viewModel.clearSharedLocation();
                refreshSuggestions();
            });
            pinChip.setOnClickListener(v -> startSettingReminder(ReminderType.LOCATION));
            form.suggestionChips.addView(pinChip);
        }

        String text = title() + "\n" + content();
        NoteReminderSuggestions.Result suggestions = NoteReminderSuggestions.analyze(
                text, System.currentTimeMillis(), ZoneId.systemDefault(), activeReminders);

        if (suggestions.time != null && !dismissedTimeSuggestion) {
            NoteReminderSuggestions.TimeSuggestion time = suggestions.time;
            Chip chip = (Chip) getLayoutInflater().inflate(
                    R.layout.chip_editor, form.suggestionChips, false);
            String label = time.repeat == Repeat.NONE
                    ? getString(R.string.suggest_time_reminder, Formats.dateTime(time.triggerAt))
                    : getString(R.string.suggest_time_reminder_repeating,
                            Formats.dateTime(time.triggerAt),
                            ReminderText.repeatLabel(requireContext(), time.repeat,
                                    time.repeatDays));
            chip.setText(label);
            chip.setChipIconResource(R.drawable.ic_schedule);
            chip.setCloseIconVisible(true);
            chip.setOnCloseIconClickListener(v -> {
                dismissedTimeSuggestion = true;
                refreshSuggestions();
            });
            chip.setOnClickListener(v -> applyTimeSuggestion(time));
            form.suggestionChips.addView(chip);
        }

        if (suggestions.nearby != null && !dismissedNearbySuggestion) {
            NoteReminderSuggestions.NearbySuggestion nearby = suggestions.nearby;
            Chip chip = (Chip) getLayoutInflater().inflate(
                    R.layout.chip_editor, form.suggestionChips, false);
            chip.setText(getString(R.string.suggest_nearby_reminder,
                    Formats.kinds(requireContext(), nearby.kinds)));
            chip.setChipIconResource(R.drawable.ic_store);
            chip.setCloseIconVisible(true);
            chip.setOnCloseIconClickListener(v -> {
                dismissedNearbySuggestion = true;
                refreshSuggestions();
            });
            chip.setOnClickListener(v -> applyNearbySuggestion(nearby));
            form.suggestionChips.addView(chip);
        }

        form.suggestionScroll.setVisibility(
                form.suggestionChips.getChildCount() > 0 ? View.VISIBLE : View.GONE);
    }

    private void applyTimeSuggestion(NoteReminderSuggestions.TimeSuggestion suggestion) {
        pendingQuickTime = suggestion;
        pendingQuickNearby = null;
        startSettingReminder(ReminderType.TIME);
    }

    private void applyNearbySuggestion(NoteReminderSuggestions.NearbySuggestion suggestion) {
        pendingQuickNearby = suggestion;
        pendingQuickTime = null;
        startSettingReminder(ReminderType.NEARBY);
    }

    private void showRelatedNotes(List<SearchRepository.RelatedNote> related) {
        if (form == null) {
            return;
        }
        form.relatedNotesChips.removeAllViews();
        for (SearchRepository.RelatedNote item : related) {
            Chip chip = (Chip) getLayoutInflater().inflate(
                    R.layout.chip_editor, form.relatedNotesChips, false);
            chip.setText(item.title);
            chip.setChipIconResource(R.drawable.ic_note);
            chip.setOnClickListener(v -> openRelatedNote(item));
            form.relatedNotesChips.addView(chip);
        }
        form.relatedNotesSection.setVisibility(related.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void openRelatedNote(SearchRepository.RelatedNote target) {
        Runnable navigate = () -> {
            if (form == null) {
                return;
            }
            Screens.hideKeyboard(form.getRoot());
            NavHostFragment.findNavController(this).navigate(
                    R.id.noteEditorFragment,
                    NoteEditorViewModel.args(target.noteId, target.folderId));
        };
        if (!viewModel.hasUnsavedChanges(title(), content())) {
            navigate.run();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.save_changes_question)
                .setPositiveButton(R.string.save, (dialog, which) -> save(navigate))
                .setNegativeButton(R.string.discard, (dialog, which) -> navigate.run())
                .setNeutralButton(android.R.string.cancel, null)
                .show();
    }

    private String title() {
        return String.valueOf(form.titleInput.getText()).trim();
    }

    private String content() {
        return String.valueOf(form.contentInput.getText());
    }

    // Saves the note and then runs `afterwards`, unless the title is missing.
    private void save(@Nullable Runnable afterwards) {
        if (title().isEmpty()) {
            form.titleInput.setError(getString(R.string.error_enter_title));
            return;
        }
        viewModel.save(title(), content(), () -> {
            if (form == null) {
                return;
            }
            Toast.makeText(requireContext(), R.string.note_saved, Toast.LENGTH_SHORT).show();
            if (afterwards != null) {
                afterwards.run();
            }
        });
    }

    // Back and the toolbar arrow both end up here.
    private void leave() {
        if (!viewModel.hasUnsavedChanges(title(), content())) {
            close();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setMessage(R.string.save_changes_question)
                .setPositiveButton(R.string.save, (dialog, which) -> save(this::close))
                .setNegativeButton(R.string.discard, (dialog, which) -> close())
                .setNeutralButton(android.R.string.cancel, null)
                .show();
    }

    private void close() {
        Screens.hideKeyboard(form.getRoot());
        NavHostFragment.findNavController(this).popBackStack();
    }

    private void confirmDelete() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.delete_note_title)
                .setMessage(R.string.delete_note_message)
                .setPositiveButton(R.string.delete, (dialog, which) -> {
                    viewModel.delete();
                    Toast.makeText(requireContext(), R.string.moved_to_trash, Toast.LENGTH_SHORT)
                            .show();
                    close();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    // A reminder belongs to a stored note, so the note is saved first when it needs to be.
    private void startSettingReminder(ReminderType type) {
        viewModel.setPendingReminderType(type);
        if (viewModel.isNewNote() || viewModel.hasUnsavedChanges(title(), content())) {
            save(this::askForNotificationPermission);
        } else {
            askForNotificationPermission();
        }
    }

    private void askForNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && !viewModel.canShowNotifications()) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            chooseWhenOrWhere();
        }
    }

    private void chooseWhenOrWhere() {
        if (viewModel.getPendingReminderType() == ReminderType.LOCATION) {
            locationPermission.start();
        } else if (viewModel.getPendingReminderType() == ReminderType.NEARBY) {
            nearbyLocationPermission.start();
        } else if (pendingQuickTime != null) {
            NoteReminderSuggestions.TimeSuggestion suggestion = pendingQuickTime;
            pendingQuickTime = null;
            setReminder(suggestion.triggerAt, suggestion.repeat, suggestion.repeatDays);
        } else {
            ReminderTimePicker.showForNewReminder(requireContext(), this::setReminder);
        }
    }

    private void afterNearbyPermission() {
        if (pendingQuickNearby != null) {
            NoteReminderSuggestions.NearbySuggestion suggestion = pendingQuickNearby;
            pendingQuickNearby = null;
            viewModel.addNearbyReminder(suggestion.kinds);
            Toast.makeText(requireContext(), nearbyReminderSetMessage(suggestion.kinds),
                    Toast.LENGTH_LONG).show();
            return;
        }
        pickNearbyKinds();
    }

    // The kinds the note's words suggest come ticked.
    private void pickNearbyKinds() {
        if (form == null) {
            return;
        }
        NearbyKindsPicker.show(requireContext(),
                ErrandGuess.kindsFor(title() + " " + content()), R.string.set_reminder,
                TimeWindow.NONE, (kinds, window) -> {
                    viewModel.addNearbyReminder(kinds, window);
                    Toast.makeText(requireContext(), nearbyReminderSetMessage(kinds),
                            Toast.LENGTH_LONG).show();
                });
    }

    private String nearbyReminderSetMessage(List<String> kinds) {
        if (!LocationAccess.isLocationOn(requireContext())) {
            return getString(R.string.location_reminder_set_but_location_off);
        }
        return getString(R.string.nearby_reminder_set, Formats.kinds(requireContext(), kinds));
    }

    private void openPlacePicker() {
        Bundle args;
        if (viewModel.hasSharedLocation()) {
            args = PlacePickerViewModel.argsForSharedPlace(
                    viewModel.getNoteId(),
                    Objects.requireNonNull(viewModel.getSharedLatitude()),
                    Objects.requireNonNull(viewModel.getSharedLongitude()),
                    viewModel.getSharedPlaceName());
            viewModel.clearSharedLocation();
        } else {
            args = PlacePickerViewModel.argsForNewReminder(viewModel.getNoteId());
        }
        Screens.open(this, R.id.noteEditorFragment, R.id.placePickerFragment, args);
    }

    private void setReminder(long triggerAt, Repeat repeat, int repeatDays) {
        viewModel.addTimeReminder(triggerAt, repeat, repeatDays);
        String message = repeat == Repeat.NONE
                ? getString(R.string.reminder_set, Formats.dateTime(triggerAt))
                : getString(R.string.reminder_set_repeating, Formats.dateTime(triggerAt),
                        ReminderText.repeatLabel(requireContext(), repeat, repeatDays));
        if (viewModel.canScheduleExactAlarms()) {
            Toast.makeText(requireContext(), message, Toast.LENGTH_LONG).show();
        } else {
            offerExactAlarms(message);
        }
    }

    // Without the "Alarms & reminders" permission the system may deliver a reminder up to an hour
    // late. The reminder is set regardless; this offers the way to make it punctual.
    private void offerExactAlarms(String message) {
        Snackbar.make(form.getRoot(),
                        message + " " + getString(R.string.reminder_may_be_late),
                        Snackbar.LENGTH_LONG)
                .setAction(R.string.allow, button -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        startActivity(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:" + requireContext().getPackageName())));
                    }
                })
                .show();
    }

    private class EditorMenu implements MenuProvider {
        @Override
        public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
            inflater.inflate(R.menu.note_editor, menu);
        }

        @Override
        public void onPrepareMenu(@NonNull Menu menu) {
            menu.findItem(R.id.action_delete_note).setVisible(!viewModel.isNewNote());
            MenuItem checklist = menu.findItem(R.id.action_toggle_checklist);
            if (checklist != null) {
                checklist.setTitle(viewModel.isChecklistMode()
                        ? R.string.switch_to_text : R.string.toggle_checklist);
            }
        }

        @Override
        public boolean onMenuItemSelected(@NonNull MenuItem item) {
            if (item.getItemId() == R.id.action_toggle_checklist) {
                toggleChecklistMode();
                requireActivity().invalidateMenu();
                return true;
            }
            if (item.getItemId() == R.id.action_set_time_reminder) {
                pendingQuickTime = null;
                pendingQuickNearby = null;
                startSettingReminder(ReminderType.TIME);
                return true;
            }
            if (item.getItemId() == R.id.action_set_location_reminder) {
                pendingQuickTime = null;
                pendingQuickNearby = null;
                startSettingReminder(ReminderType.LOCATION);
                return true;
            }
            if (item.getItemId() == R.id.action_set_nearby_reminder) {
                pendingQuickTime = null;
                pendingQuickNearby = null;
                startSettingReminder(ReminderType.NEARBY);
                return true;
            }
            if (item.getItemId() == R.id.action_delete_note) {
                confirmDelete();
                return true;
            }
            return false;
        }
    }
}
