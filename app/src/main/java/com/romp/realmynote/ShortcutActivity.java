package com.romp.realmynote;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

public class ShortcutActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startActivities(new Intent[]{
                new Intent(this, MainActivity.class),
                new Intent(this, EditorActivity.class)
        });
        finish();
    }
}
