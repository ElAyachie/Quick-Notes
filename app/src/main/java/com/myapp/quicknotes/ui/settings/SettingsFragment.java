package com.myapp.quicknotes.ui.settings;

import android.os.Bundle;

import androidx.preference.ListPreference;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.SwitchPreferenceCompat;

import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.R;

public class SettingsFragment extends PreferenceFragmentCompat {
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
}
