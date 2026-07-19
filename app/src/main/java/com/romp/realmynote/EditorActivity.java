package com.romp.realmynote;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.EditText;

import androidx.appcompat.app.ActionBar;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.romp.realmynote.data.Note;
import com.romp.realmynote.data.NoteRepository;

/**
 * 写作界面。
 * 无 EXTRA_NOTE_ID 时为新建模式（桌面小组件直达入口）；
 * 离开界面（onPause）时自动保存，空内容不保存。
 */
public class EditorActivity extends AppCompatActivity {
    public static final String EXTRA_NOTE_ID = "note_id";

    private EditText editor;
    private Note note;              // 新建模式下首次保存前为 null
    private String lastSaved = "";
    private boolean deleted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_editor);

        editor = findViewById(R.id.editor);

        long id = getIntent().getLongExtra(EXTRA_NOTE_ID, -1);
        if (id >= 0) {
            note = NoteRepository.get(this).getById(id);
        }
        if (note != null) {
            editor.setText(note.content);
            editor.setSelection(editor.length());
            lastSaved = note.content;
            setTitle(DateFmt.display(note.createdAt));
        } else {
            setTitle(DateFmt.display(System.currentTimeMillis()));
        }

        ActionBar bar = getSupportActionBar();
        if (bar != null) {
            bar.setDisplayHomeAsUpEnabled(true);
        }
        editor.requestFocus();
        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                invalidateOptionsMenu();
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        save();
    }

    private void save() {
        if (deleted) {
            return;
        }
        String content = editor.getText().toString();
        if (content.equals(lastSaved)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (note == null) {
            if (content.trim().isEmpty()) {
                return;
            }
            note = new Note(0, now, now, content);
            NoteRepository.get(this).insert(note);
        } else {
            note.content = content;
            note.updatedAt = now;
            NoteRepository.get(this).update(note);
        }
        lastSaved = content;
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_editor, menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        MenuItem deleteItem = menu.findItem(R.id.action_delete);
        if (deleteItem != null) {
            deleteItem.setVisible(note != null);
        }
        MenuItem doneItem = menu.findItem(R.id.action_done);
        if (doneItem != null) {
            doneItem.setVisible(note != null || !editor.getText().toString().trim().isEmpty());
        }
        return super.onPrepareOptionsMenu(menu);
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home || id == R.id.action_done) {
            finish();   // onPause 会自动保存
            return true;
        }
        if (id == R.id.action_delete) {
            confirmDelete();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void confirmDelete() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(R.string.delete_message)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    if (note != null) {
                        NoteRepository.get(this).delete(note.id);
                    }
                    deleted = true;
                    finish();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }
}
