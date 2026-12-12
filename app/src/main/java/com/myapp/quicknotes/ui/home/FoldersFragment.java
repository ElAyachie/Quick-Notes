package com.myapp.quicknotes.ui.home;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Folder;
import com.myapp.quicknotes.data.FolderWithNoteCount;
import com.myapp.quicknotes.databinding.DialogNewFolderBinding;
import com.myapp.quicknotes.databinding.FragmentFoldersBinding;
import com.myapp.quicknotes.ui.common.Screens;
import com.myapp.quicknotes.ui.notes.NotesViewModel;

import java.util.Collections;
import java.util.List;

// The "Collection" tab: every folder with its number of notes, a Trash banner when deleted notes
// exist, and a button to add a folder. Tap opens a folder; long press offers to rename or delete.
public class FoldersFragment extends Fragment {
    private FragmentFoldersBinding binding;
    private FoldersViewModel viewModel;
    private List<FolderWithNoteCount> latestFolders = Collections.emptyList();

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentFoldersBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        viewModel = new ViewModelProvider(this).get(FoldersViewModel.class);
        FolderAdapter adapter = new FolderAdapter(this::openFolder, this::showFolderActions);
        binding.folderList.setAdapter(adapter);
        viewModel.getFolders().observe(getViewLifecycleOwner(), folders -> {
            latestFolders = folders != null ? folders : Collections.emptyList();
            adapter.submitList(latestFolders);
        });
        viewModel.getTrashCount().observe(getViewLifecycleOwner(), count -> {
            int n = count != null ? count : 0;
            binding.trashBanner.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
            if (n > 0) {
                binding.trashBannerTitle.setText(getResources().getQuantityString(
                        R.plurals.trash_count_label, n, n));
            }
        });
        binding.trashBanner.setOnClickListener(v ->
                Screens.open(this, R.id.homeFragment, R.id.trashFragment, null));
        binding.newFolderButton.setOnClickListener(button -> askForNewFolderName());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }

    private void openFolder(Folder folder) {
        Screens.open(this, R.id.homeFragment, R.id.notesFragment,
                NotesViewModel.args(folder.getId(), folder.getName()));
    }

    private void showFolderActions(Folder folder) {
        if (folder.isDefault()) {
            Toast.makeText(requireContext(), R.string.default_folder_cannot_be_deleted,
                    Toast.LENGTH_LONG).show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(folder.getName())
                .setItems(new CharSequence[]{
                                getString(R.string.rename_folder),
                                getString(R.string.delete_folder)},
                        (dialog, which) -> {
                            if (which == 0) {
                                askForRename(folder);
                            } else {
                                confirmDelete(folder);
                            }
                        })
                .show();
    }

    private void askForRename(Folder folder) {
        DialogNewFolderBinding form = DialogNewFolderBinding.inflate(getLayoutInflater());
        form.folderNameInput.setText(folder.getName());
        form.folderNameInput.setSelection(folder.getName().length());
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.rename_folder_title)
                .setView(form.getRoot())
                .setPositiveButton(R.string.save, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        dialog.setOnShowListener(shown ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                    String name = String.valueOf(form.folderNameInput.getText()).trim();
                    if (name.isEmpty()) {
                        form.folderNameLayout.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    viewModel.renameFolder(folder, name, renamed -> {
                        if (renamed) {
                            dialog.dismiss();
                            Toast.makeText(requireContext(), R.string.folder_renamed,
                                    Toast.LENGTH_SHORT).show();
                        } else {
                            form.folderNameLayout.setError(getString(R.string.error_folder_exists));
                        }
                    });
                }));
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        form.folderNameInput.requestFocus();
        dialog.show();
    }

    private void confirmDelete(Folder folder) {
        int noteCount = noteCountOf(folder.getId());
        if (noteCount == 0) {
            new MaterialAlertDialogBuilder(requireContext())
                    .setTitle(getString(R.string.delete_folder_title, folder.getName()))
                    .setPositiveButton(R.string.delete, (dialog, which) ->
                            viewModel.deleteFolderMovingNotes(folder))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(getString(R.string.delete_folder_title, folder.getName()))
                .setMessage(getString(R.string.delete_folder_options_message, folder.getName()))
                .setPositiveButton(R.string.move_notes_to_unclassified, (dialog, which) -> {
                    viewModel.deleteFolderMovingNotes(folder);
                    Toast.makeText(requireContext(), R.string.folder_deleted_notes_moved,
                            Toast.LENGTH_SHORT).show();
                })
                .setNeutralButton(R.string.move_notes_to_trash, (dialog, which) -> {
                    viewModel.deleteFolderTrashingNotes(folder);
                    Toast.makeText(requireContext(), R.string.folder_deleted_notes_trashed,
                            Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private int noteCountOf(long folderId) {
        for (FolderWithNoteCount item : latestFolders) {
            if (item.getFolder().getId() == folderId) {
                return item.getNoteCount();
            }
        }
        return 0;
    }

    private void askForNewFolderName() {
        DialogNewFolderBinding form = DialogNewFolderBinding.inflate(getLayoutInflater());
        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.new_folder_title)
                .setView(form.getRoot())
                .setPositiveButton(R.string.create, null)
                .setNegativeButton(android.R.string.cancel, null)
                .create();
        // The button is wired up after the dialog is shown so that a rejected name keeps it open.
        dialog.setOnShowListener(shown ->
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(button -> {
                    String name = String.valueOf(form.folderNameInput.getText()).trim();
                    if (name.isEmpty()) {
                        form.folderNameLayout.setError(getString(R.string.error_enter_name));
                        return;
                    }
                    viewModel.createFolder(name, created -> {
                        if (created) {
                            dialog.dismiss();
                        } else {
                            form.folderNameLayout.setError(getString(R.string.error_folder_exists));
                        }
                    });
                }));
        if (dialog.getWindow() != null) {
            dialog.getWindow().setSoftInputMode(
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        }
        form.folderNameInput.requestFocus();
        dialog.show();
    }
}
