package com.cloudnest.app;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.concurrent.CopyOnWriteArrayList;

/** Small user-facing backup preferences and last-run summary. */
final class BackupSettings {
    interface StatusListener { void onBackupStatusChanged(String status); }
    private static final CopyOnWriteArrayList<StatusListener> statusListeners = new CopyOnWriteArrayList<>();
    private static final String PREFS = "cloudnest_backup_settings";
    private static final String ENABLED = "enabled";
    private static final String STATUS = "status";
    private static final String LAST_SUCCESS = "last_success";
    private static final String UPLOADED_COUNT = "uploaded_count";
    private static final String QUALITY = "quality";
    private static final String MOBILE_DATA_ALLOWED = "mobile_data_allowed";

    private BackupSettings() { }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean isEnabled(Context context) { return prefs(context).getBoolean(ENABLED, false); }

    static void setEnabled(Context context, boolean enabled) {
        prefs(context).edit().putBoolean(ENABLED, enabled).apply();
    }

    static boolean isMobileDataAllowed(Context context) {
        return prefs(context).getBoolean(MOBILE_DATA_ALLOWED, false);
    }

    static void setMobileDataAllowed(Context context, boolean allowed) {
        prefs(context).edit().putBoolean(MOBILE_DATA_ALLOWED, allowed).apply();
    }

    static String getStatus(Context context) {
        return prefs(context).getString(STATUS, "Wi-Fi-তে ফোল্ডার ব্যাকআপের অপেক্ষায়।");
    }

    static void setStatus(Context context, String status) {
        prefs(context).edit().putString(STATUS, status).apply();
        for (StatusListener listener : statusListeners) listener.onBackupStatusChanged(status);
    }

    static void addStatusListener(StatusListener listener) { if (listener != null) statusListeners.addIfAbsent(listener); }
    static void removeStatusListener(StatusListener listener) { statusListeners.remove(listener); }

    static long getLastSuccess(Context context) { return prefs(context).getLong(LAST_SUCCESS, 0); }

    static int getUploadedCount(Context context) { return prefs(context).getInt(UPLOADED_COUNT, 0); }

    static void noteSuccess(Context context) {
        SharedPreferences p = prefs(context);
        p.edit().putLong(LAST_SUCCESS, System.currentTimeMillis())
                .putInt(UPLOADED_COUNT, p.getInt(UPLOADED_COUNT, 0) + 1).apply();
    }

    static String getQuality(Context context) { return prefs(context).getString(QUALITY, "original"); }

    static void setQuality(Context context, String quality) {
        prefs(context).edit().putString(QUALITY, quality).apply();
    }
}
