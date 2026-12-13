package com.cloudnest.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Intent;
import android.content.Context;
import android.content.ClipData;
import android.content.ActivityNotFoundException;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.view.Gravity;
import android.view.Window;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.MediaController;
import android.widget.PopupMenu;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;
import android.webkit.MimeTypeMap;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import androidx.media3.ui.PlayerControlView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import android.database.Cursor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Native CloudNest UI for Telegram backed Files, Photos and user-configurable network backup. */
public final class MainActivity extends Activity {
    private static final int PICK_UPLOAD = 1101;
    private static final int PICK_DOWNLOAD = 1102;
    private static final int PICK_BACKUP_FOLDER = 1103;
    private static final int PICK_BULK_DOWNLOAD_FOLDER = 1104;
    private static final int PHOTO_BATCH_SIZE = 60;
    private static final int DRIVE_BATCH_SIZE = 80;
    private static final String ACTION_VIEW_FILE = "view";
    private static final String ACTION_SHARE_FILE = "share";

    private int CANVAS;
    private int SURFACE;
    private int PRIMARY;
    private int PRIMARY_LIGHT;
    private int TEXT;
    private int MUTED;
    private int DIVIDER;
    private int RED = Color.rgb(255, 111, 130);
    private AppTheme appTheme;

    private LinearLayout page;
    private View appRoot;
    private ScrollView storageScroll;
    private RecyclerView photoRecycler;
    private PhotoGridAdapter photoAdapter;
    private SwipeRefreshLayout storageSwipe;
    private TextView transientStatus;
    private TextView transferStatusView;
    private String transferStatusText = "";
    private int transferStatusPercent;
    private final Map<Integer, TransferUiState> activeTransfers = new LinkedHashMap<>();
    private final Handler transferStatusHandler = new Handler(Looper.getMainLooper());
    private final Handler photoHistoryHandler = new Handler(Looper.getMainLooper());
    private boolean photoHistoryRequestScheduled;
    private boolean activityResumed;
    private final Runnable continuePhotoHistoryLoad = new Runnable() {
        @Override public void run() {
            photoHistoryRequestScheduled = false;
            if (!"photos".equals(activePage)) return;
            if (hasMoreFilesToLoad) {
                requestMoreHistory();
                return;
            }
            if (!requestOlderCloudChannelPageForGallery()) updatePhotoLoadHint();
        }
    };
    private Runnable clearTransferStatusRunnable;
    private boolean transferNotificationPermissionRequested;
    private OnBackInvokedCallback systemBackCallback;
    private EditText input;
    private TelegramSession session;
    private TdlibClient.Listener sessionListener;
    private BackupSettings.StatusListener backupStatusListener;
    private String authState = "starting";
    private String activePage = "photos";
    private String settingsSection = "";
    private TdlibClient.TelegramProfile telegramProfile;
    private String currentFolderId = "";
    private String currentFileCategory = "";
    private String searchQuery = "";
    private String pageMessage = "";
    private final List<TdlibClient.StoredFile> remoteFiles = new ArrayList<>();
    private final List<TdlibClient.StoredFolder> remoteFolders = new ArrayList<>();
    private final Set<String> selectedPhotoMessageIds = new LinkedHashSet<>();
    private final Set<Long> requestedCloudChannelPages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<Long> loadingCloudChannelPages = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<Long> cloudChannelsWithMore = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private volatile boolean cloudNestFoldersDiscovered;
    private final LruCache<String, Bitmap> thumbnails = new LruCache<String, Bitmap>(16 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return Math.max(1, value.getByteCount() / 1024); }
    };
    private final Map<String, ImageView> visiblePhotoThumbnails = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, TdlibClient.StoredFile> photoFilesByPreviewKey = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<Integer> requestedLegacyPreviews = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<Integer> legacyPreviewInFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<Integer> prefetchedThumbnailFileIds = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Set<String> cachedPreviewLoads = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final ExecutorService thumbnailDecoder = Executors.newFixedThreadPool(2);
    private final ExecutorService thumbnailPrefetcher = Executors.newSingleThreadExecutor();
    private final ExecutorService mediaCacheMaintenance = Executors.newSingleThreadExecutor();
    private final AtomicBoolean mediaCachePruneQueued = new AtomicBoolean(false);
    private final AtomicInteger previewCacheWrites = new AtomicInteger();
    private List<TdlibClient.StoredFile> photoFeed = new ArrayList<>();
    private List<TdlibClient.StoredFile> driveFeed = new ArrayList<>();
    private int photoLimit = PHOTO_BATCH_SIZE;
    private int driveLimit = DRIVE_BATCH_SIZE;
    private int totalPhotoCount;
    private int totalDriveCount;
    private int photoRenderedCount;
    private int driveRenderedCount;
    private int photoScrollPosition;
    private int photoScrollOffset;
    private TextView driveLoadHint;
    private boolean loadingNextBatch;
    private boolean hasMoreFilesToLoad = true;
    private boolean loadingMoreFiles;
    private boolean photoGridReady;
    private boolean driveGridReady;
    private long lastResumeRefreshAt;
    private static final class PendingFileAction {
        final TdlibClient.StoredFile file;
        final String action;
        PendingFileAction(TdlibClient.StoredFile file, String action) {
            this.file = file; this.action = action;
        }
    }

    private static final class FileCategory {
        final String id;
        final String label;
        final String icon;
        FileCategory(String id, String label, String icon) {
            this.id = id; this.label = label; this.icon = icon;
        }
    }

    private static List<FileCategory> fileCategories() {
        return java.util.Arrays.asList(
                new FileCategory("apps", "Apps & APK", "📱"),
                new FileCategory("images", "Images", "🖼️"),
                new FileCategory("videos", "Videos", "🎬"),
                new FileCategory("archives", "ZIP & archives", "🗜️"),
                new FileCategory("pdf", "PDF", "📕"),
                new FileCategory("documents", "Documents", "📄"),
                new FileCategory("audio", "Audio", "🎵"),
                new FileCategory("other", "Other files", "📦")
        );
    }
    private final Map<Integer, java.util.concurrent.ConcurrentLinkedQueue<PendingFileAction>> pendingFileActions = new java.util.concurrent.ConcurrentHashMap<>();
    // A TDLib file ID identifies bytes; a Saved Messages message ID identifies the user's selected item.
    private final Map<String, TdlibClient.StoredFile> pendingPhotoDownloads = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, PhotoViewerState> openPhotoViewers = new java.util.concurrent.ConcurrentHashMap<>();
    private TdlibClient.StoredFile pendingDownloadFile;
    private Uri pendingDownloadDestination;
    private List<TdlibClient.StoredFile> pendingBulkDownloadFiles;
    private BulkDownloadState activeBulkDownload;
    private BulkShareState activeBulkShare;
    private AlertDialog shareChatsLoadingDialog;
    private List<TdlibClient.StoredFile> pendingForwardFiles;
    private AlertDialog forwardProgressDialog;

    private static final class BulkDownloadState {
        final List<TdlibClient.StoredFile> files;
        final Uri folderUri;
        int nextIndex;
        int savedCount;
        int failedCount;
        TdlibClient.StoredFile currentFile;
        BulkDownloadState(List<TdlibClient.StoredFile> files, Uri folderUri) {
            this.files = files; this.folderUri = folderUri;
        }
    }

    private static final class BulkShareState {
        final List<TdlibClient.StoredFile> files;
        final ArrayList<Uri> uris = new ArrayList<>();
        int nextIndex;
        TdlibClient.StoredFile currentFile;
        BulkShareState(List<TdlibClient.StoredFile> files) { this.files = files; }
    }

    private static final class PhotoViewerState {
        volatile TdlibClient.StoredFile file;
        volatile int previewFileId;
        final Dialog dialog;
        final ZoomableImageView image;
        final TextView loading;
        final TextView title;
        final TextView position;
        final TextView selectionToggle;
        final TextView more;
        final LinearLayout actionRail;
        volatile String previewKey;
        volatile long generation = 1;
        volatile boolean fullResolutionLoaded;
        volatile boolean retrying;
        boolean automaticRetryUsed;

        PhotoViewerState(TdlibClient.StoredFile file, int previewFileId, Dialog dialog,
                         ZoomableImageView image, TextView loading, TextView title,
                         TextView position, TextView selectionToggle, LinearLayout actionRail,
                         TextView more, String previewKey) {
            this.file = file;
            this.previewFileId = previewFileId;
            this.dialog = dialog;
            this.image = image;
            this.loading = loading;
            this.title = title;
            this.position = position;
            this.selectionToggle = selectionToggle;
            this.actionRail = actionRail;
            this.more = more;
            this.previewKey = previewKey;
        }
    }

    private static final class TransferUiState {
        final String operation;
        final String name;
        final int percent;
        TransferUiState(String operation, String name, int percent) {
            this.operation = operation;
            this.name = name;
            this.percent = percent;
        }
    }

    private void applyThemeColors() {
        CANVAS = appTheme.background;
        SURFACE = appTheme.surface;
        PRIMARY = appTheme.accent;
        PRIMARY_LIGHT = appTheme.accentSoft;
        TEXT = appTheme.text;
        MUTED = appTheme.muted;
        DIVIDER = appTheme.divider;
        getWindow().setStatusBarColor(CANVAS);
        getWindow().setNavigationBarColor(CANVAS);
        boolean lightBars = (android.graphics.Color.red(CANVAS) * 299
                + android.graphics.Color.green(CANVAS) * 587
                + android.graphics.Color.blue(CANVAS) * 114) / 1000 > 150;
        getWindow().getDecorView().setSystemUiVisibility(lightBars
                ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0);
    }

    private void chooseTheme(AppTheme selected) {
        AppTheme.selectPreset(this, selected.id);
        appTheme = AppTheme.load(this);
        applyThemeColors();
        scheduleMediaCachePrune(null);
        renderApp();
    }

    private void chooseCustomAccent(int color) {
        AppTheme.selectCustomAccent(this, appTheme, color);
        appTheme = AppTheme.load(this);
        applyThemeColors();
        renderApp();
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 33) {
            systemBackCallback = () -> {
                if (!navigateBack()) finish();
            };
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, systemBackCallback);
        }
        appTheme = AppTheme.load(this);
        applyThemeColors();

        if (BuildConfig.TELEGRAM_API_ID <= 0 || BuildConfig.TELEGRAM_API_HASH.isEmpty()) {
            showDeveloperSetup();
            return;
        }

        session = TelegramSession.get(getApplicationContext());
        sessionListener = new TdlibClient.Listener() {
            @Override public void onAuthorizationState(String state, String message) {
                runOnUiThread(() -> {
                    if ("authorizationStateLoggingOut".equals(state)) {
                        telegramProfile = null;
                        settingsSection = "";
                        remoteFiles.clear();
                        remoteFolders.clear();
                        photoFeed = new ArrayList<>();
                        selectedPhotoMessageIds.clear();
                        totalPhotoCount = 0;
                    }
                    renderState(state, message);
                });
            }
            @Override public void onProfileLoaded(TdlibClient.TelegramProfile profile) {
                runOnUiThread(() -> {
                    telegramProfile = profile;
                    if ("activity".equals(activePage)) renderApp();
                });
            }
            @Override public void onError(String message) {
                runOnUiThread(() -> {
                    if (storageSwipe != null) storageSwipe.setRefreshing(false);
                    loadingMoreFiles = false;
                    updateHistoryLoadHint();
                    if (activeBulkDownload != null || activeBulkShare != null) {
                        activeBulkDownload = null;
                        activeBulkShare = null;
                        showError("এক বা একাধিক ফাইল আনা যায়নি। আবার চেষ্টা করুন। " + message);
                        return;
                    }
                    showError(message);
                });
            }
            @Override public void onSavedMessagesReady(long chatId) {
                runOnUiThread(() -> {
                    lastResumeRefreshAt = System.currentTimeMillis();
                    if (BackupSettings.isEnabled(MainActivity.this)) AutoBackupScheduler.schedule(MainActivity.this);
                    renderStorageHome("Telegram Saved Messages যুক্ত হয়েছে।");
                    refreshFileList();
                    session.loadCloudNestFolders();
                });
            }
            @Override public void onFilesLoaded(List<TdlibClient.StoredFolder> folders, List<TdlibClient.StoredFile> files, boolean canLoadMore) {
                runOnUiThread(() -> {
                    int previousScrollY = storageScroll == null ? 0 : storageScroll.getScrollY();
                    boolean unchanged = sameFileList(remoteFiles, files) && sameFolderList(remoteFolders, folders);
                    boolean foldersChanged = !sameFolderList(remoteFolders, folders);
                    remoteFolders.clear(); remoteFolders.addAll(folders);
                    mergeRemoteFileSnapshot(files);
                    requestInitialCloudChannelPages(folders);
                    hasMoreFilesToLoad = canLoadMore;
                    loadingMoreFiles = false;
                    if (storageSwipe != null) storageSwipe.setRefreshing(false);
                    if (unchanged) {
                        updateHistoryLoadHint();
                        if ("photos".equals(activePage)) {
                            queueAvailablePhotoPreviews();
                            if (photoRecycler != null) photoRecycler.post(MainActivity.this::maybeLoadVisiblePreviews);
                        }
                        updateAllPhotoViewerControls();
                        continueCategoryHistory(canLoadMore);
                        applyCurrentLanguage();
                        return;
                    }
                    updateAllPhotoViewerControls();
                    if ("photos".equals(activePage) && photoGridReady && updatePhotoFeedIncrementally()) {
                        postLoadMoreIfNearEnd();
                        continueCategoryHistory(canLoadMore);
                        applyCurrentLanguage();
                        return;
                    }
                    if ("drive".equals(activePage) && driveGridReady && !foldersChanged && updateDriveFeedIncrementally()) {
                        continueCategoryHistory(canLoadMore);
                        applyCurrentLanguage();
                        return;
                    }
                    if ("photos".equals(activePage) && !photoGridReady && buildPhotoFeed().isEmpty() && canLoadMore) {
                        updateHistoryLoadHint();
                        continueCategoryHistory(canLoadMore);
                        applyCurrentLanguage();
                        return;
                    }
                    if ("drive".equals(activePage) && !driveGridReady && buildDriveFeed().isEmpty()
                            && (!currentFileCategory.isEmpty() || remoteFolders.isEmpty()) && canLoadMore) {
                        updateHistoryLoadHint();
                        continueCategoryHistory(canLoadMore);
                        return;
                    }
                    renderStorageHome("");
                    if (previousScrollY > 0 && storageScroll != null) {
                        storageScroll.post(() -> storageScroll.scrollTo(0, previousScrollY));
                    }
                    continueCategoryHistory(canLoadMore);
                });
            }
            @Override public void onMessagesDeleted(List<Long> messageIds) {
                runOnUiThread(() -> removeRemoteFiles(session.getSavedMessagesChatId(), messageIds));
            }
            @Override public void onCloudNestMessagesDeleted(long chatId, List<Long> messageIds) {
                runOnUiThread(() -> removeRemoteFiles(chatId, messageIds));
            }
            @Override public void onCloudNestFoldersLoaded(List<TdlibClient.StoredFolder> folders, String error) {
                if (error != null && !error.isEmpty()) runOnUiThread(() -> {
                    if ("photos".equals(activePage)) Toast.makeText(MainActivity.this, tx("Telegram folder তালিকা আনা যায়নি। " + error), Toast.LENGTH_LONG).show();
                });
                else runOnUiThread(() -> {
                    cloudNestFoldersDiscovered = true;
                    requestInitialCloudChannelPages(remoteFolders);
                    continueCategoryHistory(hasMoreFilesToLoad);
                });
            }
            @Override public void onCloudNestChannelFilesLoaded(long chatId, List<TdlibClient.StoredFile> files,
                                                                  boolean hasMore, String error) {
                loadingCloudChannelPages.remove(chatId);
                if (error != null && !error.isEmpty()) cloudChannelsWithMore.remove(chatId);
                else if (hasMore) cloudChannelsWithMore.add(chatId); else cloudChannelsWithMore.remove(chatId);
                runOnUiThread(() -> {
                    if (error != null && !error.isEmpty()) {
                        Toast.makeText(MainActivity.this, tx("Telegram folder-এর ফাইল আনা যায়নি। " + error), Toast.LENGTH_LONG).show();
                        continueCategoryHistory(hasMoreFilesToLoad);
                        return;
                    }
                    postLoadMoreIfNearEnd();
                    continueCategoryHistory(hasMoreFilesToLoad);
                });
            }
            @Override public void onStorageStatus(String message) {
                runOnUiThread(() -> {
                    if ("backup".equals(activePage) || "activity".equals(activePage)) renderStorageHome("");
                });
            }
            @Override public void onTransferStatus(int fileId, String operation, String name, int percent, boolean active) {
                runOnUiThread(() -> {
                    if (!active && percent < 0 && "download".equals(operation)) handlePhotoDownloadFailure(fileId);
                    updateTransferStatus(fileId, operation, name, percent, active);
                });
            }
            @Override public void onFileDownloaded(int fileId, String path) {
                if (telegramProfile != null && telegramProfile.photoFileId == fileId) {
                    telegramProfile.photoPath = path;
                    runOnUiThread(() -> {
                        if ("activity".equals(activePage)) renderApp();
                    });
                }
                if (activeBulkDownload != null && activeBulkDownload.currentFile != null
                        && activeBulkDownload.currentFile.fileId == fileId) {
                    handleBulkDownloadFile(activeBulkDownload, fileId, path);
                }
                if (activeBulkShare != null && activeBulkShare.currentFile != null
                        && activeBulkShare.currentFile.fileId == fileId) {
                    handleBulkShareFile(activeBulkShare, fileId, path);
                }
                if (requestedLegacyPreviews.contains(fileId)) {
                    thumbnailDecoder.execute(() -> {
                        Bitmap bitmap = decodePreview(path);
                        runOnUiThread(() -> {
                            requestedLegacyPreviews.remove(fileId);
                            legacyPreviewInFlight.remove(fileId);
                            if (bitmap != null) showPhotoPreviewsForFileId(fileId, bitmap, false);
                            handleDownloadedFile(fileId, path);
                            maybeLoadVisiblePreviews();
                        });
                    });
                } else runOnUiThread(() -> handleDownloadedFile(fileId, path));
            }
            @Override public void onThumbnailDownloaded(int fileId, String path) {
                thumbnailDecoder.execute(() -> {
                    Bitmap bitmap = decodePreview(path);
                    if (bitmap == null) {
                        runOnUiThread(() -> requestLegacyPreviewForThumbnail(fileId));
                        return;
                    }
                    runOnUiThread(() -> {
                        showPhotoPreviewsForFileId(fileId, bitmap, true);
                        maybeLoadVisiblePreviews();
                    });
                });
            }
            @Override public void onShareChatsLoaded(List<TdlibClient.TelegramChat> chats, String error, boolean recipientsLoaded) {
                runOnUiThread(() -> {
                    List<TdlibClient.StoredFile> files = pendingForwardFiles;
                    if (files != null && ((error != null && !error.isEmpty()) || recipientsLoaded)) {
                        if (shareChatsLoadingDialog != null) {
                            shareChatsLoadingDialog.dismiss();
                            shareChatsLoadingDialog = null;
                        }
                        pendingForwardFiles = null;
                        if (error != null && !error.isEmpty()) { showError(error); return; }
                        showForwardRecipientList(files, chats);
                    }
                });
            }
        };
        backupStatusListener = status -> runOnUiThread(() -> {
            if ("backup".equals(activePage) || "activity".equals(activePage)) renderApp();
        });
        BackupSettings.addStatusListener(backupStatusListener);
        renderState("starting", "Telegram-এর সঙ্গে নিরাপদ সংযোগ তৈরি হচ্ছে…");
        session.addListener(sessionListener);
        session.start();
    }

    @Override @SuppressWarnings("deprecation") public void onBackPressed() {
        if (!navigateBack()) super.onBackPressed();
    }

    private boolean navigateBack() {
        if ("activity".equals(activePage) && !settingsSection.isEmpty()) {
            settingsSection = "";
            renderApp();
            return true;
        }
        if (!selectedPhotoMessageIds.isEmpty()) {
            selectedPhotoMessageIds.clear();
            renderAppKeepingScroll();
            return true;
        }
        if ("drive".equals(activePage) && !currentFileCategory.isEmpty()) {
            currentFileCategory = "";
            driveLimit = DRIVE_BATCH_SIZE;
            renderApp();
            return true;
        }
        if ("drive".equals(activePage) && !currentFolderId.isEmpty()) {
            currentFolderId = "";
            driveLimit = DRIVE_BATCH_SIZE;
            renderApp();
            return true;
        }
        if (!"photos".equals(activePage) && "authorizationStateReady".equals(authState)) {
            activePage = "photos";
            currentFolderId = "";
            currentFileCategory = "";
            renderApp();
            return true;
        }
        return false;
    }

    private void updateTransferStatus(int fileId, String operation, String name, int percent, boolean active) {
        if (active) {
            if (clearTransferStatusRunnable != null) transferStatusHandler.removeCallbacks(clearTransferStatusRunnable);
            activeTransfers.put(fileId, new TransferUiState(operation, name, percent));
            requestTransferNotificationPermission();
        } else {
            activeTransfers.remove(fileId);
        }
        if (!activeTransfers.isEmpty()) {
            TransferUiState latest = null;
            for (TransferUiState transfer : activeTransfers.values()) latest = transfer;
            transferStatusText = formatTransferStatus(latest.operation, latest.name, latest.percent, true);
            transferStatusPercent = latest.percent;
            TransferNotifier.show(this, formatTransferNotification(latest.operation, latest.percent, true), transferStatusPercent, true);
        } else {
            transferStatusText = percent < 0
                    ? tx("ফাইল ট্রান্সফার ব্যর্থ হয়েছে") + " — " + safeDisplayName(name)
                    : formatTransferStatus(operation, name, 100, false);
            transferStatusPercent = percent < 0 ? 0 : 100;
            TransferNotifier.show(this, formatTransferNotification(operation, transferStatusPercent, false), transferStatusPercent, false);
            if (clearTransferStatusRunnable != null) transferStatusHandler.removeCallbacks(clearTransferStatusRunnable);
            clearTransferStatusRunnable = () -> {
                if (activeTransfers.isEmpty()) {
                    transferStatusText = "";
                    updateTransferBanner();
                    TransferNotifier.clear(this);
                }
            };
            transferStatusHandler.postDelayed(clearTransferStatusRunnable, 5000L);
        }
        updateTransferBanner();
    }

    private String formatTransferStatus(String operation, String name, int percent, boolean active) {
        String label = "upload".equals(operation)
                ? (active ? tx("Telegram-এ ফাইল আপলোড চলছে…") : tx("Telegram-এ ফাইল আপলোড সম্পন্ন হয়েছে।"))
                : (active ? tx("Telegram থেকে ফাইল নামানো হচ্ছে…") : tx("ফাইল ডাউনলোড সম্পন্ন হয়েছে।"));
        String displayName = safeDisplayName(name);
        return label + "  " + displayName + (active && percent > 0 ? "  " + percent + "%" : (active ? "" : "  100%"));
    }

    private String formatTransferNotification(String operation, int percent, boolean active) {
        String label = "upload".equals(operation)
                ? (active ? tx("Telegram-এ ফাইল আপলোড চলছে…") : tx("Telegram-এ ফাইল আপলোড সম্পন্ন হয়েছে।"))
                : (active ? tx("Telegram থেকে ফাইল নামানো হচ্ছে…") : tx("ফাইল ডাউনলোড সম্পন্ন হয়েছে।"));
        return active && percent > 0 ? label + " " + percent + "%" : label;
    }

    private String safeDisplayName(String name) {
        return name == null || name.trim().isEmpty() ? tx("ফাইল") : name;
    }

    private void updateTransferBanner() {
        if (transferStatusView == null) return;
        transferStatusView.setText(transferStatusText);
        transferStatusView.setVisibility(transferStatusText.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void requestTransferNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 && !TransferNotifier.hasPermission(this) && !transferNotificationPermissionRequested) {
            transferNotificationPermissionRequested = true;
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4102);
        }
    }

    @Override @SuppressWarnings("deprecation") public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 4102 && TransferNotifier.hasPermission(this) && !activeTransfers.isEmpty()) {
            TransferUiState latest = null;
            for (TransferUiState transfer : activeTransfers.values()) latest = transfer;
            if (latest != null) TransferNotifier.show(this,
                    formatTransferNotification(latest.operation, latest.percent, true), latest.percent, true);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        activityResumed = true;
        if (session == null || !session.isAuthorized() || session.getSavedMessagesChatId() == 0) return;
        long now = System.currentTimeMillis();
        if (now - lastResumeRefreshAt < 10_000L) {
            if ("photos".equals(activePage)) {
                if (!loadingMoreFiles && !photoHistoryRequestScheduled
                        && !hasMoreFilesToLoad && !hasMoreCloudChannelMedia()) {
                    lastResumeRefreshAt = now;
                    refreshFileList();
                } else continueCategoryHistory(hasMoreFilesToLoad);
            }
            return;
        }
        lastResumeRefreshAt = now;
        refreshFileList();
    }

    @Override protected void onPause() {
        activityResumed = false;
        // The TDLib request can finish while Android has paused this screen. Clear
        // the view-level flag so resume can enqueue/observe the next history page.
        loadingMoreFiles = false;
        photoHistoryHandler.removeCallbacks(continuePhotoHistoryLoad);
        photoHistoryRequestScheduled = false;
        super.onPause();
    }

    private void refreshFileList() {
        if (session == null || !session.isAuthorized()) {
            if (storageSwipe != null) storageSwipe.setRefreshing(false);
            return;
        }
        if (storageSwipe != null) storageSwipe.setRefreshing(true);
        session.loadFiles();
        session.loadCloudNestFolders();
        refreshCloudNestChannelFirstPages();
    }

    private boolean sameFileList(List<TdlibClient.StoredFile> first, List<TdlibClient.StoredFile> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            TdlibClient.StoredFile a = first.get(i), b = second.get(i);
            if (a.chatId != b.chatId || a.messageId != b.messageId || a.fileId != b.fileId || a.size != b.size
                    || a.thumbnailFileId != b.thumbnailFileId || !a.name.equals(b.name)) return false;
        }
        return true;
    }

    private void mergeRemoteFileSnapshot(List<TdlibClient.StoredFile> incoming) {
        LinkedHashMap<String, TdlibClient.StoredFile> merged = new LinkedHashMap<>();
        for (TdlibClient.StoredFile file : remoteFiles) merged.put(photoMessageKey(file), file);
        // Keep the current gallery and open viewer as a safety net against a
        // partial metadata callback arriving during a refresh/resume cycle.
        for (TdlibClient.StoredFile file : photoFeed) merged.put(photoMessageKey(file), file);
        for (PhotoViewerState viewer : openPhotoViewers.values()) {
            if (viewer != null && viewer.file != null) merged.put(photoMessageKey(viewer.file), viewer.file);
        }
        if (incoming != null) {
            for (TdlibClient.StoredFile file : incoming) merged.put(photoMessageKey(file), file);
        }
        remoteFiles.clear();
        remoteFiles.addAll(merged.values());
        Collections.sort(remoteFiles, (a, b) -> {
            int byDate = Long.compare(b.createdAt, a.createdAt);
            if (byDate != 0) return byDate;
            int byChat = Long.compare(a.chatId, b.chatId);
            return byChat != 0 ? byChat : Long.compare(b.messageId, a.messageId);
        });
    }

    private void removeRemoteFiles(long chatId, List<Long> messageIds) {
        if (chatId == 0 || messageIds == null || messageIds.isEmpty()) return;
        Set<Long> deleted = new LinkedHashSet<>(messageIds);
        ArrayList<TdlibClient.StoredFile> removed = new ArrayList<>();
        remoteFiles.removeIf(file -> {
            boolean match = file.chatId == chatId && deleted.contains(file.messageId);
            if (match) {
                removed.add(file);
                selectedPhotoMessageIds.remove(photoMessageKey(file));
            }
            return match;
        });
        photoFeed.removeIf(file -> file.chatId == chatId && deleted.contains(file.messageId));
        totalPhotoCount = photoFeed.size();
        if (!removed.isEmpty()) {
            dismissPhotoViewersForFiles(removed);
            updateAllPhotoViewerControls();
        }
    }

    private boolean sameFolderList(List<TdlibClient.StoredFolder> first, List<TdlibClient.StoredFolder> second) {
        if (first.size() != second.size()) return false;
        for (int i = 0; i < first.size(); i++) {
            TdlibClient.StoredFolder a = first.get(i), b = second.get(i);
            if (!a.id.equals(b.id) || !a.name.equals(b.name) || a.messageId != b.messageId
                    || a.isBroadcastChannel != b.isBroadcastChannel) return false;
        }
        return true;
    }

    private void refreshCloudNestChannelFirstPages() {
        if (session == null || !cloudNestFoldersDiscovered) return;
        for (TdlibClient.StoredFolder folder : remoteFolders) {
            if (folder == null || !folder.isTelegramChannel()) continue;
            long chatId = folder.telegramChatId();
            if (chatId > 0 && loadingCloudChannelPages.add(chatId)) {
                requestedCloudChannelPages.add(chatId);
                session.loadCloudNestFolderFiles(folder.id, false);
            }
        }
    }

    private void maybeLoadNextBatch(ScrollView source, int scrollY) {
        if (source != storageScroll || source.getChildCount() == 0) return;
        if (!"drive".equals(activePage)) return;
        int remaining = source.getChildAt(0).getBottom() - scrollY - source.getHeight();
        if (remaining > dp(520)) return;
        if ("drive".equals(activePage) && driveRenderedCount < totalDriveCount) {
            if (loadingNextBatch) return;
            driveLimit = Math.min(totalDriveCount, Math.max(driveRenderedCount + DRIVE_BATCH_SIZE, driveLimit + DRIVE_BATCH_SIZE));
            loadingNextBatch = true;
            appendDriveBatch();
            source.post(() -> {
                loadingNextBatch = false;
                maybeLoadNextBatch(source, source.getScrollY());
            });
            return;
        }
        if (currentFolderId.startsWith("tg:")) {
            requestOlderCloudChannelPage(currentFolderId);
            return;
        }
        if (!currentFileCategory.isEmpty()) requestOlderCloudChannelPageForGallery();
        if (hasMoreFilesToLoad) requestMoreHistory();
    }

    private void requestMoreHistory() {
        if (loadingMoreFiles || !hasMoreFilesToLoad || session == null) return;
        loadingMoreFiles = true;
        updateHistoryLoadHint();
        session.loadMoreFiles();
    }

    private void postLoadMoreIfNearEnd() {
        if ("photos".equals(activePage) && photoRecycler != null) {
            photoRecycler.post(this::maybeLoadNextPhotoBatch);
            return;
        }
        if (storageScroll == null || !"drive".equals(activePage)) return;
        storageScroll.post(() -> maybeLoadNextBatch(storageScroll, storageScroll.getScrollY()));
    }

    private void maybeLoadNextPhotoBatch() {
        if (!"photos".equals(activePage) || photoRecycler == null || photoAdapter == null
                || loadingNextBatch || photoAdapter.getItemCount() == 0) return;
        RecyclerView.LayoutManager manager = photoRecycler.getLayoutManager();
        if (!(manager instanceof GridLayoutManager)) return;
        GridLayoutManager grid = (GridLayoutManager) manager;
        int lastVisible = grid.findLastVisibleItemPosition();
        if (lastVisible < 0 || lastVisible < photoAdapter.getItemCount() - 9) return;
        if (photoRenderedCount < totalPhotoCount) {
            loadingNextBatch = true;
            photoLimit = Math.min(totalPhotoCount, Math.max(photoRenderedCount + PHOTO_BATCH_SIZE,
                    photoLimit + PHOTO_BATCH_SIZE));
            appendPhotoBatch();
            loadingNextBatch = false;
        } else {
            boolean channelPageRequested = requestOlderCloudChannelPageForGallery();
            if (hasMoreFilesToLoad) requestMoreHistory();
            else if (!channelPageRequested) updatePhotoLoadHint();
        }
    }

    private void requestInitialCloudChannelPages(List<TdlibClient.StoredFolder> folders) {
        if (session == null || folders == null || !cloudNestFoldersDiscovered) return;
        for (TdlibClient.StoredFolder folder : folders) {
            if (folder == null || !folder.isTelegramChannel()) continue;
            long chatId = folder.telegramChatId();
            if (chatId <= 0 || !requestedCloudChannelPages.add(chatId)) continue;
            loadingCloudChannelPages.add(chatId);
            session.loadCloudNestFolderFiles(folder.id, false);
        }
    }

    private void requestOlderCloudChannelPage(String folderId) {
        if (session == null || folderId == null || !folderId.startsWith("tg:")) return;
        try {
            long chatId = Long.parseLong(folderId.substring(3));
            if (cloudChannelsWithMore.contains(chatId) && loadingCloudChannelPages.add(chatId)) {
                session.loadCloudNestFolderFiles(folderId, true);
            }
        } catch (NumberFormatException ignored) { }
    }

    private boolean requestOlderCloudChannelPageForGallery() {
        if (session == null) return false;
        boolean requested = false;
        for (Long chatId : new ArrayList<>(cloudChannelsWithMore)) {
            if (loadingCloudChannelPages.add(chatId)) {
                session.loadCloudNestFolderFiles("tg:" + chatId, true);
                requested = true;
            }
        }
        return requested;
    }

    private boolean hasMoreCloudChannelMedia() {
        return !cloudChannelsWithMore.isEmpty() || !loadingCloudChannelPages.isEmpty();
    }

    private void rememberPhotoScrollPosition() {
        if (photoRecycler == null || !(photoRecycler.getLayoutManager() instanceof GridLayoutManager)) return;
        GridLayoutManager grid = (GridLayoutManager) photoRecycler.getLayoutManager();
        int position = grid.findFirstVisibleItemPosition();
        View first = position < 0 ? null : grid.findViewByPosition(position);
        if (first == null) return;
        photoScrollPosition = position;
        photoScrollOffset = first.getTop();
    }

    private void continueCategoryHistory(boolean canLoadMore) {
        postLoadMoreIfNearEnd();
        if (!activityResumed || !"photos".equals(activePage)) return;
        if (!canLoadMore && !hasMoreCloudChannelMedia()) return;
        if (photoHistoryRequestScheduled) return;
        photoHistoryRequestScheduled = true;
        photoHistoryHandler.postDelayed(continuePhotoHistoryLoad, 450L);
    }

    private void showDeveloperSetup() {
        beginLoginPage();
        addBrand();
        addText("একবারের অ্যাপ সেটআপ", 23, TEXT, true, 0, 14);
        addText("CloudNest আলাদা native Android অ্যাপ। Telegram-এ ঢোকার আগে অ্যাপ নির্মাতার API credentials স্থানীয় build config-এ যোগ করতে হবে। সাধারণ ব্যবহারকারীকে API ID বা API Hash দিতে হবে না।", 15, MUTED, false, 0, 20);
        addCard("কী করতে হবে", "Telegram Developer credentials android/telegram.properties ফাইলে স্থানীয়ভাবে সেট করে Android Studio থেকে আবার build করুন। এই তথ্য চ্যাটে বা প্রকাশ্য repository-তে পাঠাবেন না। সেটআপ হলে অ্যাপ সরাসরি ফোন নম্বর → Telegram code → 2-Step Verification দেখাবে।");
        addText("এখনো কোনো Telegram code পাঠানো হয়নি।", 14, PRIMARY, false, 0, 8);
        finishLoginPage();
    }

    private void renderState(String state, String message) {
        authState = state;
        if ("authorizationStateReady".equals(state)) {
            renderStorageHome(message);
            return;
        }
        beginLoginPage();
        addBrand();
        addText("CloudNest আপনার Telegram account-এ আলাদা private storage channel ব্যবহার করে।", 13, MUTED, false, 0, 16);
        if ("authorizationStateWaitPhoneNumber".equals(state)) {
            addText("আপনার ফোন নম্বর", 23, TEXT, true, 0, 8);
            addText("দেশের কোডসহ নম্বর লিখুন। Telegram নিজে তার নির্ধারিত পদ্ধতিতে যাচাই কোড পাঠাবে।", 14, MUTED, false, 0, 18);
            input = addInput("+8801XXXXXXXXX", InputType.TYPE_CLASS_PHONE, EditorInfo.IME_ACTION_GO);
            addButton("চালিয়ে যান", v -> {
                String number = input.getText().toString().trim();
                if (number.length() < 8 || !number.startsWith("+")) { showError("দেশের কোডসহ নম্বর লিখুন, যেমন +880…"); return; }
                setBusy("Telegram-এ যাচাইয়ের অনুরোধ পাঠানো হচ্ছে…");
                session.setPhoneNumber(number);
            });
            addStatus(message, false);
        } else if ("authorizationStateWaitCode".equals(state)) {
            addText("যাচাই কোড লিখুন", 23, TEXT, true, 0, 8);
            addText("Telegram অ্যাপ বা Telegram যে পদ্ধতি দেখায় সেখানে আসা কোডটি এখানে লিখুন।", 14, MUTED, false, 0, 18);
            input = addInput("Telegram code", InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_GO);
            addButton("লগ ইন করুন", v -> {
                String code = input.getText().toString().trim();
                if (code.isEmpty()) { showError("যাচাই কোডটি লিখুন।"); return; }
                setBusy("কোড যাচাই হচ্ছে…");
                session.checkCode(code);
            });
            addStatus(message, false);
        } else if ("authorizationStateWaitPassword".equals(state)) {
            addText("2-Step Verification", 23, TEXT, true, 0, 8);
            addText("আপনার Telegram 2-Step Verification পাসওয়ার্ডটি অ্যাপের ভেতরে লিখুন। এটি CloudNest-এ সংরক্ষণ করা হয় না।", 14, MUTED, false, 0, 18);
            input = addInput("Telegram password", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD, EditorInfo.IME_ACTION_GO);
            addButton("যাচাই করুন", v -> {
                String password = input.getText().toString();
                if (password.isEmpty()) { showError("পাসওয়ার্ডটি লিখুন।"); return; }
                setBusy("Telegram-এ যাচাই হচ্ছে…");
                session.checkPassword(password);
            });
            addStatus(message, false);
        } else if ("authorizationStateWaitEmailAddress".equals(state)) {
            addText("Telegram email যাচাই চায়", 23, TEXT, true, 0, 8);
            addText("এই login-এর জন্য Telegram email চাইলে account-এর email ঠিকানা লিখুন।", 14, MUTED, false, 0, 18);
            input = addInput("Email address", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, EditorInfo.IME_ACTION_GO);
            addButton("চালিয়ে যান", v -> {
                String email = input.getText().toString().trim();
                if (email.isEmpty() || !email.contains("@")) { showError("সঠিক email address লিখুন।"); return; }
                setBusy("Telegram-এ email যাচাইয়ের অনুরোধ পাঠানো হচ্ছে…");
                session.setEmailAddress(email);
            });
            addStatus(message, false);
        } else if ("authorizationStateWaitEmailCode".equals(state)) {
            addText("Email code লিখুন", 23, TEXT, true, 0, 8);
            input = addInput("Email verification code", InputType.TYPE_CLASS_NUMBER, EditorInfo.IME_ACTION_GO);
            addButton("যাচাই করুন", v -> {
                String code = input.getText().toString().trim();
                if (code.isEmpty()) { showError("Email code লিখুন।"); return; }
                setBusy("Email code যাচাই হচ্ছে…");
                session.checkEmailCode(code);
            });
            addStatus(message, false);
        } else if ("authorizationStateLoggingOut".equals(state) || "authorizationStateClosing".equals(state)) {
            addText("Telegram সংযোগ বন্ধ হচ্ছে…", 19, TEXT, true, 0, 8);
            addStatus(message, false);
        } else {
            addText("Telegram-এ সংযোগ হচ্ছে", 21, TEXT, true, 0, 8);
            addText("প্রথম সংযোগে কিছুক্ষণ লাগতে পারে।", 14, MUTED, false, 0, 14);
            addStatus(message, false);
        }
        finishLoginPage();
    }

    private void renderStorageHome(String message) {
        if (!"authorizationStateReady".equals(authState)) return;
        if (message != null && !message.isEmpty()) pageMessage = message;
        renderApp();
        pageMessage = "";
    }

    private void renderApp() {
        rememberPhotoScrollPosition();
        visiblePhotoThumbnails.clear();
        photoFilesByPreviewKey.clear();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(CANVAS);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(16), dp(9), dp(14), dp(9));
        toolbar.setBackgroundColor(CANVAS);
        if ("photos".equals(activePage) && !selectedPhotoMessageIds.isEmpty()) {
            buildPhotoSelectionToolbar(toolbar);
        } else {
        LinearLayout brandGroup = new LinearLayout(this);
        brandGroup.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        brandGroup.addView(logo, new LinearLayout.LayoutParams(dp(32), dp(32)));
        TextView brand = new TextView(this);
        brand.setText("CloudNest");
        brand.setTextColor(TEXT);
        brand.setTextSize(18);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        brand.setPadding(dp(7), 0, dp(12), 0);
        brandGroup.addView(brand);
        toolbar.addView(brandGroup, new LinearLayout.LayoutParams(-2, -1));
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setTextColor(TEXT);
        search.setHintTextColor(MUTED);
        search.setHint("⌕  Search your backed up files…");
        search.setText(searchQuery);
        search.setSelection(search.length());
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setPadding(dp(12), dp(5), dp(10), dp(5));
        search.setBackground(rounded(Color.rgb(18, 36, 58), 24, DIVIDER));
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(0, dp(42), 1f);
        searchParams.rightMargin = dp(8);
        toolbar.addView(search, searchParams);
        search.setOnEditorActionListener((view, action, event) -> {
            searchQuery = view.getText().toString().trim().toLowerCase(Locale.ROOT);
            photoLimit = PHOTO_BATCH_SIZE;
            driveLimit = DRIVE_BATCH_SIZE;
            renderApp();
            return true;
        });
        TextView account = new TextView(this);
        account.setText("⋮");
        account.setTextSize(22);
        account.setTextColor(MUTED);
        account.setGravity(Gravity.CENTER);
        account.setOnClickListener(v -> new AlertDialog.Builder(this)
                .setTitle(tx("CloudNest account"))
                .setMessage(tx("নতুন folder আলাদা Telegram channel-এ থাকে; পুরোনো CloudNest ফাইল Saved Messages-এও থাকতে পারে। এই অ্যাপ আলাদা web service বা নিজস্ব cloud server ব্যবহার করে না।"))
                .setPositiveButton(tx("ঠিক আছে"), null).show());
        toolbar.addView(account, new LinearLayout.LayoutParams(dp(34), dp(40)));
        }
        root.addView(toolbar);

        View line = new View(this);
        line.setBackgroundColor(DIVIDER);
        root.addView(line, new LinearLayout.LayoutParams(-1, dp(1)));

        transferStatusView = new TextView(this);
        transferStatusView.setTextColor(TEXT);
        transferStatusView.setTextSize(12);
        transferStatusView.setMaxLines(2);
        transferStatusView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        transferStatusView.setGravity(Gravity.CENTER_VERTICAL);
        transferStatusView.setPadding(dp(12), dp(7), dp(12), dp(7));
        transferStatusView.setBackground(rounded(SURFACE, 12, DIVIDER));
        transferStatusView.setText(transferStatusText);
        transferStatusView.setVisibility(transferStatusText.isEmpty() ? View.GONE : View.VISIBLE);
        LinearLayout.LayoutParams transferParams = new LinearLayout.LayoutParams(-1, dp(44));
        transferParams.setMargins(dp(12), dp(7), dp(12), dp(1));
        root.addView(transferStatusView, transferParams);

        FrameLayout contentFrame = new FrameLayout(this);
        SwipeRefreshLayout swipe = new SwipeRefreshLayout(this);
        storageSwipe = swipe;
        swipe.setColorSchemeColors(PRIMARY);
        swipe.setDistanceToTriggerSync(dp(72));
        swipe.setProgressViewEndTarget(false, dp(64));
        swipe.setOnRefreshListener(this::refreshFileList);
        if ("photos".equals(activePage)) {
            storageScroll = null;
            photoRecycler = new RecyclerView(this);
            photoRecycler.setClipToPadding(false);
            photoRecycler.setPadding(dp(10), dp(10), dp(10), dp(82));
            photoRecycler.setItemViewCacheSize(12);
            GridLayoutManager grid = new GridLayoutManager(this, 3);
            grid.setInitialPrefetchItemCount(12);
            grid.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
                @Override public int getSpanSize(int position) {
                    return photoAdapter != null && photoAdapter.getItemViewType(position) == PhotoGridItem.TYPE_PHOTO ? 1 : 3;
                }
            });
            photoRecycler.setLayoutManager(grid);
            photoAdapter = new PhotoGridAdapter();
            photoRecycler.setAdapter(photoAdapter);
            RecyclerView.ItemAnimator animator = photoRecycler.getItemAnimator();
            if (animator instanceof SimpleItemAnimator) ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
            photoRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
                @Override public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                    rememberPhotoScrollPosition();
                    maybeLoadVisiblePreviews();
                    if (dy > 0) maybeLoadNextPhotoBatch();
                }
            });
            swipe.addView(photoRecycler, new SwipeRefreshLayout.LayoutParams(-1, -1));
        } else {
            photoRecycler = null;
            photoAdapter = null;
            ScrollView scroll = new ScrollView(this);
            storageScroll = scroll;
            scroll.setFillViewport(true);
            scroll.setOnScrollChangeListener((View view, int x, int y, int oldX, int oldY) -> {
                if (y >= oldY) maybeLoadNextBatch(scroll, y);
            });
            page = new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            boolean settingsSubpage = "activity".equals(activePage) && !settingsSection.isEmpty();
            page.setPadding(dp(16), dp(16), dp(16), dp(settingsSubpage ? 16 : 90));
            scroll.addView(page);
            swipe.addView(scroll, new SwipeRefreshLayout.LayoutParams(-1, -1));
        }
        contentFrame.addView(swipe, new FrameLayout.LayoutParams(-1, -1));
        root.addView(contentFrame, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout bottom = new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER);
        bottom.setBackground(rounded(SURFACE, 20, DIVIDER));
        bottom.setPadding(dp(6), dp(4), dp(6), dp(4));
        if (!("activity".equals(activePage) && !settingsSection.isEmpty())) {
            LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(-1, dp(70));
            bottomParams.setMargins(dp(9), dp(4), dp(9), dp(6));
            addBottomItem(bottom, "Photos", "photos");
            addBottomItem(bottom, "Files", "drive");
            addBottomItem(bottom, "Backup", "backup");
            addBottomItem(bottom, "Settings", "activity");
            root.addView(bottom, bottomParams);
        }
        appRoot = root;
        setContentView(root);

        if ("photos".equals(activePage)) renderPhotos();
        else if ("drive".equals(activePage)) renderDrive();
        else if ("backup".equals(activePage)) renderBackup();
        else if ("activity".equals(activePage)) renderActivity();

        if ("photos".equals(activePage) && !selectedPhotoMessageIds.isEmpty()) {
            buildFloatingPhotoActions(contentFrame);
        }

        if (!"activity".equals(activePage) && !("drive".equals(activePage) && currentFolderId.isEmpty())) {
            TextView fab = new TextView(this);
            fab.setText("+");
            fab.setTextSize(31);
            fab.setTextColor(Color.WHITE);
            fab.setGravity(Gravity.CENTER);
            fab.setElevation(dp(5));
            fab.setBackground(rounded(PRIMARY, 30, PRIMARY));
            fab.setOnClickListener(v -> showCreateMenu(fab));
            FrameLayout.LayoutParams fabParams = new FrameLayout.LayoutParams(dp(58), dp(58), Gravity.BOTTOM | Gravity.RIGHT);
            fabParams.setMargins(0, 0, dp(22), dp(18));
            contentFrame.addView(fab, fabParams);
        }
        applyLanguage(root);
    }

    private void buildPhotoSelectionToolbar(LinearLayout toolbar) {
        TextView close = new TextView(this);
        close.setText("×");
        close.setTextSize(30);
        close.setTextColor(TEXT);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription("নির্বাচন বন্ধ করুন");
        close.setOnClickListener(v -> {
            selectedPhotoMessageIds.clear();
            updateAllPhotoViewerControls();
            renderAppKeepingScroll();
        });
        toolbar.addView(close, new LinearLayout.LayoutParams(dp(42), dp(46)));

        TextView count = new TextView(this);
        count.setText(tx(selectedPhotoMessageIds.size() + "টি নির্বাচিত"));
        count.setTextSize(15);
        count.setTextColor(TEXT);
        count.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        toolbar.addView(count, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView selectAll = new TextView(this);
        selectAll.setText(selectedPhotoMessageIds.size() == photoFeed.size() ? "☑" : "☐");
        selectAll.setTextSize(24);
        selectAll.setTextColor(PRIMARY);
        selectAll.setGravity(Gravity.CENTER);
        selectAll.setContentDescription("লোড হওয়া সব ছবি নির্বাচন করুন");
        selectAll.setOnClickListener(v -> {
            if (!photoFeed.isEmpty() && selectedPhotoMessageIds.size() == photoFeed.size()) selectedPhotoMessageIds.clear();
            else {
                selectedPhotoMessageIds.clear();
                for (TdlibClient.StoredFile file : photoFeed) selectedPhotoMessageIds.add(photoMessageKey(file));
            }
            updateAllPhotoViewerControls();
            renderAppKeepingScroll();
        });
        toolbar.addView(selectAll, new LinearLayout.LayoutParams(dp(42), dp(46)));

    }

    private void buildFloatingPhotoActions(FrameLayout contentFrame) {
        if (activeBulkDownload != null || activeBulkShare != null) return;
        if (selectedPhotoFiles().isEmpty()) return;
        LinearLayout rail = new LinearLayout(this);
        rail.setOrientation(LinearLayout.VERTICAL);
        rail.setGravity(Gravity.CENTER);
        rail.setPadding(dp(6), dp(7), dp(6), dp(7));
        rail.setBackground(rounded(Color.argb(238, 9, 19, 33), 22, Color.rgb(62, 88, 119)));
        rail.setElevation(dp(11));
        addFloatingPhotoAction(rail, 1, "Download", Color.rgb(34, 132, 235));
        addFloatingPhotoAction(rail, 2, "Share", Color.rgb(34, 161, 190));
        addFloatingPhotoAction(rail, 4, "Forward", Color.rgb(31, 177, 125));
        addFloatingPhotoAction(rail, 3, "Delete", Color.rgb(226, 72, 91));
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        params.rightMargin = dp(10);
        contentFrame.addView(rail, params);
    }

    private void addFloatingPhotoAction(LinearLayout rail, int action, String label, int color) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(2), dp(3), dp(2), dp(3));
        item.setBackground(rounded(Color.argb(46, 255, 255, 255), 13, Color.TRANSPARENT));
        item.setContentDescription(tx(label));
        FrameLayout iconHolder = new FrameLayout(this);
        iconHolder.setBackground(rounded(color, 22, Color.argb(150, 255, 255, 255)));
        PhotoActionIcon icon = new PhotoActionIcon(this, action);
        iconHolder.addView(icon, new FrameLayout.LayoutParams(dp(29), dp(29), Gravity.CENTER));
        item.addView(iconHolder, new LinearLayout.LayoutParams(dp(38), dp(38)));
        TextView title = new TextView(this);
        title.setText(tx(label));
        title.setTextColor(Color.WHITE);
        title.setTextSize(10);
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        item.addView(title, new LinearLayout.LayoutParams(-1, dp(19)));
        LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(dp(68), dp(62));
        if (rail.getChildCount() > 0) itemParams.topMargin = dp(3);
        rail.addView(item, itemParams);
        item.setOnClickListener(v -> performSelectedPhotoAction(action));
    }

    private void performSelectedPhotoAction(int action) {
        if (activeBulkDownload != null || activeBulkShare != null) {
            Toast.makeText(this, tx("আগের ফাইলের কাজ শেষ হলে আবার চেষ্টা করুন।"), Toast.LENGTH_SHORT).show();
            return;
        }
        List<TdlibClient.StoredFile> files = selectedPhotoFiles();
        if (files.isEmpty()) {
            selectedPhotoMessageIds.clear();
            updateAllPhotoViewerControls();
            renderAppKeepingScroll();
            return;
        }
        if (action == 1) beginBulkDownload(files);
        else if (action == 2) beginBulkShare(files);
        else if (action == 3) confirmDeleteSelected(files);
        else if (action == 4) showForwardRecipients(files);
    }

    private static final class PhotoActionIcon extends View {
        private final int action;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        PhotoActionIcon(Context context, int action) {
            super(context);
            this.action = action;
            paint.setColor(Color.WHITE);
            paint.setStrokeWidth(2.2f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setStyle(Paint.Style.STROKE);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float scale = Math.min(getWidth(), getHeight()) / 32f;
            canvas.save();
            canvas.translate((getWidth() - 32f * scale) / 2f, (getHeight() - 32f * scale) / 2f);
            canvas.scale(scale, scale);
            if (action == 1) {
                canvas.drawLine(16, 4, 16, 21, paint);
                canvas.drawLine(10, 15, 16, 21, paint);
                canvas.drawLine(22, 15, 16, 21, paint);
                canvas.drawLine(6, 23, 6, 28, paint);
                canvas.drawLine(6, 28, 26, 28, paint);
                canvas.drawLine(26, 28, 26, 23, paint);
            } else if (action == 2) {
                canvas.drawLine(11, 16, 22, 9, paint);
                canvas.drawLine(11, 16, 22, 23, paint);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(8, 16, 3.2f, paint);
                canvas.drawCircle(24, 7, 3.2f, paint);
                canvas.drawCircle(24, 25, 3.2f, paint);
                paint.setStyle(Paint.Style.STROKE);
            } else if (action == 3) {
                canvas.drawRoundRect(new RectF(8, 10, 24, 28), 2, 2, paint);
                canvas.drawLine(6, 7, 26, 7, paint);
                canvas.drawLine(12, 4, 20, 4, paint);
                canvas.drawLine(13, 14, 13, 24, paint);
                canvas.drawLine(19, 14, 19, 24, paint);
            } else {
                Path forward = new Path();
                forward.moveTo(5, 25); forward.lineTo(5, 19); forward.quadTo(5, 15, 10, 15);
                forward.lineTo(23, 15); forward.lineTo(18, 10); forward.moveTo(23, 15); forward.lineTo(18, 20);
                canvas.drawPath(forward, paint);
            }
            canvas.restore();
        }
    }

    private void renderAppKeepingScroll() {
        int scrollY = storageScroll == null ? 0 : storageScroll.getScrollY();
        renderApp();
        if (scrollY > 0 && storageScroll != null) storageScroll.post(() -> storageScroll.scrollTo(0, scrollY));
    }

    private List<TdlibClient.StoredFile> selectedPhotoFiles() {
        ArrayList<TdlibClient.StoredFile> selected = new ArrayList<>();
        LinkedHashSet<String> added = new LinkedHashSet<>();
        for (TdlibClient.StoredFile file : photoFeed) {
            String key = photoMessageKey(file);
            if (selectedPhotoMessageIds.contains(key) && added.add(key)) selected.add(file);
        }
        for (PhotoViewerState viewer : openPhotoViewers.values()) {
            TdlibClient.StoredFile file = viewer.file;
            String key = photoMessageKey(file);
            if (selectedPhotoMessageIds.contains(key) && added.add(key)) selected.add(file);
        }
        return selected;
    }

    private String photoMessageKey(TdlibClient.StoredFile file) {
        return file.chatId + ":" + file.messageId;
    }

    private void togglePhotoSelection(TdlibClient.StoredFile file) {
        String key = photoMessageKey(file);
        if (selectedPhotoMessageIds.contains(key)) selectedPhotoMessageIds.remove(key);
        else selectedPhotoMessageIds.add(key);
        updateAllPhotoViewerControls();
        renderAppKeepingScroll();
    }

    private void renderPhotos() {
        photoGridReady = false;
        photoFeed = buildPhotoFeed();
        totalPhotoCount = photoFeed.size();
        photoLimit = Math.max(PHOTO_BATCH_SIZE, Math.min(photoLimit, Math.max(PHOTO_BATCH_SIZE, totalPhotoCount)));
        photoGridReady = true;
        if (photoAdapter != null) photoAdapter.setItems(buildPhotoGridItems());
        if (photoRecycler != null) photoRecycler.post(() -> {
            if (photoScrollPosition > 0 && photoAdapter != null && photoScrollPosition < photoAdapter.getItemCount()) {
                ((GridLayoutManager) photoRecycler.getLayoutManager())
                        .scrollToPositionWithOffset(photoScrollPosition, photoScrollOffset);
            }
            maybeLoadVisiblePreviews();
            maybeLoadNextPhotoBatch();
        });
        queueAvailablePhotoPreviews();
        postLoadMoreIfNearEnd();
    }

    private List<PhotoGridItem> buildPhotoGridItems() {
        ArrayList<PhotoGridItem> items = new ArrayList<>();
        items.add(PhotoGridItem.intro("Photos & Videos", "Telegram-এর CloudNest backup folders-এ রাখা ছবি ও ভিডিও।"));
        if (!pageMessage.isEmpty()) items.add(PhotoGridItem.banner(pageMessage));
        if (photoFeed.isEmpty()) {
            items.add(PhotoGridItem.empty("এখানে এখনো কোনো ছবি বা ভিডিও নেই", "ফাইল আপলোড করুন অথবা Backup-এ ফোল্ডার বেছে নিন।"));
            if (hasMoreFilesToLoad || loadingMoreFiles || hasMoreCloudChannelMedia()) items.add(PhotoGridItem.footer(photoLoadHintText()));
            photoRenderedCount = 0;
            return items;
        }
        items.add(PhotoGridItem.count("এ পর্যন্ত " + totalPhotoCount + "টি ছবি/ভিডিও"));
        int end = Math.min(photoLimit, totalPhotoCount);
        SimpleDateFormat date = new SimpleDateFormat("MMM d, yyyy", UiLanguage.locale(this));
        String lastLabel = "";
        for (int i = 0; i < end; i++) {
            TdlibClient.StoredFile file = photoFeed.get(i);
            String label = date.format(new Date(file.createdAt * 1000L));
            if (!label.equals(lastLabel)) {
                items.add(PhotoGridItem.date(label));
                lastLabel = label;
            }
            items.add(PhotoGridItem.photo(file));
        }
        photoRenderedCount = end;
        if (end < totalPhotoCount || hasMoreFilesToLoad || loadingMoreFiles || hasMoreCloudChannelMedia()) {
            items.add(PhotoGridItem.footer(photoLoadHintText()));
        }
        return items;
    }

    private String photoLoadHintText() {
        if (loadingMoreFiles || !loadingCloudChannelPages.isEmpty()) return "Telegram থেকে সব ছবি/ভিডিও ধাপে ধাপে লোড হচ্ছে…";
        if (photoRenderedCount < totalPhotoCount) return "নিচে স্ক্রল করলে আরও ছবি আসবে";
        return hasMoreFilesToLoad || !cloudChannelsWithMore.isEmpty() || !cloudNestFoldersDiscovered
                ? "Telegram থেকে সব ছবি/ভিডিও খোঁজা হচ্ছে…" : "সব উপলভ্য ছবি/ভিডিও লোড হয়েছে";
    }

    private List<TdlibClient.StoredFile> buildPhotoFeed() {
        ArrayList<TdlibClient.StoredFile> result = new ArrayList<>();
        for (TdlibClient.StoredFile file : remoteFiles) {
            // TelegramSession already restricts remoteFiles to Saved Messages and recognized [TGDrive]
            // storage channels. Legacy and website uploads may not contain CloudNest's caption marker.
            if (isPhotoOrVideo(file) && matchesSearch(file)) result.add(file);
        }
        Collections.sort(result, (a, b) -> {
            int byDate = Long.compare(b.createdAt, a.createdAt);
            if (byDate != 0) return byDate;
            int byChat = Long.compare(a.chatId, b.chatId);
            return byChat != 0 ? byChat : Long.compare(b.messageId, a.messageId);
        });
        return result;
    }

    private boolean updatePhotoFeedIncrementally() {
        List<TdlibClient.StoredFile> updated = buildPhotoFeed();
        if (updated.size() < photoFeed.size()) return false;
        for (int i = 0; i < photoFeed.size(); i++) {
            if (updated.get(i).chatId != photoFeed.get(i).chatId || updated.get(i).messageId != photoFeed.get(i).messageId) return false;
        }
        int added = updated.size() - photoFeed.size();
        photoFeed = updated;
        totalPhotoCount = updated.size();
        queueAvailablePhotoPreviews();
        if (added > 0) {
            photoLimit = Math.max(photoLimit, photoRenderedCount + added);
            appendPhotoBatch();
        } else updatePhotoLoadHint();
        return true;
    }

    private boolean shouldFetchLegacyPreview(TdlibClient.StoredFile file) {
        return resolvedMimeType(file).startsWith("image/")
                && file.size > 0 && file.size <= 4L * 1024 * 1024
                && AutoBackupScheduler.isWifiConnected(this)
                && !requestedLegacyPreviews.contains(file.fileId);
    }

    private String previewKeyFor(TdlibClient.StoredFile file) {
        int previewFileId = file.thumbnailFileId > 0 ? file.thumbnailFileId : file.fileId;
        return file.chatId + "_" + file.messageId + "_" + previewFileId;
    }

    private File previewCacheFile(String key) {
        File directory = new File(getNoBackupFilesDir(), "cloudnest_photo_previews");
        if (!directory.exists()) directory.mkdirs();
        return new File(directory, key + ".jpg");
    }

    private File legacyPreviewCacheFile(String key) {
        return new File(new File(getCacheDir(), "cloudnest_photo_previews"), key + ".jpg");
    }

    private File findCachedPreviewFile(String key) {
        File durable = previewCacheFile(key);
        if (durable.isFile() && durable.length() > 0) return durable;
        File legacy = legacyPreviewCacheFile(key);
        return legacy.isFile() && legacy.length() > 0 ? legacy : durable;
    }

    private void loadCachedPreview(String key) {
        if (!cachedPreviewLoads.add(key)) return;
        thumbnailDecoder.execute(() -> {
            try {
                File cached = findCachedPreviewFile(key);
                Bitmap bitmap = decodePreview(cached.getAbsolutePath());
                if (bitmap != null) {
                    cached.setLastModified(System.currentTimeMillis());
                    if (!cached.equals(previewCacheFile(key))) persistPreviewBitmap(key, bitmap);
                    runOnUiThread(() -> {
                        thumbnails.put(key, bitmap);
                        showPhotoPreview(key, bitmap);
                    });
                } else {
                    cached.delete();
                    runOnUiThread(() -> retryPhotoPreview(key));
                }
            } finally { cachedPreviewLoads.remove(key); }
        });
    }

    private void retryPhotoPreview(String key) {
        TdlibClient.StoredFile file = photoFilesByPreviewKey.get(key);
        if (file == null) return;
        if (file.thumbnailFileId > 0) session.downloadThumbnail(file.thumbnailFileId);
        else if (shouldFetchLegacyPreview(file) && legacyPreviewInFlight.add(file.fileId)) {
            requestedLegacyPreviews.add(file.fileId);
            session.downloadFileForPreview(file.fileId);
        }
    }

    private void requestLegacyPreviewForThumbnail(int thumbnailFileId) {
        if (session == null || thumbnailFileId <= 0 || legacyPreviewInFlight.size() >= 3) return;
        for (TdlibClient.StoredFile file : photoFeed) {
            if (file.thumbnailFileId != thumbnailFileId || !shouldFetchLegacyPreview(file)) continue;
            if (legacyPreviewInFlight.size() >= 3) return;
            if (requestedLegacyPreviews.add(file.fileId) && legacyPreviewInFlight.add(file.fileId)) {
                session.downloadFileForPreview(file.fileId);
            }
        }
    }

    private void persistPreviewBitmap(String key, Bitmap bitmap) {
        File target = previewCacheFile(key);
        File temporary = new File(target.getParentFile(), key + ".tmp");
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            if (bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output)) {
                if (target.exists()) target.delete();
                if (temporary.renameTo(target) && previewCacheWrites.incrementAndGet() >= 24) {
                    previewCacheWrites.set(0);
                    scheduleMediaCachePrune(null);
                }
            } else temporary.delete();
        } catch (Exception ignored) { temporary.delete(); }
    }

    private void showPhotoPreview(String key, Bitmap bitmap) {
        ImageView preview = visiblePhotoThumbnails.get(key);
        if (preview == null) return;
        preview.setImageBitmap(bitmap);
        preview.setVisibility(View.VISIBLE);
    }

    private void showPhotoPreviewsForFileId(int fileId, Bitmap bitmap, boolean thumbnailFile) {
        for (TdlibClient.StoredFile file : remoteFiles) {
            boolean matches = thumbnailFile ? file.thumbnailFileId == fileId : file.fileId == fileId;
            if (matches) cachePreviewForFile(file, bitmap);
        }
        showPhotoViewerPreview(fileId, bitmap);
    }

    private void queueAvailablePhotoPreviews() {
        if (!"photos".equals(activePage) || session == null) return;
        ArrayList<TdlibClient.StoredFile> snapshot = new ArrayList<>(photoFeed);
        TelegramSession currentSession = session;
        try {
            thumbnailPrefetcher.execute(() -> {
                for (TdlibClient.StoredFile file : snapshot) {
                    if (file.thumbnailFileId <= 0 || thumbnails.get(previewKeyFor(file)) != null
                            || !prefetchedThumbnailFileIds.add(file.thumbnailFileId)) continue;
                    File cached = findCachedPreviewFile(previewKeyFor(file));
                    if (cached.isFile() && cached.length() > 0) continue;
                    currentSession.downloadThumbnail(file.thumbnailFileId);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) { }
    }

    private void appendPhotoBatch() {
        if (photoAdapter == null) return;
        photoAdapter.setItems(buildPhotoGridItems());
        if (photoRecycler != null) photoRecycler.post(this::maybeLoadVisiblePreviews);
    }

    private void updatePhotoLoadHint() {
        if (photoAdapter != null) photoAdapter.setItems(buildPhotoGridItems());
    }

    private static final class PhotoGridItem {
        static final int TYPE_INTRO = 0, TYPE_BANNER = 1, TYPE_EMPTY = 2, TYPE_COUNT = 3,
                TYPE_DATE = 4, TYPE_PHOTO = 5, TYPE_FOOTER = 6;
        final int type;
        final String text;
        final String detail;
        final TdlibClient.StoredFile file;
        private PhotoGridItem(int type, String text, String detail, TdlibClient.StoredFile file) {
            this.type = type; this.text = text == null ? "" : text;
            this.detail = detail == null ? "" : detail; this.file = file;
        }
        static PhotoGridItem intro(String title, String detail) { return new PhotoGridItem(TYPE_INTRO, title, detail, null); }
        static PhotoGridItem banner(String text) { return new PhotoGridItem(TYPE_BANNER, text, "", null); }
        static PhotoGridItem empty(String title, String detail) { return new PhotoGridItem(TYPE_EMPTY, title, detail, null); }
        static PhotoGridItem count(String text) { return new PhotoGridItem(TYPE_COUNT, text, "", null); }
        static PhotoGridItem date(String text) { return new PhotoGridItem(TYPE_DATE, text, "", null); }
        static PhotoGridItem photo(TdlibClient.StoredFile file) { return new PhotoGridItem(TYPE_PHOTO, "", "", file); }
        static PhotoGridItem footer(String text) { return new PhotoGridItem(TYPE_FOOTER, text, "", null); }
    }

    private static final class PhotoGridHolder extends RecyclerView.ViewHolder {
        final FrameLayout tile;
        final TextView label;
        final TextView detail;
        final ImageView image;
        final TextView glyph;
        final View selectionTint;
        final TextView check;
        final TextView more;
        final TextView play;
        String previewKey;
        PhotoGridHolder(View itemView, FrameLayout tile, TextView label, TextView detail,
                        ImageView image, TextView glyph, View selectionTint,
                        TextView check, TextView more, TextView play) {
            super(itemView);
            this.tile = tile; this.label = label; this.detail = detail; this.image = image;
            this.glyph = glyph; this.selectionTint = selectionTint; this.check = check;
            this.more = more; this.play = play;
        }
    }

    private final class PhotoGridAdapter extends RecyclerView.Adapter<PhotoGridHolder> {
        private List<PhotoGridItem> items = new ArrayList<>();
        PhotoGridAdapter() { }
        @Override public int getItemViewType(int position) { return items.get(position).type; }
        @Override public int getItemCount() { return items.size(); }
        void setItems(List<PhotoGridItem> updated) {
            List<PhotoGridItem> next = new ArrayList<>(updated);
            List<PhotoGridItem> previous = items;
            DiffUtil.DiffResult diff = DiffUtil.calculateDiff(new DiffUtil.Callback() {
                @Override public int getOldListSize() { return previous.size(); }
                @Override public int getNewListSize() { return next.size(); }
                @Override public boolean areItemsTheSame(int oldPosition, int newPosition) {
                    PhotoGridItem oldItem = previous.get(oldPosition), newItem = next.get(newPosition);
                    if (oldItem.type != newItem.type) return false;
                    if (oldItem.file != null || newItem.file != null)
                        return oldItem.file != null && newItem.file != null
                                && oldItem.file.chatId == newItem.file.chatId
                                && oldItem.file.messageId == newItem.file.messageId;
                    return oldItem.type == PhotoGridItem.TYPE_DATE
                            ? oldItem.text.equals(newItem.text)
                            : oldPosition == newPosition;
                }
                @Override public boolean areContentsTheSame(int oldPosition, int newPosition) {
                    PhotoGridItem oldItem = previous.get(oldPosition), newItem = next.get(newPosition);
                    if (oldItem.file != null && newItem.file != null)
                        return selectedPhotoMessageIds.contains(photoMessageKey(oldItem.file))
                                == selectedPhotoMessageIds.contains(photoMessageKey(newItem.file))
                                && oldItem.file.name.equals(newItem.file.name)
                                && oldItem.file.size == newItem.file.size
                                && oldItem.file.fileId == newItem.file.fileId
                                && oldItem.file.thumbnailFileId == newItem.file.thumbnailFileId;
                    return oldItem.text.equals(newItem.text) && oldItem.detail.equals(newItem.detail);
                }
            }, true);
            items = next;
            diff.dispatchUpdatesTo(this);
        }
        @Override public PhotoGridHolder onCreateViewHolder(ViewGroup parent, int type) {
            if (type != PhotoGridItem.TYPE_PHOTO) {
                LinearLayout row = new LinearLayout(MainActivity.this);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(2), dp(2), dp(2), dp(2));
                TextView title = new TextView(MainActivity.this);
                TextView subtitle = new TextView(MainActivity.this);
                row.addView(title); row.addView(subtitle);
                return new PhotoGridHolder(row, null, title, subtitle, null, null, null, null, null, null);
            }
            FrameLayout tile = new FrameLayout(MainActivity.this);
            RecyclerView.LayoutParams tileParams = new RecyclerView.LayoutParams(-1, dp(112));
            tileParams.setMargins(dp(2), dp(2), dp(2), dp(2));
            tile.setLayoutParams(tileParams);
            tile.setClipToOutline(true);
            ImageView image = new ImageView(MainActivity.this);
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setVisibility(View.GONE);
            tile.addView(image, new FrameLayout.LayoutParams(-1, -1));
            TextView glyph = new TextView(MainActivity.this);
            glyph.setTextColor(PRIMARY); glyph.setTextSize(15); glyph.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            glyph.setGravity(Gravity.CENTER);
            tile.addView(glyph, new FrameLayout.LayoutParams(-1, -1));
            View tint = new View(MainActivity.this); tint.setVisibility(View.GONE);
            tile.addView(tint, new FrameLayout.LayoutParams(-1, -1));
            TextView check = new TextView(MainActivity.this); check.setText("✓");
            check.setTextColor(Color.WHITE); check.setTextSize(16); check.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            check.setGravity(Gravity.CENTER); check.setBackground(rounded(Color.rgb(69, 183, 106), 16, Color.WHITE));
            FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.RIGHT | Gravity.TOP);
            checkParams.setMargins(0, dp(4), dp(4), 0); check.setVisibility(View.GONE); tile.addView(check, checkParams);
            TextView more = new TextView(MainActivity.this); more.setText("⋮"); more.setTextColor(Color.WHITE);
            more.setTextSize(18); more.setGravity(Gravity.CENTER);
            more.setBackground(rounded(Color.argb(190, 19, 43, 65), 14, Color.TRANSPARENT));
            FrameLayout.LayoutParams moreParams = new FrameLayout.LayoutParams(dp(28), dp(28), Gravity.RIGHT | Gravity.TOP);
            moreParams.setMargins(0, dp(3), dp(3), 0); tile.addView(more, moreParams);
            TextView play = new TextView(MainActivity.this); play.setText("▶"); play.setTextColor(Color.WHITE);
            play.setTextSize(18); play.setTypeface(Typeface.DEFAULT, Typeface.BOLD); play.setGravity(Gravity.CENTER);
            play.setBackground(rounded(Color.argb(205, 5, 15, 28), 24, Color.argb(210, 235, 245, 255)));
            play.setElevation(dp(2)); play.setClickable(false); play.setFocusable(false);
            FrameLayout.LayoutParams playParams = new FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER);
            tile.addView(play, playParams);
            return new PhotoGridHolder(tile, tile, null, null, image, glyph, tint, check, more, play);
        }
        @Override public void onBindViewHolder(PhotoGridHolder holder, int position) {
            PhotoGridItem item = items.get(position);
            if (item.type != PhotoGridItem.TYPE_PHOTO) {
                LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(-1, -2);
                holder.label.setTextSize(item.type == PhotoGridItem.TYPE_INTRO ? 21 : item.type == PhotoGridItem.TYPE_DATE ? 14 : 12);
                holder.label.setTextColor(item.type == PhotoGridItem.TYPE_BANNER ? RED
                        : item.type == PhotoGridItem.TYPE_FOOTER || item.type == PhotoGridItem.TYPE_COUNT ? MUTED : TEXT);
                holder.label.setTypeface(Typeface.DEFAULT, item.type == PhotoGridItem.TYPE_INTRO || item.type == PhotoGridItem.TYPE_DATE ? Typeface.BOLD : Typeface.NORMAL);
                holder.label.setText(tx(item.text));
                holder.detail.setText(tx(item.detail));
                holder.detail.setTextSize(13); holder.detail.setTextColor(MUTED);
                holder.detail.setVisibility(item.detail.isEmpty() ? View.GONE : View.VISIBLE);
                if (item.type == PhotoGridItem.TYPE_INTRO) { holder.label.setPadding(0, dp(4), 0, dp(3)); holder.detail.setPadding(0, 0, 0, dp(8)); }
                else if (item.type == PhotoGridItem.TYPE_DATE) { holder.label.setPadding(0, dp(8), 0, dp(4)); holder.detail.setPadding(0, 0, 0, 0); }
                else { holder.label.setPadding(dp(4), dp(item.type == PhotoGridItem.TYPE_BANNER ? 6 : 4), dp(4), dp(5)); holder.detail.setPadding(0, 0, 0, 0); }
                if (item.type == PhotoGridItem.TYPE_EMPTY) holder.itemView.setBackground(rounded(SURFACE, 12, DIVIDER));
                else holder.itemView.setBackgroundColor(Color.TRANSPARENT);
                return;
            }
            unbindPhotoHolder(holder);
            TdlibClient.StoredFile file = item.file;
            boolean selected = selectedPhotoMessageIds.contains(photoMessageKey(file));
            boolean video = resolvedMimeType(file).startsWith("video/");
            String key = previewKeyFor(file);
            holder.previewKey = key;
            holder.tile.setBackground(rounded(Color.rgb(17, 39, 62), 10, selected ? PRIMARY : Color.rgb(60, 92, 126)));
            holder.glyph.setText(video ? "▶" : "IMG");
            holder.glyph.setTextSize(video ? 25 : 14);
            holder.image.setImageDrawable(null); holder.image.setVisibility(View.GONE);
            Bitmap bitmap = thumbnails.get(key);
            if (bitmap != null) { holder.image.setImageBitmap(bitmap); holder.image.setVisibility(View.VISIBLE); }
            holder.selectionTint.setVisibility(selected ? View.VISIBLE : View.GONE);
            holder.selectionTint.setBackgroundColor(Color.argb(54, Color.red(PRIMARY), Color.green(PRIMARY), Color.blue(PRIMARY)));
            holder.check.setVisibility(selected ? View.VISIBLE : View.GONE);
            holder.more.setVisibility(selected ? View.GONE : View.VISIBLE);
            holder.play.setVisibility(video ? View.VISIBLE : View.GONE);
            visiblePhotoThumbnails.put(key, holder.image);
            photoFilesByPreviewKey.put(key, file);
            holder.more.setOnClickListener(v -> showFileMenu(holder.more, file));
            holder.tile.setOnClickListener(v -> {
                if (!selectedPhotoMessageIds.isEmpty()) togglePhotoSelection(file); else openFile(file);
            });
            holder.tile.setOnLongClickListener(v -> { togglePhotoSelection(file); return true; });
            File cached = findCachedPreviewFile(key);
            if (bitmap == null && cached.isFile() && cached.length() > 0) loadCachedPreview(key);
        }
        private void unbindPhotoHolder(PhotoGridHolder holder) {
            String key = holder.previewKey;
            if (key == null) return;
            if (visiblePhotoThumbnails.get(key) == holder.image) visiblePhotoThumbnails.remove(key);
            photoFilesByPreviewKey.remove(key);
            holder.previewKey = null;
        }
        @Override public void onViewRecycled(PhotoGridHolder holder) {
            unbindPhotoHolder(holder);
            if (holder.image != null) { holder.image.setImageDrawable(null); holder.image.setVisibility(View.GONE); }
            super.onViewRecycled(holder);
        }
    }

    private void maybeLoadVisiblePreviews() {
        if (!"photos".equals(activePage) || session == null || photoRecycler == null) return;
        int started = 0;
        for (Map.Entry<String, ImageView> entry : visiblePhotoThumbnails.entrySet()) {
            if (started >= 4) break;
            String key = entry.getKey();
            ImageView preview = entry.getValue();
            TdlibClient.StoredFile file = photoFilesByPreviewKey.get(key);
            if (file == null || thumbnails.get(key) != null) continue;
            android.graphics.Rect visible = new android.graphics.Rect();
            if (!preview.isAttachedToWindow() || !preview.getGlobalVisibleRect(visible)) continue;
            File cached = findCachedPreviewFile(key);
            if (cached.isFile() && cached.length() > 0) {
                loadCachedPreview(key);
                continue;
            }
            if (file.thumbnailFileId > 0) {
                session.downloadThumbnail(file.thumbnailFileId);
                started++;
            } else if (AutoBackupScheduler.isWifiConnected(this) && shouldFetchLegacyPreview(file)
                    && legacyPreviewInFlight.size() < 3 && requestedLegacyPreviews.add(file.fileId)
                    && legacyPreviewInFlight.add(file.fileId)) {
                session.downloadFileForPreview(file.fileId);
                started++;
            }
        }
    }

    private Bitmap decodePreview(String path) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 360 && sample < 64) sample *= 2;
        while (sample <= 64) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            try {
                Bitmap bitmap = BitmapFactory.decodeFile(path, options);
                if (bitmap != null) return bitmap;
            } catch (OutOfMemoryError ignored) {
                // Retry at a smaller memory footprint; a thumbnail decode must not crash the app.
            }
            if (sample == 64) break;
            sample *= 2;
        }
        return null;
    }

    private void cachePreviewForFile(TdlibClient.StoredFile file, Bitmap bitmap) {
        String key = previewKeyFor(file);
        runOnUiThread(() -> {
            thumbnails.put(key, bitmap);
            showPhotoPreview(key, bitmap);
        });
        thumbnailDecoder.execute(() -> persistPreviewBitmap(key, bitmap));
    }

    private void scheduleMediaCachePrune(File preserveOpenFile) {
        if (!mediaCachePruneQueued.compareAndSet(false, true)) return;
        try {
            mediaCacheMaintenance.execute(() -> {
                try {
                    File previewDirectory = new File(getNoBackupFilesDir(), "cloudnest_photo_previews");
                    File openDirectory = new File(getCacheDir(), "cloudnest_open");
                    MediaDiskCache.prune(previewDirectory, 256L * 1024 * 1024, 90L * 24 * 60 * 60 * 1000, null);
                    MediaDiskCache.prune(openDirectory, 512L * 1024 * 1024, 14L * 24 * 60 * 60 * 1000, preserveOpenFile);
                } finally { mediaCachePruneQueued.set(false); }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            mediaCachePruneQueued.set(false);
        }
    }

    private void renderDrive() {
        driveGridReady = false;
        currentFileCategory = "";
        boolean folderOpen = !currentFolderId.isEmpty();
        String openedFolderName = folderOpen ? folderName(currentFolderId) : "";
        addSectionTitle(folderOpen ? openedFolderName : "ফোল্ডার",
                folderOpen ? "এই Telegram private group-এ থাকা ফাইলগুলো।"
                        : "প্রতিটি folder-এর নিজস্ব Telegram private group আছে।");
        if (!pageMessage.isEmpty()) addBanner(pageMessage);
        if (!folderOpen) {
            addDriveFolderGrid();
            if (remoteFolders.isEmpty()) {
                addEmptyState("এখনো কোনো folder নেই", "New Folder tile থেকে নাম দিন। Telegram-এ ওই নামের private group তৈরি হবে।");
            } else {
                boolean hasVisibleFolder = false;
                for (TdlibClient.StoredFolder folder : remoteFolders) hasVisibleFolder |= matchesText(folder.name);
                if (!hasVisibleFolder) {
                    addEmptyState("কোনো folder মেলেনি", "Search লেখা মুছে আবার চেষ্টা করুন।");
                }
            }
            return;
        } else {
            TextView breadcrumb = new TextView(this);
            breadcrumb.setText("‹  " + tx("Folders") + "  /  " + openedFolderName);
            breadcrumb.setTextColor(PRIMARY); breadcrumb.setTextSize(14);
            breadcrumb.setPadding(dp(4), dp(12), dp(4), dp(12));
            breadcrumb.setOnClickListener(v -> { currentFolderId = ""; renderApp(); });
            page.addView(breadcrumb);
        }
        TdlibClient.StoredFolder openedFolder = findRemoteFolder(currentFolderId);
        if (openedFolder != null) addFolderGroupLinkCard(openedFolder);
        driveFeed = buildDriveFeed();
        totalDriveCount = driveFeed.size();
        driveRenderedCount = 0;
        driveLimit = DRIVE_BATCH_SIZE;
        driveLoadHint = null;
        addText("Files in " + openedFolderName, 14, MUTED, true, 12, 4);
        if (driveFeed.isEmpty() && !currentFolderHasMoreCloudFiles()) {
            addEmptyState("এই folder-এ কোনো ফাইল নেই", "এই folder খুলে + বোতাম থেকে ফাইল আপলোড করুন অথবা Backup থেকে folder backup চালু করুন।");
            updateDriveLoadHint();
            return;
        }
        driveGridReady = true;
        appendDriveBatch();
        postLoadMoreIfNearEnd();
    }

    private TdlibClient.StoredFolder findRemoteFolder(String id) {
        for (TdlibClient.StoredFolder folder : remoteFolders) if (folder.id.equals(id)) return folder;
        return null;
    }

    private void addFolderGroupLinkCard(TdlibClient.StoredFolder folder) {
        LinearLayout card = makeCard();
        card.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = new TextView(this);
        icon.setText("🔒"); icon.setTextSize(21); icon.setGravity(Gravity.CENTER);
        card.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(48)));
        LinearLayout labels = new LinearLayout(this); labels.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this); title.setText(folder.isBroadcastChannel ? "Telegram folder channel" : "Private Telegram group"); title.setTextColor(TEXT); title.setTypeface(Typeface.DEFAULT, Typeface.BOLD); title.setTextSize(13);
        TextView detail = new TextView(this); detail.setText("Link এই folder-এর ভিতর থেকেই নিন"); detail.setTextColor(MUTED); detail.setTextSize(11);
        labels.addView(title); labels.addView(detail);
        card.addView(labels, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView linkButton = new TextView(this);
        linkButton.setText("↗  Folder link"); linkButton.setTextColor(PRIMARY); linkButton.setTextSize(12);
        linkButton.setGravity(Gravity.CENTER); linkButton.setPadding(dp(8), 0, dp(4), 0);
        linkButton.setOnClickListener(v -> session.getCloudNestFolderInviteLink(folder.id, folder.name,
                (success, inviteLink, result) -> runOnUiThread(() -> {
                    if (!success) { showError(result); return; }
                    EditText link = new EditText(this);
                    link.setText(inviteLink); link.setTextIsSelectable(true); link.setSingleLine(false);
                    link.setFocusable(false); link.setTextColor(TEXT);
                    new AlertDialog.Builder(this).setTitle(folder.name + " group link")
                            .setMessage(tx("লিংকধারী ব্যক্তির যোগদানের অনুরোধ Telegram-এ আপনাকে অনুমোদন করতে হবে।"))
                            .setView(link)
                            .setNegativeButton(tx("বন্ধ করুন"), null)
                            .setPositiveButton(tx("লিংক কপি করুন"), (dialog, which) -> {
                                android.content.ClipboardManager clipboard = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                                if (clipboard != null) clipboard.setPrimaryClip(android.content.ClipData.newPlainText(folder.name, inviteLink));
                                Toast.makeText(this, tx("Group link কপি হয়েছে"), Toast.LENGTH_SHORT).show();
                            }).show();
                })));
        card.addView(linkButton, new LinearLayout.LayoutParams(-2, dp(48)));
        addCardView(card);
    }

    private List<TdlibClient.StoredFile> buildDriveFeed() {
        ArrayList<TdlibClient.StoredFile> result = new ArrayList<>();
        for (TdlibClient.StoredFile file : remoteFiles) {
            String folderId = file.folderId == null ? "" : file.folderId;
            boolean inCurrentView = currentFileCategory.isEmpty()
                    ? folderId.equals(currentFolderId)
                    : currentFileCategory.equals(categoryForFile(file));
            if (inCurrentView && matchesSearch(file)) result.add(file);
        }
        Collections.sort(result, (a, b) -> Long.compare(b.createdAt, a.createdAt));
        return result;
    }

    private void addDriveFolderGrid() {
        LinearLayout row = null;
        int column = 0;
        row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(makeDriveFolderTile(null), driveFolderTileParams(true));
        column = 1;
        for (TdlibClient.StoredFolder folder : remoteFolders) {
            if (!matchesText(folder.name)) continue;
            if (column >= 2) {
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
                rowParams.bottomMargin = dp(2);
                page.addView(row, rowParams);
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                column = 0;
            }
            row.addView(makeDriveFolderTile(folder), driveFolderTileParams(false));
            column++;
        }
        if (column < 2) {
            View spacer = new View(this);
            row.addView(spacer, driveFolderTileParams(true));
        }
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(2);
        page.addView(row, rowParams);
    }

    private LinearLayout.LayoutParams driveFolderTileParams(boolean firstColumn) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(104), 1f);
        params.setMargins(firstColumn ? 0 : dp(4), dp(3), dp(4), dp(5));
        return params;
    }

    private View makeDriveFolderTile(TdlibClient.StoredFolder folder) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER);
        tile.setPadding(dp(8), dp(7), dp(8), dp(7));
        tile.setBackground(rounded(SURFACE, 14, DIVIDER));
        TextView icon = new TextView(this);
        icon.setText(folder == null ? "+" : "📁");
        icon.setTextColor(folder == null ? PRIMARY : TEXT);
        icon.setTextSize(folder == null ? 32 : 26);
        icon.setGravity(Gravity.CENTER);
        tile.addView(icon, new LinearLayout.LayoutParams(-1, dp(40)));
        TextView label = new TextView(this);
        label.setText(folder == null ? "নতুন ফোল্ডার" : folder.name);
        label.setTextColor(TEXT);
        label.setTextSize(12);
        label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        label.setGravity(Gravity.CENTER);
        label.setMaxLines(2);
        label.setEllipsize(android.text.TextUtils.TruncateAt.END);
        tile.addView(label, new LinearLayout.LayoutParams(-1, dp(34)));
        if (folder == null) {
            tile.setOnClickListener(v -> promptCreateFolder());
            tile.setContentDescription(tx("নতুন ফোল্ডার তৈরি"));
        } else {
            tile.setOnClickListener(v -> { currentFolderId = folder.id; currentFileCategory = ""; renderApp(); });
            tile.setContentDescription(folder.name);
        }
        return tile;
    }

    private FileCategory findFileCategory(String id) {
        for (FileCategory category : fileCategories()) if (category.id.equals(id)) return category;
        return null;
    }

    private void addFileCategoryGrid() {
        List<FileCategory> categories = fileCategories();
        for (int start = 0; start < categories.size(); start += 3) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            for (int column = 0; column < 3; column++) {
                int index = start + column;
                if (index >= categories.size()) {
                    View spacer = new View(this);
                    row.addView(spacer, new LinearLayout.LayoutParams(0, dp(78), 1f));
                    continue;
                }
                FileCategory category = categories.get(index);
                LinearLayout tile = new LinearLayout(this);
                tile.setOrientation(LinearLayout.VERTICAL);
                tile.setGravity(Gravity.CENTER);
                tile.setPadding(dp(4), dp(7), dp(4), dp(7));
                tile.setBackground(rounded(SURFACE, 12, DIVIDER));
                TextView icon = new TextView(this);
                icon.setText(category.icon);
                icon.setTextSize(25);
                icon.setGravity(Gravity.CENTER);
                tile.addView(icon, new LinearLayout.LayoutParams(-1, dp(36)));
                TextView label = new TextView(this);
                label.setText(category.label);
                label.setTextColor(TEXT);
                label.setTextSize(11);
                label.setGravity(Gravity.CENTER);
                label.setSingleLine(true);
                label.setEllipsize(android.text.TextUtils.TruncateAt.END);
                tile.addView(label, new LinearLayout.LayoutParams(-1, dp(20)));
                tile.setOnClickListener(v -> {
                    currentFolderId = "";
                    currentFileCategory = category.id;
                    driveLimit = DRIVE_BATCH_SIZE;
                    renderApp();
                    if (hasMoreFilesToLoad) requestMoreHistory();
                    else postLoadMoreIfNearEnd();
                });
                LinearLayout.LayoutParams tileParams = new LinearLayout.LayoutParams(0, dp(78), 1f);
                tileParams.setMargins(dp(2), dp(2), dp(2), dp(2));
                row.addView(tile, tileParams);
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(2);
            page.addView(row, rowParams);
        }
    }

    private String categoryForFile(TdlibClient.StoredFile file) {
        String mime = resolvedMimeType(file).toLowerCase(Locale.ROOT);
        String extension = fileExtension(file.name).toLowerCase(Locale.ROOT);
        if ("apk".equals(extension) || "apks".equals(extension) || "xapk".equals(extension)
                || "aab".equals(extension) || mime.contains("android.package-archive")) return "apps";
        if (mime.startsWith("image/") || isExtension(extension, "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg", "avif")) return "images";
        if (mime.startsWith("video/") || isExtension(extension, "mp4", "m4v", "mkv", "mov", "avi", "webm", "3gp", "mpeg", "mpg", "wmv", "flv", "ts")) return "videos";
        if (isExtension(extension, "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "lz", "lz4")
                || mime.contains("zip") || mime.contains("compressed") || mime.contains("archive")) return "archives";
        if ("application/pdf".equals(mime) || "pdf".equals(extension)) return "pdf";
        if (mime.startsWith("audio/") || isExtension(extension, "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac", "amr", "wma", "mid", "midi")) return "audio";
        if (mime.startsWith("text/") || mime.contains("word") || mime.contains("document") || mime.contains("spreadsheet")
                || mime.contains("presentation") || mime.contains("excel") || mime.contains("opendocument")
                || isExtension(extension, "txt", "rtf", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "csv", "epub")) return "documents";
        return "other";
    }

    private boolean isExtension(String extension, String... candidates) {
        for (String candidate : candidates) if (candidate.equals(extension)) return true;
        return false;
    }

    private boolean updateDriveFeedIncrementally() {
        List<TdlibClient.StoredFile> updated = buildDriveFeed();
        if (updated.size() < driveFeed.size()) return false;
        for (int i = 0; i < driveFeed.size(); i++) {
            if (updated.get(i).chatId != driveFeed.get(i).chatId || updated.get(i).messageId != driveFeed.get(i).messageId) return false;
        }
        int added = updated.size() - driveFeed.size();
        driveFeed = updated;
        totalDriveCount = updated.size();
        if (added > 0) {
            driveLimit = Math.max(driveLimit, driveRenderedCount + added);
            appendDriveBatch();
        } else updateDriveLoadHint();
        return true;
    }

    private void appendDriveBatch() {
        if (driveLoadHint != null) {
            page.removeView(driveLoadHint);
            driveLoadHint = null;
        }
        int end = Math.min(driveLimit, totalDriveCount);
        while (driveRenderedCount < end) addFileRow(driveFeed.get(driveRenderedCount++));
        updateDriveLoadHint();
    }

    private void updateDriveLoadHint() {
        boolean folderChatView = currentFolderId.startsWith("tg:");
        boolean hasMoreInView = folderChatView ? currentFolderHasMoreCloudFiles() : hasMoreFilesToLoad || loadingMoreFiles;
        boolean needed = driveRenderedCount < totalDriveCount || hasMoreInView;
        if (!needed) {
            if (driveLoadHint != null) page.removeView(driveLoadHint);
            driveLoadHint = null;
            return;
        }
        if (driveLoadHint == null) {
            driveLoadHint = new TextView(this);
            driveLoadHint.setTextSize(12);
            driveLoadHint.setTextColor(MUTED);
            driveLoadHint.setGravity(Gravity.CENTER);
            driveLoadHint.setPadding(0, dp(12), 0, dp(16));
            page.addView(driveLoadHint);
        }
        driveLoadHint.setText(tx(driveRenderedCount < totalDriveCount ? "নিচে স্ক্রল করলে আরও ফাইল আসবে"
                : (loadingMoreFiles || (folderChatView && isCurrentFolderCloudPageLoading())) ? "Telegram থেকে পুরোনো ফাইল আনা হচ্ছে…"
                : "নিচে স্ক্রল করলে আরও পুরোনো ফাইল আসবে"));
    }

    private boolean currentFolderHasMoreCloudFiles() {
        if (!currentFolderId.startsWith("tg:")) return false;
        try {
            long chatId = Long.parseLong(currentFolderId.substring(3));
            return cloudChannelsWithMore.contains(chatId) || loadingCloudChannelPages.contains(chatId);
        } catch (NumberFormatException ignored) { return false; }
    }

    private boolean isCurrentFolderCloudPageLoading() {
        if (!currentFolderId.startsWith("tg:")) return false;
        try { return loadingCloudChannelPages.contains(Long.parseLong(currentFolderId.substring(3))); }
        catch (NumberFormatException ignored) { return false; }
    }

    private void updateHistoryLoadHint() {
        if ("photos".equals(activePage)) updatePhotoLoadHint();
        else if ("drive".equals(activePage)) updateDriveLoadHint();
    }

    private void renderBackup() {
        addSectionTitle("Automatic Backup", "আপনি বেছে দেওয়া ফোল্ডার থেকেই নতুন ফাইল Telegram-এ যাবে।");
        if (!pageMessage.isEmpty()) addBanner(pageMessage);

        LinearLayout automaticCard = createBackupSectionCard("ব্যাকআপ নিয়ন্ত্রণ");
        Switch enabled = new Switch(this);
        enabled.setText("স্বয়ংক্রিয় Backup");
        enabled.setTextColor(TEXT);
        enabled.setTextSize(15);
        enabled.setChecked(BackupSettings.isEnabled(this));
        enabled.setPadding(dp(2), dp(4), dp(2), dp(4));
        enabled.setOnCheckedChangeListener((button, isChecked) -> {
            BackupSettings.setEnabled(this, isChecked);
            List<BackupStore.Source> sources = new BackupStore(this).getSources();
            if (isChecked && !sources.isEmpty()) {
                requestBackupNotificationPermission();
                AutoBackupScheduler.schedule(this);
                BackupSettings.setStatus(this, BackupSettings.isMobileDataAllowed(this)
                        ? "Wi-Fi বা মোবাইল ডেটা সংযোগের অপেক্ষায়; শুধু বাছাই করা ফোল্ডার দেখা হবে।"
                        : "Wi-Fi সংযোগের অপেক্ষায়; মোবাইল ডেটা অনুমোদিত নয়।");
            } else if (isChecked) {
                AutoBackupScheduler.cancel(this);
                BackupSettings.setStatus(this, "প্রথমে backup-এর জন্য অন্তত একটি ফোল্ডার বাছুন।");
            } else {
                AutoBackupScheduler.cancel(this);
                BackupSettings.setStatus(this, "স্বয়ংক্রিয় Backup বন্ধ আছে।");
            }
            renderStorageHome("");
        });
        automaticCard.addView(enabled, backupCardChildParams(0, 0, 0, 4));
        Switch mobileData = new Switch(this);
        mobileData.setText("মোবাইল ডেটাতেও Backup অনুমতি দিন");
        mobileData.setTextColor(TEXT);
        mobileData.setTextSize(14);
        mobileData.setChecked(BackupSettings.isMobileDataAllowed(this));
        mobileData.setPadding(dp(2), dp(4), dp(2), dp(4));
        mobileData.setOnCheckedChangeListener((button, isChecked) -> {
            if (BackupSettings.isMobileDataAllowed(this) == isChecked) return;
            BackupSettings.setMobileDataAllowed(this, isChecked);
            if (BackupSettings.isEnabled(this)) {
                if (new BackupStore(this).getSources().isEmpty()) {
                    AutoBackupScheduler.cancel(this);
                    BackupSettings.setStatus(this, "প্রথমে backup-এর জন্য অন্তত একটি ফোল্ডার বাছুন।");
                } else {
                    AutoBackupScheduler.schedule(this);
                    BackupSettings.setStatus(this, isChecked
                            ? "Wi-Fi অথবা মোবাইল ডেটায় ব্যাকআপের কাজ কিউতে আছে।"
                            : "Wi-Fi ব্যাকআপ চালু আছে; মোবাইল ডেটা অনুমোদিত নয়।");
                }
            }
            renderStorageHome("");
        });
        automaticCard.addView(mobileData, backupCardChildParams(0, 0, 0, 3));
        addBackupCardText(automaticCard, "মোবাইল ডেটা ব্যবহার করলে আপনার অপারেটরের ডেটা চার্জ লাগতে পারে। এটি বন্ধ থাকলে ব্যাকআপ শুধু Wi-Fi-তে হবে।", 12, MUTED, false, 4, 3);
        addBackupCardText(automaticCard, "মোবাইল ডেটা বন্ধ করলে নতুন upload আর শুরু হবে না; ইতিমধ্যে চলা একটি Telegram upload শেষ হতে পারে।", 12, MUTED, false, 0, 10);

        LinearLayout statusCard = new LinearLayout(this);
        statusCard.setOrientation(LinearLayout.VERTICAL);
        statusCard.setPadding(dp(11), dp(9), dp(11), dp(9));
        statusCard.setBackground(rounded(PRIMARY_LIGHT, 10, DIVIDER));
        TextView statusTitle = backupCardText("ব্যাকআপের অবস্থা", 13, TEXT, true);
        statusCard.addView(statusTitle);
        TextView statusBody = backupCardText(BackupSettings.getStatus(this)
                + "\nশেষ সফল Backup: " + (BackupSettings.getLastSuccess(this) == 0 ? "এখনো হয়নি" : formatDate(BackupSettings.getLastSuccess(this)))
                + "\nএই ফোনে সম্পন্ন: " + BackupSettings.getUploadedCount(this) + "টি ফাইল", 12, MUTED, false);
        statusBody.setPadding(0, dp(5), 0, 0);
        statusBody.setLineSpacing(dp(2), 1f);
        statusCard.addView(statusBody);
        automaticCard.addView(statusCard, backupCardChildParams(0, 4, 0, 0));

        LinearLayout qualityCard = createBackupSectionCard("কোয়ালিটি");
        LinearLayout quality = new LinearLayout(this);
        quality.setOrientation(LinearLayout.HORIZONTAL);
        addChoice(quality, "Original Quality", "original");
        addChoice(quality, "Storage Saver", "saver");
        qualityCard.addView(quality, backupCardChildParams(0, 2, 0, 8));
        addBackupCardText(qualityCard, "Storage Saver-এ JPEG ছবি ছোট করা হয়; metadata ও quality বদলাতে পারে। অন্য format, ভিডিও ও অন্যান্য ফাইল অপরিবর্তিত থাকে।", 12, MUTED, false, 0, 5);
        addBackupCardText(qualityCard, "Backup বন্ধ করলে পরের ফাইল শুরু হবে না। একটি Telegram upload চলতে থাকলে সেটি শেষ হতে পারে।", 12, MUTED, false, 0, 0);

        LinearLayout foldersCard = createBackupSectionCard("ব্যাকআপ ফোল্ডার");
        List<BackupStore.Source> sources = new BackupStore(this).getSources();
        if (sources.isEmpty()) addBackupCardText(foldersCard, "এখনো কোনো ফোল্ডার বাছাই করা নেই।", 13, MUTED, false, 0, 8);
        for (int i = 0; i < sources.size(); i++) addBackupSourceRow(foldersCard, sources.get(i), i == sources.size() - 1);
        addBackupCardButton(foldersCard, "＋  ফোল্ডার বাছাই করুন", true, v -> chooseBackupFolder());
        addBackupCardButton(foldersCard, "এখনই স্ক্যান করুন", false, v -> {
            if (!BackupSettings.isEnabled(this)) {
                showError("আগে স্বয়ংক্রিয় Backup চালু করুন।");
                return;
            }
            AutoBackupScheduler.schedule(this);
            BackupSettings.setStatus(this, "নির্বাচিত ফোল্ডার স্ক্যানের কাজ কিউতে রাখা হয়েছে।");
            renderStorageHome("");
        });
        addCard("Android-এর সময়সূচি", "নতুন ফাইলের পরিবর্তন শনাক্ত হলে Android ব্যাকআপ কিউতে রাখে। ব্যাটারি, নেটওয়ার্ক ও Android-এর background নিয়মে এটি সঙ্গে সঙ্গে নাও চলতে পারে। Wi-Fi default; উপরের অনুমতি চালু করলে mobile data-তেও upload হবে। VPN চালু থাকলে VPN পাশ কাটিয়ে upload হবে না।");
    }

    private LinearLayout createBackupSectionCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(13));
        card.setBackground(rounded(SURFACE, 14, DIVIDER));
        TextView heading = backupCardText(title, 15, TEXT, true);
        heading.setPadding(0, 0, 0, dp(7));
        card.addView(heading);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        page.addView(card, params);
        return card;
    }

    private TextView backupCardText(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setLineSpacing(dp(2), 1f);
        return view;
    }

    private void addBackupCardText(LinearLayout host, String text, int size, int color, boolean bold, int top, int bottom) {
        TextView view = backupCardText(text, size, color, bold);
        view.setPadding(0, dp(top), 0, dp(bottom));
        host.addView(view, backupCardChildParams(0, 0, 0, 0));
    }

    private LinearLayout.LayoutParams backupCardChildParams(int left, int top, int right, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(left), dp(top), dp(right), dp(bottom));
        return params;
    }

    private void addBackupCardButton(LinearLayout host, String label, boolean primary, View.OnClickListener click) {
        TextView button = backupCardText(label, 14, primary ? Color.WHITE : PRIMARY, true);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(44));
        button.setPadding(dp(12), dp(9), dp(12), dp(9));
        button.setBackground(rounded(primary ? PRIMARY : PRIMARY_LIGHT, 10, primary ? PRIMARY : DIVIDER));
        button.setOnClickListener(click);
        LinearLayout.LayoutParams params = backupCardChildParams(0, 0, 0, 8);
        host.addView(button, params);
    }

    private void renderActivity() {
        if (!settingsSection.isEmpty()) {
            renderSettingsSection();
            return;
        }
        addSectionTitle("Settings", "ভাষা, থিম ও Telegram profile-এর পছন্দ ঠিক করুন।");
        addSettingsSectionButton("🌐", "ভাষা", UiLanguage.isEnglish(this) ? "English" : "বাংলা", "language");
        addSettingsSectionButton("🎨", "থিম", appTheme.name, "themes");
        String profileSummary = telegramProfile == null ? "Telegram অ্যাকাউন্টের তথ্য" : telegramProfile.displayName();
        addSettingsSectionButton("👤", "প্রোফাইল", profileSummary, "profile");
    }

    private void addSettingsSectionButton(String iconText, String label, String summary, String section) {
        LinearLayout row = makeCard();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(13), dp(12), dp(12), dp(12));
        TextView icon = new TextView(this);
        icon.setText(iconText);
        icon.setTextSize(22);
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView detail = new TextView(this);
        detail.setText(summary);
        detail.setTextColor(MUTED);
        detail.setTextSize(12);
        detail.setSingleLine(true);
        detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
        textColumn.addView(title);
        textColumn.addView(detail);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -2, 1f);
        textParams.leftMargin = dp(10);
        row.addView(textColumn, textParams);
        TextView arrow = new TextView(this);
        arrow.setText("›");
        arrow.setTextColor(PRIMARY);
        arrow.setTextSize(26);
        arrow.setGravity(Gravity.CENTER);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(30), dp(42)));
        row.setContentDescription(tx(label) + ", " + tx(summary));
        row.setOnClickListener(v -> {
            settingsSection = section;
            renderApp();
        });
        addCardView(row);
    }

    private void renderSettingsSection() {
        TextView back = new TextView(this);
        back.setText("‹  সেটিং");
        back.setTextColor(PRIMARY);
        back.setTextSize(15);
        back.setPadding(0, 0, 0, dp(8));
        back.setOnClickListener(v -> {
            settingsSection = "";
            renderApp();
        });
        page.addView(back);

        if ("language".equals(settingsSection)) {
            addSectionTitle("ভাষা", "অ্যাপের ভাষা বেছে নিন");
            addSettingsChoiceButton("বাংলা", "বাংলা", !UiLanguage.isEnglish(this), () -> {
                UiLanguage.set(this, "bn");
                renderApp();
            });
            addSettingsChoiceButton("English", "CloudNest ইংরেজিতে ব্যবহার করুন", UiLanguage.isEnglish(this), () -> {
                UiLanguage.set(this, "en");
                renderApp();
            });
            return;
        }

        if ("themes".equals(settingsSection)) {
            addSectionTitle("থিম", "এক ট্যাপে তৈরি theme নিন, অথবা color wheel দিয়ে নিজের accent color বাছুন।");
            HorizontalScrollView themeScroller = new HorizontalScrollView(this);
            themeScroller.setHorizontalScrollBarEnabled(false);
            LinearLayout themeRow = new LinearLayout(this);
            themeRow.setOrientation(LinearLayout.HORIZONTAL);
            for (AppTheme preset : AppTheme.presets()) addThemeChoice(themeRow, preset);
            if ("custom".equals(appTheme.id)) addThemeChoice(themeRow, appTheme);
            themeScroller.addView(themeRow);
            page.addView(themeScroller, new LinearLayout.LayoutParams(-1, dp(104)));
            addCurrentAccentCard();
            addButtonSecondary("রঙের চাকা থেকে রঙ বাছুন", v -> showAccentColorPicker());
            return;
        }

        addSectionTitle("প্রোফাইল", "Telegram অ্যাকাউন্টের তথ্য");
        addTelegramProfileCard();
        addSettingsDangerButton("Telegram অ্যাকাউন্ট থেকে লগআউট", v -> confirmTelegramLogout());
        addProfileVersionFooter();
    }

    private void addProfileVersionFooter() {
        View spacer = new View(this);
        page.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout footer = new LinearLayout(this);
        footer.setGravity(Gravity.RIGHT | Gravity.CENTER_VERTICAL);
        TextView label = new TextView(this);
        label.setText("অ্যাপ সংস্করণ");
        label.setTextColor(MUTED);
        label.setTextSize(11);
        TextView value = new TextView(this);
        value.setText("v" + BuildConfig.VERSION_NAME);
        value.setTextColor(MUTED);
        value.setTextSize(11);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.leftMargin = dp(5);
        footer.addView(label);
        footer.addView(value, valueParams);
        page.addView(footer, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addSettingsChoiceButton(String label, String subtitle, boolean selected, Runnable action) {
        LinearLayout row = makeCard();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout textColumn = new LinearLayout(this);
        textColumn.setOrientation(LinearLayout.VERTICAL);
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextColor(TEXT);
        title.setTextSize(15);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView detail = new TextView(this);
        detail.setText(subtitle);
        detail.setTextColor(MUTED);
        detail.setTextSize(12);
        textColumn.addView(title);
        textColumn.addView(detail);
        row.addView(textColumn, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView mark = new TextView(this);
        mark.setText(selected ? "✓" : "○");
        mark.setTextColor(selected ? PRIMARY : MUTED);
        mark.setTextSize(20);
        mark.setGravity(Gravity.CENTER);
        row.addView(mark, new LinearLayout.LayoutParams(dp(34), dp(38)));
        row.setOnClickListener(v -> action.run());
        addCardView(row);
    }

    private void addCurrentAccentCard() {
        LinearLayout currentAccent = makeCard();
        currentAccent.setGravity(Gravity.CENTER_VERTICAL);
        View accentDot = new View(this);
        accentDot.setBackground(rounded(appTheme.accent, 18, Color.WHITE));
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(32), dp(32));
        dotParams.rightMargin = dp(12);
        currentAccent.addView(accentDot, dotParams);
        LinearLayout accentText = new LinearLayout(this);
        accentText.setOrientation(LinearLayout.VERTICAL);
        TextView accentTitle = new TextView(this);
        accentTitle.setText("বর্তমান Accent color");
        accentTitle.setTextColor(TEXT);
        accentTitle.setTextSize(13);
        accentTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView accentValue = new TextView(this);
        accentValue.setText(colorDescription(appTheme.accent));
        accentValue.setTextColor(MUTED);
        accentValue.setTextSize(11);
        accentText.addView(accentTitle);
        accentText.addView(accentValue);
        currentAccent.addView(accentText);
        addCardView(currentAccent);
    }

    private void addTelegramProfileCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(18), dp(22), dp(18), dp(22));
        card.setBackground(rounded(SURFACE, 16, DIVIDER));

        FrameLayout avatarFrame = new FrameLayout(this);
        GradientDrawable avatarBackground = rounded(PRIMARY_LIGHT, 60, DIVIDER);
        avatarBackground.setShape(GradientDrawable.OVAL);
        avatarFrame.setBackground(avatarBackground);
        avatarFrame.setClipToOutline(true);
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setBackground(avatarBackground);
        avatar.setClipToOutline(true);
        Bitmap photo = null;
        if (telegramProfile != null && telegramProfile.photoPath != null && !telegramProfile.photoPath.isEmpty()) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 2;
            photo = BitmapFactory.decodeFile(telegramProfile.photoPath, options);
        }
        if (photo != null) {
            avatar.setImageBitmap(photo);
            avatar.setBackground(rounded(PRIMARY_LIGHT, 60, DIVIDER));
            avatarFrame.addView(avatar, new FrameLayout.LayoutParams(-1, -1));
        } else {
            TextView initials = new TextView(this);
            initials.setText(telegramProfile == null ? "…" : profileInitials(telegramProfile.displayName()));
            initials.setTextColor(TEXT);
            initials.setTextSize(30);
            initials.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            initials.setGravity(Gravity.CENTER);
            avatarFrame.addView(initials, new FrameLayout.LayoutParams(-1, -1));
        }
        card.addView(avatarFrame, new LinearLayout.LayoutParams(dp(104), dp(104)));

        TextView name = new TextView(this);
        name.setText(telegramProfile == null ? "Telegram প্রোফাইল লোড হচ্ছে…" : telegramProfile.displayName());
        name.setTextColor(TEXT);
        name.setTextSize(19);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(15), 0, dp(4));
        if (telegramProfile != null && (!telegramProfile.firstName.isEmpty() || !telegramProfile.lastName.isEmpty())) {
            name.setTag("cloudnest_literal");
        }
        card.addView(name, new LinearLayout.LayoutParams(-1, -2));

        TextView username = new TextView(this);
        String usernameText = telegramProfile == null ? "…"
                : telegramProfile.username.isEmpty() ? "Telegram username not set" : "@" + telegramProfile.username;
        if (telegramProfile != null && telegramProfile.username.isEmpty()) usernameText = "Telegram username সেট করা নেই";
        username.setText(usernameText);
        username.setTextColor(MUTED);
        username.setTextSize(14);
        username.setGravity(Gravity.CENTER);
        if (telegramProfile != null && !telegramProfile.username.isEmpty()) username.setTag("cloudnest_literal");
        card.addView(username, new LinearLayout.LayoutParams(-1, -2));

        TextView phoneLabel = new TextView(this);
        phoneLabel.setText("ফোন নম্বর");
        phoneLabel.setTextColor(MUTED);
        phoneLabel.setTextSize(12);
        phoneLabel.setGravity(Gravity.CENTER);
        phoneLabel.setPadding(0, dp(14), 0, dp(3));
        card.addView(phoneLabel, new LinearLayout.LayoutParams(-1, -2));

        TextView phoneValue = new TextView(this);
        String phone = telegramProfile == null ? "…" : telegramProfile.phoneNumber;
        if (telegramProfile != null && phone.isEmpty()) phone = "ফোন নম্বর পাওয়া যায়নি";
        else if (!phone.isEmpty() && !phone.startsWith("+")) phone = "+" + phone;
        phoneValue.setText(phone);
        phoneValue.setTextColor(TEXT);
        phoneValue.setTextSize(15);
        phoneValue.setGravity(Gravity.CENTER);
        if (telegramProfile != null && !telegramProfile.phoneNumber.isEmpty()) phoneValue.setTag("cloudnest_literal");
        card.addView(phoneValue, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(12);
        page.addView(card, params);
        if (telegramProfile == null) {
            ProgressBar loading = new ProgressBar(this);
            loading.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(PRIMARY));
            page.addView(loading, new LinearLayout.LayoutParams(dp(28), dp(28)));
        }
    }

    private String profileInitials(String name) {
        if (name == null || name.trim().isEmpty()) return "C";
        String[] parts = name.trim().split("\\s+");
        if (parts.length == 1) return parts[0].substring(0, 1).toUpperCase(Locale.ROOT);
        return (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase(Locale.ROOT);
    }

    private void addSettingsDangerButton(String label, View.OnClickListener click) {
        TextView button = new TextView(this);
        button.setText(label);
        button.setTextColor(RED);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(12), dp(13), dp(12), dp(13));
        button.setBackground(rounded(SURFACE, 12, RED));
        button.setOnClickListener(click);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(10);
        page.addView(button, params);
    }

    private void confirmTelegramLogout() {
        new AlertDialog.Builder(this)
                .setTitle(tx("Telegram থেকে লগআউট করবেন?"))
                .setMessage(tx("এই ডিভাইসের Telegram session বন্ধ হবে। Telegram-এ থাকা কোনো ফাইল মুছবে না। আবার ব্যবহার করতে Telegram account-এ লগইন করুন।"))
                .setNegativeButton(tx("Cancel"), null)
                .setPositiveButton(tx("Telegram অ্যাকাউন্ট থেকে লগআউট"), (dialog, which) -> {
                    AutoBackupScheduler.cancel(this);
                    TransferNotifier.clear(this);
                    requestedCloudChannelPages.clear();
                    loadingCloudChannelPages.clear();
                    cloudChannelsWithMore.clear();
                    cloudNestFoldersDiscovered = false;
                    if (session != null) session.logOut();
                })
                .show();
    }

    private void addThemeChoice(LinearLayout row, AppTheme preset) {
        boolean selected = appTheme.id.equals(preset.id);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(11), dp(8), dp(11), dp(8));
        card.setBackground(rounded(preset.surface, 13, selected ? appTheme.accent : preset.divider));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(132), dp(88));
        params.rightMargin = dp(8);

        LinearLayout swatches = new LinearLayout(this);
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        addThemeSwatch(swatches, preset.background);
        addThemeSwatch(swatches, preset.surface);
        addThemeSwatch(swatches, preset.accent);
        card.addView(swatches, new LinearLayout.LayoutParams(-1, dp(24)));

        TextView name = new TextView(this);
        name.setText(preset.name);
        name.setTextColor(preset.text);
        name.setTextSize(11);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setPadding(0, dp(5), 0, 0);
        card.addView(name);
        card.setOnClickListener(v -> {
            if ("custom".equals(preset.id)) showAccentColorPicker();
            else chooseTheme(preset);
        });
        row.addView(card, params);
    }

    private void addLanguageChoice(LinearLayout row, String label, String language) {
        boolean selected = UiLanguage.isEnglish(this) == "en".equals(language);
        TextView choice = new TextView(this);
        choice.setText(label);
        choice.setTextSize(13);
        choice.setGravity(Gravity.CENTER);
        choice.setTextColor(selected ? PRIMARY : TEXT);
        choice.setBackground(rounded(selected ? PRIMARY_LIGHT : SURFACE, 22, selected ? PRIMARY : DIVIDER));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(38), 1f);
        params.rightMargin = dp(8);
        row.addView(choice, params);
        choice.setOnClickListener(v -> {
            UiLanguage.set(this, language);
            renderApp();
        });
    }

    private void addThemeSwatch(LinearLayout row, int color) {
        View swatch = new View(this);
        swatch.setBackground(rounded(color, 12, 0x55FFFFFF));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(17), dp(17));
        params.rightMargin = dp(6);
        row.addView(swatch, params);
    }

    private void showAccentColorPicker() {
        int[] selected = {appTheme.accent};
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(12));
        content.setBackgroundColor(SURFACE);

        TextView value = new TextView(this);
        value.setText(colorDescription(selected[0]));
        value.setTextColor(MUTED);
        value.setTextSize(12);
        value.setGravity(Gravity.CENTER);
        value.setPadding(0, 0, 0, dp(8));
        View preview = new View(this);
        preview.setBackground(rounded(selected[0], 10, DIVIDER));
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, dp(10));
        previewParams.bottomMargin = dp(10);
        content.addView(preview, previewParams);

        SeekBar[] channels = new SeekBar[3];
        ColorWheelView wheel = new ColorWheelView(this, selected[0], color -> {
            selected[0] = color;
            value.setText(colorDescription(color));
            preview.setBackground(rounded(color, 10, DIVIDER));
            if (channels[0] != null) channels[0].setProgress(Color.red(color));
            if (channels[1] != null) channels[1].setProgress(Color.green(color));
            if (channels[2] != null) channels[2].setProgress(Color.blue(color));
        });
        LinearLayout.LayoutParams wheelParams = new LinearLayout.LayoutParams(-1, dp(190));
        wheelParams.bottomMargin = dp(8);
        content.addView(wheel, wheelParams);
        content.addView(value, new LinearLayout.LayoutParams(-1, -2));

        String[] channelNames = {"R", "G", "B"};
        int[] initialRgb = {Color.red(selected[0]), Color.green(selected[0]), Color.blue(selected[0])};
        for (int i = 0; i < channels.length; i++) {
            LinearLayout channel = new LinearLayout(this);
            channel.setGravity(Gravity.CENTER_VERTICAL);
            TextView label = new TextView(this);
            label.setText(channelNames[i]);
            label.setTextColor(MUTED);
            label.setTextSize(12);
            label.setGravity(Gravity.CENTER);
            channel.addView(label, new LinearLayout.LayoutParams(dp(24), dp(38)));
            SeekBar slider = new SeekBar(this);
            slider.setMax(255);
            slider.setProgress(initialRgb[i]);
            if (Build.VERSION.SDK_INT >= 21) slider.setProgressTintList(android.content.res.ColorStateList.valueOf(appTheme.accent));
            channels[i] = slider;
            channel.addView(slider, new LinearLayout.LayoutParams(0, dp(38), 1f));
            content.addView(channel, new LinearLayout.LayoutParams(-1, dp(38)));
        }
        for (SeekBar slider : channels) slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                selected[0] = Color.rgb(channels[0].getProgress(), channels[1].getProgress(), channels[2].getProgress());
                value.setText(colorDescription(selected[0]));
                preview.setBackground(rounded(selected[0], 10, DIVIDER));
                wheel.setColor(selected[0]);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        TextView recentTitle = new TextView(this);
        recentTitle.setText("Recent colors");
        recentTitle.setTextColor(TEXT);
        recentTitle.setTextSize(12);
        recentTitle.setPadding(0, dp(12), 0, dp(5));
        content.addView(recentTitle);
        HorizontalScrollView recentScroll = new HorizontalScrollView(this);
        recentScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout recent = new LinearLayout(this);
        recent.setGravity(Gravity.CENTER_VERTICAL);
        for (int color : AppTheme.recentColors(this)) {
            TextView dot = new TextView(this);
            dot.setText("●");
            dot.setTextSize(25);
            dot.setTextColor(color);
            dot.setGravity(Gravity.CENTER);
            dot.setShadowLayer(2f, 0f, 1f, 0x99000000);
            dot.setOnClickListener(v -> wheel.setColor(color));
            LinearLayout.LayoutParams dotLayout = new LinearLayout.LayoutParams(dp(38), dp(38));
            recent.addView(dot, dotLayout);
        }
        if (recent.getChildCount() == 0) {
            TextView empty = new TextView(this);
            empty.setText("আপনার বাছাই করা রঙ এখানে থাকবে");
            empty.setTextColor(MUTED);
            empty.setTextSize(11);
            recent.addView(empty);
        }
        recentScroll.addView(recent);
        content.addView(recentScroll, new LinearLayout.LayoutParams(-1, dp(42)));

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(tx("Accent color"))
                .setView(content)
                .setNegativeButton(tx("বাতিল"), null)
                .setPositiveButton(tx("প্রয়োগ করুন"), (d, which) -> chooseCustomAccent(selected[0]))
                .create();
        dialog.show();
        if (dialog.getWindow() != null) dialog.getWindow().setBackgroundDrawable(new ColorDrawable(SURFACE));
    }

    private String colorDescription(int color) {
        return String.format(Locale.ROOT, "#%06X    R %d   G %d   B %d", color & 0xFFFFFF,
                Color.red(color), Color.green(color), Color.blue(color));
    }

    private void showForwardRecipients(TdlibClient.StoredFile file) {
        ArrayList<TdlibClient.StoredFile> one = new ArrayList<>();
        one.add(file);
        showForwardRecipients(one);
    }

    private void showForwardRecipients(List<TdlibClient.StoredFile> files) {
        if (session == null || !session.isAuthorized()) { showError("আগে Telegram-এ লগ ইন করুন।"); return; }
        if (session.areForwardRecipientsLoaded()) {
            String error = session.getShareChatsError();
            if (error != null && !error.isEmpty()) { showError(error); return; }
            showForwardRecipientList(files, session.getShareChats());
            return;
        }
        pendingForwardFiles = new ArrayList<>(files);
        if (shareChatsLoadingDialog == null) {
            ProgressBar progress = new ProgressBar(this);
            LinearLayout holder = new LinearLayout(this);
            holder.setGravity(Gravity.CENTER); holder.setPadding(dp(24), dp(20), dp(24), dp(20));
            holder.addView(progress, new LinearLayout.LayoutParams(dp(36), dp(36)));
            shareChatsLoadingDialog = new AlertDialog.Builder(this).setTitle(tx("Telegram chats লোড হচ্ছে"))
                    .setView(holder).setCancelable(false).create();
            shareChatsLoadingDialog.show();
        }
        session.loadShareChats();
    }

    private void showForwardRecipientList(List<TdlibClient.StoredFile> files, List<TdlibClient.TelegramChat> chats) {
        if (chats == null || chats.isEmpty()) {
            new AlertDialog.Builder(this).setTitle(tx("Telegram chat পাওয়া যায়নি"))
                    .setMessage(tx("Telegram account-এ forward করা যায় এমন private chat বা group নেই।"))
                    .setPositiveButton(tx("ঠিক আছে"), null).show();
            return;
        }
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(8), dp(16), dp(4));
        EditText search = new EditText(this);
        search.setSingleLine(true); search.setHint(tx("Search recipients"));
        search.setTextColor(TEXT); search.setHintTextColor(MUTED);
        content.addView(search, new LinearLayout.LayoutParams(-1, dp(48)));
        ArrayList<TdlibClient.TelegramChat> filtered = new ArrayList<>(chats);
        ArrayAdapter<TdlibClient.TelegramChat> adapter = new ArrayAdapter<TdlibClient.TelegramChat>(
                this, android.R.layout.simple_list_item_1, filtered) {
            @Override public View getView(int position, View convertView, android.view.ViewGroup parent) {
                TextView row = (TextView) super.getView(position, convertView, parent);
                row.setText(getItem(position).title);
                row.setTextColor(TEXT); row.setTextSize(15);
                row.setPadding(dp(12), dp(8), dp(12), dp(8));
                row.setBackgroundColor(SURFACE);
                return row;
            }
        };
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        content.addView(list, new LinearLayout.LayoutParams(-1, dp(420)));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(tx("Forward to Telegram"))
                .setView(content).setNegativeButton(tx("Cancel"), null).create();
        list.setOnItemClickListener((parent, view, position, id) -> {
            TdlibClient.TelegramChat recipient = filtered.get(position);
            dialog.dismiss();
            showForwardProgress();
            session.forwardFiles(files, recipient.chatId, (success, message) -> runOnUiThread(() -> {
                if (forwardProgressDialog != null) { forwardProgressDialog.dismiss(); forwardProgressDialog = null; }
                if (success) Toast.makeText(this, tx(files.size() == 1
                        ? "Telegram-এ ফাইল ফরওয়ার্ড হয়েছে।"
                        : "Telegram-এ নির্বাচিত ফাইলগুলো forward হয়েছে।"), Toast.LENGTH_SHORT).show();
                else showError(message == null || message.isEmpty() ? "ফাইলটি forward করা যায়নি।" : message);
                if (success && "photos".equals(activePage)) {
                    selectedPhotoMessageIds.clear();
                    updateAllPhotoViewerControls();
                    renderAppKeepingScroll();
                }
            }));
        });
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                String query = s.toString().trim().toLowerCase(Locale.ROOT);
                filtered.clear();
                for (TdlibClient.TelegramChat chat : chats) {
                    if (query.isEmpty() || chat.title.toLowerCase(Locale.ROOT).contains(query)) filtered.add(chat);
                }
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(android.text.Editable editable) { }
        });
        dialog.show();
    }

    private void showForwardProgress() {
        ProgressBar progress = new ProgressBar(this);
        LinearLayout holder = new LinearLayout(this);
        holder.setGravity(Gravity.CENTER); holder.setPadding(dp(24), dp(20), dp(24), dp(20));
        holder.addView(progress, new LinearLayout.LayoutParams(dp(36), dp(36)));
        forwardProgressDialog = new AlertDialog.Builder(this).setTitle(tx("Telegram-এ forward হচ্ছে…"))
                .setView(holder).setCancelable(false).create();
        forwardProgressDialog.show();
    }

    private void addBottomItem(LinearLayout nav, String label, String key) {
        boolean selected = activePage.equals(key);
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, dp(4), 0, dp(3));
        item.setBackground(rounded(selected ? Color.rgb(18, 43, 67) : Color.TRANSPARENT, 15,
                selected ? Color.rgb(22, 80, 111) : Color.TRANSPARENT));
        RealisticNavIcon symbol = new RealisticNavIcon(this, key, PRIMARY);
        TextView title = new TextView(this);
        title.setText(label);
        title.setTextSize(10);
        title.setGravity(Gravity.CENTER);
        title.setTextColor(selected ? PRIMARY : MUTED);
        title.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        item.addView(symbol, new LinearLayout.LayoutParams(dp(31), dp(31)));
        item.addView(title, new LinearLayout.LayoutParams(-1, dp(18)));
        item.setOnClickListener(v -> {
            if (!"photos".equals(key)) {
                selectedPhotoMessageIds.clear();
                updateAllPhotoViewerControls();
            }
            activePage = key;
            settingsSection = "";
            currentFolderId = "";
            currentFileCategory = "";
            renderApp();
            if ("photos".equals(key) || "drive".equals(key)) refreshFileList();
        });
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1f));
    }

    private void showCreateMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        if ("drive".equals(activePage)) {
            if (currentFolderId.isEmpty()) menu.getMenu().add(0, 2, 0, tx("Create folder"));
            else menu.getMenu().add(0, 1, 0, tx("Upload file"));
        } else {
            menu.getMenu().add(0, 1, 0, tx("Upload file"));
            menu.getMenu().add(0, 2, 1, tx("Create folder"));
            menu.getMenu().add(0, 3, 2, tx("Back up a folder"));
        }
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) chooseUpload();
            else if (item.getItemId() == 2) promptCreateFolder();
            else if (item.getItemId() == 3) chooseBackupFolder();
            return true;
        });
        menu.show();
    }

    private void addFolderRow(TdlibClient.StoredFolder folder) {
        LinearLayout row = makeCard();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = new TextView(this); icon.setText("📁"); icon.setTextSize(19); icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(42), dp(44)));
        LinearLayout words = new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this); name.setText(folder.name); name.setTag("cloudnest_literal"); name.setTextColor(TEXT); name.setTypeface(Typeface.DEFAULT, Typeface.BOLD); name.setTextSize(14);
        TextView sub = new TextView(this); sub.setText(folder.isBroadcastChannel ? "Legacy Telegram channel · Tap to open" : "Private Telegram group · Tap to open"); sub.setTextColor(MUTED); sub.setTextSize(12);
        words.addView(name); words.addView(sub); row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setOnClickListener(v -> { currentFolderId = folder.id; renderApp(); });
        addCardView(row);
    }

    private void addFileRow(TdlibClient.StoredFile file) {
        LinearLayout row = makeCard();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = new TextView(this);
        icon.setText(fileIcon(file)); icon.setTextSize(16); icon.setTextColor(PRIMARY);
        icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));
        LinearLayout words = new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL);
        TextView name = new TextView(this); name.setText(file.name); name.setTag("cloudnest_literal"); name.setTextColor(TEXT); name.setTypeface(Typeface.DEFAULT, Typeface.BOLD); name.setTextSize(14); name.setMaxLines(1); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        TextView sub = new TextView(this); sub.setText(formatSize(file.size) + "  ·  " + formatDate(file.createdAt * 1000L)); sub.setTextColor(MUTED); sub.setTextSize(12);
        words.addView(name); words.addView(sub);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView download = new TextView(this); download.setText("↓"); download.setTextColor(PRIMARY); download.setTextSize(23); download.setGravity(Gravity.CENTER);
        download.setOnClickListener(v -> chooseDownload(file));
        row.addView(download, new LinearLayout.LayoutParams(dp(38), dp(44)));
        TextView more = new TextView(this); more.setText("⋮"); more.setTextColor(MUTED); more.setTextSize(22); more.setGravity(Gravity.CENTER);
        more.setOnClickListener(v -> showFileMenu(more, file));
        row.addView(more, new LinearLayout.LayoutParams(dp(28), dp(44)));
        row.setOnClickListener(v -> openFile(file));
        addCardView(row);
    }

    private void showFileMenu(View anchor, TdlibClient.StoredFile file) {
        showFileMenu(anchor, file, true);
    }

    private void showFileMenu(View anchor, TdlibClient.StoredFile file, boolean includeMediaActions) {
        PopupMenu menu = new PopupMenu(this, anchor);
        if (includeMediaActions) {
            menu.getMenu().add(0, 1, 0, tx("Open"));
            menu.getMenu().add(0, 2, 1, tx("Download to phone"));
            menu.getMenu().add(0, 3, 2, tx("Share"));
            menu.getMenu().add(0, 4, 3, tx("Forward to Telegram"));
        }
        if (file.cloudNestManaged) {
            menu.getMenu().add(0, 5, 4, tx("Rename"));
            if (file.folderId == null || !file.folderId.startsWith("tg:")) menu.getMenu().add(0, 6, 5, tx("Move to folder"));
        }
        if (includeMediaActions) menu.getMenu().add(0, 7, 6, tx("Delete"));
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == 1) openFile(file);
            else if (item.getItemId() == 2) chooseDownload(file);
            else if (item.getItemId() == 3) shareFile(file);
            else if (item.getItemId() == 4) showForwardRecipients(file);
            else if (item.getItemId() == 5) promptRename(file);
            else if (item.getItemId() == 6) promptMove(file);
            else if (item.getItemId() == 7) confirmDeleteFile(file);
            return true;
        });
        menu.show();
    }

    private void confirmDeleteFile(TdlibClient.StoredFile file) {
        new AlertDialog.Builder(this)
                .setTitle(tx("Telegram থেকে ফাইল মুছবেন?"))
                .setMessage(tx("“" + file.name + "” Telegram storage থেকে মুছে যাবে। এই কাজটি ফিরিয়ে আনা যাবে না।"))
                .setNegativeButton(tx("Cancel"), null)
                .setPositiveButton(tx("Delete"), (dialog, which) -> session.deleteFile(file, (success, message) ->
                        runOnUiThread(() -> {
                            if (success) { Toast.makeText(this, tx(message), Toast.LENGTH_SHORT).show(); session.loadFiles(); }
                            else showError(message);
                        })))
                .show();
    }

    private void promptCreateFolder() {
        Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(19), dp(20), dp(18));
        card.setBackground(rounded(SURFACE, 22, DIVIDER));

        LinearLayout headingRow = new LinearLayout(this);
        headingRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView folderGlyph = new TextView(this);
        folderGlyph.setText("📁");
        folderGlyph.setTextSize(25);
        folderGlyph.setGravity(Gravity.CENTER);
        folderGlyph.setBackground(rounded(PRIMARY_LIGHT, 15, DIVIDER));
        headingRow.addView(folderGlyph, new LinearLayout.LayoutParams(dp(50), dp(50)));

        LinearLayout headingText = new LinearLayout(this);
        headingText.setOrientation(LinearLayout.VERTICAL);
        headingText.setPadding(dp(12), 0, 0, 0);
        TextView title = new TextView(this);
        title.setText(tx("নতুন ফোল্ডার"));
        title.setTextColor(TEXT);
        title.setTextSize(19);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        TextView subtitle = new TextView(this);
        subtitle.setText(tx("Telegram private group"));
        subtitle.setTextColor(PRIMARY);
        subtitle.setTextSize(12);
        subtitle.setPadding(0, dp(3), 0, 0);
        headingText.addView(title);
        headingText.addView(subtitle);
        headingRow.addView(headingText, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(headingRow);

        View separator = new View(this);
        separator.setBackgroundColor(DIVIDER);
        LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(-1, dp(1));
        separatorParams.setMargins(0, dp(16), 0, dp(14));
        card.addView(separator, separatorParams);

        LinearLayout details = new LinearLayout(this);
        details.setGravity(Gravity.TOP);
        details.setPadding(dp(12), dp(11), dp(12), dp(11));
        details.setBackground(rounded(CANVAS, 13, DIVIDER));
        TextView lock = new TextView(this);
        lock.setText("🔒");
        lock.setTextSize(17);
        lock.setGravity(Gravity.CENTER);
        details.addView(lock, new LinearLayout.LayoutParams(dp(30), dp(30)));
        TextView description = new TextView(this);
        description.setText(tx("নাম দিলে Telegram-এ [TGDrive] prefix-সহ private group তৈরি হবে। এই folder-এর ফাইল ওই group-এ থাকবে। Invite link দিয়ে যোগদানের অনুরোধ এলে আপনাকে approve করতে হবে।"));
        description.setTextColor(MUTED);
        description.setTextSize(12);
        description.setLineSpacing(dp(2), 1f);
        description.setPadding(dp(8), 0, 0, 0);
        details.addView(description, new LinearLayout.LayoutParams(0, -2, 1f));
        card.addView(details);

        TextView fieldLabel = new TextView(this);
        fieldLabel.setText(tx("ফোল্ডারের নাম"));
        fieldLabel.setTextColor(TEXT);
        fieldLabel.setTextSize(13);
        fieldLabel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        fieldLabel.setPadding(dp(2), dp(16), 0, dp(7));
        card.addView(fieldLabel);

        EditText name = new EditText(this);
        name.setSingleLine(true);
        name.setTextColor(TEXT);
        name.setHintTextColor(MUTED);
        name.setHint(tx("এখানে নাম লিখুন"));
        name.setTextSize(15);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setImeOptions(EditorInfo.IME_ACTION_DONE);
        name.setPadding(dp(13), dp(11), dp(13), dp(11));
        name.setBackground(rounded(CANVAS, 12, DIVIDER));
        name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        card.addView(name, new LinearLayout.LayoutParams(-1, dp(50)));

        LinearLayout helperRow = new LinearLayout(this);
        helperRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView error = new TextView(this);
        error.setTextColor(RED);
        error.setTextSize(11);
        error.setVisibility(View.GONE);
        helperRow.addView(error, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView count = new TextView(this);
        count.setText("0 / 100");
        count.setTextColor(MUTED);
        count.setTextSize(10);
        count.setGravity(Gravity.RIGHT);
        helperRow.addView(count);
        LinearLayout.LayoutParams helperParams = new LinearLayout.LayoutParams(-1, -2);
        helperParams.setMargins(dp(3), dp(5), dp(3), dp(3));
        card.addView(helperRow, helperParams);
        name.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int countChars) {
                count.setText(s.length() + " / 100");
                if (s.toString().trim().length() > 0) {
                    error.setVisibility(View.GONE);
                    name.setBackground(rounded(CANVAS, 12, DIVIDER));
                }
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.RIGHT);
        actions.setPadding(0, dp(10), 0, 0);
        TextView cancel = new TextView(this);
        cancel.setText(tx("বাতিল"));
        cancel.setTextColor(TEXT);
        cancel.setTextSize(13);
        cancel.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(rounded(CANVAS, 12, DIVIDER));
        actions.addView(cancel, new LinearLayout.LayoutParams(dp(94), dp(46)));
        TextView create = new TextView(this);
        create.setText(tx("ফোল্ডার তৈরি করুন"));
        create.setTextColor(contrastingText(PRIMARY));
        create.setTextSize(13);
        create.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        create.setGravity(Gravity.CENTER);
        create.setBackground(rounded(PRIMARY, 12, PRIMARY));
        LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(dp(140), dp(46));
        createParams.leftMargin = dp(9);
        actions.addView(create, createParams);
        card.addView(actions);

        cancel.setOnClickListener(v -> dialog.dismiss());
        create.setOnClickListener(v -> {
            String value = name.getText().toString().trim();
            if (value.isEmpty()) {
                error.setText(tx("নাম খালি রাখা যাবে না।"));
                error.setVisibility(View.VISIBLE);
                name.setBackground(rounded(CANVAS, 12, RED));
                name.requestFocus();
                return;
            }
            error.setVisibility(View.GONE);
            create.setEnabled(false);
            cancel.setEnabled(false);
            dialog.setCancelable(false);
            create.setText(tx("গ্রুপ তৈরি হচ্ছে…"));
            create.setTextColor(contrastingText(PRIMARY));
            String id = UUID.randomUUID().toString();
            session.createFolder(id, value, (success, folder, result) -> runOnUiThread(() -> {
                if (success && folder != null) {
                    dialog.dismiss();
                    activePage = "drive";
                    currentFolderId = folder.id;
                    currentFileCategory = "";
                    renderStorageHome(result);
                } else if (!isFinishing()) {
                    dialog.setCancelable(true);
                    create.setEnabled(true);
                    cancel.setEnabled(true);
                    create.setText(tx("ফোল্ডার তৈরি করুন"));
                    error.setText(tx(result == null || result.isEmpty() ? "Telegram private group তৈরি করা যায়নি।" : result));
                    error.setVisibility(View.VISIBLE);
                }
            }));
        });

        dialog.setContentView(card);
        dialog.setCancelable(true);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.68f;
            params.width = Math.min(getResources().getDisplayMetrics().widthPixels - dp(32), dp(480));
            params.height = WindowManager.LayoutParams.WRAP_CONTENT;
            params.gravity = Gravity.CENTER;
            params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
            window.setAttributes(params);
        }
    }

    private void promptRename(TdlibClient.StoredFile file) {
        EditText name = new EditText(this); name.setSingleLine(true); name.setText(file.name); name.setSelection(name.length());
        new AlertDialog.Builder(this).setTitle(tx("Rename file")).setView(name).setNegativeButton(tx("Cancel"), null)
                .setPositiveButton(tx("Save"), (dialog, which) -> session.editFileMetadata(file, file.folderId, name.getText().toString().trim(),
                        (success, result) -> runOnUiThread(() -> { if (success) renderStorageHome(result); else showError(result); }))).show();
    }

    private void promptMove(TdlibClient.StoredFile file) {
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<String> ids = new ArrayList<>();
        labels.add(tx("My Drive")); ids.add("");
        for (TdlibClient.StoredFolder folder : remoteFolders) {
            if (!folder.isTelegramChannel()) { labels.add(folder.name); ids.add(folder.id); }
        }
        String[] choices = labels.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle(tx("Move to folder")).setItems(choices, (dialog, which) ->
                session.editFileMetadata(file, ids.get(which), file.name,
                        (success, result) -> runOnUiThread(() -> { if (success) renderStorageHome(result); else showError(result); }))).show();
    }

    private void addBackupSourceRow(LinearLayout host, BackupStore.Source source, boolean last) {
        LinearLayout row = makeCard();
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView icon = new TextView(this); icon.setText("📁"); icon.setTextSize(19); icon.setGravity(Gravity.CENTER);
        row.addView(icon, new LinearLayout.LayoutParams(dp(40), dp(44)));
        TextView name = new TextView(this); name.setText(source.name); name.setTag("cloudnest_literal"); name.setTextColor(TEXT); name.setTextSize(14);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView remove = new TextView(this); remove.setText("সরান"); remove.setTextColor(RED); remove.setTextSize(13);
        remove.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(tx("ফোল্ডার সরাবেন?"))
                .setMessage(tx("CloudNest এই ফোল্ডারের অনুমতি ছেড়ে দেবে। Telegram-এ আগে ব্যাকআপ হওয়া ফাইল মুছবে না।"))
                .setNegativeButton(tx("Cancel"), null).setPositiveButton(tx("Remove"), (d, w) -> removeBackupSource(source)).show());
        row.addView(remove);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(last ? 10 : 6);
        host.addView(row, params);
    }

    private void removeBackupSource(BackupStore.Source source) {
        Uri uri = Uri.parse(source.uri);
        try { getContentResolver().releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION); }
        catch (Exception ignored) { }
        AutoBackupScheduler.cancelSource(this, source.uri);
        new BackupStore(this).removeSource(source.uri);
        AutoBackupScheduler.cancel(this);
        if (BackupSettings.isEnabled(this)) AutoBackupScheduler.schedule(this);
        renderStorageHome("");
    }

    private void addChoice(LinearLayout row, String label, String value) {
        boolean selected = value.equals(BackupSettings.getQuality(this));
        TextView chip = new TextView(this);
        chip.setText(label); chip.setTextSize(12); chip.setGravity(Gravity.CENTER); chip.setTextColor(selected ? PRIMARY : TEXT);
        chip.setPadding(dp(10), dp(9), dp(10), dp(9));
        chip.setBackground(rounded(selected ? PRIMARY_LIGHT : SURFACE, 24, selected ? PRIMARY : DIVIDER));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, dp(40), 1f); p.setMargins(0, 0, dp(8), 0);
        row.addView(chip, p);
        chip.setOnClickListener(v -> { BackupSettings.setQuality(this, value); renderStorageHome(""); });
    }

    private void addSectionTitle(String title, String subtitle) {
        addText(title, 22, TEXT, true, 0, 4);
        addText(subtitle, 13, MUTED, false, 0, 12);
    }

    private void addEmptyState(String title, String subtitle) {
        LinearLayout empty = new LinearLayout(this); empty.setOrientation(LinearLayout.VERTICAL); empty.setGravity(Gravity.CENTER);
        empty.setPadding(dp(16), dp(42), dp(16), dp(42));
        TextView heading = new TextView(this); heading.setText(title); heading.setTextColor(TEXT); heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD); heading.setTextSize(15); heading.setGravity(Gravity.CENTER);
        TextView detail = new TextView(this); detail.setText(subtitle); detail.setTextColor(MUTED); detail.setTextSize(13); detail.setGravity(Gravity.CENTER); detail.setPadding(0, dp(8), 0, 0);
        empty.addView(heading); empty.addView(detail);
        page.addView(empty, new LinearLayout.LayoutParams(-1, -2));
    }

    private void addBanner(String message) {
        TextView text = new TextView(this); text.setText(message); text.setTextColor(PRIMARY); text.setTextSize(13);
        text.setPadding(dp(12), dp(10), dp(12), dp(10)); text.setBackground(rounded(PRIMARY_LIGHT, 12, PRIMARY_LIGHT));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = dp(10); page.addView(text, p);
    }

    private LinearLayout makeCard() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setPadding(dp(12), dp(8), dp(10), dp(8));
        card.setBackground(rounded(SURFACE, 12, DIVIDER));
        return card;
    }

    private void addCardView(View card) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(8);
        page.addView(card, p);
    }

    private void addCard(String title, String body) {
        LinearLayout card = new LinearLayout(this); card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14)); card.setBackground(rounded(SURFACE, 12, DIVIDER));
        TextView heading = new TextView(this); heading.setText(title); heading.setTextSize(15); heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD); heading.setTextColor(TEXT);
        TextView detail = new TextView(this); detail.setText(body); detail.setTextSize(13); detail.setTextColor(MUTED); detail.setLineSpacing(dp(3), 1f); detail.setPadding(0, dp(7), 0, 0);
        card.addView(heading); card.addView(detail);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = dp(10); page.addView(card, p);
    }

    private void addText(String text, int size, int color, boolean bold, int top, int bottom) {
        TextView view = new TextView(this); view.setText(text); view.setTextSize(size); view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        view.setLineSpacing(dp(2), 1f); view.setPadding(0, dp(top), 0, dp(bottom)); page.addView(view);
    }

    private void addBrand() {
        TextView brand = new TextView(this); brand.setText("☁  CloudNest"); brand.setTextColor(PRIMARY); brand.setTextSize(20);
        brand.setTypeface(Typeface.DEFAULT, Typeface.BOLD); brand.setPadding(0, 0, 0, dp(38)); page.addView(brand);
    }

    private EditText addInput(String hint, int type, int imeAction) {
        EditText field = new EditText(this); field.setSingleLine(true); field.setTextColor(TEXT); field.setHintTextColor(MUTED);
        field.setHint(hint); field.setTextSize(16); field.setInputType(type); field.setImeOptions(imeAction);
        field.setPadding(dp(14), dp(12), dp(14), dp(12)); field.setBackground(rounded(SURFACE, 8, DIVIDER));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.bottomMargin = dp(14); page.addView(field, p); return field;
    }

    private void addButton(String label, View.OnClickListener click) { addActionButton(label, click, PRIMARY, Color.WHITE); }
    private void addButtonSecondary(String label, View.OnClickListener click) { addActionButton(label, click, PRIMARY_LIGHT, PRIMARY); }

    private void addActionButton(String label, View.OnClickListener click, int bg, int fg) {
        Button button = new Button(this); button.setText(label); button.setTextColor(fg); button.setTextSize(14); button.setAllCaps(false);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD); button.setBackgroundTintList(android.content.res.ColorStateList.valueOf(bg));
        button.setOnClickListener(click); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, dp(48)); p.bottomMargin = dp(8); page.addView(button, p);
    }

    private void addStatus(String message, boolean centered) {
        if (message == null || message.isEmpty()) return;
        TextView view = new TextView(this); view.setText(message); view.setTextColor(PRIMARY); view.setTextSize(14);
        view.setGravity(centered ? Gravity.CENTER : Gravity.START); view.setPadding(0, dp(10), 0, dp(8)); page.addView(view); transientStatus = view;
    }

    private void showError(String message) {
        if (message == null || message.isEmpty()) return;
        String displayMessage = tx(message);
        if (transientStatus != null) { transientStatus.setText(displayMessage); transientStatus.setTextColor(RED); return; }
        Toast.makeText(this, displayMessage, Toast.LENGTH_LONG).show();
    }

    private void setBusy(String message) {
        if (transientStatus == null) addStatus(tx(message), false);
        else { transientStatus.setText(tx(message)); transientStatus.setTextColor(PRIMARY); }
    }

    private void beginLoginPage() {
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(CANVAS);
        page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(24), dp(28), dp(24), dp(32));
        transientStatus = null; scroll.addView(page); setContentView(scroll);
    }

    private void finishLoginPage() {
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        applyLanguage(page);
    }

    private void applyCurrentLanguage() {
        if (appRoot != null) applyLanguage(appRoot);
        else if (page != null) applyLanguage(page);
    }

    private String tx(String value) { return UiLanguage.text(this, value); }

    private void applyLanguage(View view) {
        if ("cloudnest_literal".equals(view.getTag())) {
            // File and folder names are user data. Never translate them.
        } else if (view instanceof EditText) {
            EditText editText = (EditText) view;
            CharSequence hint = editText.getHint();
            if (hint != null) editText.setHint(UiLanguage.text(this, hint.toString()));
        } else if (view instanceof TextView) {
            TextView textView = (TextView) view;
            CharSequence text = textView.getText();
            if (text != null) textView.setText(UiLanguage.text(this, text.toString()));
        }
        CharSequence description = view.getContentDescription();
        if (description != null) view.setContentDescription(UiLanguage.text(this, description.toString()));
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) applyLanguage(group.getChildAt(i));
        }
    }

    private void chooseUpload() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE); intent.setType("*/*");
        startActivityForResult(intent, PICK_UPLOAD);
    }

    private void chooseBackupFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_BACKUP_FOLDER);
    }

    private void requestBackupNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS}, 4101);
        }
    }

    private void chooseDownload(TdlibClient.StoredFile file) {
        pendingDownloadFile = file;
        pendingDownloadDestination = null;
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT); intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(resolvedMimeType(file));
        intent.putExtra(Intent.EXTRA_TITLE, file.name); startActivityForResult(intent, PICK_DOWNLOAD);
    }

    private void beginBulkDownload(List<TdlibClient.StoredFile> files) {
        pendingBulkDownloadFiles = new ArrayList<>(files);
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        startActivityForResult(intent, PICK_BULK_DOWNLOAD_FOLDER);
    }

    private void startBulkDownload(Uri folderUri, int flags) {
        if (pendingBulkDownloadFiles == null || pendingBulkDownloadFiles.isEmpty()) return;
        int persistedFlags = flags & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try { getContentResolver().takePersistableUriPermission(folderUri, persistedFlags); }
        catch (SecurityException error) {
            pendingBulkDownloadFiles = null;
            showError("এই folder-এ ফাইল লেখার অনুমতি পাওয়া যায়নি। আবার folder বেছে নিন।");
            return;
        }
        activeBulkDownload = new BulkDownloadState(pendingBulkDownloadFiles, folderUri);
        pendingBulkDownloadFiles = null;
        renderAppKeepingScroll();
        downloadNextBulkFile(activeBulkDownload);
    }

    private void downloadNextBulkFile(BulkDownloadState state) {
        if (activeBulkDownload != state) return;
        if (state.nextIndex >= state.files.size()) {
            activeBulkDownload = null;
            selectedPhotoMessageIds.clear();
            updateAllPhotoViewerControls();
            renderAppKeepingScroll();
            Toast.makeText(this, tx(state.savedCount + "টি ডাউনলোড হয়েছে, " + state.failedCount + "টি ব্যর্থ হয়েছে।"), Toast.LENGTH_LONG).show();
            return;
        }
        TdlibClient.StoredFile file = state.files.get(state.nextIndex);
        state.currentFile = file;
        Toast.makeText(this, tx((state.nextIndex + 1) + "/" + state.files.size() + "  “" + file.name + "” ডাউনলোড হচ্ছে…"), Toast.LENGTH_SHORT).show();
        session.downloadFile(file.fileId, file.name);
    }

    private void handleBulkDownloadFile(BulkDownloadState state, int fileId, String sourcePath) {
        if (activeBulkDownload != state || state.currentFile == null || state.currentFile.fileId != fileId) return;
        TdlibClient.StoredFile file = state.currentFile;
        state.currentFile = null;
        requestedLegacyPreviews.remove(fileId);
        legacyPreviewInFlight.remove(fileId);
        new Thread(() -> {
            boolean saved = false;
            try (InputStream in = new java.io.FileInputStream(sourcePath)) {
                Uri parent = treeParentDocumentUri(state.folderUri);
                Uri destination = createUniqueDocument(parent, resolvedMimeType(file), file.name);
                try (OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
                    if (out == null) throw new IllegalStateException("document not writable");
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
                saved = true;
            } catch (Exception ignored) { }
            boolean completed = saved;
            runOnUiThread(() -> {
                if (activeBulkDownload != state) return;
                if (completed) state.savedCount++; else state.failedCount++;
                state.nextIndex++;
                downloadNextBulkFile(state);
            });
        }, "cloudnest-bulk-download").start();
    }

    private Uri treeParentDocumentUri(Uri treeUri) {
        String documentId = DocumentsContract.getTreeDocumentId(treeUri);
        return DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId);
    }

    private Uri createUniqueDocument(Uri parent, String mimeType, String displayName) throws Exception {
        String safe = safeName(displayName);
        int dot = safe.lastIndexOf('.');
        String stem = dot > 0 ? safe.substring(0, dot) : safe;
        String extension = dot > 0 ? safe.substring(dot) : "";
        Exception lastError = null;
        for (int attempt = 1; attempt <= 100; attempt++) {
            String name = attempt == 1 ? safe : stem + " (" + attempt + ")" + extension;
            try {
                Uri created = DocumentsContract.createDocument(getContentResolver(), parent, mimeType, name);
                if (created != null) return created;
            } catch (Exception error) { lastError = error; }
        }
        if (lastError != null) throw lastError;
        throw new IllegalStateException("No available document name");
    }

    private void beginBulkShare(List<TdlibClient.StoredFile> files) {
        activeBulkShare = new BulkShareState(new ArrayList<>(files));
        renderAppKeepingScroll();
        shareNextBulkFile(activeBulkShare);
    }

    private void shareNextBulkFile(BulkShareState state) {
        if (activeBulkShare != state) return;
        while (state.nextIndex < state.files.size()) {
            TdlibClient.StoredFile file = state.files.get(state.nextIndex);
            File cached = cachedOpenFile(file);
            if (!cached.isFile() || cached.length() == 0) break;
            state.uris.add(FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", cached));
            state.nextIndex++;
        }
        if (state.nextIndex >= state.files.size()) {
            activeBulkShare = null;
            selectedPhotoMessageIds.clear();
            updateAllPhotoViewerControls();
            renderAppKeepingScroll();
            launchMultipleShare(state);
            return;
        }
        TdlibClient.StoredFile file = state.files.get(state.nextIndex);
        state.currentFile = file;
        Toast.makeText(this, tx((state.nextIndex + 1) + "/" + state.files.size() + "  “" + file.name + "” শেয়ারের জন্য প্রস্তুত হচ্ছে…"), Toast.LENGTH_SHORT).show();
        session.downloadFile(file.fileId, file.name);
    }

    private void handleBulkShareFile(BulkShareState state, int fileId, String sourcePath) {
        if (activeBulkShare != state || state.currentFile == null || state.currentFile.fileId != fileId) return;
        TdlibClient.StoredFile file = state.currentFile;
        state.currentFile = null;
        requestedLegacyPreviews.remove(fileId);
        legacyPreviewInFlight.remove(fileId);
        File cached = cachedOpenFile(file);
        new Thread(() -> {
            try (InputStream in = new java.io.FileInputStream(sourcePath); OutputStream out = new FileOutputStream(cached)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                Uri shareUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", cached);
                runOnUiThread(() -> {
                    if (activeBulkShare != state) return;
                    state.uris.add(shareUri);
                    state.nextIndex++;
                    shareNextBulkFile(state);
                });
            } catch (Exception error) {
                runOnUiThread(() -> {
                    if (activeBulkShare != state) return;
                    activeBulkShare = null;
                    showError("“" + file.name + "” শেয়ারের জন্য প্রস্তুত করা যায়নি।");
                });
            }
        }, "cloudnest-bulk-share").start();
    }

    private void launchMultipleShare(BulkShareState state) {
        if (state.uris.isEmpty()) {
            showError("শেয়ার করার জন্য কোনো ফাইল তৈরি হয়নি।");
            return;
        }
        try {
            Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
            intent.setType("*/*");
            intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, state.uris);
            ClipData clip = ClipData.newUri(getContentResolver(), "CloudNest files", state.uris.get(0));
            for (int i = 1; i < state.uris.size(); i++) clip.addItem(new ClipData.Item(state.uris.get(i)));
            intent.setClipData(clip);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, tx("নির্বাচিত ফাইল শেয়ার")));
        } catch (ActivityNotFoundException error) {
            showError("একাধিক ফাইল শেয়ার করার অ্যাপ পাওয়া যায়নি।");
        }
    }

    private void confirmDeleteSelected(List<TdlibClient.StoredFile> files) {
        new AlertDialog.Builder(this)
                .setTitle(tx("নির্বাচিত ফাইলগুলো ডিলিট করবেন?"))
                .setMessage(tx(files.size() + "টি ফাইল Telegram storage থেকে স্থায়ীভাবে মুছে যাবে। এই কাজ ফিরিয়ে আনা যাবে না।"))
                .setNegativeButton(tx("বাতিল"), null)
                .setPositiveButton(tx("ডিলিট"), (dialog, which) -> session.deleteFiles(files, (success, message) -> runOnUiThread(() -> {
                    if (success) {
                        dismissPhotoViewersForFiles(files);
                        selectedPhotoMessageIds.clear();
                        updateAllPhotoViewerControls();
                        Toast.makeText(this, tx(message), Toast.LENGTH_LONG).show();
                        renderAppKeepingScroll();
                    } else showError(message);
                })))
                .show();
    }

    private void dismissPhotoViewersForFiles(List<TdlibClient.StoredFile> files) {
        if (files == null) return;
        for (TdlibClient.StoredFile file : files) {
            PhotoViewerState viewer = openPhotoViewers.remove(photoMessageKey(file));
            if (viewer != null && viewer.dialog.isShowing()) viewer.dialog.dismiss();
        }
    }

    private void openFile(TdlibClient.StoredFile file) {
        String mimeType = resolvedMimeType(file);
        if (mimeType.startsWith("video/")) {
            showStreamingVideoViewer(file);
            return;
        }
        File cached = cachedOpenFile(file);
        if (mimeType.startsWith("image/")) {
            String viewerKey = photoMessageKey(file);
            PhotoViewerState existing = openPhotoViewers.get(viewerKey);
            if (existing != null && existing.dialog.isShowing()) return;
            int previewFileId = file.thumbnailFileId > 0 ? file.thumbnailFileId : file.fileId;
            String previewKey = previewKeyFor(file);
            Bitmap preview = thumbnails.get(previewKey);
            PhotoViewerState viewer = showInstantPhotoViewer(file, preview, previewFileId, previewKey);
            openPhotoViewers.put(viewerKey, viewer);
            File cachedPreview = findCachedPreviewFile(previewKey);
            if (preview == null && cachedPreview.isFile()) loadPreviewIntoViewer(viewer, cachedPreview, viewer.generation);
            if (file.thumbnailFileId > 0 && preview == null) session.downloadThumbnail(file.thumbnailFileId);
            if (isUsableCachedFile(file, cached)) loadCachedFullPhoto(viewer, cached, viewer.generation);
            else requestFullPhoto(viewer, file);
            return;
        }
        prepareFileAction(file, ACTION_VIEW_FILE);
    }

    private void shareFile(TdlibClient.StoredFile file) { prepareFileAction(file, ACTION_SHARE_FILE); }

    private void prepareFileAction(TdlibClient.StoredFile file, String action) {
        File cached = cachedOpenFile(file);
        if (isUsableCachedFile(file, cached)) {
            launchFileAction(cached, file.name, resolvedMimeType(file), action);
            return;
        }
        java.util.concurrent.ConcurrentLinkedQueue<PendingFileAction> actions = pendingFileActions.computeIfAbsent(
                file.fileId, ignored -> new java.util.concurrent.ConcurrentLinkedQueue<>());
        actions.add(new PendingFileAction(file, action));
        Toast.makeText(this, tx(action.equals(ACTION_SHARE_FILE) ? "শেয়ারের জন্য ফাইল নামানো হচ্ছে…" : "ফাইলটি খোলার জন্য নামানো হচ্ছে…"), Toast.LENGTH_SHORT).show();
        session.downloadFile(file.fileId, file.name);
    }

    private boolean isUsableCachedFile(TdlibClient.StoredFile file, File cached) {
        if (!cached.isFile() || cached.length() <= 0) return false;
        if (file.size > 0 && cached.length() < file.size) {
            // Discard a stale or partial cache entry instead of enlarging it as if it were original media.
            cached.delete();
            return false;
        }
        cached.setLastModified(System.currentTimeMillis());
        return true;
    }

    private File cachedOpenFile(TdlibClient.StoredFile file) {
        File directory = new File(getCacheDir(), "cloudnest_open");
        if (!directory.exists()) directory.mkdirs();
        return new File(directory, file.chatId + "_" + file.messageId + "_" + file.fileId + "_" + safeName(file.name));
    }

    private void handleDownloadedFile(int fileId, String sourcePath) {
        for (Map.Entry<String, TdlibClient.StoredFile> entry : pendingPhotoDownloads.entrySet()) {
            TdlibClient.StoredFile photo = entry.getValue();
            if (photo.fileId == fileId && pendingPhotoDownloads.remove(entry.getKey(), photo)) {
                stageDownloadedPhoto(photo, sourcePath);
            }
        }
        java.util.concurrent.ConcurrentLinkedQueue<PendingFileAction> actions = pendingFileActions.remove(fileId);
        if (actions != null) {
            PendingFileAction action;
            while ((action = actions.poll()) != null) stagePendingFileAction(action, sourcePath);
        }
        copyDownloadedFile(fileId, sourcePath);
    }

    private void stagePendingFileAction(PendingFileAction action, String sourcePath) {
        TdlibClient.StoredFile file = action.file;
        String mimeType = resolvedMimeType(file);
        File cached = cachedOpenFile(file);
        new Thread(() -> {
            try (InputStream in = new java.io.FileInputStream(sourcePath); OutputStream out = new FileOutputStream(cached)) {
                byte[] buffer = new byte[64 * 1024]; int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                scheduleMediaCachePrune(cached);
                Bitmap preview = mimeType.startsWith("image/") ? decodePreview(sourcePath) : null;
                runOnUiThread(() -> {
                    if (preview != null) cachePreviewForFile(file, preview);
                    launchFileAction(cached, file.name, mimeType, action.action);
                });
            } catch (Exception error) {
                cached.delete();
                runOnUiThread(() -> showError("ফাইলটি খোলা বা শেয়ার করা যায়নি। আবার চেষ্টা করুন।"));
            }
        }, "cloudnest-stage-open").start();
    }

    private void stageDownloadedPhoto(TdlibClient.StoredFile photo, String sourcePath) {
        File cached = cachedOpenFile(photo);
        String photoKey = photoMessageKey(photo);
        PhotoViewerState requestedViewer = openPhotoViewers.get(photoKey);
        long requestedGeneration = requestedViewer == null ? -1 : requestedViewer.generation;
        if (requestedViewer == null) return;
        thumbnailDecoder.execute(() -> {
            try {
                File temporary = new File(cached.getParentFile(), cached.getName() + "." + UUID.randomUUID() + ".tmp");
                try (InputStream in = new java.io.FileInputStream(sourcePath);
                     OutputStream out = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
                // TDLib only reports this callback after it marks the local file
                // complete. PhotoSize.size can differ from the local representation,
                // so treating a smaller local byte count as corruption rejected valid
                // Telegram images on some accounts/media types.
                if (!temporary.isFile() || temporary.length() == 0) throw new java.io.IOException("Empty Telegram image");
                if (cached.exists()) cached.delete();
                if (!temporary.renameTo(cached)) throw new java.io.IOException("Could not cache image");
                scheduleMediaCachePrune(cached);

                Bitmap preview = decodePreview(cached.getAbsolutePath());
                Bitmap fullImage = isCurrentPhotoRequest(requestedViewer, photoKey, requestedGeneration)
                        ? decodeViewerImage(cached) : null;
                if (preview != null) cachePreviewForFile(photo, preview);
                runOnUiThread(() -> {
                    PhotoViewerState viewer = openPhotoViewers.get(photoMessageKey(photo));
                    if (viewer != requestedViewer || !viewer.dialog.isShowing()
                            || viewer.generation != requestedGeneration) return;
                    if (fullImage != null) {
                        viewer.image.setAlpha(0.82f);
                        viewer.image.setImageBitmap(fullImage);
                        viewer.image.animate().alpha(1f).setDuration(220).start();
                        viewer.loading.setVisibility(View.GONE);
                        viewer.loading.setOnClickListener(null);
                        viewer.loading.setClickable(false);
                        viewer.retrying = false;
                        viewer.fullResolutionLoaded = true;
                    } else {
                        handlePhotoLoadFailure(viewer, photo, "ছবিটি পড়া যায়নি।");
                    }
                });
            } catch (Exception error) {
                cached.delete();
                runOnUiThread(() -> {
                    PhotoViewerState viewer = openPhotoViewers.get(photoMessageKey(photo));
                    if (viewer != null && viewer.dialog.isShowing()) handlePhotoLoadFailure(viewer, photo, "ছবিটি লোড করা যায়নি।");
                });
            }
        });
    }

    private void loadCachedFullPhoto(PhotoViewerState viewer, File cached, long generation) {
        thumbnailDecoder.execute(() -> {
            String photoKey = photoMessageKey(viewer.file);
            if (!isCurrentPhotoRequest(viewer, photoKey, generation)) return;
            Bitmap fullImage = decodeViewerImage(cached);
            if (fullImage == null) {
                cached.delete();
                runOnUiThread(() -> {
                    if (viewer.dialog.isShowing() && isCurrentPhotoRequest(viewer, photoKey, generation)) requestFullPhoto(viewer, viewer.file);
                });
                return;
            }
            runOnUiThread(() -> {
                if (!viewer.dialog.isShowing() || !isCurrentPhotoRequest(viewer, photoKey, generation)) return;
                viewer.image.setImageBitmap(fullImage);
                viewer.loading.setVisibility(View.GONE);
                viewer.fullResolutionLoaded = true;
            });
        });
    }

    private boolean isCurrentPhotoRequest(PhotoViewerState viewer, String key, long generation) {
        // This guard is also called from the decoder executor. Keep it limited to
        // the viewer's volatile request state; openPhotoViewers is UI-thread-owned.
        // The UI completion block performs the map identity check before painting.
        return viewer != null && generation >= 0 && viewer.generation == generation
                && key.equals(photoMessageKey(viewer.file));
    }

    private void requestFullPhoto(PhotoViewerState viewer, TdlibClient.StoredFile photo) {
        if (!viewer.dialog.isShowing() || !photoMessageKey(viewer.file).equals(photoMessageKey(photo))) return;
        pendingPhotoDownloads.put(photoMessageKey(photo), photo);
        // Escalate to a full priority download, even if the thumbnail is still being fetched.
        session.downloadFile(photo.fileId, photo.name);
    }

    private void handlePhotoLoadFailure(PhotoViewerState viewer, TdlibClient.StoredFile photo, String reason) {
        if (!viewer.dialog.isShowing() || !photoMessageKey(viewer.file).equals(photoMessageKey(photo))) return;
        if (!viewer.automaticRetryUsed) {
            viewer.automaticRetryUsed = true;
            startPhotoRetry(viewer, photo, false);
            return;
        }
        viewer.retrying = false;
        viewer.loading.setText(tx(reason + " আবার চেষ্টা করতে এখানে চাপুন।"));
        viewer.loading.setClickable(true);
        viewer.loading.setOnClickListener(v -> startPhotoRetry(viewer, photo, true));
        viewer.loading.setVisibility(View.VISIBLE);
        ensureViewerPreview(viewer, photo);
    }

    private void ensureViewerPreview(PhotoViewerState viewer, TdlibClient.StoredFile photo) {
        if (viewer.image.getDrawable() != null) return;
        Bitmap preview = thumbnails.get(viewer.previewKey);
        if (preview != null) {
            viewer.image.setImageBitmap(preview);
            return;
        }
        File cachedPreview = findCachedPreviewFile(viewer.previewKey);
        if (cachedPreview.isFile() && cachedPreview.length() > 0) {
            loadPreviewIntoViewer(viewer, cachedPreview, viewer.generation);
        } else if (photo.thumbnailFileId > 0 && session != null) {
            session.downloadThumbnail(photo.thumbnailFileId);
        }
    }

    private void handlePhotoDownloadFailure(int fileId) {
        if (fileId <= 0) return;
        for (Map.Entry<String, TdlibClient.StoredFile> entry : pendingPhotoDownloads.entrySet()) {
            TdlibClient.StoredFile photo = entry.getValue();
            if (photo.fileId != fileId || !pendingPhotoDownloads.remove(entry.getKey(), photo)) continue;
            PhotoViewerState viewer = openPhotoViewers.get(entry.getKey());
            if (viewer != null) handlePhotoLoadFailure(viewer, photo, "Telegram থেকে ছবিটি আনা যায়নি।");
        }
    }

    private void startPhotoRetry(PhotoViewerState viewer, TdlibClient.StoredFile photo, boolean manual) {
        if (!viewer.dialog.isShowing() || viewer.retrying
                || !photoMessageKey(viewer.file).equals(photoMessageKey(photo))) return;
        long generation = viewer.generation;
        viewer.retrying = true;
        viewer.loading.setText(tx(manual ? "ছবি আবার আনা হচ্ছে…" : "ছবি আবার লোড হচ্ছে…"));
        viewer.loading.setClickable(false);
        viewer.loading.setOnClickListener(null);
        viewer.loading.setVisibility(View.VISIBLE);
        cachedOpenFile(photo).delete();
        pendingPhotoDownloads.remove(photoMessageKey(photo));
        session.deleteFileFromCache(photo.fileId, (success, message) -> runOnUiThread(() -> {
            if (!viewer.dialog.isShowing() || viewer.generation != generation
                    || !photoMessageKey(viewer.file).equals(photoMessageKey(photo))) return;
            if (!success) {
                viewer.retrying = false;
                viewer.loading.setText(tx("Telegram-এর cache নতুন করে খোলা যায়নি। আবার চেষ্টা করতে এখানে চাপুন।"));
                viewer.loading.setClickable(true);
                viewer.loading.setOnClickListener(v -> startPhotoRetry(viewer, photo, true));
                return;
            }
            // Keep a usable thumbnail visible under the retry state instead of
            // blanking the viewer while Telegram rebuilds its local file cache.
            ensureViewerPreview(viewer, photo);
            requestFullPhoto(viewer, photo);
        }));
    }

    private void loadPreviewIntoViewer(PhotoViewerState viewer, File cachedPreview, long generation) {
        thumbnailDecoder.execute(() -> {
            Bitmap preview = decodePreview(cachedPreview.getAbsolutePath());
            if (preview == null) {
                cachedPreview.delete();
                if (viewer.generation == generation) thumbnails.remove(viewer.previewKey);
                // The full-resolution request is already started by openFile(); leave the
                // viewer in its loading state and let that request supply a clean image.
                return;
            }
            runOnUiThread(() -> {
                if (viewer.dialog.isShowing() && viewer.generation == generation && !viewer.fullResolutionLoaded) {
                    thumbnails.put(viewer.previewKey, preview);
                    viewer.image.setImageBitmap(preview);
                    viewer.loading.setVisibility(View.GONE);
                }
            });
        });
    }

    private void showPhotoViewerPreview(int previewFileId, Bitmap bitmap) {
        for (PhotoViewerState viewer : openPhotoViewers.values()) {
            if (viewer.previewFileId == previewFileId && viewer.dialog.isShowing() && !viewer.fullResolutionLoaded) {
                viewer.image.setImageBitmap(bitmap);
                viewer.loading.setVisibility(View.GONE);
            }
        }
    }

    private PhotoViewerState showInstantPhotoViewer(TdlibClient.StoredFile file, Bitmap preview, int previewFileId, String previewKey) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(CANVAS);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), 0, dp(12), 0);
        toolbar.setBackgroundColor(Color.rgb(24, 24, 24));
        TextView close = new TextView(this);
        close.setText("‹");
        close.setTextColor(Color.WHITE);
        close.setTextSize(32);
        close.setGravity(Gravity.CENTER);
        toolbar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(56)));
        close.setOnClickListener(v -> dialog.dismiss());
        TextView title = new TextView(this);
        title.setText(file.name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView position = new TextView(this);
        position.setTextColor(Color.rgb(180, 190, 202));
        position.setTextSize(11);
        position.setGravity(Gravity.CENTER);
        toolbar.addView(position, new LinearLayout.LayoutParams(dp(48), dp(56)));

        TextView selectionToggle = new TextView(this);
        selectionToggle.setTextColor(Color.WHITE);
        selectionToggle.setTextSize(22);
        selectionToggle.setGravity(Gravity.CENTER);
        selectionToggle.setContentDescription(tx("ছবি নির্বাচন করুন"));
        toolbar.addView(selectionToggle, new LinearLayout.LayoutParams(dp(42), dp(56)));

        TextView more = new TextView(this);
        more.setText("⋮");
        more.setTextColor(Color.WHITE);
        more.setTextSize(24);
        more.setGravity(Gravity.CENTER);
        more.setContentDescription(tx("অতিরিক্ত ফাইল অপশন"));
        toolbar.addView(more, new LinearLayout.LayoutParams(dp(36), dp(56)));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(CANVAS);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        ZoomableImageView image = new ZoomableImageView(this);
        image.setBackgroundColor(CANVAS);
        if (preview != null) image.setImageBitmap(preview);
        stage.addView(image, new FrameLayout.LayoutParams(-1, -1));

        TextView loading = new TextView(this);
        loading.setText(tx(preview == null ? "ছবি লোড হচ্ছে…" : "উচ্চ মানের ছবি লোড হচ্ছে…"));
        loading.setTextColor(Color.WHITE);
        loading.setTextSize(15);
        loading.setGravity(Gravity.CENTER);
        if (preview != null) loading.setVisibility(View.GONE);
        stage.addView(loading, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout actionRail = new LinearLayout(this);
        actionRail.setOrientation(LinearLayout.HORIZONTAL);
        actionRail.setGravity(Gravity.CENTER);
        actionRail.setPadding(dp(7), dp(6), dp(7), dp(6));
        actionRail.setBackground(rounded(Color.argb(238, 9, 19, 33), 20, Color.rgb(62, 88, 119)));
        actionRail.setElevation(dp(12));
        addViewerPhotoAction(actionRail, 1, "Download", Color.rgb(34, 132, 235));
        addViewerPhotoAction(actionRail, 2, "Share", Color.rgb(34, 161, 190));
        addViewerPhotoAction(actionRail, 4, "Forward", Color.rgb(31, 177, 125));
        addViewerPhotoAction(actionRail, 3, "Delete", Color.rgb(226, 72, 91));
        // Keep the photo actions available while viewing a single image. The
        // viewer rail should not depend on entering multi-select mode first.
        actionRail.setVisibility(View.VISIBLE);
        FrameLayout.LayoutParams actionParams = new FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        actionParams.bottomMargin = dp(22);
        stage.addView(actionRail, actionParams);

        PhotoViewerState state = new PhotoViewerState(file, previewFileId, dialog, image, loading,
                title, position, selectionToggle, actionRail, more, previewKey);
        int[] viewerActions = {1, 2, 4, 3};
        for (int i = 0; i < viewerActions.length; i++) {
            final int action = viewerActions[i];
            actionRail.getChildAt(i).setOnClickListener(v -> performPhotoViewerAction(state, action));
        }
        selectionToggle.setOnClickListener(v -> toggleViewerPhotoSelection(state));
        more.setOnClickListener(v -> showFileMenu(more, state.file, false));
        image.setOnSwipeListener(new ZoomableImageView.OnSwipeListener() {
            @Override public void onSwipeLeft() { movePhotoViewer(state, 1); }
            @Override public void onSwipeRight() { movePhotoViewer(state, -1); }
        });
        dialog.setOnDismissListener(ignored -> {
            openPhotoViewers.remove(photoMessageKey(state.file), state);
            if ("photos".equals(activePage)) {
                activityResumed = !isFinishing();
                if (photoRecycler != null) photoRecycler.post(MainActivity.this::maybeLoadVisiblePreviews);
                continueCategoryHistory(hasMoreFilesToLoad);
            }
        });
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(CANVAS));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        updatePhotoViewerControls(state);
        return state;
    }

    private void addViewerPhotoAction(LinearLayout rail, int action, String label, int color) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(2), dp(3), dp(2), dp(3));
        item.setBackground(rounded(Color.argb(46, 255, 255, 255), 12, Color.TRANSPARENT));
        item.setContentDescription(tx(label));
        FrameLayout iconHolder = new FrameLayout(this);
        iconHolder.setBackground(rounded(color, 22, Color.argb(150, 255, 255, 255)));
        PhotoActionIcon icon = new PhotoActionIcon(this, action);
        iconHolder.addView(icon, new FrameLayout.LayoutParams(dp(27), dp(27), Gravity.CENTER));
        item.addView(iconHolder, new LinearLayout.LayoutParams(dp(36), dp(36)));
        TextView text = new TextView(this);
        text.setText(tx(label));
        text.setTextColor(Color.WHITE);
        text.setTextSize(9);
        text.setGravity(Gravity.CENTER);
        text.setSingleLine(true);
        item.addView(text, new LinearLayout.LayoutParams(-1, dp(17)));
        LinearLayout.LayoutParams itemParams = new LinearLayout.LayoutParams(dp(68), dp(58));
        if (rail.getChildCount() > 0) itemParams.leftMargin = dp(3);
        rail.addView(item, itemParams);
    }

    private void performPhotoViewerAction(PhotoViewerState viewer, int action) {
        if (viewer == null || !viewer.dialog.isShowing()) return;
        TdlibClient.StoredFile file = viewer.file;
        if (file == null) return;
        // If the open photo is part of a multi-selection, keep the existing
        // bulk action behavior. Otherwise act directly on the photo in view.
        if (selectedPhotoMessageIds.contains(photoMessageKey(file))) {
            performSelectedPhotoAction(action);
            return;
        }
        if (action == 1) chooseDownload(file);
        else if (action == 2) shareFile(file);
        else if (action == 3) confirmDeleteViewerPhoto(viewer);
        else if (action == 4) showForwardRecipients(file);
    }

    private void confirmDeleteViewerPhoto(PhotoViewerState viewer) {
        TdlibClient.StoredFile file = viewer.file;
        new AlertDialog.Builder(this)
                .setTitle(tx("Telegram থেকে ফাইল মুছবেন?"))
                .setMessage(tx("“" + file.name + "” Telegram storage থেকে মুছে যাবে। এই কাজটি ফিরিয়ে আনা যাবে না।"))
                .setNegativeButton(tx("Cancel"), null)
                .setPositiveButton(tx("Delete"), (dialog, which) -> session.deleteFile(file, (success, message) ->
                        runOnUiThread(() -> {
                            if (success) {
                                selectedPhotoMessageIds.remove(photoMessageKey(file));
                                dismissPhotoViewersForFiles(Collections.singletonList(file));
                                Toast.makeText(this, tx(message), Toast.LENGTH_SHORT).show();
                                session.loadFiles();
                            } else showError(message);
                        })))
                .show();
    }

    private void toggleViewerPhotoSelection(PhotoViewerState viewer) {
        if (viewer == null || !viewer.dialog.isShowing()) return;
        String key = photoMessageKey(viewer.file);
        if (selectedPhotoMessageIds.contains(key)) selectedPhotoMessageIds.remove(key);
        else selectedPhotoMessageIds.add(key);
        updateAllPhotoViewerControls();
        renderAppKeepingScroll();
    }

    private void updateAllPhotoViewerControls() {
        for (PhotoViewerState viewer : openPhotoViewers.values()) updatePhotoViewerControls(viewer);
    }

    private void updatePhotoViewerControls(PhotoViewerState viewer) {
        if (viewer == null || !viewer.dialog.isShowing()) return;
        TdlibClient.StoredFile file = viewer.file;
        viewer.title.setText(file.name);
        viewer.more.setVisibility(file.cloudNestManaged ? View.VISIBLE : View.GONE);
        List<TdlibClient.StoredFile> gallery = photoGalleryFiles(file);
        int index = -1;
        String key = photoMessageKey(file);
        for (int i = 0; i < gallery.size(); i++) {
            if (key.equals(photoMessageKey(gallery.get(i)))) { index = i; break; }
        }
        viewer.position.setText(index < 0 ? "" : (index + 1) + "/" + gallery.size());
        boolean selected = selectedPhotoMessageIds.contains(key);
        viewer.selectionToggle.setText(selected ? "☑" : "☐");
        viewer.selectionToggle.setContentDescription(tx(selected ? "নির্বাচন বাতিল করুন" : "ছবি নির্বাচন করুন"));
        viewer.actionRail.setVisibility(View.VISIBLE);
    }

    private List<TdlibClient.StoredFile> photoGalleryFiles(TdlibClient.StoredFile ensurePresent) {
        ArrayList<TdlibClient.StoredFile> gallery = new ArrayList<>();
        for (TdlibClient.StoredFile photo : photoFeed) {
            if (resolvedMimeType(photo).startsWith("image/")) gallery.add(photo);
        }
        if (ensurePresent != null && resolvedMimeType(ensurePresent).startsWith("image/")) {
            String ensureKey = photoMessageKey(ensurePresent);
            boolean found = false;
            for (TdlibClient.StoredFile photo : gallery) {
                if (ensureKey.equals(photoMessageKey(photo))) { found = true; break; }
            }
            if (!found) gallery.add(ensurePresent);
            Collections.sort(gallery, (a, b) -> {
                int byDate = Long.compare(b.createdAt, a.createdAt);
                if (byDate != 0) return byDate;
                int byChat = Long.compare(a.chatId, b.chatId);
                return byChat != 0 ? byChat : Long.compare(b.messageId, a.messageId);
            });
        }
        return gallery;
    }

    private void movePhotoViewer(PhotoViewerState viewer, int delta) {
        if (viewer == null || !viewer.dialog.isShowing()) return;
        List<TdlibClient.StoredFile> gallery = photoGalleryFiles(viewer.file);
        String currentKey = photoMessageKey(viewer.file);
        int index = -1;
        for (int i = 0; i < gallery.size(); i++) {
            if (currentKey.equals(photoMessageKey(gallery.get(i)))) { index = i; break; }
        }
        int target = index + delta;
        if (index >= 0 && target >= 0 && target < gallery.size()) {
            displayPhotoInViewer(viewer, gallery.get(target));
            return;
        }
        boolean requested = false;
        if (delta > 0) {
            if (hasMoreFilesToLoad && !loadingMoreFiles) { requestMoreHistory(); requested = true; }
            if (requestOlderCloudChannelPageForGallery()) requested = true;
        } else if (!photoFeed.isEmpty() && index == 0 && !requestedCloudChannelPages.isEmpty()) {
            // The newest edge is normally complete; wait for an active history page before retrying.
            requested = loadingMoreFiles || !loadingCloudChannelPages.isEmpty();
        }
        if (requested) Toast.makeText(this, tx("আরও ছবি লোড হচ্ছে…"), Toast.LENGTH_SHORT).show();
    }

    private void displayPhotoInViewer(PhotoViewerState viewer, TdlibClient.StoredFile file) {
        if (viewer == null || file == null || !viewer.dialog.isShowing()) return;
        String oldKey = photoMessageKey(viewer.file);
        openPhotoViewers.remove(oldKey, viewer);
        viewer.generation++;
        viewer.file = file;
        viewer.previewFileId = file.thumbnailFileId > 0 ? file.thumbnailFileId : file.fileId;
        viewer.previewKey = previewKeyFor(file);
        viewer.fullResolutionLoaded = false;
        viewer.retrying = false;
        viewer.automaticRetryUsed = false;
        viewer.loading.setOnClickListener(null);
        viewer.loading.setClickable(false);

        Bitmap preview = thumbnails.get(viewer.previewKey);
        viewer.image.setImageBitmap(preview);
        viewer.loading.setText(tx(preview == null ? "ছবি লোড হচ্ছে…" : "উচ্চ মানের ছবি লোড হচ্ছে…"));
        viewer.loading.setVisibility(preview == null ? View.VISIBLE : View.GONE);
        openPhotoViewers.put(photoMessageKey(file), viewer);
        updatePhotoViewerControls(viewer);

        File cachedPreview = findCachedPreviewFile(viewer.previewKey);
        if (preview == null && cachedPreview.isFile()) loadPreviewIntoViewer(viewer, cachedPreview, viewer.generation);
        if (file.thumbnailFileId > 0 && preview == null) session.downloadThumbnail(file.thumbnailFileId);
        File cached = cachedOpenFile(file);
        if (isUsableCachedFile(file, cached)) loadCachedFullPhoto(viewer, cached, viewer.generation);
        else requestFullPhoto(viewer, file);
    }

    private void launchFileAction(File file, String name, String mimeType, String action) {
        if (ACTION_VIEW_FILE.equals(action) && mimeType.startsWith("video/")) {
            showLocalVideoViewer(file, name, mimeType, null);
            return;
        }
        if (ACTION_VIEW_FILE.equals(action) && mimeType.startsWith("image/")) {
            showMediaViewer(file, name, mimeType);
            return;
        }
        try {
            Uri contentUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent intent;
            if (ACTION_SHARE_FILE.equals(action)) {
                intent = new Intent(Intent.ACTION_SEND);
                intent.setType(mimeType);
                intent.putExtra(Intent.EXTRA_STREAM, contentUri);
            } else {
                intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(contentUri, mimeType);
            }
            intent.setClipData(ClipData.newUri(getContentResolver(), name, contentUri));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, tx(ACTION_SHARE_FILE.equals(action) ? "Share file" : "Open with")));
        } catch (ActivityNotFoundException error) {
            showError("এই ধরনের ফাইল খোলার অ্যাপ ফোনে নেই। Share ব্যবহার করে উপযুক্ত অ্যাপে পাঠাতে পারেন।");
        } catch (Exception error) {
            showError("ফাইলটি খোলা যায়নি।");
        }
    }

    private void showStreamingVideoViewer(TdlibClient.StoredFile file) {
        if (file.fileId <= 0) {
            showError("এই ভিডিওর Telegram file ID পাওয়া যায়নি।");
            return;
        }
        Uri streamUri = new Uri.Builder().scheme("cloudnest-telegram")
                .authority("saved-messages").appendPath(Integer.toString(file.fileId))
                .appendPath(file.name).build();
        MediaItem item = new MediaItem.Builder().setUri(streamUri).setMimeType(resolvedMimeType(file)).build();
        DataSource.Factory sourceFactory = () -> new TelegramStreamingDataSource(session, file.fileId, file.size);
        MediaSource source = new ProgressiveMediaSource.Factory(sourceFactory).createMediaSource(item);
        showVideoPlayerDialog(file.name, source, file);
    }

    private void showLocalVideoViewer(File file, String name, String mimeType, TdlibClient.StoredFile sourceFile) {
        MediaItem item = new MediaItem.Builder().setUri(Uri.fromFile(file)).setMimeType(mimeType).build();
        DataSource.Factory sourceFactory = new DefaultDataSource.Factory(this);
        MediaSource source = new ProgressiveMediaSource.Factory(sourceFactory).createMediaSource(item);
        showVideoPlayerDialog(name, source, sourceFile);
    }

    private void showVideoPlayerDialog(String name, MediaSource source, TdlibClient.StoredFile sourceFile) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        final int requestedOrientationBeforePlayer = getRequestedOrientation();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), 0, dp(12), 0);
        toolbar.setBackgroundColor(Color.rgb(24, 24, 24));
        TextView close = new TextView(this);
        close.setText("‹");
        close.setTextColor(Color.WHITE);
        close.setTextSize(32);
        close.setGravity(Gravity.CENTER);
        toolbar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(56)));
        close.setOnClickListener(v -> dialog.dismiss());
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));
        PlayerView playerView = new PlayerView(this);
        playerView.setUseController(false);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING);
        stage.addView(playerView, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        TextView status = new TextView(this);
        status.setText(tx("ভিডিওর প্রথম অংশ আসছে…"));
        status.setTextColor(Color.WHITE);
        status.setTextSize(15);
        status.setGravity(Gravity.CENTER);
        status.setBackgroundColor(0x66000000);
        status.setPadding(dp(20), dp(12), dp(20), dp(12));
        stage.addView(status, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));

        ExoPlayer player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        PlayerControlView playerControls = new PlayerControlView(this);
        playerControls.setPlayer(player);
        playerControls.setShowTimeoutMs(3500);
        playerControls.setBackgroundColor(0x99000000);
        FrameLayout.LayoutParams playerControlParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        stage.addView(playerControls, playerControlParams);
        playerView.setClickable(true);
        playerView.setOnClickListener(v -> playerControls.show());
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int playbackState) {
                if (playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED) {
                    status.setVisibility(View.GONE);
                } else if (playbackState == Player.STATE_BUFFERING) {
                    status.setText(tx("ভিডিওর অংশ আসছে…"));
                    status.setVisibility(View.VISIBLE);
                    status.setOnClickListener(null);
                }
            }

            @Override public void onPlayerError(androidx.media3.common.PlaybackException error) {
                status.setText(tx(sourceFile == null
                        ? "এই ভিডিও format ফোনে চালানো যাচ্ছে না।"
                        : "ভিডিও stream হয়নি। পুরো ফাইল নামিয়ে অন্য player-এ পাঠাতে এখানে চাপুন।"));
                status.setVisibility(View.VISIBLE);
                status.setOnClickListener(v -> {
                    if (sourceFile == null) return;
                    dialog.dismiss();
                    prepareFileAction(sourceFile, ACTION_SHARE_FILE);
                });
            }
        });

        LinearLayout playbackTools = new LinearLayout(this);
        playbackTools.setOrientation(LinearLayout.VERTICAL);
        playbackTools.setPadding(dp(12), dp(4), dp(12), dp(8));
        playbackTools.setBackgroundColor(Color.rgb(16, 27, 40));

        LinearLayout audioRow = new LinearLayout(this);
        audioRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView volumeLabel = new TextView(this);
        volumeLabel.setText(tx("শব্দ"));
        volumeLabel.setTextColor(Color.WHITE);
        volumeLabel.setTextSize(12);
        audioRow.addView(volumeLabel, new LinearLayout.LayoutParams(dp(52), dp(40)));
        SeekBar volume = new SeekBar(this);
        volume.setMax(100);
        volume.setProgress(100);
        volume.setContentDescription(tx("শব্দের মাত্রা"));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (fromUser) player.setVolume(progress / 100f);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        audioRow.addView(volume, new LinearLayout.LayoutParams(0, dp(40), 1f));

        TextView speedButton = makeVideoControlButton(tx("গতি") + " 1.0×");
        LinearLayout.LayoutParams speedParams = new LinearLayout.LayoutParams(-2, dp(38));
        speedParams.setMargins(dp(4), 0, dp(4), 0);
        audioRow.addView(speedButton, speedParams);
        speedButton.setOnClickListener(anchor -> {
            PopupMenu speedMenu = new PopupMenu(this, speedButton);
            float[] speeds = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};
            String[] speedLabels = {"0.5×", "0.75×", "1.0×", "1.25×", "1.5×", "2.0×"};
            for (int i = 0; i < speeds.length; i++) {
                final int index = i;
                speedMenu.getMenu().add(0, i + 1, i, speedLabels[i]).setOnMenuItemClickListener(item -> {
                    player.setPlaybackSpeed(speeds[index]);
                    speedButton.setText(tx("গতি") + " " + speedLabels[index]);
                    return true;
                });
            }
            speedMenu.show();
        });

        TextView resizeButton = makeVideoControlButton("FIT");
        audioRow.addView(resizeButton, new LinearLayout.LayoutParams(dp(54), dp(38)));
        int[] resizeModes = {AspectRatioFrameLayout.RESIZE_MODE_FIT,
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM, AspectRatioFrameLayout.RESIZE_MODE_FILL};
        String[] resizeLabels = {"FIT", "ZOOM", "FILL"};
        int[] resizeIndex = {0};
        resizeButton.setContentDescription(tx("পর্দায় ভিডিওর আকার বদলান"));
        resizeButton.setOnClickListener(v -> {
            resizeIndex[0] = (resizeIndex[0] + 1) % resizeModes.length;
            playerView.setResizeMode(resizeModes[resizeIndex[0]]);
            resizeButton.setText(resizeLabels[resizeIndex[0]]);
        });
        playbackTools.addView(audioRow, new LinearLayout.LayoutParams(-1, dp(42)));

        LinearLayout brightnessRow = new LinearLayout(this);
        brightnessRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView brightnessLabel = new TextView(this);
        brightnessLabel.setText(tx("উজ্জ্বলতা"));
        brightnessLabel.setTextColor(Color.WHITE);
        brightnessLabel.setTextSize(12);
        brightnessRow.addView(brightnessLabel, new LinearLayout.LayoutParams(dp(76), dp(38)));
        SeekBar brightness = new SeekBar(this);
        brightness.setMax(100);
        brightness.setProgress(60);
        brightness.setContentDescription(tx("পর্দার উজ্জ্বলতা"));
        brightness.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                if (!fromUser) return;
                Window activeWindow = dialog.getWindow();
                if (activeWindow == null) return;
                WindowManager.LayoutParams attributes = activeWindow.getAttributes();
                attributes.screenBrightness = Math.max(0.08f, progress / 100f);
                activeWindow.setAttributes(attributes);
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) { }
            @Override public void onStopTrackingTouch(SeekBar seekBar) { }
        });
        brightnessRow.addView(brightness, new LinearLayout.LayoutParams(0, dp(38), 1f));
        TextView rotateButton = makeVideoControlButton("⛶ 90°");
        rotateButton.setContentDescription(tx("ভিডিও ঘোরান"));
        brightnessRow.addView(rotateButton, new LinearLayout.LayoutParams(dp(66), dp(38)));
        boolean[] landscapeMode = {getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE};
        rotateButton.setText(landscapeMode[0] ? "⛶ Portrait" : "⛶ 90°");
        rotateButton.setOnClickListener(v -> {
            landscapeMode[0] = !landscapeMode[0];
            setRequestedOrientation(landscapeMode[0]
                    ? ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    : ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
            rotateButton.setText(landscapeMode[0] ? "⛶ Portrait" : "⛶ 90°");
            playerControls.show();
        });
        playbackTools.addView(brightnessRow, new LinearLayout.LayoutParams(-1, dp(38)));
        root.addView(playbackTools, new LinearLayout.LayoutParams(-1, -2));

        dialog.setOnDismissListener(ignored -> {
            player.release();
            setRequestedOrientation(requestedOrientationBeforePlayer);
        });
        dialog.setContentView(root);
        dialog.show();
        playerControls.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        player.setMediaSource(source);
        player.prepare();
        player.play();
    }

    private TextView makeVideoControlButton(String text) {
        TextView button = new TextView(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setTextSize(11);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setBackground(rounded(Color.rgb(34, 53, 73), 18, Color.rgb(76, 112, 146)));
        return button;
    }

    private void showMediaViewer(File file, String name, String mimeType) {
        Dialog dialog = new Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.BLACK);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(8), 0, dp(12), 0);
        toolbar.setBackgroundColor(Color.rgb(24, 24, 24));
        TextView close = new TextView(this);
        close.setText("‹");
        close.setTextColor(Color.WHITE);
        close.setTextSize(32);
        close.setGravity(Gravity.CENTER);
        toolbar.addView(close, new LinearLayout.LayoutParams(dp(48), dp(56)));
        close.setOnClickListener(v -> dialog.dismiss());
        TextView title = new TextView(this);
        title.setText(name);
        title.setTextColor(Color.WHITE);
        title.setTextSize(15);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        toolbar.addView(title, new LinearLayout.LayoutParams(0, -2, 1f));
        root.addView(toolbar, new LinearLayout.LayoutParams(-1, dp(56)));

        FrameLayout stage = new FrameLayout(this);
        stage.setBackgroundColor(Color.BLACK);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1f));

        VideoView videoView = null;
        ZoomableImageView imageView = null;
        TextView loadingView = null;
        if (mimeType.startsWith("video/")) {
            VideoView player = new VideoView(this);
            videoView = player;
            stage.addView(player, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
            TextView videoLoading = new TextView(this);
            videoLoading.setText(tx("ভিডিও লোড হচ্ছে…"));
            videoLoading.setTextColor(Color.WHITE);
            videoLoading.setTextSize(15);
            videoLoading.setGravity(Gravity.CENTER);
            stage.addView(videoLoading, new FrameLayout.LayoutParams(-1, -1));
            MediaController controls = new MediaController(this);
            controls.setAnchorView(player);
            player.setMediaController(controls);
            player.setOnPreparedListener(media -> {
                videoLoading.setVisibility(View.GONE);
                player.start();
            });
            player.setOnErrorListener((media, what, extra) -> {
                videoLoading.setText(tx("এই ভিডিওটি ফোনের built-in player-এ চালানো যায়নি।"));
                videoLoading.setVisibility(View.VISIBLE);
                return true;
            });
            player.setVideoPath(file.getAbsolutePath());
        } else {
            ZoomableImageView image = new ZoomableImageView(this);
            imageView = image;
            image.setBackgroundColor(Color.BLACK);
            stage.addView(image, new FrameLayout.LayoutParams(-1, -1));
            TextView loading = new TextView(this);
            loadingView = loading;
            loading.setText(tx("ছবি লোড হচ্ছে…"));
            loading.setTextColor(Color.WHITE);
            loading.setTextSize(15);
            loading.setGravity(Gravity.CENTER);
            stage.addView(loading, new FrameLayout.LayoutParams(-1, -1));
        }

        ZoomableImageView photoToLoad = imageView;
        TextView loadingToUpdate = loadingView;
        VideoView videoToStop = videoView;
        dialog.setOnDismissListener(ignored -> {
            if (videoToStop != null) videoToStop.stopPlayback();
        });
        dialog.setContentView(root);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT);
            window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
        if (photoToLoad != null) {
            thumbnailDecoder.execute(() -> {
                Bitmap bitmap = decodeViewerImage(file);
                runOnUiThread(() -> {
                    if (!dialog.isShowing()) return;
                    stage.removeView(loadingToUpdate);
                    if (bitmap != null) photoToLoad.setImageBitmap(bitmap);
                    else {
                        loadingToUpdate.setText(tx("ছবিটি পড়া যায়নি। আবার চেষ্টা করুন।"));
                        stage.addView(loadingToUpdate, new FrameLayout.LayoutParams(-1, -1));
                    }
                });
            });
        }
    }

    private Bitmap decodeViewerImage(File file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        int sample = 1;
        long pixels = (long) bounds.outWidth * bounds.outHeight;
        // Keep full-screen decode below common low-memory phone limits while retaining
        // enough detail for the dimensions most Android displays can actually show.
        while (pixels / ((long) sample * sample) > 8_000_000L && sample < 64) sample *= 2;
        while (true) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            try {
                Bitmap bitmap = BitmapFactory.decodeFile(file.getAbsolutePath(), options);
                if (bitmap != null) return bitmap;
                if (sample >= 64) return null;
                sample *= 2;
            } catch (OutOfMemoryError error) {
                if (sample >= 64) return null;
                sample *= 2;
            }
        }
    }

    @Override @SuppressWarnings("deprecation") protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            if (requestCode == PICK_DOWNLOAD) {
                pendingDownloadFile = null;
                pendingDownloadDestination = null;
            }
            if (requestCode == PICK_BULK_DOWNLOAD_FOLDER) pendingBulkDownloadFiles = null;
            return;
        }
        Uri uri = data.getData();
        if (requestCode == PICK_UPLOAD) copyUploadIntoApp(uri);
        else if (requestCode == PICK_DOWNLOAD) {
            pendingDownloadDestination = uri;
            if (pendingDownloadFile != null) session.downloadFile(pendingDownloadFile.fileId, pendingDownloadFile.name);
        } else if (requestCode == PICK_BACKUP_FOLDER) addBackupFolder(uri, data.getFlags());
        else if (requestCode == PICK_BULK_DOWNLOAD_FOLDER) startBulkDownload(uri, data.getFlags());
    }

    private void addBackupFolder(Uri uri, int flags) {
        try {
            getContentResolver().takePersistableUriPermission(uri, flags & Intent.FLAG_GRANT_READ_URI_PERMISSION);
            String name = treeDisplayName(uri);
            new BackupStore(this).addSource(uri.toString(), name);
            if (BackupSettings.isEnabled(this)) AutoBackupScheduler.schedule(this);
            activePage = "backup";
            renderStorageHome("“" + name + "” ফোল্ডারটি backup list-এ যোগ হয়েছে।");
        } catch (SecurityException error) {
            showError("Android ফোল্ডারটির স্থায়ী অনুমতি দেয়নি। আবার বেছে নিন।");
        }
    }

    private String treeDisplayName(Uri treeUri) {
        try {
            String id = DocumentsContract.getTreeDocumentId(treeUri);
            Uri document = DocumentsContract.buildDocumentUriUsingTree(treeUri, id);
            try (Cursor cursor = getContentResolver().query(document, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (col >= 0) return cursor.getString(col);
                }
            }
        } catch (Exception ignored) { }
        return "বাছাই করা ফোল্ডার";
    }

    private void copyUploadIntoApp(Uri uri) {
        new Thread(() -> {
            String name = displayName(uri);
            File folder = new File(getFilesDir(), "cloudnest_upload_staging");
            File localFolder = new File(folder, UUID.randomUUID().toString()); localFolder.mkdirs();
            File local = new File(localFolder, safeName(name));
            try (InputStream in = getContentResolver().openInputStream(uri); OutputStream out = new FileOutputStream(local)) {
                if (in == null) throw new IllegalStateException("file not open");
                byte[] buffer = new byte[64 * 1024]; int count;
                while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                String folderId = "drive".equals(activePage) ? currentFolderId : "";
                runOnUiThread(() -> {
                    updateTransferStatus(-100, "upload", name, 0, true);
                    session.uploadFile(local.getAbsolutePath(), folderId, name, "", (success, fileId, result) -> runOnUiThread(() -> {
                        updateTransferStatus(-100, "upload", name, success ? 100 : -1, false);
                        if (success) { activePage = "drive"; session.loadFiles(); Toast.makeText(this, tx(result), Toast.LENGTH_SHORT).show(); }
                        else showError(result);
                    }));
                });
            } catch (Exception error) {
                local.delete(); localFolder.delete(); runOnUiThread(() -> showError("নির্বাচিত ফাইলটি পড়া যায়নি। আবার নির্বাচন করুন।"));
            }
        }, "cloudnest-copy-upload").start();
    }

    private String displayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int col = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (col >= 0) return cursor.getString(col);
            }
        } catch (Exception ignored) { }
        String path = uri.getLastPathSegment(); return path == null ? "upload.bin" : path;
    }

    private String safeName(String name) {
        String safe = name == null ? "upload.bin" : name.replace('/', '_').replace('\\', '_').replaceAll("[\\p{Cntrl}]", "_");
        return safe.isEmpty() ? "upload.bin" : safe;
    }

    private void copyDownloadedFile(int fileId, String sourcePath) {
        TdlibClient.StoredFile selectedFile = pendingDownloadFile;
        if (selectedFile == null || fileId != selectedFile.fileId || pendingDownloadDestination == null) return;
        Uri destination = pendingDownloadDestination;
        if (pendingDownloadFile == selectedFile) pendingDownloadFile = null;
        pendingDownloadDestination = null;
        new Thread(() -> {
            try (InputStream in = new java.io.FileInputStream(sourcePath); OutputStream out = getContentResolver().openOutputStream(destination, "w")) {
                if (out == null) throw new IllegalStateException("destination not open");
                byte[] buffer = new byte[64 * 1024]; int count; while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                runOnUiThread(() -> Toast.makeText(this, tx("ফাইলটি নির্বাচিত স্থানে সংরক্ষণ হয়েছে।"), Toast.LENGTH_SHORT).show());
            } catch (Exception error) { runOnUiThread(() -> showError("ফাইলটি ফোনে সংরক্ষণ করা যায়নি। আবার চেষ্টা করুন।")); }
        }, "cloudnest-copy-download").start();
    }

    private boolean isPhotoOrVideo(TdlibClient.StoredFile file) {
        String mime = resolvedMimeType(file);
        if (mime.startsWith("image/") || mime.startsWith("video/")) return true;
        String extension = fileExtension(file.name).toLowerCase(Locale.ROOT);
        return isExtension(extension, "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "avif",
                "mp4", "m4v", "mkv", "mov", "avi", "webm", "3gp", "mpeg", "mpg", "wmv", "flv", "ts");
    }

    private boolean matchesSearch(TdlibClient.StoredFile file) { return searchQuery.isEmpty() || matchesText(file.name); }
    private boolean matchesText(String text) { return searchQuery.isEmpty() || (text != null && text.toLowerCase(Locale.ROOT).contains(searchQuery)); }

    private String folderName(String id) {
        for (TdlibClient.StoredFolder folder : remoteFolders) if (folder.id.equals(id)) return folder.name;
        return tx("Folder");
    }

    private String fileIcon(TdlibClient.StoredFile file) {
        String mime = resolvedMimeType(file);
        String ext = fileExtension(file.name).toUpperCase(Locale.ROOT);
        if ("application/pdf".equals(mime)) return "PDF";
        if (mime.startsWith("image/")) return ext.isEmpty() ? "IMG" : ext;
        if (mime.startsWith("video/")) return ext.isEmpty() ? "VID" : ext;
        if (mime.contains("sheet") || mime.contains("excel")) return "XLS";
        if (mime.contains("word") || mime.contains("document")) return "DOC";
        return ext.isEmpty() ? "FILE" : ext;
    }

    private String resolvedMimeType(TdlibClient.StoredFile file) {
        String ext = fileExtension(file.name);
        String inferred = ext.isEmpty() ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
        if (inferred != null && !inferred.isEmpty()) return inferred;
        return file.mimeType == null || file.mimeType.isEmpty() ? "application/octet-stream" : file.mimeType;
    }

    private String fileExtension(String name) {
        if (name == null) return "";
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private String formatSize(long bytes) {
        if (bytes < 0) return "Size unavailable";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024L * 1024) return String.format(Locale.ROOT, "%.1f KB", bytes / 1024d);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", bytes / (1024d * 1024));
        return String.format(Locale.ROOT, "%.2f GB", bytes / (1024d * 1024 * 1024));
    }

    private String formatDate(long timeMillis) {
        if (timeMillis <= 0) return "—";
        return new SimpleDateFormat("d MMM yyyy, h:mm a", UiLanguage.locale(this)).format(new Date(timeMillis));
    }

    private GradientDrawable rounded(int color, int radiusDp, int stroke) {
        GradientDrawable drawable = new GradientDrawable(); drawable.setColor(color); drawable.setCornerRadius(dp(radiusDp));
        drawable.setStroke(dp(1), stroke); return drawable;
    }

    private int contrastingText(int backgroundColor) {
        int luminance = (Color.red(backgroundColor) * 299 + Color.green(backgroundColor) * 587
                + Color.blue(backgroundColor) * 114) / 1000;
        return luminance > 155 ? Color.rgb(8, 20, 35) : Color.WHITE;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    @Override protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= 33 && systemBackCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(systemBackCallback);
        }
        transferStatusHandler.removeCallbacksAndMessages(null);
        photoHistoryHandler.removeCallbacksAndMessages(null);
        if (session != null && sessionListener != null) session.removeListener(sessionListener);
        if (backupStatusListener != null) BackupSettings.removeStatusListener(backupStatusListener);
        thumbnailDecoder.shutdownNow();
        thumbnailPrefetcher.shutdownNow();
        mediaCacheMaintenance.shutdown();
        super.onDestroy();
    }
}
