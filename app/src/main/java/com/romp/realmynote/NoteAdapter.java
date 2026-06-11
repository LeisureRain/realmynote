package com.romp.realmynote;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.romp.realmynote.data.Note;

import java.util.ArrayList;
import java.util.List;

public class NoteAdapter extends RecyclerView.Adapter<NoteAdapter.Holder> {

    public interface OnNoteClick {
        void onClick(Note note);
    }

    public interface OnNoteLongClick {
        void onLongClick(Note note);
    }

    private final List<Note> notes = new ArrayList<>();
    private final OnNoteClick clickListener;
    private final OnNoteLongClick longClickListener;

    public NoteAdapter(OnNoteClick clickListener, OnNoteLongClick longClickListener) {
        this.clickListener = clickListener;
        this.longClickListener = longClickListener;
    }

    public void submit(List<Note> newNotes) {
        notes.clear();
        notes.addAll(newNotes);
        notifyDataSetChanged();
    }

    public void append(List<Note> moreNotes) {
        int start = notes.size();
        notes.addAll(moreNotes);
        notifyItemRangeInserted(start, moreNotes.size());
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_note, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Note note = notes.get(position);
        holder.tvDate.setText(DateFmt.display(note.createdAt));
        holder.tvContent.setText(note.content);
        holder.itemView.setOnClickListener(v -> clickListener.onClick(note));
        holder.itemView.setOnLongClickListener(v -> {
            longClickListener.onLongClick(note);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return notes.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView tvDate;
        final TextView tvContent;

        Holder(View itemView) {
            super(itemView);
            tvDate = itemView.findViewById(R.id.tv_date);
            tvContent = itemView.findViewById(R.id.tv_content);
        }
    }
}
