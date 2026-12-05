package com.cloudnest.app;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/** Local index for user-approved backup folders and files already sent to Telegram. */
final class BackupStore extends SQLiteOpenHelper {
    private static final String DATABASE_NAME = "cloudnest_backup.db";
    private static final int DATABASE_VERSION = 2;

    static final class Source {
        final String uri;
        final String name;
        final String telegramFolderId;

        Source(String uri, String name, String telegramFolderId) {
            this.uri = uri;
            this.name = name;
            this.telegramFolderId = telegramFolderId == null ? "" : telegramFolderId;
        }
    }

    BackupStore(Context context) {
        super(context.getApplicationContext(), DATABASE_NAME, null, DATABASE_VERSION);
    }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE sources (uri TEXT PRIMARY KEY NOT NULL, name TEXT NOT NULL, telegram_folder_id TEXT NOT NULL DEFAULT '', added_at INTEGER NOT NULL)");
        db.execSQL("CREATE TABLE uploaded_files (document_uri TEXT PRIMARY KEY NOT NULL, fingerprint TEXT NOT NULL, uploaded_at INTEGER NOT NULL)");
    }

    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE sources ADD COLUMN telegram_folder_id TEXT NOT NULL DEFAULT ''");
    }

    synchronized void addSource(String uri, String name) {
        ContentValues values = new ContentValues();
        values.put("uri", uri);
        values.put("name", name == null ? "ফোল্ডার" : name);
        values.put("added_at", System.currentTimeMillis());
        try (Cursor cursor = getReadableDatabase().query("sources", new String[]{"telegram_folder_id"}, "uri=?", new String[]{uri}, null, null, null)) {
            if (cursor.moveToFirst()) values.put("telegram_folder_id", cursor.getString(0));
        }
        getWritableDatabase().insertWithOnConflict("sources", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    synchronized void updateSourceFolderId(String uri, String folderId) {
        ContentValues values = new ContentValues();
        values.put("telegram_folder_id", folderId == null ? "" : folderId);
        getWritableDatabase().update("sources", values, "uri=?", new String[]{uri});
    }

    synchronized List<Source> getSources() {
        ArrayList<Source> result = new ArrayList<>();
        try (Cursor cursor = getReadableDatabase().query("sources", new String[]{"uri", "name", "telegram_folder_id"}, null, null, null, null, "added_at ASC")) {
            while (cursor.moveToNext()) result.add(new Source(cursor.getString(0), cursor.getString(1), cursor.getString(2)));
        }
        return result;
    }

    synchronized boolean hasUploaded(String documentUri, String fingerprint) {
        try (Cursor cursor = getReadableDatabase().query("uploaded_files", new String[]{"fingerprint"}, "document_uri=?", new String[]{documentUri}, null, null, null)) {
            return cursor.moveToFirst() && fingerprint.equals(cursor.getString(0));
        }
    }

    synchronized void markUploaded(String documentUri, String fingerprint) {
        ContentValues values = new ContentValues();
        values.put("document_uri", documentUri);
        values.put("fingerprint", fingerprint);
        values.put("uploaded_at", System.currentTimeMillis());
        getWritableDatabase().insertWithOnConflict("uploaded_files", null, values, SQLiteDatabase.CONFLICT_REPLACE);
    }

    synchronized void removeSource(String uri) {
        getWritableDatabase().delete("sources", "uri=?", new String[]{uri});
    }
}
