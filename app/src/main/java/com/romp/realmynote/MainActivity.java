package com.romp.realmynote;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SearchView;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.romp.realmynote.backup.BackupManager;
import com.romp.realmynote.backup.PublicBackup;
import com.romp.realmynote.data.Note;
import com.romp.realmynote.data.NoteRepository;
import com.romp.realmynote.io.CsvExporter;
import com.romp.realmynote.io.CsvImporter;
import com.romp.realmynote.io.ImportResult;
import com.romp.realmynote.io.JsonExporter;
import com.romp.realmynote.io.JsonImporter;
import com.romp.realmynote.io.XlsxImporter;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity {
    private static final int REQ_EXPORT_JSON = 11;
    private static final int REQ_EXPORT_CSV = 12;
    private static final int REQ_IMPORT = 13;
    private static final String CONTACT_EMAIL = "srpol@outlook.com";

    private static final int PAGE_SIZE = 100;
    /** 距列表底部不足该条数时预加载下一页 */
    private static final int LOAD_AHEAD = 20;

    private NoteAdapter adapter;
    private TextView emptyView;
    private boolean loadingMore = false;
    private boolean hasMore = true;
    /** 每次整页刷新递增，使在途的旧加载结果作废，避免错位追加 */
    private int listGeneration = 0;
    private String currentQuery = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        emptyView = findViewById(R.id.empty_view);
        RecyclerView list = findViewById(R.id.note_list);
        androidx.appcompat.widget.Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        // 点标题回到列表顶部
        toolbar.setOnClickListener(v -> list.scrollToPosition(0));
        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        list.setLayoutManager(layoutManager);
        adapter = new NoteAdapter(
                note -> {
                    Intent it = new Intent(this, EditorActivity.class);
                    it.putExtra(EditorActivity.EXTRA_NOTE_ID, note.id);
                    startActivity(it);
                },
                this::confirmDelete);
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView rv, int dx, int dy) {
                if (dy <= 0) {
                    return;
                }
                if (layoutManager.findLastVisibleItemPosition()
                        >= adapter.getItemCount() - LOAD_AHEAD) {
                    loadMore();
                }
            }
        });

        findViewById(R.id.fab_new).setOnClickListener(v ->
                startActivity(new Intent(this, EditorActivity.class)));
    }

    @Override
    protected void onResume() {
        super.onResume();
        reload();
        BackupManager.maybeRunPeriodic(this);
    }

    /** 整页刷新：重新读取「已加载条数」（至少一页），保持滚动位置 */
    private void reload() {
        reload(Math.max(adapter.getItemCount(), PAGE_SIZE));
    }

    private void reload(int target) {
        int generation = ++listGeneration;
        String query = currentQuery;
        new Thread(() -> {
            List<Note> notes = loadNotes(query, target, 0);
            runOnUiThread(() -> {
                if (generation != listGeneration) {
                    return;
                }
                hasMore = notes.size() == target;
                loadingMore = false;
                adapter.submit(notes);
                updateEmptyState(notes, query);
            });
        }).start();
    }

    private void loadMore() {
        if (loadingMore || !hasMore) {
            return;
        }
        loadingMore = true;
        int offset = adapter.getItemCount();
        int generation = listGeneration;
        String query = currentQuery;
        new Thread(() -> {
            List<Note> more = loadNotes(query, PAGE_SIZE, offset);
            runOnUiThread(() -> {
                if (generation != listGeneration) {
                    return;
                }
                loadingMore = false;
                hasMore = more.size() == PAGE_SIZE;
                if (!more.isEmpty()) {
                    adapter.append(more);
                }
            });
        }).start();
    }

    private List<Note> loadNotes(String query, int limit, int offset) {
        if (query == null || query.isEmpty()) {
            return NoteRepository.get(this).getPage(limit, offset);
        }
        return NoteRepository.get(this).searchPage(query, limit, offset);
    }

    private void updateEmptyState(List<Note> notes, String query) {
        emptyView.setText(query == null || query.isEmpty()
                ? R.string.empty_hint : R.string.search_empty);
        emptyView.setVisibility(notes.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void applySearch(String query) {
        String normalized = query == null ? "" : query.trim();
        if (normalized.equals(currentQuery)) {
            return;
        }
        currentQuery = normalized;
        reload(PAGE_SIZE);
    }

    private void confirmDelete(Note note) {
        new AlertDialog.Builder(this)
                .setTitle(R.string.delete_title)
                .setMessage(R.string.delete_message)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    NoteRepository.get(this).delete(note.id);
                    reload();
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    // ---------- 菜单 ----------

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        MenuItem searchItem = menu.findItem(R.id.action_search);
        SearchView searchView = (SearchView) searchItem.getActionView();
        searchView.setQueryHint(getString(R.string.search_hint));
        searchView.setOnQueryTextListener(new SearchView.OnQueryTextListener() {
            @Override
            public boolean onQueryTextSubmit(String query) {
                applySearch(query);
                searchView.clearFocus();
                return true;
            }

            @Override
            public boolean onQueryTextChange(String newText) {
                applySearch(newText);
                return true;
            }
        });
        searchItem.setOnActionExpandListener(new MenuItem.OnActionExpandListener() {
            @Override
            public boolean onMenuItemActionExpand(MenuItem item) {
                return true;
            }

            @Override
            public boolean onMenuItemActionCollapse(MenuItem item) {
                applySearch("");
                return true;
            }
        });
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_import) {
            startImport();
            return true;
        }
        if (id == R.id.action_export) {
            chooseExportFormat();
            return true;
        }
        if (id == R.id.action_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        if (id == R.id.action_local_backup) {
            showLocalBackupDialog();
            return true;
        }
        if (id == R.id.action_about) {
            showAboutDialog();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void showAboutDialog() {
        String message = getString(R.string.about_message,
                BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE);
        SpannableString spannable = new SpannableString(message);
        int emailStart = message.indexOf(CONTACT_EMAIL);
        if (emailStart >= 0) {
            int emailEnd = emailStart + CONTACT_EMAIL.length();
            spannable.setSpan(new ClickableSpan() {
                @Override
                public void onClick(@NonNull View widget) {
                    ClipboardManager clipboard =
                            (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(
                                ClipData.newPlainText(CONTACT_EMAIL, CONTACT_EMAIL));
                        Toast.makeText(MainActivity.this,
                                R.string.email_copied, Toast.LENGTH_SHORT).show();
                    }
                }
            }, emailStart, emailEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(R.string.action_about)
                .setMessage(spannable)
                .setPositiveButton(R.string.ok, null)
                .show();
        TextView messageView = dialog.findViewById(android.R.id.message);
        if (messageView != null) {
            messageView.setMovementMethod(LinkMovementMethod.getInstance());
        }
    }

    // ---------- 本地备份 ----------

    private void showLocalBackupDialog() {
        View view = getLayoutInflater().inflate(R.layout.dialog_local_backup, null);
        TextView location = view.findViewById(R.id.lb_location);
        TextView time = view.findViewById(R.id.lb_time);
        Button button = view.findViewById(R.id.lb_button);

        location.setText(PublicBackup.displayPath());
        updateLocalBackupTime(time);

        button.setOnClickListener(v -> {
            button.setEnabled(false);
            new Thread(() -> {
                BackupManager.LocalResult r = BackupManager.backupLocalNow(this);
                runOnUiThread(() -> {
                    button.setEnabled(true);
                    updateLocalBackupTime(time);
                    String msg;
                    if (r.publicOk) {
                        msg = getString(R.string.local_backup_done);
                    } else if (r.privateOk) {
                        msg = getString(R.string.local_backup_partial, r.publicError);
                    } else {
                        msg = getString(R.string.local_backup_failed, r.publicError);
                    }
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                });
            }).start();
        });

        new AlertDialog.Builder(this)
                .setTitle(R.string.local_backup_title)
                .setView(view)
                .setPositiveButton(R.string.ok, null)
                .show();
    }

    private void updateLocalBackupTime(TextView time) {
        long ts = BackupManager.lastLocalBackupAt(this);
        if (ts <= 0) {
            time.setText(R.string.local_backup_time_never);
        } else {
            time.setText(getString(R.string.local_backup_time, DateFmt.display(ts)));
        }
    }

    // ---------- 导出 ----------

    private void chooseExportFormat() {
        String[] options = {
                getString(R.string.export_json_desc),
                getString(R.string.export_csv_desc)};
        new AlertDialog.Builder(this)
                .setTitle(R.string.export_title)
                .setItems(options, (d, which) -> {
                    String date = new SimpleDateFormat("yyyyMMdd", Locale.US)
                            .format(new Date());
                    Intent it = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    it.addCategory(Intent.CATEGORY_OPENABLE);
                    if (which == 0) {
                        it.setType("application/json");
                        it.putExtra(Intent.EXTRA_TITLE, "我的记事本-" + date + ".json");
                        startActivityForResult(it, REQ_EXPORT_JSON);
                    } else {
                        it.setType("text/comma-separated-values");
                        it.putExtra(Intent.EXTRA_TITLE, "我的记事本-" + date + ".csv");
                        startActivityForResult(it, REQ_EXPORT_CSV);
                    }
                })
                .show();
    }

    private void runExport(Uri uri, boolean asJson) {
        new Thread(() -> {
            try {
                List<Note> notes = NoteRepository.get(this).getAll();
                try (OutputStream os = openOutput(uri)) {
                    if (asJson) {
                        JsonExporter.export(notes, os);
                    } else {
                        CsvExporter.export(notes, os);
                    }
                }
                runOnUiThread(() -> Toast.makeText(this,
                        getString(R.string.export_done, notes.size()),
                        Toast.LENGTH_LONG).show());
            } catch (Exception e) {
                runOnUiThread(() -> Toast.makeText(this,
                        getString(R.string.export_failed, e.getMessage()),
                        Toast.LENGTH_LONG).show());
            }
        }).start();
    }

    /** 优先用 "wt"（写入并截断）模式，个别文档提供方不支持时回退默认模式 */
    private OutputStream openOutput(Uri uri) throws IOException {
        try {
            OutputStream os = getContentResolver().openOutputStream(uri, "wt");
            if (os != null) {
                return os;
            }
        } catch (Exception ignored) {
        }
        OutputStream os = getContentResolver().openOutputStream(uri);
        if (os == null) {
            throw new IOException("无法打开输出文件");
        }
        return os;
    }

    // ---------- 导入 ----------

    private void startImport() {
        Intent it = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        it.addCategory(Intent.CATEGORY_OPENABLE);
        it.setType("*/*");
        it.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.ms-excel",
                "text/csv",
                "text/comma-separated-values",
                "application/json",
                "text/plain",
                "application/octet-stream"});
        startActivityForResult(it, REQ_IMPORT);
    }

    private void runImport(Uri uri) {
        AlertDialog progress = new AlertDialog.Builder(this)
                .setMessage(R.string.importing)
                .setCancelable(false)
                .create();
        progress.show();
        new Thread(() -> {
            try {
                String name = queryDisplayName(uri);
                byte[] data = readAllBytes(uri);
                ImportResult result = parseByType(name, data);
                if (result.notes.isEmpty()) {
                    runOnUiThread(() -> {
                        progress.dismiss();
                        Toast.makeText(this, R.string.import_empty, Toast.LENGTH_LONG).show();
                    });
                    return;
                }
                int[] stats = NoteRepository.get(this).bulkInsert(result.notes);
                runOnUiThread(() -> {
                    progress.dismiss();
                    reload();
                    String msg = getString(R.string.import_done, stats[0], stats[1]);
                    if (result.dateFallbackCount > 0) {
                        msg += getString(R.string.import_date_fallback, result.dateFallbackCount);
                    }
                    new AlertDialog.Builder(this)
                            .setMessage(msg)
                            .setPositiveButton(R.string.ok, null)
                            .show();
                });
            } catch (Exception e) {
                String reason = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                runOnUiThread(() -> {
                    progress.dismiss();
                    new AlertDialog.Builder(this)
                            .setMessage(getString(R.string.import_failed, reason))
                            .setPositiveButton(R.string.ok, null)
                            .show();
                });
            }
        }).start();
    }

    /** 按扩展名识别格式；识别不出时按文件头嗅探（PK→xlsx，{ 或 [→json，其余按 CSV） */
    private ImportResult parseByType(String name, byte[] data) throws Exception {
        String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".xls")) {
            throw new UnsupportedOperationException(getString(R.string.import_xls_unsupported));
        }
        if (lower.endsWith(".xlsx")) {
            return XlsxImporter.parse(data);
        }
        if (lower.endsWith(".csv") || lower.endsWith(".txt")) {
            return CsvImporter.parse(data);
        }
        if (lower.endsWith(".json")) {
            return JsonImporter.parse(data);
        }
        if (data.length >= 2 && data[0] == 'P' && data[1] == 'K') {
            return XlsxImporter.parse(data);
        }
        for (byte b : data) {
            if (b == ' ' || b == '\n' || b == '\r' || b == '\t'
                    || b == (byte) 0xEF || b == (byte) 0xBB || b == (byte) 0xBF) {
                continue;
            }
            if (b == '{' || b == '[') {
                return JsonImporter.parse(data);
            }
            break;
        }
        return CsvImporter.parse(data);
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor c = getContentResolver().query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    return c.getString(idx);
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private byte[] readAllBytes(Uri uri) throws IOException {
        try (InputStream is = getContentResolver().openInputStream(uri)) {
            if (is == null) {
                throw new IOException("无法打开文件");
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) {
                bos.write(buf, 0, n);
            }
            return bos.toByteArray();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_JSON) {
            runExport(uri, true);
        } else if (requestCode == REQ_EXPORT_CSV) {
            runExport(uri, false);
        } else if (requestCode == REQ_IMPORT) {
            runImport(uri);
        }
    }
}
