package com.cloudnest.app;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.Uri;
import android.os.Build;

import androidx.work.Constraints;
import androidx.work.BackoffPolicy;
import androidx.work.Data;
import androidx.work.ExistingPeriodicWorkPolicy;
import androidx.work.ExistingWorkPolicy;
import androidx.work.NetworkType;
import androidx.work.OneTimeWorkRequest;
import androidx.work.PeriodicWorkRequest;
import androidx.work.WorkManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Schedules backup workers using the user's Wi-Fi/mobile-data preference. */
final class AutoBackupScheduler {
    private static final String PERIODIC = "cloudnest-auto-backup-periodic";
    private static final String SCAN = "cloudnest-auto-backup-scan";
    static final String INPUT_WATCH_URI = "watch_uri";

    private AutoBackupScheduler() { }

    static Constraints backupNetworkConstraints(Context context) {
        Constraints.Builder builder = new Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            NetworkRequest request = backupNetworkRequest(context);
            builder.setRequiredNetworkRequest(request, NetworkType.CONNECTED);
        }
        return builder.build();
    }

    private static NetworkRequest backupNetworkRequest(Context context) {
        NetworkRequest.Builder request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        if (BackupSettings.isMobileDataAllowed(context)) {
            request.addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR);
        }
        return request.build();
    }

    static boolean isWifiConnected(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network network = manager.getActiveNetwork();
        NetworkCapabilities capabilities = network == null ? null : manager.getNetworkCapabilities(network);
        return capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    static boolean isBackupNetworkConnected(Context context) {
        ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return false;
        Network network = manager.getActiveNetwork();
        NetworkCapabilities capabilities = network == null ? null : manager.getNetworkCapabilities(network);
        if (capabilities == null || !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return false;
        return capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || (BackupSettings.isMobileDataAllowed(context)
                    && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR));
    }

    static void schedule(Context context) {
        Context app = context.getApplicationContext();
        if (!BackupSettings.isEnabled(app)) { cancel(app); return; }
        List<BackupStore.Source> sources = new BackupStore(app).getSources();
        if (sources.isEmpty()) { cancel(app); return; }

        PeriodicWorkRequest periodic = new PeriodicWorkRequest.Builder(AutoBackupWorker.class, 15, TimeUnit.MINUTES)
                .setConstraints(backupNetworkConstraints(app))
                .addTag(PERIODIC)
                .build();
        WorkManager.getInstance(app).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, periodic);

        OneTimeWorkRequest scan = new OneTimeWorkRequest.Builder(AutoBackupWorker.class)
                .setConstraints(backupNetworkConstraints(app))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .addTag(SCAN)
                .build();
        WorkManager.getInstance(app).enqueueUniqueWork(SCAN, ExistingWorkPolicy.REPLACE, scan);

        for (BackupStore.Source source : sources) ensureWatcher(app, source.uri);
    }

    static void ensureWatcher(Context context, String treeUri) {
        enqueueWatcher(context.getApplicationContext(), treeUri, ExistingWorkPolicy.REPLACE);
    }

    static void rearmWatcher(Context context, String treeUri) {
        enqueueWatcher(context.getApplicationContext(), treeUri, ExistingWorkPolicy.APPEND_OR_REPLACE);
    }

    private static void enqueueWatcher(Context context, String treeUri, ExistingWorkPolicy policy) {
        if (!BackupSettings.isEnabled(context) || treeUri == null || treeUri.isEmpty()) return;
        try {
            Constraints.Builder constraints = new Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .addContentUriTrigger(Uri.parse(treeUri), true)
                    .setTriggerContentUpdateDelay(10, TimeUnit.SECONDS)
                    .setTriggerContentMaxDelay(1, TimeUnit.MINUTES);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                NetworkRequest request = backupNetworkRequest(context);
                constraints.setRequiredNetworkRequest(request, NetworkType.CONNECTED);
            }
            Data input = new Data.Builder().putString(INPUT_WATCH_URI, treeUri).build();
            OneTimeWorkRequest watch = new OneTimeWorkRequest.Builder(AutoBackupWorker.class)
                    .setInputData(input)
                    .setConstraints(constraints.build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                    .addTag("cloudnest-auto-backup-watch")
                    .build();
            WorkManager.getInstance(context).enqueueUniqueWork(watcherName(treeUri), policy, watch);
        } catch (Exception unsupportedProvider) {
            // Some document providers do not support change notifications. The periodic scan remains active.
        }
    }

    static void cancel(Context context) {
        WorkManager manager = WorkManager.getInstance(context.getApplicationContext());
        manager.cancelUniqueWork(PERIODIC);
        manager.cancelUniqueWork(SCAN);
        for (BackupStore.Source source : new BackupStore(context).getSources()) manager.cancelUniqueWork(watcherName(source.uri));
    }

    static void cancelSource(Context context, String uri) {
        WorkManager.getInstance(context.getApplicationContext()).cancelUniqueWork(watcherName(uri));
    }

    private static String watcherName(String uri) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(uri.getBytes(StandardCharsets.UTF_8));
            StringBuilder name = new StringBuilder("cloudnest-backup-watch-");
            for (int i = 0; i < 8; i++) name.append(String.format(java.util.Locale.ROOT, "%02x", digest[i]));
            return name.toString();
        } catch (Exception impossible) { return "cloudnest-backup-watch-default"; }
    }
}
