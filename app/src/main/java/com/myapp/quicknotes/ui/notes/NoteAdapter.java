package com.myapp.quicknotes.ui.notes;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.myapp.quicknotes.R;
import com.myapp.quicknotes.data.Note;
import com.myapp.quicknotes.data.Reminder;
import com.myapp.quicknotes.data.ReminderType;
import com.myapp.quicknotes.databinding.ItemNoteBinding;
import com.myapp.quicknotes.ui.common.Formats;
import com.myapp.quicknotes.ui.common.ReminderText;
import com.myapp.quicknotes.ui.editor.Checklist;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public class NoteAdapter extends ListAdapter<Note, NoteAdapter.NoteViewHolder> {
    private final Consumer<Note> onClick;
    private final Consumer<Note> onLongClick;
    private Map<Long, List<Reminder>> remindersByNote = Collections.emptyMap();

    public NoteAdapter(Consumer<Note> onClick, Consumer<Note> onLongClick) {
        super(DIFF);
        this.onClick = onClick;
        this.onLongClick = onLongClick;
    }

    public void setRemindersByNote(Map<Long, List<Reminder>> map) {
        this.remindersByNote = map != null ? map : Collections.emptyMap();
        notifyItemRangeChanged(0, getItemCount());
    }

    @NonNull
    @Override
    public NoteViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new NoteViewHolder(ItemNoteBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull NoteViewHolder holder, int position) {
        Note note = getItem(position);
        Context context = holder.itemView.getContext();
        holder.binding.noteTitle.setText(note.getTitle());
        holder.binding.pinIcon.setVisibility(note.isPinned() ? View.VISIBLE : View.GONE);
        String preview = Checklist.previewText(note.getContent());
        holder.binding.noteContent.setText(preview);
        holder.binding.noteContent.setVisibility(
                preview.isEmpty() ? View.GONE : View.VISIBLE);
        holder.binding.noteDate.setText(Formats.date(note.getUpdatedAt()));

        List<Reminder> active = remindersByNote.get(note.getId());
        if (active == null || active.isEmpty()) {
            holder.binding.noteReminderRow.setVisibility(View.GONE);
        } else {
            Reminder first = active.get(0);
            holder.binding.noteReminderRow.setVisibility(View.VISIBLE);
            holder.binding.noteReminderIcon.setImageResource(iconFor(first.getType()));
            String summary = ReminderText.trigger(context, first);
            if (active.size() > 1) {
                int extra = active.size() - 1;
                summary = context.getResources().getQuantityString(
                        R.plurals.note_reminder_badge_more, extra, summary, extra);
            }
            holder.binding.noteReminderText.setText(summary);
        }

        holder.itemView.setOnClickListener(view -> onClick.accept(note));
        holder.itemView.setOnLongClickListener(view -> {
            onLongClick.accept(note);
            return true;
        });
    }

    @DrawableRes
    public static int iconFor(ReminderType type) {
        if (type == ReminderType.NEARBY) {
            return R.drawable.ic_store;
        }
        return type == ReminderType.LOCATION ? R.drawable.ic_place : R.drawable.ic_schedule;
    }

    static class NoteViewHolder extends RecyclerView.ViewHolder {
        final ItemNoteBinding binding;

        NoteViewHolder(ItemNoteBinding binding) {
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
