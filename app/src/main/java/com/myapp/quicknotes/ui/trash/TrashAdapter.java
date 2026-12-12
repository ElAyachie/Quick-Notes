package com.myapp.quicknotes.ui.trash;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.databinding.ItemTrashNoteBinding;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.editor.Checklist;

import java.util.function.Consumer;

public class TrashAdapter extends ListAdapter<Note, TrashAdapter.TrashViewHolder> {
    private final Consumer<Note> onClick;

    public TrashAdapter(Consumer<Note> onClick) {
        super(DIFF);
        this.onClick = onClick;
    }

    @NonNull
    @Override
    public TrashViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new TrashViewHolder(ItemTrashNoteBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull TrashViewHolder holder, int position) {
        Note note = getItem(position);
        Context context = holder.itemView.getContext();
        holder.binding.noteTitle.setText(note.getTitle());
        String preview = Checklist.previewText(note.getContent());
        holder.binding.noteContent.setText(preview);
        holder.binding.noteContent.setVisibility(preview.isEmpty() ? View.GONE : View.VISIBLE);
        long deletedAt = note.getDeletedAt() != null ? note.getDeletedAt() : note.getUpdatedAt();
        holder.binding.deletedDate.setText(
                context.getString(R.string.trash_item_deleted, Formats.date(deletedAt)));
        holder.itemView.setOnClickListener(view -> onClick.accept(note));
    }

    static class TrashViewHolder extends RecyclerView.ViewHolder {
        final ItemTrashNoteBinding binding;

        TrashViewHolder(ItemTrashNoteBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }

    private static final DiffUtil.ItemCallback<Note> DIFF = new DiffUtil.ItemCallback<>() {
        @Override
        public boolean areItemsTheSame(@NonNull Note oldItem, @NonNull Note newItem) {
            return oldItem.getId() == newItem.getId();
        }

        @Override
        public boolean areContentsTheSame(@NonNull Note oldItem, @NonNull Note newItem) {
            return oldItem.equals(newItem);
        }
    };
}
