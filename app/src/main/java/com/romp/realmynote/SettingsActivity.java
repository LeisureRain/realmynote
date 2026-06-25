package com.romp.realmynote;

import android.os.Build;
import android.os.Bundle;
import android.content.pm.PackageManager;
import android.text.TextUtils;
import android.view.MenuItem;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

import com.google.android.material.switchmaterial.SwitchMaterial;
import com.romp.realmynote.backup.BackupManager;
import com.romp.realmynote.data.BackupLog;
import com.romp.realmynote.data.NoteRepository;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** WebDAV 云备份设置页：配置、测试连接、立即备份，并展示上一次备份结果。 */
public class SettingsActivity extends AppCompatActivity {

    /** 与 R.array.backup_interval_options 一一对应的天数 */
    private static final int[] INTERVAL_DAYS = {1, 3, 7, 30};

    private SwitchMaterial switchEnabled;
    private EditText inputUrl;
    private EditText inputUser;
    private EditText inputPass;
    private EditText inputDir;
    private EditText inputFile;
    private SwitchMaterial switchInsecure;
    private Spinner spinnerInterval;
    private Button btnSave;
    private Button btnTest;
    private Button btnBackupNow;
    private TextView statusView;

    private int defaultStatusColor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        switchEnabled = findViewById(R.id.switch_enabled);
        inputUrl = findViewById(R.id.input_url);
        inputUser = findViewById(R.id.input_user);
        inputPass = findViewById(R.id.input_pass);
        inputDir = findViewById(R.id.input_dir);
        inputFile = findViewById(R.id.input_file);
        switchInsecure = findViewById(R.id.switch_insecure);
        spinnerInterval = findViewById(R.id.spinner_interval);
        btnSave = findViewById(R.id.btn_save);
        btnTest = findViewById(R.id.btn_test);
        btnBackupNow = findViewById(R.id.btn_backup_now);
        statusView = findViewById(R.id.status_view);
        defaultStatusColor = statusView.getCurrentTextColor();

        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this,
                R.array.backup_interval_options, android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerInterval.setAdapter(adapter);

        loadConfig();
        loadStatusFromDb();
        ensureLegacyStoragePermission();

        btnSave.setOnClickListener(v -> saveConfig());
        btnTest.setOnClickListener(v -> runTest());
        btnBackupNow.setOnClickListener(v -> runBackupNow());
    }

    /** Android 9 及以下写公共目录需要存储权限，没有就申请一次。 */
    private void ensureLegacyStoragePermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q
                && ContextCompat.checkSelfPermission(this,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this,
                    new String[]{android.Manifest.permission.WRITE_EXTERNAL_STORAGE}, 1);
        }
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    // ---------- 配置读写 ----------

    private void loadConfig() {
        BackupManager.Prefs p = new BackupManager.Prefs(this);
        switchEnabled.setChecked(p.enabled());
        inputUrl.setText(p.url());
        inputUser.setText(p.user());
        inputPass.setText(p.pass());
        inputDir.setText(p.remoteDir());
        inputFile.setText(p.fileName());
        switchInsecure.setChecked(p.insecureTls());
        spinnerInterval.setSelection(intervalToPosition(p.intervalDays()));
    }

    private void saveConfig() {
        new BackupManager.Prefs(this).save(
                switchEnabled.isChecked(),
                inputUrl.getText().toString(),
                inputUser.getText().toString(),
                inputPass.getText().toString(),
                inputDir.getText().toString(),
                inputFile.getText().toString(),
                INTERVAL_DAYS[spinnerInterval.getSelectedItemPosition()],
                switchInsecure.isChecked());
        Toast.makeText(this, R.string.backup_saved, Toast.LENGTH_SHORT).show();
    }

    private int intervalToPosition(int days) {
        for (int i = 0; i < INTERVAL_DAYS.length; i++) {
            if (INTERVAL_DAYS[i] == days) {
                return i;
            }
        }
        return INTERVAL_DAYS.length - 1; // 默认最后一档（兜底）
    }

    // ---------- 测试连接 ----------

    private void runTest() {
        saveConfig(); // 先落盘当前配置，测的是用户当前填的内容
        setBusy(true);
        setStatus(getString(R.string.backup_testing), false);
        new Thread(() -> {
            String err = BackupManager.testConnection(this);
            runOnUiThread(() -> {
                setBusy(false);
                if (err == null) {
                    setStatus(getString(R.string.backup_test_ok), false);
                } else {
                    setStatus(getString(R.string.backup_test_fail, err), true);
                }
            });
        }).start();
    }

    // ---------- 立即备份 ----------

    private void runBackupNow() {
        saveConfig();
        if (TextUtils.isEmpty(inputUrl.getText().toString().trim())) {
            setStatus(getString(R.string.backup_not_configured), true);
            return;
        }
        setBusy(true);
        setStatus(getString(R.string.backup_running), false);
        new Thread(() -> {
            BackupManager.Result result = BackupManager.backupNow(this);
            runOnUiThread(() -> {
                setBusy(false);
                applyResult(result);
            });
        }).start();
    }

    /** 备份结束后展示结果：OK/FAIL 从库重读最近一条，其余直接提示。 */
    private void applyResult(BackupManager.Result result) {
        switch (result.status) {
            case OK:
            case FAIL:
                loadStatusFromDb();
                break;
            case SKIPPED:
            case NOT_CONFIGURED:
            default:
                setStatus(result.message, result.status
                        == BackupManager.Result.Status.NOT_CONFIGURED);
                break;
        }
    }

    // ---------- 状态展示（只显示上一次结果，从库读取） ----------

    private void loadStatusFromDb() {
        new Thread(() -> {
            BackupLog log = NoteRepository.get(this).getLastBackupLog();
            runOnUiThread(() -> {
                if (log == null) {
                    setStatus(getString(R.string.backup_status_never), false);
                    return;
                }
                String time = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
                        .format(new Date(log.ts));
                if (log.isOk()) {
                    setStatus(getString(R.string.backup_status_ok, time, log.message), false);
                } else {
                    setStatus(getString(R.string.backup_status_fail, time, log.message), true);
                }
            });
        }).start();
    }

    private void setStatus(String text, boolean isError) {
        statusView.setText(text);
        statusView.setTextColor(isError ? 0xFFC62828 : defaultStatusColor);
    }

    private void setBusy(boolean busy) {
        btnSave.setEnabled(!busy);
        btnTest.setEnabled(!busy);
        btnBackupNow.setEnabled(!busy);
    }
}
