package com.myapp.quicknotes.ui.notes;

import android.os.Bundle;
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
import com.google.android.material.snackbar.Snackbar;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.databinding.FragmentNotesBinding;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.editor.NoteEditorViewModel;
import com.myapp.quicknotes.ui.settings.AppSettings;

// The notes inside one folder. Tap opens a note; long press offers to pin/unpin or move to Trash
// (with Undo). Toolbar sort icon lets the user sort by recently edited, A–Z, or date created.
public class NotesFragment extends Fragment {
    private FragmentNotesBinding binding;
    private NotesViewModel viewModel;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentNotesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(NotesViewModel.class);
        NoteAdapter adapter = new NoteAdapter(note -> openEditor(note.getId()),
                this::showNoteActions);
        binding.noteList.setAdapter(adapter);
        viewModel.getNotes().observe(getViewLifecycleOwner(), notes -> {
            adapter.submitList(notes);
            binding.emptyState.setVisibility(notes.isEmpty() ? View.VISIBLE : View.GONE);
        });
        viewModel.getRemindersByNote().observe(getViewLifecycleOwner(),
                adapter::setRemindersByNote);
        binding.newNoteButton.setOnClickListener(button -> openEditor(0));

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.notes, menu);
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() == R.id.action_sort_notes) {
                    chooseSortOrder();
                    return true;
                }
                return false;
            }
        }, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    // A note id of 0 opens the editor on a new note in this folder.
    private void openEditor(long noteId) {
        Screens.open(this, R.id.notesFragment, R.id.noteEditorFragment,
                NoteEditorViewModel.args(noteId, viewModel.getFolderId()));
    }

    private void chooseSortOrder() {
        AppSettings.NoteSort[] options = {
                AppSettings.NoteSort.UPDATED,
                AppSettings.NoteSort.TITLE,
                AppSettings.NoteSort.CREATED
        };
        CharSequence[] labels = {
                getString(R.string.sort_recently_edited),
                getString(R.string.sort_title_az),
                getString(R.string.sort_date_created)
        };
        int checked = 0;
        AppSettings.NoteSort current = viewModel.getSortOrder();
        for (int i = 0; i < options.length; i++) {
            if (options[i] == current) {
                checked = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.sort_notes)
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    viewModel.setSortOrder(options[which]);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void showNoteActions(Note note) {
        String pinLabel = getString(note.isPinned() ? R.string.unpin_note : R.string.pin_note);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(note.getTitle())
                .setItems(new CharSequence[]{pinLabel, getString(R.string.delete_note)},
                        (dialog, which) -> {
                            if (which == 0) {
                                boolean next = !note.isPinned();
                                viewModel.setPinned(note, next);
                                Toast.makeText(requireContext(),
                                        next ? R.string.note_pinned : R.string.note_unpinned,
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                trashNoteWithUndo(note);
                            }
                        })
                .show();
    }

    private void trashNoteWithUndo(Note note) {
        viewModel.deleteNote(note);
        if (binding == null) {
            return;
        }
        Snackbar.make(binding.getRoot(), R.string.moved_to_trash, Snackbar.LENGTH_LONG)
                .setAnchorView(binding.newNoteButton)
                .setAction(R.string.undo, button -> viewModel.restoreNote(note))
                .show();
    }
}
