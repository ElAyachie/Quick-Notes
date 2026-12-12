package com.myapp.quicknotes.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;

import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.MenuProvider;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;

import com.myapp.quicknotes.QuickNotesApp;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.databinding.ActivityMainBinding;
import com.myapp.quicknotes.places.SharedTextParser;
import com.myapp.quicknotes.ui.editor.NoteEditorViewModel;

// The app's only activity. It owns the toolbar; every screen is a fragment in the navigation graph.
public class MainActivity extends AppCompatActivity {
    public static final String ACTION_QUICK_ADD = "com.myapp.quicknotes.ACTION_QUICK_ADD";
    public static final String ACTION_NEW_NOTE = "com.myapp.quicknotes.ACTION_NEW_NOTE";
    public static final String ACTION_SEARCH = "com.myapp.quicknotes.ACTION_SEARCH";
    public static final String ACTION_REMINDERS = "com.myapp.quicknotes.ACTION_REMINDERS";
    public static final String ACTION_OPEN_NOTE = "com.myapp.quicknotes.ACTION_OPEN_NOTE";
    public static final String EXTRA_NOTE_ID = "com.myapp.quicknotes.EXTRA_NOTE_ID";

    private NavController navController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // The app bar is dark red in both themes, so the status bar icons stay light.
        EdgeToEdge.enable(this,
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT));
        super.onCreate(savedInstanceState);
        ActivityMainBinding binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        keepClearOfSystemBars(binding);

        setSupportActionBar(binding.toolbar);
        Drawable overflowIcon = binding.toolbar.getOverflowIcon();
        if (overflowIcon != null) {
            overflowIcon.setTint(ContextCompat.getColor(this, R.color.on_app_bar));
        }

        NavHostFragment navHost = (NavHostFragment)
                getSupportFragmentManager().findFragmentById(R.id.nav_host);
        navController = navHost.getNavController();
        NavigationUI.setupActionBarWithNavController(this, navController,
                new AppBarConfiguration.Builder(R.id.homeFragment).build());

        addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.main, menu);
            }

            // Search is offered where notes are listed; elsewhere its icon would crowd the
            // screen's own actions. Quick add is offered everywhere but while a place or a
            // setting is being chosen, and on its own screen.
            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                NavDestination current = navController.getCurrentDestination();
                int screen = current != null ? current.getId() : 0;
                menu.findItem(R.id.searchFragment).setVisible(
                        screen == R.id.homeFragment || screen == R.id.notesFragment);
                menu.findItem(R.id.quickAddFragment).setVisible(
                        screen != R.id.quickAddFragment && screen != R.id.placePickerFragment
                                && screen != R.id.errandsMapFragment
                                && screen != R.id.settingsFragment);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                // The menu item ids are the ids of the screens they open.
                return NavigationUI.onNavDestinationSelected(item, navController);
            }
        });
        navController.addOnDestinationChangedListener(
                (controller, destination, arguments) -> invalidateMenu());

        if (savedInstanceState == null) {
            handleLaunchIntent(getIntent());
        }
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null || intent.getAction() == null) {
            return;
        }
        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action) && "text/plain".equals(intent.getType())) {
            handleShareIntent(intent);
            return;
        }
        // Clear custom launch actions so a configuration change does not re-navigate.
        switch (action) {
            case ACTION_QUICK_ADD:
                intent.setAction(Intent.ACTION_MAIN);
                navigateTop(R.id.quickAddFragment, null);
                break;
            case ACTION_NEW_NOTE:
                intent.setAction(Intent.ACTION_MAIN);
                navigateTop(R.id.noteEditorFragment,
                        NoteEditorViewModel.args(0, Folder.DEFAULT_ID));
                break;
            case ACTION_SEARCH:
                intent.setAction(Intent.ACTION_MAIN);
                navigateTop(R.id.searchFragment, null);
                break;
            case ACTION_REMINDERS:
                intent.setAction(Intent.ACTION_MAIN);
                navigateTop(R.id.remindersFragment, null);
                break;
            case ACTION_OPEN_NOTE:
                long noteId = intent.getLongExtra(EXTRA_NOTE_ID, 0);
                intent.setAction(Intent.ACTION_MAIN);
                if (noteId > 0) {
                    navigateTop(R.id.noteEditorFragment,
                            NoteEditorViewModel.args(noteId, Folder.DEFAULT_ID));
                }
                break;
            default:
                break;
        }
    }

    private void navigateTop(int destinationId, Bundle args) {
        NavDestination current = navController.getCurrentDestination();
        if (current != null && current.getId() == destinationId && args == null) {
            return;
        }
        navController.navigate(destinationId, args);
    }

    private void handleShareIntent(Intent intent) {
        String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
        String text = intent.getStringExtra(Intent.EXTRA_TEXT);
        if ((subject == null || subject.trim().isEmpty())
                && (text == null || text.trim().isEmpty())) {
            return;
        }
        // Clear the action so a configuration change does not re-open the shared note.
        intent.setAction(Intent.ACTION_MAIN);
        SharedTextParser.Parsed parsed = SharedTextParser.parse(subject, text);
        if (!parsed.hasCoordinates() && parsed.shortMapsUrl != null) {
            String shortUrl = parsed.shortMapsUrl;
            QuickNotesApp.container(this).executors().placeSearch().execute(() -> {
                String resolved = SharedTextParser.resolveRedirectUrl(shortUrl);
                double[] coords = SharedTextParser.parseCoordinates(resolved);
                String name = SharedTextParser.extractPlaceNameFromUrl(resolved);
                SharedTextParser.Parsed ready = coords != null
                        ? parsed.withCoordinates(coords[0], coords[1], name)
                        : parsed;
                QuickNotesApp.container(this).executors().runOnMain(() -> openSharedNote(ready));
            });
        } else {
            openSharedNote(parsed);
        }
    }

    private void openSharedNote(SharedTextParser.Parsed parsed) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        navController.navigate(R.id.noteEditorFragment, NoteEditorViewModel.argsForShared(
                parsed.title, parsed.content,
                parsed.latitude, parsed.longitude, parsed.placeName));
    }

    // The toolbar's back arrow behaves like the system back button, so a screen that intercepts
    // back (the editor asking about unsaved changes) is asked either way.
    @Override
    public boolean onSupportNavigateUp() {
        getOnBackPressedDispatcher().onBackPressed();
        return true;
    }

    // The window draws behind the status and navigation bars: the app bar grows to sit under the
    // status bar, and the content stops above the navigation bar or the keyboard.
    private void keepClearOfSystemBars(ActivityMainBinding binding) {
        ViewCompat.setOnApplyWindowInsetsListener(binding.getRoot(), (view, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
            binding.appBar.setPadding(bars.left, bars.top, bars.right, 0);
            binding.navHost.setPadding(bars.left, 0, bars.right,
                    Math.max(bars.bottom, keyboard.bottom));
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
