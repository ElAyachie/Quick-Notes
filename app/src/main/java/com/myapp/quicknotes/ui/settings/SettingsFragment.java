package com.myapp.quicknotes.ui.settings;

import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.backup.BackupCodec;
import com.myapp.quicknotes.backup.BackupRepository;

import java.io.InputStream;
import java.io.OutputStream;
import java.time.LocalDate;

public class SettingsFragment extends PreferenceFragmentCompat {
    private static final String KEY_EXPORT_JSON = "backup_export_json";
    private static final String KEY_IMPORT_JSON = "backup_import_json";
    private static final String KEY_EXPORT_MARKDOWN = "backup_export_markdown";

    private final ActivityResultLauncher<String> exportJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/json"),
                    this::exportJsonToUri);

    private final ActivityResultLauncher<String[]> importJsonLauncher =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(),
                    this::importJsonFromUri);

    private final ActivityResultLauncher<String> exportMarkdownLauncher =
            registerForActivityResult(new ActivityResultContracts.CreateDocument("application/zip"),
                    this::exportMarkdownToUri);

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.preferences, rootKey);
        ListPreference theme = findPreference(ThemeSettings.KEY);
        if (theme != null) {
            theme.setOnPreferenceChangeListener((preference, newValue) -> {
                ThemeSettings.apply((String) newValue);
                return true;
            });
        }
        SwitchPreferenceCompat pauseNearby = findPreference(AppSettings.KEY_NEARBY_PAUSED_TODAY);
        if (pauseNearby != null) {
            pauseNearby.setChecked(AppSettings.isNearbyPaused(
                    requireContext(), System.currentTimeMillis()));
            pauseNearby.setOnPreferenceChangeListener((preference, newValue) -> {
                AppSettings.setNearbyPausedForToday(requireContext(), Boolean.TRUE.equals(newValue));
                return true;
            });
        }
        ListPreference nearbyRadius = findPreference(AppSettings.KEY_NEARBY_ALERT_RADIUS);
        if (nearbyRadius != null) {
            nearbyRadius.setOnPreferenceChangeListener((preference, newValue) -> {
                // Re-register watched nearby circles with the newly chosen radius.
                requireView().post(() -> QuickNotesApp.container(requireContext())
                        .nearbyWatcher().requestRefresh(null, false));
                return true;
            });
        }

        Preference exportJson = findPreference(KEY_EXPORT_JSON);
        if (exportJson != null) {
            exportJson.setOnPreferenceClickListener(pref -> {
                exportJsonLauncher.launch("quicknotes-backup-" + LocalDate.now() + ".json");
                return true;
            });
        }
        Preference importJson = findPreference(KEY_IMPORT_JSON);
        if (importJson != null) {
            importJson.setOnPreferenceClickListener(pref -> {
                importJsonLauncher.launch(new String[]{"application/json", "text/plain", "*/*"});
                return true;
            });
        }
        Preference exportMarkdown = findPreference(KEY_EXPORT_MARKDOWN);
        if (exportMarkdown != null) {
            exportMarkdown.setOnPreferenceClickListener(pref -> {
                exportMarkdownLauncher.launch("quicknotes-markdown-" + LocalDate.now() + ".zip");
                return true;
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        SwitchPreferenceCompat pauseNearby = findPreference(AppSettings.KEY_NEARBY_PAUSED_TODAY);
        if (pauseNearby != null) {
            pauseNearby.setChecked(AppSettings.isNearbyPaused(
                    requireContext(), System.currentTimeMillis()));
        }
    }

    private void exportJsonToUri(Uri uri) {
        if (uri == null || getContext() == null) {
            return;
        }
        try {
            OutputStream out = requireContext().getContentResolver().openOutputStream(uri);
            if (out == null) {
                toast(getString(R.string.backup_failed));
                return;
            }
            backup().exportJsonTo(out, result -> {
                if (getContext() == null) {
                    return;
                }
                toast(result.ok
                        ? getString(R.string.backup_export_success,
                        result.notesCount, result.remindersCount)
                        : getString(R.string.backup_failed));
            });
        } catch (Exception e) {
            toast(getString(R.string.backup_failed));
        }
    }

    private void exportMarkdownToUri(Uri uri) {
        if (uri == null || getContext() == null) {
            return;
        }
        try {
            OutputStream out = requireContext().getContentResolver().openOutputStream(uri);
            if (out == null) {
                toast(getString(R.string.backup_failed));
                return;
            }
            backup().exportMarkdownZipTo(out, result -> {
                if (getContext() == null) {
                    return;
                }
                toast(result.ok
                        ? getString(R.string.backup_markdown_success, result.notesCount)
                        : getString(R.string.backup_failed));
            });
        } catch (Exception e) {
            toast(getString(R.string.backup_failed));
        }
    }

    private void importJsonFromUri(Uri uri) {
        if (uri == null || getContext() == null) {
            return;
        }
        try {
            InputStream in = requireContext().getContentResolver().openInputStream(uri);
            if (in == null) {
                toast(getString(R.string.backup_failed));
                return;
            }
            backup().readSnapshot(in, snapshot -> {
                if (getContext() == null) {
                    return;
                }
                if (snapshot == null) {
                    toast(getString(R.string.backup_invalid_file));
                    return;
                }
                confirmImport(snapshot);
            });
        } catch (Exception e) {
            toast(getString(R.string.backup_failed));
        }
    }

    private void confirmImport(BackupCodec.Snapshot snapshot) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.backup_import_confirm_title)
                .setMessage(getString(R.string.backup_import_confirm_message,
                        snapshot.folders.size(), snapshot.notes.size(),
                        snapshot.savedPlaces.size(), snapshot.reminders.size()))
                .setPositiveButton(R.string.backup_import_button, (d, which) ->
                        backup().importSnapshot(snapshot, result -> {
                            if (getContext() == null) {
                                return;
                            }
                            toast(result.ok
                                    ? getString(R.string.backup_import_success,
                                    result.notesAdded, result.remindersAdded, result.placesAdded)
                                    : getString(R.string.backup_failed));
                        }))
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private BackupRepository backup() {
        return QuickNotesApp.container(requireContext()).backupRepository();
    }

    private void toast(String message) {
        if (getContext() != null) {
            Toast.makeText(getContext(), message, Toast.LENGTH_LONG).show();
        }
    }
}
