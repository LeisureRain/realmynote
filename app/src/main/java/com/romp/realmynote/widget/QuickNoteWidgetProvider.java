package com.romp.realmynote.widget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

import com.romp.realmynote.EditorActivity;
import com.romp.realmynote.MainActivity;
import com.romp.realmynote.R;

/** 桌面小组件：点击直接进入写作界面（新建模式） */
public class QuickNoteWidgetProvider extends AppWidgetProvider {

    @Override
    public void onUpdate(Context context, AppWidgetManager manager, int[] appWidgetIds) {
        for (int widgetId : appWidgetIds) {
            RemoteViews views = new RemoteViews(context.getPackageName(),
                    R.layout.widget_quick_note);

            Intent mainIntent = new Intent(context, MainActivity.class);
            Intent editorIntent = new Intent(context, EditorActivity.class);

            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                flags |= PendingIntent.FLAG_IMMUTABLE;
            }
            PendingIntent pi = PendingIntent.getActivities(context, 0,
                    new Intent[]{mainIntent, editorIntent}, flags);
            views.setOnClickPendingIntent(R.id.widget_root, pi);

            manager.updateAppWidget(widgetId, views);
        }
    }
}
