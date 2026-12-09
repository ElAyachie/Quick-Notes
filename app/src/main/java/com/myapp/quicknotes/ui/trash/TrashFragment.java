package com.myapp.quicknotes.ui.trash;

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
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.databinding.FragmentTrashBinding;

// Shows soft-deleted notes kept for 30 days. Tapping a note offers to restore it (with its
// waiting reminders) or delete it permanently.
public class TrashFragment extends Fragment {
    private FragmentTrashBinding binding;
    private TrashViewModel viewModel;
    private boolean hasItems;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTrashBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(TrashViewModel.class);
        TrashAdapter adapter = new TrashAdapter(this::showNoteActions);
        binding.trashList.setAdapter(adapter);
        viewModel.getTrashedNotes().observe(getViewLifecycleOwner(), notes -> {
            hasItems = !notes.isEmpty();
            adapter.submitList(notes);
            binding.emptyState.setVisibility(notes.isEmpty() ? View.VISIBLE : View.GONE);
            requireActivity().invalidateMenu();
        });

        requireActivity().addMenuProvider(new MenuProvider() {
            @Override
            public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
                inflater.inflate(R.menu.trash, menu);
            }

            @Override
            public void onPrepareMenu(@NonNull Menu menu) {
                MenuItem empty = menu.findItem(R.id.action_empty_trash);
                if (empty != null) {
                    empty.setVisible(hasItems);
                }
            }

            @Override
            public boolean onMenuItemSelected(@NonNull MenuItem item) {
                if (item.getItemId() == R.id.action_empty_trash) {
                    confirmEmptyTrash();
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

    private void showNoteActions(Note note) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(note.getTitle())
                .setItems(new CharSequence[]{
                                getString(R.string.restore_note),
                                getString(R.string.delete_permanently)},
                        (dialog, which) -> {
                            if (which == 0) {
                                viewModel.restore(note);
                                Toast.makeText(requireContext(), R.string.note_restored,
                                        Toast.LENGTH_SHORT).show();
                            } else {
                                viewModel.deletePermanently(note);
                            }
                        })
                .show();
    }

    private void confirmEmptyTrash() {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.empty_trash_title)
                .setMessage(R.string.empty_trash_message)
                .setPositiveButton(R.string.empty_trash, (dialog, which) -> {
                    viewModel.emptyTrash();
                    Toast.makeText(requireContext(), R.string.trash_emptied,
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }
}
