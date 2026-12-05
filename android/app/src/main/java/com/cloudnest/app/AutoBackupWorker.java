package com.cloudnest.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.net.Uri;

import androidx.annotation.NonNull;
import androidx.work.ForegroundInfo;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Backs up selected documents on Wi-Fi, or mobile data when explicitly allowed. */
public final class AutoBackupWorker extends Worker {
    private static final String CHANNEL_ID = "cloudnest_backup";
    private static final int NOTIFICATION_ID = 2101;
    private final Context app;

    public AutoBackupWorker(@NonNull Context context, @NonNull WorkerParameters parameters) {
        super(context, parameters);
        app = context.getApplicationContext();
    }

    @NonNull @Override public Result doWork() {
        if (!BackupSettings.isEnabled(app)) return Result.success();
        List<BackupStore.Source> sources = new BackupStore(app).getSources();
        if (sources.isEmpty()) {
            BackupSettings.setStatus(app, "ব্যাকআপের জন্য কোনো ফোল্ডার বাছাই করা নেই।");
            return Result.success();
        }
        if (!AutoBackupScheduler.isBackupNetworkConnected(app)) {
            BackupSettings.setStatus(app, BackupSettings.isMobileDataAllowed(app)
                    ? "Wi-Fi বা মোবাইল ডেটা সংযোগের অপেক্ষায়।"
                    : "Wi-Fi সংযোগের অপেক্ষায়; মোবাইল ডেটা অনুমোদিত নয়।");
            return Result.retry();
        }
        try {
            setForegroundAsync(foregroundInfo("Telegram-এ ব্যাকআপ প্রস্তুত হচ্ছে…")).get(10, TimeUnit.SECONDS);
            TelegramSession session = TelegramSession.get(app);
            if (!session.awaitStorageReady(90, TimeUnit.SECONDS) || !session.isAuthorized()) {
                BackupSettings.setStatus(app, "Telegram লগইন না থাকায় ব্যাকআপ অপেক্ষায় আছে।");
                return Result.retry();
            }
            session.loadFiles();
            if (!session.awaitInitialFiles(90, TimeUnit.SECONDS)) {
                BackupSettings.setStatus(app, "Telegram-এর ফাইল তালিকা পাওয়া যায়নি; আবার চেষ্টা হবে।");
                return Result.retry();
            }

            BackupStore store = new BackupStore(app);
            int uploaded = 0;
            int skipped = 0;
            for (BackupStore.Source source : sources) {
                if (isStopped() || !BackupSettings.isEnabled(app)) return stoppedResult();
                if (!AutoBackupScheduler.isBackupNetworkConnected(app)) {
                    BackupSettings.setStatus(app, "অনুমোদিত নেটওয়ার্ক বিচ্ছিন্ন হয়েছে; ব্যাকআপ অপেক্ষায় আছে।");
                    return Result.retry();
                }
                List<DocumentTreeScanner.Entry> entries;
                try {
                    entries = DocumentTreeScanner.scan(app, Uri.parse(source.uri));
                } catch (SecurityException error) {
                    BackupSettings.setStatus(app, "“" + source.name + "” ফোল্ডারের অনুমতি আর নেই। Backup-এ আবার ফোল্ডারটি বাছুন।");
                    continue;
                } catch (Exception error) {
                    BackupSettings.setStatus(app, "“" + source.name + "” ফোল্ডার পড়া যায়নি; আবার চেষ্টা হবে।");
                    return Result.retry();
                }

                String[] destinationFolderId = {source.telegramFolderId};
                boolean[] destinationVerified = {false};
                for (DocumentTreeScanner.Entry entry : entries) {
                    if (isStopped() || !BackupSettings.isEnabled(app)) return stoppedResult();
                    if (!AutoBackupScheduler.isBackupNetworkConnected(app)) {
                        BackupSettings.setStatus(app, "অনুমোদিত নেটওয়ার্ক বিচ্ছিন্ন হয়েছে; ব্যাকআপ থামানো হয়েছে।");
                        return Result.retry();
                    }
                    String key = sha256(source.uri + "\n" + entry.uri + "\n" + entry.fingerprint());
                    if (store.hasUploaded(entry.uri.toString(), entry.fingerprint()) || session.hasBackupKey(key)
                            || session.isBackupKeyUploading(key)) {
                        skipped++;
                        continue;
                    }
                    BackupSettings.setStatus(app, "“" + source.name + "” থেকে “" + entry.name + "” Telegram-এ পাঠানো হচ্ছে…");
                    setForegroundAsync(foregroundInfo("ব্যাকআপ: " + entry.name));

                    boolean savedMode = "saver".equals(BackupSettings.getQuality(app));
                    BackupFilePreparer.Prepared staged;
                    try {
                        staged = BackupFilePreparer.prepare(app, entry.uri, entry.name, entry.mimeType, savedMode);
                    } catch (Exception error) {
                        BackupSettings.setStatus(app, "“" + entry.name + "” ফোন থেকে পড়া যায়নি; অনুমতি/ফাইলটি যাচাই করুন।");
                        return Result.retry();
                    }
                    if (isStopped() || !AutoBackupScheduler.isBackupNetworkConnected(app)) {
                        BackupFilePreparer.cleanup(staged.file);
                        return stoppedResult();
                    }

                    Network uploadNetwork = findBackupNetwork();
                    ConnectivityManager manager = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
                    if (uploadNetwork == null || manager == null || !manager.bindProcessToNetwork(uploadNetwork)) {
                        BackupFilePreparer.cleanup(staged.file);
                        BackupSettings.setStatus(app, "অনুমোদিত নেটওয়ার্কে Telegram সংযোগ করা যায়নি; আবার চেষ্টা হবে।");
                        return Result.retry();
                    }
                    if (!destinationVerified[0]) {
                        CountDownLatch folderReady = new CountDownLatch(1);
                        String[] resolvedFolderId = {""};
                        String[] folderError = {"Telegram folder তৈরি করা যায়নি।"};
                        session.ensureCloudNestFolder(source.name, destinationFolderId[0], (success, folder, detail) -> {
                            if (success && folder != null) resolvedFolderId[0] = folder.id;
                            else if (detail != null && !detail.isEmpty()) folderError[0] = detail;
                            folderReady.countDown();
                        });
                        if (!folderReady.await(90, TimeUnit.SECONDS) || resolvedFolderId[0].isEmpty()) {
                            BackupFilePreparer.cleanup(staged.file);
                            manager.bindProcessToNetwork(null);
                            BackupSettings.setStatus(app, "“" + source.name + "” Telegram folder প্রস্তুত হয়নি: " + folderError[0]);
                            return Result.retry();
                        }
                        destinationFolderId[0] = resolvedFolderId[0];
                        destinationVerified[0] = true;
                        store.updateSourceFolderId(source.uri, destinationFolderId[0]);
                    }
                    CountDownLatch done = new CountDownLatch(1);
                    boolean[] success = {false};
                    String[] message = {"Telegram আপলোডের ফল দেয়নি।"};
                    String documentUri = entry.uri.toString();
                    String fingerprint = entry.fingerprint();
                    session.uploadFile(staged.file.getAbsolutePath(), destinationFolderId[0], staged.displayName, key,
                            (ok, fileId, resultMessage) -> {
                                success[0] = ok;
                                message[0] = resultMessage;
                                if (ok) {
                                    store.markUploaded(documentUri, fingerprint);
                                    BackupSettings.noteSuccess(app);
                                    BackupSettings.setStatus(app, "“" + staged.displayName + "” Telegram-এ ব্যাকআপ হয়েছে।");
                                }
                                done.countDown();
                                // Keep TDLib pinned to the selected network while this upload is active.
                                manager.bindProcessToNetwork(null);
                                BackupFilePreparer.cleanup(staged.file);
                            });

                    while (!done.await(1, TimeUnit.SECONDS)) {
                        if (isStopped() || !BackupSettings.isEnabled(app)) {
                            // Do not unbind here: TDLib has no cancel operation for an active sendMessage upload.
                            // Keep the active transfer pinned to its selected network until TDLib completes it.
                            return stoppedResult();
                        }
                        Network currentNetwork = findBackupNetwork();
                        if (currentNetwork == null) {
                            BackupSettings.setStatus(app, "অনুমোদিত নেটওয়ার্ক বিচ্ছিন্ন হয়েছে; ব্যাকআপ থামানো হয়েছে।");
                            // Leave the current binding until TDLib completes its in-flight upload.
                            return Result.retry();
                        }
                        if (!currentNetwork.equals(uploadNetwork)) {
                            if (!manager.bindProcessToNetwork(currentNetwork)) {
                                BackupSettings.setStatus(app, "অনুমোদিত নেটওয়ার্কে পুনরায় সংযোগ করা যায়নি; আবার চেষ্টা হবে।");
                                return Result.retry();
                            }
                            uploadNetwork = currentNetwork;
                        }
                    }
                    BackupFilePreparer.cleanup(staged.file);
                    if (!success[0]) {
                        BackupSettings.setStatus(app, message[0] + " আবার চেষ্টা হবে।");
                        return Result.retry();
                    }
                    uploaded++;
                }
                AutoBackupScheduler.rearmWatcher(app, source.uri);
            }
            if (uploaded > 0) BackupSettings.setStatus(app, uploaded + "টি নতুন ফাইল Telegram-এ ব্যাকআপ হয়েছে।");
            else if (skipped > 0) BackupSettings.setStatus(app, "নির্বাচিত ফোল্ডারগুলো আপডেট আছে; নতুন ফাইল পাওয়া যায়নি।");
            else BackupSettings.setStatus(app, "নির্বাচিত ফোল্ডারগুলো স্ক্যান করা হয়েছে।");
            return Result.success();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return stoppedResult();
        } catch (Exception error) {
            BackupSettings.setStatus(app, "ব্যাকআপ সম্পন্ন হয়নি; অনুমোদিত নেটওয়ার্কে আবার চেষ্টা হবে।");
            return Result.retry();
        }
    }

    private Result stoppedResult() {
        if (!BackupSettings.isEnabled(app)) BackupSettings.setStatus(app, "স্বয়ংক্রিয় ব্যাকআপ বন্ধ আছে।");
        else BackupSettings.setStatus(app, "ব্যাকআপ থেমেছে; অনুমোদিত নেটওয়ার্কে আবার চলবে।");
        return Result.retry();
    }

    private Network findBackupNetwork() {
        ConnectivityManager manager = (ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (manager == null) return null;
        Network active = manager.getActiveNetwork();
        NetworkCapabilities caps = active == null ? null : manager.getNetworkCapabilities(active);
        if (caps == null || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) return null;
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return active;
        if (BackupSettings.isMobileDataAllowed(app)
                && caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return active;
        return null;
    }

    private ForegroundInfo foregroundInfo(String text) {
        ensureNotificationChannel();
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(app, CHANNEL_ID) : new Notification.Builder(app);
        Notification notification = builder.setSmallIcon(android.R.drawable.stat_sys_upload)
                .setContentTitle(UiLanguage.text(app, "CloudNest ব্যাকআপ"))
                .setContentText(UiLanguage.text(app, text))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build();
        if (Build.VERSION.SDK_INT >= 29) {
            return new ForegroundInfo(NOTIFICATION_ID, notification,
                    android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        }
        return new ForegroundInfo(NOTIFICATION_ID, notification);
    }

    private void ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel channel = manager.getNotificationChannel(CHANNEL_ID);
            String channelName = UiLanguage.text(app, "CloudNest ব্যাকআপ");
            if (channel == null) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_LOW));
            } else channel.setName(channelName);
        }
    }

    @Override public void onStopped() {
        super.onStopped();
        if (BackupSettings.isEnabled(app)) BackupSettings.setStatus(app, "ব্যাকআপ থেমেছে; উপযুক্ত নেটওয়ার্কে আবার চলবে।");
    }

    private static String sha256(String input) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256").digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        StringBuilder out = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) out.append(String.format(Locale.ROOT, "%02x", value));
        return out.toString();
    }
}
