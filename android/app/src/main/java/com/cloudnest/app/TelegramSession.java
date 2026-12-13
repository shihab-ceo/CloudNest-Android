package com.cloudnest.app;

import android.content.Context;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** One process-wide TDLib client shared by the screen and WorkManager backup. */
final class TelegramSession {
    private static volatile TelegramSession instance;

    private final Context context;
    private final StorageMetadataCache metadataCache;
    private final ExecutorService metadataCacheExecutor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "cloudnest-metadata-cache");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean metadataSaveQueued = new AtomicBoolean(false);
    private final Object metadataStateLock = new Object();
    private final CopyOnWriteArrayList<TdlibClient.Listener> listeners = new CopyOnWriteArrayList<>();
    private final AtomicBoolean storagePreparationRequested = new AtomicBoolean(false);
    private volatile TdlibClient client;
    private volatile String authorizationState = "starting";
    private volatile String authorizationMessage = "";
    private volatile TdlibClient.TelegramProfile telegramProfile;
    private volatile long savedMessagesChatId;
    private volatile List<TdlibClient.StoredFile> files = new ArrayList<>();
    private volatile List<TdlibClient.StoredFolder> folders = new ArrayList<>();
    private volatile List<TdlibClient.TelegramChat> shareChats = new ArrayList<>();
    private volatile boolean messageChatsLoaded;
    private volatile boolean forwardRecipientsLoaded;
    private volatile String shareChatsError = "";
    private List<TdlibClient.StoredFile> cachedFiles = new ArrayList<>();
    private List<TdlibClient.StoredFolder> cachedFolders = new ArrayList<>();
    private volatile boolean canLoadMoreFiles = true;
    private volatile boolean metadataCacheLoaded;
    private volatile boolean remoteFileListLoaded;
    private volatile boolean sessionLoggedOut;
    private final Set<Long> deletedMessageIds = ConcurrentHashMap.newKeySet();
    private final Set<String> deletedFileKeys = ConcurrentHashMap.newKeySet();
    private final Set<Long> cloudNestChatIds = ConcurrentHashMap.newKeySet();
    private final CountDownLatch storageReady = new CountDownLatch(1);
    private final CountDownLatch firstFileList = new CountDownLatch(1);
    private final Set<String> activeBackupKeys = ConcurrentHashMap.newKeySet();

    static TelegramSession get(Context context) {
        TelegramSession value = instance;
        if (value == null) {
            synchronized (TelegramSession.class) {
                value = instance;
                if (value == null) instance = value = new TelegramSession(context.getApplicationContext());
            }
        }
        return value;
    }

    private TelegramSession(Context context) {
        this.context = context;
        metadataCache = new StorageMetadataCache(context);
    }

    synchronized void start() {
        if (client != null) return;
        loadCachedMetadata();
        client = new TdlibClient(context, new TdlibClient.Listener() {
            @Override public void onAuthorizationState(String state, String message) {
                authorizationState = state;
                authorizationMessage = message == null ? "" : message;
                if ("authorizationStateLoggingOut".equals(state)) {
                    sessionLoggedOut = true;
                    savedMessagesChatId = 0;
                    storagePreparationRequested.set(false);
                    shareChats = new ArrayList<>();
                    messageChatsLoaded = false;
                    forwardRecipientsLoaded = false;
                    shareChatsError = "";
                    telegramProfile = null;
                    synchronized (metadataStateLock) {
                        files = new ArrayList<>();
                        folders = new ArrayList<>();
                        cachedFiles = new ArrayList<>();
                        cachedFolders = new ArrayList<>();
                        remoteFileListLoaded = false;
                        canLoadMoreFiles = true;
                        deletedMessageIds.clear();
                        deletedFileKeys.clear();
                        cloudNestChatIds.clear();
                    }
                    metadataCacheExecutor.execute(metadataCache::clear);
                    for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folders, files, false);
                }
                if ("authorizationStateReady".equals(state)) sessionLoggedOut = false;
                if ("authorizationStateReady".equals(state) && storagePreparationRequested.compareAndSet(false, true)) {
                    TdlibClient current = client;
                    if (current != null) current.prepareStorage();
                }
                if ("authorizationStateLoggingOut".equals(state)) {
                    for (TdlibClient.Listener listener : listeners) listener.onProfileLoaded(null);
                }
                for (TdlibClient.Listener listener : listeners) listener.onAuthorizationState(state, message);
            }

            @Override public void onProfileLoaded(TdlibClient.TelegramProfile profile) {
                telegramProfile = profile;
                for (TdlibClient.Listener listener : listeners) listener.onProfileLoaded(profile);
            }

            @Override public void onError(String message) {
                for (TdlibClient.Listener listener : listeners) listener.onError(message);
            }

            @Override public void onSavedMessagesReady(long chatId) {
                savedMessagesChatId = chatId;
                List<TdlibClient.StoredFile> safeFiles;
                synchronized (metadataStateLock) {
                    registerCloudNestChatIds(cachedFolders);
                    cachedFiles = filterSavedMessagesFiles(cachedFiles);
                    files = filterSavedMessagesFiles(files);
                    safeFiles = new ArrayList<>(files);
                }
                scheduleMetadataCacheSave();
                storageReady.countDown();
                for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folders, safeFiles, canLoadMoreFiles);
                for (TdlibClient.Listener listener : listeners) listener.onSavedMessagesReady(chatId);
            }

            @Override public void onFilesLoaded(List<TdlibClient.StoredFolder> loadedFolders, List<TdlibClient.StoredFile> loadedFiles, boolean canLoadMore) {
                if (sessionLoggedOut) return;
                List<TdlibClient.StoredFolder> folderSnapshot;
                List<TdlibClient.StoredFile> fileSnapshot;
                synchronized (metadataStateLock) {
                    List<TdlibClient.StoredFolder> freshFolders = filterDeletedFolders(loadedFolders);
                    registerCloudNestChatIds(freshFolders);
                    List<TdlibClient.StoredFile> freshFiles = filterSavedMessagesFiles(filterDeletedFiles(loadedFiles));
                    // getChatHistory can return fewer messages than requested, so one short page
                    // is not enough reason to erase the encrypted last-known index. Deleted
                    // messages are removed through updateDeleteMessages above.
                    folderSnapshot = mergeFolders(cachedFolders, freshFolders);
                    fileSnapshot = mergeFiles(cachedFiles, freshFiles);
                    cachedFolders = new ArrayList<>(folderSnapshot);
                    cachedFiles = new ArrayList<>(fileSnapshot);
                    folders = folderSnapshot;
                    files = fileSnapshot;
                    canLoadMoreFiles = canLoadMore;
                    remoteFileListLoaded = true;
                }
                firstFileList.countDown();
                scheduleMetadataCacheSave();
                for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folderSnapshot, fileSnapshot, canLoadMore);
            }

            @Override public void onCloudNestFoldersLoaded(List<TdlibClient.StoredFolder> loaded, String error) {
                if (error != null && !error.isEmpty()) {
                    for (TdlibClient.Listener listener : listeners) listener.onCloudNestFoldersLoaded(new ArrayList<>(), error);
                    return;
                }
                List<TdlibClient.StoredFolder> folderSnapshot;
                List<TdlibClient.StoredFile> fileSnapshot;
                synchronized (metadataStateLock) {
                    ArrayList<TdlibClient.StoredFolder> mergedFolders = new ArrayList<>();
                    for (TdlibClient.StoredFolder folder : cachedFolders) if (!folder.isTelegramChannel()) mergedFolders.add(folder);
                    if (loaded != null) mergedFolders.addAll(loaded);
                    cloudNestChatIds.clear();
                    registerCloudNestChatIds(mergedFolders);
                    folderSnapshot = mergeFolders(new ArrayList<>(), mergedFolders);
                    fileSnapshot = filterSavedMessagesFiles(cachedFiles);
                    cachedFolders = new ArrayList<>(folderSnapshot);
                    cachedFiles = new ArrayList<>(fileSnapshot);
                    folders = folderSnapshot;
                    files = fileSnapshot;
                }
                scheduleMetadataCacheSave();
                for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folderSnapshot, fileSnapshot, canLoadMoreFiles);
                for (TdlibClient.Listener listener : listeners) listener.onCloudNestFoldersLoaded(loaded == null ? new ArrayList<>() : loaded, "");
            }

            @Override public void onCloudNestChannelFilesLoaded(long chatId, List<TdlibClient.StoredFile> loaded,
                                                                 boolean hasMore, String error) {
                if (error == null || error.isEmpty()) {
                    List<TdlibClient.StoredFolder> folderSnapshot;
                    List<TdlibClient.StoredFile> fileSnapshot;
                    synchronized (metadataStateLock) {
                        if (cloudNestChatIds.contains(chatId)) {
                            ArrayList<TdlibClient.StoredFile> channelExisting = new ArrayList<>();
                            for (TdlibClient.StoredFile file : cachedFiles) if (file.chatId == chatId) channelExisting.add(file);
                            ArrayList<TdlibClient.StoredFile> nextFiles = new ArrayList<>();
                            for (TdlibClient.StoredFile file : cachedFiles) if (file.chatId != chatId) nextFiles.add(file);
                            // A final/short TDLib page is not an authoritative replacement
                            // for the channel index: history can be interrupted or return a
                            // short boundary page. Keep the known index and let explicit
                            // Telegram deletion updates remove messages from it.
                            nextFiles.addAll(mergeFiles(channelExisting, loaded == null ? new ArrayList<>() : loaded));
                            cachedFiles = filterSavedMessagesFiles(nextFiles);
                            files = new ArrayList<>(cachedFiles);
                        }
                        folderSnapshot = folders;
                        fileSnapshot = files;
                    }
                    scheduleMetadataCacheSave();
                    for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folderSnapshot, fileSnapshot, canLoadMoreFiles);
                }
                for (TdlibClient.Listener listener : listeners) listener.onCloudNestChannelFilesLoaded(chatId,
                        loaded == null ? new ArrayList<>() : loaded, hasMore, error == null ? "" : error);
            }

            @Override public void onCloudNestMessagesDeleted(long chatId, List<Long> messageIds) {
                if (messageIds == null || messageIds.isEmpty()) return;
                synchronized (metadataStateLock) {
                    for (Long id : messageIds) if (id != null && id > 0) deletedFileKeys.add(chatId + ":" + id);
                    cachedFiles.removeIf(file -> file.chatId == chatId && messageIds.contains(file.messageId));
                    files.removeIf(file -> file.chatId == chatId && messageIds.contains(file.messageId));
                }
                scheduleMetadataCacheSave();
                for (TdlibClient.Listener listener : listeners) listener.onCloudNestMessagesDeleted(chatId, messageIds);
                for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(folders, files, canLoadMoreFiles);
            }

            @Override public void onStorageStatus(String message) {
                for (TdlibClient.Listener listener : listeners) listener.onStorageStatus(message);
            }

            @Override public void onMessagesDeleted(List<Long> messageIds) {
                if (messageIds == null || messageIds.isEmpty()) return;
                synchronized (metadataStateLock) {
                    for (Long id : messageIds) if (id != null && id > 0) {
                        deletedMessageIds.add(id);
                        if (savedMessagesChatId != 0) deletedFileKeys.add(savedMessagesChatId + ":" + id);
                    }
                    cachedFiles = filterDeletedFiles(cachedFiles);
                    cachedFolders = filterDeletedFolders(cachedFolders);
                    files = filterDeletedFiles(files);
                    folders = filterDeletedFolders(folders);
                }
                for (TdlibClient.Listener listener : listeners) listener.onMessagesDeleted(messageIds);
            }

            @Override public void onFileDownloaded(int fileId, String path) {
                for (TdlibClient.Listener listener : listeners) listener.onFileDownloaded(fileId, path);
            }

            @Override public void onThumbnailDownloaded(int fileId, String path) {
                for (TdlibClient.Listener listener : listeners) listener.onThumbnailDownloaded(fileId, path);
            }

            @Override public void onShareChatsLoaded(List<TdlibClient.TelegramChat> chats, String error, boolean recipientsLoaded) {
                shareChats = chats == null ? new ArrayList<>() : new ArrayList<>(chats);
                shareChatsError = error == null ? "" : error;
                messageChatsLoaded = true;
                if (recipientsLoaded) forwardRecipientsLoaded = true;
                for (TdlibClient.Listener listener : listeners) listener.onShareChatsLoaded(shareChats, shareChatsError, recipientsLoaded);
            }

            @Override public void onChatMessagesLoaded(long chatId, List<TdlibClient.TelegramMessage> messages, String error) {
                for (TdlibClient.Listener listener : listeners) listener.onChatMessagesLoaded(chatId, messages, error);
            }

            @Override public void onChatMessagesChanged(long chatId) {
                for (TdlibClient.Listener listener : listeners) listener.onChatMessagesChanged(chatId);
            }
        });
        client.start();
    }

    private void loadCachedMetadata() {
        if (metadataCacheLoaded) return;
        metadataCacheLoaded = true;
        metadataCacheExecutor.execute(() -> {
            StorageMetadataCache.Snapshot snapshot = metadataCache.load();
            if (snapshot == null || sessionLoggedOut) return;
            List<TdlibClient.StoredFolder> folderSnapshot;
            List<TdlibClient.StoredFile> fileSnapshot;
            boolean notifyListeners;
            boolean currentCanLoadMore;
            synchronized (metadataStateLock) {
                if (sessionLoggedOut) return;
                folderSnapshot = filterDeletedFolders(snapshot.folders);
                registerCloudNestChatIds(folderSnapshot);
                fileSnapshot = filterSavedMessagesFiles(filterDeletedFiles(snapshot.files));
                cachedFolders = folderSnapshot;
                cachedFiles = fileSnapshot;
                notifyListeners = !remoteFileListLoaded;
                if (remoteFileListLoaded && canLoadMoreFiles) {
                    folderSnapshot = mergeFolders(cachedFolders, folders);
                    fileSnapshot = mergeFiles(cachedFiles, files);
                    cachedFolders = new ArrayList<>(folderSnapshot);
                    cachedFiles = new ArrayList<>(fileSnapshot);
                    folders = folderSnapshot;
                    files = fileSnapshot;
                    notifyListeners = true;
                } else if (remoteFileListLoaded) {
                    cachedFolders = new ArrayList<>(folders);
                    cachedFiles = new ArrayList<>(files);
                } else if (notifyListeners) {
                    folders = folderSnapshot;
                    files = fileSnapshot;
                    canLoadMoreFiles = snapshot.canLoadMore;
                }
                currentCanLoadMore = canLoadMoreFiles;
            }
            if (notifyListeners) {
                List<TdlibClient.StoredFolder> finalFolders = folderSnapshot;
                List<TdlibClient.StoredFile> finalFiles = fileSnapshot;
                boolean finalCanLoadMore = currentCanLoadMore;
                scheduleMetadataCacheSave();
                for (TdlibClient.Listener listener : listeners) listener.onFilesLoaded(finalFolders, finalFiles, finalCanLoadMore);
            }
        });
    }

    /** Coalesce bursts of Telegram history updates into the latest encrypted index write. */
    private void scheduleMetadataCacheSave() {
        if (!metadataSaveQueued.compareAndSet(false, true)) return;
        try {
            metadataCacheExecutor.execute(() -> {
                List<TdlibClient.StoredFolder> folderSnapshot;
                List<TdlibClient.StoredFile> fileSnapshot;
                boolean canLoadMore;
                synchronized (metadataStateLock) {
                    folderSnapshot = new ArrayList<>(folders);
                    fileSnapshot = new ArrayList<>(files);
                    canLoadMore = canLoadMoreFiles;
                    // Release while still holding the state lock so any later update queues another save.
                    metadataSaveQueued.set(false);
                }
                try {
                    if (!sessionLoggedOut) metadataCache.save(folderSnapshot, fileSnapshot, canLoadMore);
                } finally {
                    metadataSaveQueued.set(false);
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
            metadataSaveQueued.set(false);
        }
    }

    private List<TdlibClient.StoredFile> filterDeletedFiles(List<TdlibClient.StoredFile> source) {
        ArrayList<TdlibClient.StoredFile> result = new ArrayList<>();
        for (TdlibClient.StoredFile file : source) if (!deletedFileKeys.contains(file.chatId + ":" + file.messageId)) result.add(file);
        return result;
    }

    private List<TdlibClient.StoredFile> filterSavedMessagesFiles(List<TdlibClient.StoredFile> source) {
        ArrayList<TdlibClient.StoredFile> result = new ArrayList<>();
        long savedChatId = savedMessagesChatId;
        for (TdlibClient.StoredFile file : source) {
            if (file == null) continue;
            boolean isKnownCloudNestChannel = cloudNestChatIds.contains(file.chatId);
            boolean isSavedMessagesFile = savedChatId != 0
                    ? file.chatId == savedChatId
                    : !isKnownCloudNestChannel; // Keep the cached Saved Messages snapshot until TDLib resolves its chat id.
            if (isSavedMessagesFile || isKnownCloudNestChannel) result.add(file);
        }
        return result;
    }

    private void registerCloudNestChatIds(List<TdlibClient.StoredFolder> source) {
        if (source == null) return;
        for (TdlibClient.StoredFolder folder : source) {
            if (folder != null && folder.isTelegramChannel() && folder.telegramChatId() != 0) {
                cloudNestChatIds.add(folder.telegramChatId());
            }
        }
    }

    private List<TdlibClient.StoredFolder> filterDeletedFolders(List<TdlibClient.StoredFolder> source) {
        ArrayList<TdlibClient.StoredFolder> result = new ArrayList<>();
        for (TdlibClient.StoredFolder folder : source) if (!deletedMessageIds.contains(folder.messageId)) result.add(folder);
        return result;
    }

    private List<TdlibClient.StoredFile> mergeFiles(List<TdlibClient.StoredFile> older, List<TdlibClient.StoredFile> newer) {
        Map<String, TdlibClient.StoredFile> byMessageId = new LinkedHashMap<>();
        for (TdlibClient.StoredFile file : older) if (!deletedFileKeys.contains(file.chatId + ":" + file.messageId)) byMessageId.put(file.chatId + ":" + file.messageId, file);
        for (TdlibClient.StoredFile file : newer) if (!deletedFileKeys.contains(file.chatId + ":" + file.messageId)) byMessageId.put(file.chatId + ":" + file.messageId, file);
        ArrayList<TdlibClient.StoredFile> merged = new ArrayList<>(byMessageId.values());
        merged.sort(Comparator.comparingLong((TdlibClient.StoredFile file) -> file.messageId).reversed());
        return merged;
    }

    private List<TdlibClient.StoredFolder> mergeFolders(List<TdlibClient.StoredFolder> older, List<TdlibClient.StoredFolder> newer) {
        Map<String, TdlibClient.StoredFolder> byMessageId = new LinkedHashMap<>();
        for (TdlibClient.StoredFolder folder : older) if (folder.isTelegramChannel() || !deletedMessageIds.contains(folder.messageId)) byMessageId.put(folder.id, folder);
        for (TdlibClient.StoredFolder folder : newer) if (folder.isTelegramChannel() || !deletedMessageIds.contains(folder.messageId)) byMessageId.put(folder.id, folder);
        ArrayList<TdlibClient.StoredFolder> merged = new ArrayList<>(byMessageId.values());
        merged.sort(Comparator.comparingLong((TdlibClient.StoredFolder folder) -> folder.messageId).reversed());
        return merged;
    }

    void addListener(TdlibClient.Listener listener) {
        if (listener == null) return;
        listeners.addIfAbsent(listener);
        if (!"starting".equals(authorizationState)) listener.onAuthorizationState(authorizationState, authorizationMessage);
        if (savedMessagesChatId != 0) listener.onSavedMessagesReady(savedMessagesChatId);
        if (telegramProfile != null) listener.onProfileLoaded(telegramProfile);
        if (!files.isEmpty() || firstFileList.getCount() == 0) listener.onFilesLoaded(folders, files, canLoadMoreFiles);
        if (messageChatsLoaded) listener.onShareChatsLoaded(shareChats, shareChatsError, forwardRecipientsLoaded);
    }

    void removeListener(TdlibClient.Listener listener) { listeners.remove(listener); }

    void setPhoneNumber(String value) { if (client != null) client.setPhoneNumber(value); }
    void checkCode(String value) { if (client != null) client.checkCode(value); }
    void setEmailAddress(String value) { if (client != null) client.setEmailAddress(value); }
    void checkEmailCode(String value) { if (client != null) client.checkEmailCode(value); }
    void checkPassword(String value) { if (client != null) client.checkPassword(value); }

    void logOut() {
        TdlibClient current = client;
        if (current != null) current.logOut();
    }

    void uploadFile(String path, TdlibClient.UploadCallback callback) {
        uploadFile(path, "", new java.io.File(path).getName(), "", callback);
    }

    boolean awaitStorageReady(long timeout, TimeUnit unit) throws InterruptedException {
        start();
        return storageReady.await(timeout, unit);
    }

    boolean awaitInitialFiles(long timeout, TimeUnit unit) throws InterruptedException {
        return firstFileList.await(timeout, unit);
    }

    boolean isAuthorized() { return "authorizationStateReady".equals(authorizationState); }

    TdlibClient.TelegramProfile getTelegramProfile() { return telegramProfile; }

    long getSavedMessagesChatId() { return savedMessagesChatId; }

    void loadFiles() {
        TdlibClient current = client;
        if (current != null) current.loadFiles();
    }

    void loadMoreFiles() {
        TdlibClient current = client;
        if (current != null) current.loadMoreFiles();
    }

    void loadCloudNestFolders() { if (client != null) client.loadCloudNestFolders(); }

    void loadCloudNestFolderFiles(String folderId, boolean olderPage) {
        if (client == null || folderId == null || !folderId.startsWith("tg:")) return;
        try { client.loadCloudNestFolderFiles(Long.parseLong(folderId.substring(3)), olderPage); }
        catch (NumberFormatException ignored) { }
    }

    void ensureCloudNestFolder(String name, TdlibClient.FolderCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, null, "Telegram এখনো প্রস্তুত নয়।"); return; }
        current.ensureCloudNestFolder(name, callback);
    }

    void ensureCloudNestFolder(String name, String preferredFolderId, TdlibClient.FolderCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, null, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.ensureCloudNestFolder(name, preferredFolderId, callback);
    }

    void getCloudNestFolderInviteLink(String folderId, String folderName, TdlibClient.InviteLinkCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "", "Telegram session প্রস্তুত নয়।"); return; }
        current.getCloudNestFolderInviteLink(folderId, folderName, callback);
    }

    void loadShareChats() {
        TdlibClient current = client;
        if (current != null) current.loadShareChats();
    }

    void loadMessageChats() {
        TdlibClient current = client;
        if (current != null) current.loadMessageChats();
    }

    List<TdlibClient.TelegramChat> getShareChats() { return new ArrayList<>(shareChats); }
    boolean areShareChatsLoaded() { return forwardRecipientsLoaded; }
    boolean areMessageChatsLoaded() { return messageChatsLoaded; }
    boolean areForwardRecipientsLoaded() { return forwardRecipientsLoaded; }
    String getShareChatsError() { return shareChatsError; }

    List<TdlibClient.TelegramChat> getMessageChats() {
        ArrayList<TdlibClient.TelegramChat> result = new ArrayList<>();
        // shareChats also contains each Telegram contact after the contacts phase completes.
        // Include those without prior history so users can start a conversation from CloudNest.
        result.addAll(shareChats);
        result.sort(Comparator.comparingLong((TdlibClient.TelegramChat chat) -> chat.lastMessageAt).reversed()
                .thenComparing(chat -> chat.title.toLowerCase(java.util.Locale.ROOT)));
        return result;
    }

    void loadChatMessages(long chatId) { if (client != null) client.loadChatMessages(chatId); }

    void sendTextMessage(long chatId, String text, TdlibClient.OperationCallback callback) {
        if (client == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        client.sendTextMessage(chatId, text, callback);
    }

    void forwardFile(TdlibClient.StoredFile file, long targetChatId, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.forwardFile(file, targetChatId, callback);
    }

    void forwardFiles(List<TdlibClient.StoredFile> files, long targetChatId, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.forwardFiles(files, targetChatId, callback);
    }

    void createFolder(String id, String name, TdlibClient.FolderCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, null, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.createFolder(id, name, callback);
    }

    void editFileMetadata(TdlibClient.StoredFile file, String folderId, String name, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.editFileMetadata(file, folderId, name, callback);
    }

    void deleteFile(TdlibClient.StoredFile file, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.deleteFile(file, callback);
    }

    void deleteFiles(List<TdlibClient.StoredFile> files, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনও প্রস্তুত নয়।"); return; }
        current.deleteFiles(files, callback);
    }

    void uploadFile(String path, String folderId, String displayName, String backupKey, TdlibClient.UploadCallback callback) {
        TdlibClient current = client;
        if (current == null || savedMessagesChatId == 0) {
            if (callback != null) callback.onComplete(false, -1, "Telegram Saved Messages প্রস্তুত নয়।");
            return;
        }
        if (backupKey != null && !backupKey.isEmpty() && !activeBackupKeys.add(backupKey)) {
            if (callback != null) callback.onComplete(false, -1, "এই ফাইলের Backup ইতিমধ্যে চলছে।");
            return;
        }
        current.uploadFile(path, folderId, displayName, backupKey, (success, fileId, message) -> {
            if (backupKey != null && !backupKey.isEmpty()) activeBackupKeys.remove(backupKey);
            if (callback != null) callback.onComplete(success, fileId, message);
        });
    }

    boolean hasBackupKey(String key) {
        if (key == null || key.isEmpty()) return false;
        for (TdlibClient.StoredFile file : files) if (key.equals(file.backupKey)) return true;
        return false;
    }

    boolean isBackupKeyUploading(String key) { return key != null && activeBackupKeys.contains(key); }

    void downloadFile(int fileId) { if (client != null) client.downloadFile(fileId); }

    void downloadFile(int fileId, String name) { if (client != null) client.downloadFile(fileId, name); }

    TdlibClient.FileState getFileState(int fileId) {
        TdlibClient current = client;
        return current == null ? null : current.getFileState(fileId);
    }

    TdlibClient.FileState awaitFileRange(int fileId, long position, long timeoutMs) throws InterruptedException {
        TdlibClient current = client;
        return current == null ? null : current.awaitFileRange(fileId, position, timeoutMs);
    }

    void downloadFileSilently(int fileId) { if (client != null) client.downloadFileSilently(fileId); }

    void downloadFileForPreview(int fileId) { if (client != null) client.downloadFileForPreview(fileId); }

    void deleteFileFromCache(int fileId, TdlibClient.OperationCallback callback) {
        TdlibClient current = client;
        if (current == null) { callback.onComplete(false, "Telegram এখনো প্রস্তুত নয়।"); return; }
        current.deleteFileFromCache(fileId, callback);
    }

    void downloadThumbnail(int fileId) { if (client != null) client.downloadThumbnail(fileId); }
}
