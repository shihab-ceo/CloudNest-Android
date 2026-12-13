package com.cloudnest.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Build;
import android.util.Base64;
import android.webkit.MimeTypeMap;

import org.drinkless.tdlib.JsonClient;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Thin authorization-focused wrapper around Telegram's official TDLib JSON interface. */
final class TdlibClient {
    interface Listener {
        void onAuthorizationState(String state, String message);
        void onError(String message);
        void onSavedMessagesReady(long chatId);
        void onFilesLoaded(List<StoredFolder> folders, List<StoredFile> files, boolean canLoadMore);
        default void onMessagesDeleted(List<Long> messageIds) { }
        void onStorageStatus(String message);
        default void onTransferStatus(int fileId, String operation, String name, int percent, boolean active) { }
        void onFileDownloaded(int fileId, String path);
        void onThumbnailDownloaded(int fileId, String path);
        default void onProfileLoaded(TelegramProfile profile) { }
        default void onShareChatsLoaded(List<TelegramChat> chats, String error, boolean recipientsLoaded) { }
        default void onCloudNestFoldersLoaded(List<StoredFolder> folders, String error) { }
        default void onCloudNestChannelFilesLoaded(long chatId, List<StoredFile> files, boolean hasMore, String error) { }
        default void onCloudNestMessagesDeleted(long chatId, List<Long> messageIds) { }
        default void onChatMessagesLoaded(long chatId, List<TelegramMessage> messages, String error) { }
        default void onChatMessagesChanged(long chatId) { }
    }

    interface OperationCallback { void onComplete(boolean success, String message); }
    interface UploadCallback { void onComplete(boolean success, int fileId, String message); }
    interface FolderCallback { void onComplete(boolean success, StoredFolder folder, String message); }
    interface InviteLinkCallback { void onComplete(boolean success, String inviteLink, String message); }

    static final class StoredFolder {
        final String id;
        final String name;
        final long messageId;
        final long createdAt;
        final boolean isBroadcastChannel;
        StoredFolder(String id, String name, long messageId, long createdAt) {
            this(id, name, messageId, createdAt, false);
        }
        StoredFolder(String id, String name, long messageId, long createdAt, boolean isBroadcastChannel) {
            this.id = id; this.name = name; this.messageId = messageId; this.createdAt = createdAt;
            this.isBroadcastChannel = isBroadcastChannel;
        }
        boolean isTelegramChannel() { return id != null && id.startsWith("tg:"); }
        long telegramChatId() {
            if (!isTelegramChannel()) return 0;
            try { return Long.parseLong(id.substring(3)); } catch (NumberFormatException ignored) { return 0; }
        }
    }

    static final class TelegramChat {
        final long chatId;
        final String title;
        final long lastMessageAt;
        final boolean hasHistory;
        final boolean inDialogList;
        final boolean isChannel;
        TelegramChat(long chatId, String title, long lastMessageAt, boolean hasHistory) {
            this(chatId, title, lastMessageAt, hasHistory, hasHistory, false);
        }
        TelegramChat(long chatId, String title, long lastMessageAt, boolean hasHistory, boolean inDialogList) {
            this(chatId, title, lastMessageAt, hasHistory, inDialogList, false);
        }
        TelegramChat(long chatId, String title, long lastMessageAt, boolean hasHistory, boolean inDialogList, boolean isChannel) {
            this.chatId = chatId; this.title = title; this.lastMessageAt = lastMessageAt; this.hasHistory = hasHistory;
            this.inDialogList = inDialogList; this.isChannel = isChannel;
        }
    }

    static final class TelegramProfile {
        final long userId;
        final String firstName;
        final String lastName;
        final String username;
        final String phoneNumber;
        final int photoFileId;
        volatile String photoPath;

        TelegramProfile(JSONObject user) {
            userId = user.optLong("id");
            firstName = user.optString("first_name", "").trim();
            lastName = user.optString("last_name", "").trim();
            String activeUsername = "";
            JSONObject usernames = user.optJSONObject("usernames");
            org.json.JSONArray active = usernames == null ? null : usernames.optJSONArray("active_usernames");
            if (active != null && active.length() > 0) activeUsername = active.optString(0, "");
            if (activeUsername.isEmpty()) activeUsername = user.optString("username", "");
            username = activeUsername.trim();
            phoneNumber = user.optString("phone_number", "").trim();
            JSONObject photo = user.optJSONObject("profile_photo");
            JSONObject small = photo == null ? null : photo.optJSONObject("small");
            photoFileId = small == null ? 0 : small.optInt("id");
            JSONObject local = small == null ? null : small.optJSONObject("local");
            photoPath = local != null && local.optBoolean("is_downloading_completed")
                    ? local.optString("path", "") : "";
        }

        String displayName() {
            String name = (firstName + " " + lastName).trim();
            return name.isEmpty() ? "নাম দেওয়া নেই" : name;
        }
    }

    static final class TelegramMessage {
        final long messageId;
        final long chatId;
        final long date;
        final boolean outgoing;
        final String text;
        TelegramMessage(long messageId, long chatId, long date, boolean outgoing, String text) {
            this.messageId = messageId; this.chatId = chatId; this.date = date;
            this.outgoing = outgoing; this.text = text == null ? "" : text;
        }
    }

    static final class StoredFile {
        final int fileId;
        final String name;
        final String mimeType;
        final long size;
        final long messageId;
        final long chatId;
        final long createdAt;
        final String folderId;
        final String backupKey;
        final int thumbnailFileId;
        final boolean cloudNestManaged;
        StoredFile(int fileId, String name, String mimeType, long size, long messageId,
                   long chatId, long createdAt, String folderId, String backupKey,
                   int thumbnailFileId, boolean cloudNestManaged) {
            this.fileId = fileId;
            this.name = name;
            this.mimeType = mimeType;
            this.size = size;
            this.messageId = messageId;
            this.chatId = chatId;
            this.createdAt = createdAt;
            this.folderId = folderId;
            this.backupKey = backupKey;
            this.thumbnailFileId = thumbnailFileId;
            this.cloudNestManaged = cloudNestManaged;
        }
    }

    static final class FileState {
        final int fileId;
        final String path;
        final long size;
        final boolean complete;
        final long downloadOffset;
        final long downloadedPrefixSize;
        final String error;
        final long version;
        FileState(int fileId, String path, long size, boolean complete, long downloadOffset,
                  long downloadedPrefixSize, String error, long version) {
            this.fileId = fileId; this.path = path; this.size = size; this.complete = complete;
            this.downloadOffset = downloadOffset; this.downloadedPrefixSize = downloadedPrefixSize;
            this.error = error == null ? "" : error; this.version = version;
        }
        boolean hasBytesAt(long position) {
            if (complete) {
                if (size > 0) return position < size;
                return path != null && !path.isEmpty() && new File(path).isFile()
                        && position < new File(path).length();
            }
            return position >= downloadOffset && position < downloadOffset + downloadedPrefixSize;
        }
    }

    private static final class StreamRange {
        final long offset;
        final long limit;
        StreamRange(long offset, long limit) { this.offset = offset; this.limit = limit; }
        @Override public int hashCode() { return Long.hashCode(offset) * 31 + Long.hashCode(limit); }
        @Override public boolean equals(Object other) {
            return other instanceof StreamRange && ((StreamRange) other).offset == offset
                    && ((StreamRange) other).limit == limit;
        }
    }

    private static final class StagedUpload {
        final String path;
        final String thumbnailPath;
        final UploadCallback callback;
        final long messageId;
        StagedUpload(String path, String thumbnailPath, UploadCallback callback, long messageId) {
            this.path = path; this.thumbnailPath = thumbnailPath; this.callback = callback; this.messageId = messageId;
        }
    }

    private interface ResponseHandler { void onResponse(JSONObject response); }

    private final Context context;
    private final Listener listener;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong requestIds = new AtomicLong(0);
    private final Map<String, ResponseHandler> responses = new ConcurrentHashMap<>();
    private final Set<String> suppressGlobalErrors = ConcurrentHashMap.newKeySet();
    private final Map<Integer, StagedUpload> stagedUploads = new ConcurrentHashMap<>();
    private final Map<Integer, String> activeDownloads = new ConcurrentHashMap<>();
    private final Map<Integer, FileState> fileStates = new ConcurrentHashMap<>();
    private final Map<Integer, Object> fileStateLocks = new ConcurrentHashMap<>();
    private final Map<Integer, StreamRange> requestedStreamRanges = new ConcurrentHashMap<>();
    private final AtomicLong fileStateVersion = new AtomicLong();
    private final Map<Long, Integer> uploadByMessageId = new ConcurrentHashMap<>();
    private final Set<Integer> thumbnailFileIds = ConcurrentHashMap.newKeySet();
    private final Set<Integer> downloadedThumbnailFileIds = ConcurrentHashMap.newKeySet();
    private final Map<Integer, String> downloadedThumbnailPaths = new ConcurrentHashMap<>();
    private final Set<Integer> activeThumbnailFileIds = ConcurrentHashMap.newKeySet();
    private final Set<Integer> requestedFullFileIds = ConcurrentHashMap.newKeySet();
    private final Queue<Integer> thumbnailQueue = new ArrayDeque<>();
    private static final int MAX_ACTIVE_THUMBNAIL_DOWNLOADS = 3;
    private final AtomicBoolean loadingFiles = new AtomicBoolean(false);
    private final AtomicBoolean reloadFilesRequested = new AtomicBoolean(false);
    private final AtomicBoolean loadMoreFilesRequested = new AtomicBoolean(false);
    private final Map<Long, StoredFolder> loadedFoldersByMessageId = new HashMap<>();
    private final Map<Long, StoredFile> loadedFilesByMessageId = new HashMap<>();
    private final Map<Long, TelegramChat> shareChatsById = new ConcurrentHashMap<>();
    private static final class ChannelHistoryState {
        final Map<Long, StoredFile> filesByMessageId = new HashMap<>();
        long oldestMessageId;
        boolean hasMore = true;
        boolean loading;
        boolean reloadRequested;
    }
    private final Map<Long, ChannelHistoryState> cloudNestChannelHistory = new ConcurrentHashMap<>();
    private final Set<Long> cloudNestChannelIds = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean cloudNestFoldersRequested = new AtomicBoolean(false);
    private final AtomicBoolean loadingShareChats = new AtomicBoolean(false);
    private final AtomicBoolean loadContactsAfterChats = new AtomicBoolean(false);
    private final AtomicBoolean loadingContactChats = new AtomicBoolean(false);
    private volatile boolean shareChatsSnapshotLoaded;
    private volatile boolean shareContactsLoaded;
    private final Set<Long> loadingChatHistories = ConcurrentHashMap.newKeySet();
    private final Set<Long> reloadChatHistoriesRequested = ConcurrentHashMap.newKeySet();
    private volatile long oldestLoadedMessageId;
    private volatile boolean hasMoreHistory = true;
    private int clientId;
    private Thread receiver;
    private volatile String lastState = "starting";
    private volatile long savedMessagesChatId;
    private volatile long selfUserId;

    TdlibClient(Context context, Listener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    void start() {
        clientId = JsonClient.createClientId();
        running.set(true);
        receiver = new Thread(this::receiveLoop, "cloudnest-tdlib-receiver");
        receiver.setDaemon(true);
        receiver.start();
        send("getAuthorizationState", new JSONObject());
    }

    void setPhoneNumber(String phoneNumber) {
        JSONObject body = new JSONObject();
        put(body, "phone_number", phoneNumber);
        put(body, "settings", JSONObject.NULL);
        send("setAuthenticationPhoneNumber", body);
    }

    void logOut() { send("logOut", new JSONObject()); }

    void checkCode(String code) {
        JSONObject body = new JSONObject();
        put(body, "code", code);
        send("checkAuthenticationCode", body);
    }

    void setEmailAddress(String emailAddress) {
        JSONObject body = new JSONObject();
        put(body, "email_address", emailAddress);
        send("setAuthenticationEmailAddress", body);
    }

    void checkEmailCode(String code) {
        JSONObject authentication = new JSONObject();
        put(authentication, "@type", "emailAddressAuthenticationCode");
        put(authentication, "code", code);
        JSONObject body = new JSONObject();
        put(body, "code", authentication);
        send("checkAuthenticationEmailCode", body);
    }

    void checkPassword(String password) {
        JSONObject body = new JSONObject();
        put(body, "password", password);
        send("checkAuthenticationPassword", body);
    }

    void prepareStorage() {
        send("getMe", new JSONObject(), me -> {
            if (!"user".equals(me.optString("@type"))) {
                listener.onError("Telegram account পড়া যায়নি।");
                return;
            }
            selfUserId = me.optLong("id");
            TelegramProfile profile = new TelegramProfile(me);
            listener.onProfileLoaded(profile);
            if (profile.photoFileId > 0 && profile.photoPath.isEmpty()) downloadFileForPreview(profile.photoFileId);
            shareChatsById.remove(selfUserId);
            JSONObject body = new JSONObject();
            put(body, "user_id", me.optLong("id"));
            put(body, "force", false);
            send("createPrivateChat", body, chat -> {
                savedMessagesChatId = chat.optLong("id");
                shareChatsById.remove(savedMessagesChatId);
                if (savedMessagesChatId == 0) {
                    listener.onError("Telegram Saved Messages খুলতে পারেনি।");
                    return;
                }
                listener.onSavedMessagesReady(savedMessagesChatId);
            });
        });
    }

    void loadFiles() {
        if (savedMessagesChatId == 0) return;
        if (!loadingFiles.compareAndSet(false, true)) {
            reloadFilesRequested.set(true);
            return;
        }
        // A refresh starts at the newest message. Reset the paging cursor too;
        // otherwise the next older-page request can jump to a stale, much older
        // cursor and mark history complete after showing only the newest items.
        oldestLoadedMessageId = 0;
        hasMoreHistory = true;
        loadHistoryPage(0, false);
    }

    void loadMoreFiles() {
        if (savedMessagesChatId == 0) return;
        if (!hasMoreHistory) {
            // Keep MainActivity's loading state synchronized if its cached hint
            // outlives the live TDLib history cursor.
            notifyFilesLoaded();
            return;
        }
        if (!loadingFiles.compareAndSet(false, true)) {
            loadMoreFilesRequested.set(true);
            return;
        }
        long cursor = oldestLoadedMessageId;
        if (cursor == 0) {
            // A cached-list callback can request pagination before the first live
            // history response has established its cursor. Restart at the newest
            // edge instead of returning silently and leaving the UI stuck loading.
            loadHistoryPage(0, false);
            return;
        }
        loadHistoryPage(cursor, true);
    }

    void loadCloudNestFolders() {
        if (!running.get() || !"authorizationStateReady".equals(lastState)) {
            listener.onCloudNestFoldersLoaded(new ArrayList<>(), "Telegram-এ লগ ইন করা নেই।");
            return;
        }
        cloudNestFoldersRequested.set(true);
        if (shareChatsSnapshotLoaded) {
            publishCloudNestFolders("");
            return;
        }
        if (!loadingShareChats.get()) {
            loadContactsAfterChats.set(false);
            if (loadingShareChats.compareAndSet(false, true)) loadShareChatsPage(false);
        }
    }

    void loadCloudNestFolderFiles(long chatId, boolean olderPage) {
        if (chatId == 0 || !cloudNestChannelIds.contains(chatId)) return;
        ChannelHistoryState state = cloudNestChannelHistory.computeIfAbsent(chatId, ignored -> new ChannelHistoryState());
        long cursor;
        synchronized (state) {
            if (state.loading) {
                if (!olderPage) state.reloadRequested = true;
                return;
            }
            if (olderPage && !state.hasMore) return;
            if (!olderPage) {
                // Refresh the cursor before the next auto-pagination request.
                // Keep the cached files visible while the first page is fetched.
                state.oldestMessageId = 0;
                state.hasMore = true;
            }
            state.loading = true;
            cursor = olderPage ? state.oldestMessageId : 0;
        }
        JSONObject body = new JSONObject();
        put(body, "chat_id", chatId);
        put(body, "from_message_id", cursor);
        put(body, "offset", 0);
        put(body, "limit", 100);
        put(body, "only_local", false);
        send("getChatHistory", body, response -> {
            String error = "error".equals(response.optString("@type", ""))
                    ? safeTelegramError(response.optString("message", "")) : "";
            org.json.JSONArray items = response.optJSONArray("messages");
            long oldest = 0;
            if (error.isEmpty() && items != null) {
                synchronized (state) {
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject message = items.optJSONObject(i);
                        if (message == null) continue;
                        long messageId = message.optLong("id");
                        if (messageId == 0) continue;
                        if (oldest == 0 || messageId < oldest) oldest = messageId;
                        JSONObject content = message.optJSONObject("content");
                        if (content == null) continue;
                        StoredFile file = parseStorageMedia(message, content, chatId, true);
                        if (file != null) state.filesByMessageId.put(messageId, file);
                    }
                    if (items.length() == 0) state.hasMore = false;
                    else {
                        if (state.oldestMessageId == 0 || oldest < state.oldestMessageId) state.oldestMessageId = oldest;
                        state.hasMore = oldest > 0 && (!olderPage || oldest < cursor);
                    }
                }
            }
            boolean reloadFirstPage;
            synchronized (state) {
                state.loading = false;
                reloadFirstPage = state.reloadRequested;
                state.reloadRequested = false;
            }
            listener.onCloudNestChannelFilesLoaded(chatId, snapshotChannelFiles(state), state.hasMore, error);
            if (reloadFirstPage) loadCloudNestFolderFiles(chatId, false);
        }, true);
    }

    private List<StoredFile> snapshotChannelFiles(ChannelHistoryState state) {
        ArrayList<StoredFile> files;
        synchronized (state) { files = new ArrayList<>(state.filesByMessageId.values()); }
        files.sort(Comparator.comparingLong((StoredFile file) -> file.createdAt).reversed());
        return files;
    }

    private static final String TGDRIVE_FOLDER_PREFIX = "[TGDrive] ";

    private List<StoredFolder> snapshotCloudNestFolders() {
        ArrayList<StoredFolder> folders = new ArrayList<>();
        for (TelegramChat chat : shareChatsById.values()) {
            if (!chat.title.regionMatches(true, 0, TGDRIVE_FOLDER_PREFIX, 0, TGDRIVE_FOLDER_PREFIX.length())) continue;
            String name = chat.title.substring(TGDRIVE_FOLDER_PREFIX.length()).trim();
            if (name.isEmpty()) continue;
            cloudNestChannelIds.add(chat.chatId);
            cloudNestChannelHistory.computeIfAbsent(chat.chatId, ignored -> new ChannelHistoryState());
            folders.add(new StoredFolder("tg:" + chat.chatId, name, 0, chat.lastMessageAt, chat.isChannel));
        }
        folders.sort(Comparator.comparing(folder -> folder.name.toLowerCase(Locale.ROOT)));
        return folders;
    }

    private void publishCloudNestFolders(String error) {
        if (!cloudNestFoldersRequested.get()) return;
        List<StoredFolder> folders = snapshotCloudNestFolders();
        if (error == null || error.isEmpty()) resolvePendingFolderEnsures(folders);
        listener.onCloudNestFoldersLoaded(folders, error == null ? "" : error);
    }

    void createCloudNestFolder(String name, FolderCallback callback) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty() || cleanName.length() > 100) {
            callback.onComplete(false, null, "ফোল্ডারের নাম ১ থেকে ১০০ অক্ষরের মধ্যে দিন।");
            return;
        }
        JSONObject body = new JSONObject();
        put(body, "title", TGDRIVE_FOLDER_PREFIX + cleanName);
        put(body, "is_forum", false);
        // CloudNest folders are private, normal supergroups so files are ordinary
        // Telegram messages and members can see the same history in Telegram.
        put(body, "is_channel", false);
        put(body, "description", "CloudNest private file storage");
        put(body, "location", JSONObject.NULL);
        put(body, "message_auto_delete_time", 0);
        put(body, "for_import", false);
        send("createNewSupergroupChat", body, response -> {
            if (!"chat".equals(response.optString("@type", ""))) {
                callback.onComplete(false, null, safeTelegramError(response.optString("message", "Telegram private group তৈরি করা যায়নি।")));
                return;
            }
            rememberShareChat(response);
            long chatId = response.optLong("id");
            StoredFolder folder = new StoredFolder("tg:" + chatId, cleanName, 0, System.currentTimeMillis() / 1000L);
            cloudNestChannelIds.add(chatId);
            cloudNestChannelHistory.putIfAbsent(chatId, new ChannelHistoryState());
            cloudNestFoldersRequested.set(true);
            publishCloudNestFolders("");
            callback.onComplete(true, folder, "Telegram private group-এ ফোল্ডার তৈরি হয়েছে।");
        }, true);
    }

    void getCloudNestFolderInviteLink(String folderId, String folderName, InviteLinkCallback callback) {
        if (!running.get() || !"authorizationStateReady".equals(lastState)) {
            callback.onComplete(false, "", "Telegram-এ লগ ইন করা নেই।");
            return;
        }
        long chatId = 0;
        if (folderId != null && folderId.startsWith("tg:")) {
            try { chatId = Long.parseLong(folderId.substring(3)); } catch (NumberFormatException ignored) { }
        }
        if (chatId == 0 || !cloudNestChannelIds.contains(chatId) || selfUserId == 0) {
            callback.onComplete(false, "", "Telegram group পাওয়া যায়নি। Files তালিকা refresh করে আবার চেষ্টা করুন।");
            return;
        }
        final long targetChatId = chatId;
        JSONObject body = new JSONObject();
        put(body, "chat_id", targetChatId);
        put(body, "creator_user_id", selfUserId);
        put(body, "is_revoked", false);
        put(body, "offset_date", 0);
        put(body, "offset_invite_link", "");
        put(body, "limit", 100);
        send("getChatInviteLinks", body, response -> {
            if ("error".equals(response.optString("@type", ""))) {
                callback.onComplete(false, "", safeTelegramError(response.optString("message", "Group invite link পড়া যায়নি।")));
                return;
            }
            org.json.JSONArray links = response.optJSONArray("invite_links");
            String reusableLink = "";
            if (links != null) {
                long now = System.currentTimeMillis() / 1000L;
                for (int i = 0; i < links.length(); i++) {
                    JSONObject link = links.optJSONObject(i);
                    if (link == null || link.optBoolean("is_revoked") || !link.optBoolean("creates_join_request")) continue;
                    long expires = link.optLong("expiration_date");
                    long limit = link.optLong("member_limit");
                    if (expires > 0 && expires <= now) continue;
                    if (limit > 0 && link.optLong("member_count") >= limit) continue;
                    String candidate = link.optString("invite_link", "");
                    if (candidate.isEmpty()) continue;
                    if (link.optBoolean("is_primary")) { reusableLink = candidate; break; }
                    if (reusableLink.isEmpty()) reusableLink = candidate;
                }
            }
            if (!reusableLink.isEmpty()) {
                callback.onComplete(true, reusableLink, "");
                return;
            }
            JSONObject create = new JSONObject();
            put(create, "chat_id", targetChatId);
            String inviteName = "CloudNest " + (folderName == null || folderName.trim().isEmpty() ? "folder" : folderName.trim());
            int inviteCodePoints = inviteName.codePointCount(0, inviteName.length());
            if (inviteCodePoints > 32) inviteName = inviteName.substring(0, inviteName.offsetByCodePoints(0, 32));
            put(create, "name", inviteName);
            put(create, "expiration_date", 0);
            put(create, "member_limit", 0);
            // Keep the group private: link holders must be approved by its admin.
            put(create, "creates_join_request", true);
            send("createChatInviteLink", create, created -> {
                if ("error".equals(created.optString("@type", ""))) {
                    callback.onComplete(false, "", safeTelegramError(created.optString("message", "Group invite link তৈরি করা যায়নি।")));
                    return;
                }
                String invite = created.optString("invite_link", "");
                if (invite.isEmpty()) callback.onComplete(false, "", "Telegram invite link ফেরত দেয়নি।");
                else callback.onComplete(true, invite, "");
            }, true);
        }, true);
    }

    void ensureCloudNestFolder(String name, FolderCallback callback) {
        ensureCloudNestFolder(name, "", callback);
    }

    void ensureCloudNestFolder(String name, String preferredFolderId, FolderCallback callback) {
        String cleanName = name == null ? "" : name.trim();
        if (shareChatsSnapshotLoaded) {
            StoredFolder found = findCloudNestFolderById(preferredFolderId, snapshotCloudNestFolders());
            if (found == null) found = findCloudNestFolder(cleanName);
            if (found != null) { callback.onComplete(true, found, ""); return; }
            createCloudNestFolder(cleanName, callback);
            return;
        }
        // Background backup waits for the channel-list request to finish before this callback is resolved.
        synchronized (pendingFolderEnsures) { pendingFolderEnsures.add(new PendingFolderEnsure(cleanName, preferredFolderId, callback)); }
        loadCloudNestFolders();
    }

    private static final class PendingFolderEnsure {
        final String name; final String preferredFolderId; final FolderCallback callback;
        PendingFolderEnsure(String name, String preferredFolderId, FolderCallback callback) {
            this.name = name; this.preferredFolderId = preferredFolderId == null ? "" : preferredFolderId; this.callback = callback;
        }
    }
    private final Queue<PendingFolderEnsure> pendingFolderEnsures = new ArrayDeque<>();

    private StoredFolder findCloudNestFolder(String name) {
        if (name == null || name.isEmpty()) return null;
        StoredFolder legacyChannel = null;
        for (StoredFolder folder : snapshotCloudNestFolders()) {
            if (!folder.name.equalsIgnoreCase(name)) continue;
            if (!folder.isBroadcastChannel) return folder;
            if (legacyChannel == null) legacyChannel = folder;
        }
        return legacyChannel;
    }

    private StoredFolder findCloudNestFolderById(String id, List<StoredFolder> folders) {
        if (id == null || id.isEmpty()) return null;
        for (StoredFolder folder : folders) if (folder.id.equals(id)) return folder;
        return null;
    }

    private void resolvePendingFolderEnsures(List<StoredFolder> folders) {
        ArrayList<PendingFolderEnsure> pending = new ArrayList<>();
        synchronized (pendingFolderEnsures) { while (!pendingFolderEnsures.isEmpty()) pending.add(pendingFolderEnsures.poll()); }
        for (PendingFolderEnsure ensure : pending) {
            StoredFolder found = findCloudNestFolderById(ensure.preferredFolderId, folders);
            if (found == null) for (StoredFolder folder : folders) if (folder.name.equalsIgnoreCase(ensure.name)) { found = folder; break; }
            if (found != null) ensure.callback.onComplete(true, found, "");
            else createCloudNestFolder(ensure.name, ensure.callback);
        }
    }

    void loadMessageChats() {
        if (!running.get() || !"authorizationStateReady".equals(lastState)) {
            listener.onShareChatsLoaded(new ArrayList<>(), "Telegram-এ লগ ইন করা নেই।", false);
            return;
        }
        loadContactsAfterChats.set(true);
        if (shareChatsSnapshotLoaded) {
            if (!shareContactsLoaded) {
                if (loadingShareChats.compareAndSet(false, true)) loadShareContacts();
            } else listener.onShareChatsLoaded(snapshotShareChats(), "", true);
            return;
        }
        if (!loadingShareChats.compareAndSet(false, true)) return;
        loadShareChatsPage(false);
    }

    void loadShareChats() {
        loadContactsAfterChats.set(true);
        if (!running.get() || !"authorizationStateReady".equals(lastState)) {
            listener.onShareChatsLoaded(new ArrayList<>(), "Telegram-এ লগ ইন করা নেই।", false);
            return;
        }
        if (shareContactsLoaded) {
            listener.onShareChatsLoaded(snapshotShareChats(), "", true);
            return;
        }
        if (shareChatsSnapshotLoaded) {
            if (loadingShareChats.compareAndSet(false, true)) loadShareContacts();
            return;
        }
        if (!loadingShareChats.compareAndSet(false, true)) return;
        loadShareChatsPage(false);
    }

    private void loadShareChatsPage(boolean archived) {
        JSONObject body = new JSONObject();
        if (archived) {
            JSONObject list = new JSONObject();
            put(list, "@type", "chatListArchive");
            put(body, "chat_list", list);
        } else {
            put(body, "chat_list", JSONObject.NULL);
        }
        put(body, "limit", 100);
        send("loadChats", body, response -> {
            if ("error".equals(response.optString("@type"))) {
                int code = response.optInt("code", response.optInt("error_code", 0));
                if (code == 404) {
                    if (archived) {
                        shareChatsSnapshotLoaded = true;
                        publishCloudNestFolders("");
                        if (loadContactsAfterChats.get() && !shareContactsLoaded) {
                            // Render active dialogs immediately, then add account contacts in batches.
                            listener.onShareChatsLoaded(snapshotShareChats(), "", false);
                            loadShareContacts();
                        }
                        else finishShareChats("", false);
                    }
                    else loadShareChatsPage(true);
                } else {
                    String error = safeTelegramError(response.optString("message", ""));
                    publishCloudNestFolders(error);
                    finishShareChats(error, false);
                }
                return;
            }
            loadShareChatsPage(archived);
        }, true);
    }

    private void loadShareContacts() {
        if (!loadingContactChats.compareAndSet(false, true)) return;
        send("getContacts", new JSONObject(), response -> {
            if ("error".equals(response.optString("@type"))) {
                loadingContactChats.set(false);
                finishShareChats(safeTelegramError(response.optString("message", "")), false);
                return;
            }
            org.json.JSONArray users = response.optJSONArray("users");
            loadContactChatBatch(users, 0);
        }, true);
    }

    private void loadContactChatBatch(org.json.JSONArray users, int start) {
        if (users == null || start >= users.length()) {
            loadingContactChats.set(false);
            shareContactsLoaded = true;
            finishShareChats("", true);
            return;
        }
        final int next = Math.min(users.length(), start + 12);
        ArrayList<Long> userIds = new ArrayList<>();
        for (int i = start; i < next; i++) {
            JSONObject user = users.optJSONObject(i);
            long userId = user == null ? 0 : user.optLong("id");
            if (userId > 0) userIds.add(userId);
        }
        if (userIds.isEmpty()) {
            loadContactChatBatch(users, next);
            return;
        }
        AtomicInteger remaining = new AtomicInteger(userIds.size());
        for (Long userId : userIds) {
            JSONObject body = new JSONObject();
            put(body, "user_id", userId);
            put(body, "force", false);
            send("createPrivateChat", body, chat -> {
                if (!"error".equals(chat.optString("@type"))) rememberShareChat(chat);
                if (remaining.decrementAndGet() == 0) loadContactChatBatch(users, next);
            }, true);
        }
    }

    private List<TelegramChat> snapshotShareChats() {
        ArrayList<TelegramChat> chats = new ArrayList<>();
        for (TelegramChat chat : shareChatsById.values()) chats.add(chat);
        chats.sort(Comparator.comparingLong((TelegramChat chat) -> chat.lastMessageAt).reversed()
                .thenComparing(chat -> chat.title.toLowerCase(Locale.ROOT)));
        return chats;
    }

    private void finishShareChats(String error, boolean recipientsLoaded) {
        ArrayList<TelegramChat> chats = new ArrayList<>(snapshotShareChats());
        loadingShareChats.set(false);
        listener.onShareChatsLoaded(chats, error == null ? "" : error, recipientsLoaded);
    }

    void loadChatMessages(long chatId) {
        if (chatId == 0) return;
        if (!loadingChatHistories.add(chatId)) {
            reloadChatHistoriesRequested.add(chatId);
            return;
        }
        JSONObject body = new JSONObject();
        put(body, "chat_id", chatId);
        put(body, "from_message_id", 0);
        put(body, "offset", 0);
        put(body, "limit", 50);
        put(body, "only_local", false);
        send("getChatHistory", body, response -> {
            loadingChatHistories.remove(chatId);
            if ("error".equals(response.optString("@type"))) {
                listener.onChatMessagesLoaded(chatId, new ArrayList<>(), safeTelegramError(response.optString("message", "")));
                if (reloadChatHistoriesRequested.remove(chatId)) loadChatMessages(chatId);
                return;
            }
            ArrayList<TelegramMessage> result = new ArrayList<>();
            org.json.JSONArray messages = response.optJSONArray("messages");
            if (messages != null) {
                for (int i = 0; i < messages.length(); i++) {
                    JSONObject item = messages.optJSONObject(i);
                    TelegramMessage parsed = parseTelegramMessage(item);
                    if (parsed != null) result.add(parsed);
                }
            }
            result.sort(Comparator.comparingLong((TelegramMessage message) -> message.date)
                    .thenComparingLong(message -> message.messageId));
            listener.onChatMessagesLoaded(chatId, result, "");
            if (reloadChatHistoriesRequested.remove(chatId)) loadChatMessages(chatId);
        }, true);
    }

    void sendTextMessage(long chatId, String text, OperationCallback callback) {
        String cleanText = text == null ? "" : text.trim();
        if (chatId == 0 || cleanText.isEmpty()) {
            callback.onComplete(false, "মেসেজ খালি রাখা যাবে না।");
            return;
        }
        try {
            JSONObject formattedText = new JSONObject();
            put(formattedText, "@type", "formattedText");
            put(formattedText, "text", cleanText);
            put(formattedText, "entities", new org.json.JSONArray());
            JSONObject content = new JSONObject();
            put(content, "@type", "inputMessageText");
            put(content, "text", formattedText);
            put(content, "link_preview_options", JSONObject.NULL);
            put(content, "clear_draft", false);
            JSONObject body = baseSendMessage(chatId, content);
            send("sendMessage", body, response -> {
                boolean success = "message".equals(response.optString("@type"));
                callback.onComplete(success, success ? "" : safeTelegramError(response.optString("message", "")));
            }, true);
        } catch (Exception error) {
            callback.onComplete(false, "মেসেজ পাঠানোর অনুরোধ তৈরি করা যায়নি।");
        }
    }

    void forwardFile(StoredFile file, long targetChatId, OperationCallback callback) {
        ArrayList<StoredFile> one = new ArrayList<>();
        if (file != null) one.add(file);
        forwardFiles(one, targetChatId, callback);
    }

    void forwardFiles(List<StoredFile> files, long targetChatId, OperationCallback callback) {
        if (files == null || files.isEmpty() || targetChatId == 0) {
            callback.onComplete(false, "Forward করার জন্য ফাইল বা chat পাওয়া যায়নি।");
            return;
        }
        Map<Long, ArrayList<StoredFile>> grouped = new LinkedHashMap<>();
        for (StoredFile file : files) {
            if (file == null || file.messageId <= 0 || file.chatId == 0) continue;
            grouped.computeIfAbsent(file.chatId, ignored -> new ArrayList<>()).add(file);
        }
        if (grouped.isEmpty()) { callback.onComplete(false, "Forward করার জন্য কোনো বৈধ ফাইল নেই।"); return; }
        ArrayList<Map.Entry<Long, ArrayList<StoredFile>>> groups = new ArrayList<>(grouped.entrySet());
        for (Map.Entry<Long, ArrayList<StoredFile>> entry : groups) {
            entry.getValue().sort(Comparator.comparingLong(file -> file.messageId));
        }
        forwardFileGroups(groups, targetChatId, 0, callback);
    }

    private void forwardFileGroups(List<Map.Entry<Long, ArrayList<StoredFile>>> groups, long targetChatId,
                                   int groupIndex, OperationCallback callback) {
        if (groupIndex >= groups.size()) { callback.onComplete(true, ""); return; }
        Map.Entry<Long, ArrayList<StoredFile>> group = groups.get(groupIndex);
        forwardFilesChunk(group.getValue(), targetChatId, group.getKey(), 0, (success, message) -> {
            if (!success) callback.onComplete(false, message);
            else forwardFileGroups(groups, targetChatId, groupIndex + 1, callback);
        });
    }

    private void forwardFilesChunk(List<StoredFile> files, long targetChatId, long fromChatId,
                                   int offset, OperationCallback callback) {
        int end = Math.min(offset + 100, files.size());
        JSONObject body = new JSONObject();
        put(body, "chat_id", targetChatId);
        put(body, "topic_id", JSONObject.NULL);
        put(body, "from_chat_id", fromChatId);
        org.json.JSONArray messageIds = new org.json.JSONArray();
        for (int i = offset; i < end; i++) messageIds.put(files.get(i).messageId);
        put(body, "message_ids", messageIds);
        put(body, "options", JSONObject.NULL);
        put(body, "send_copy", false);
        put(body, "remove_caption", false);
        send("forwardMessages", body, response -> {
            org.json.JSONArray messages = response.optJSONArray("messages");
            boolean success = "messages".equals(response.optString("@type"))
                    && messages != null && messages.length() >= end - offset;
            if (!success) {
                callback.onComplete(false, "error".equals(response.optString("@type"))
                        ? safeTelegramError(response.optString("message", ""))
                        : "Telegram ফাইলটি forward করতে পারেনি।");
                return;
            }
            if (end >= files.size()) callback.onComplete(true, "");
            else forwardFilesChunk(files, targetChatId, fromChatId, end, callback);
        }, true);
    }

    private void loadHistoryPage(long cursor, boolean olderPage) {
        JSONObject body = new JSONObject();
        put(body, "chat_id", savedMessagesChatId);
        put(body, "from_message_id", cursor);
        put(body, "offset", 0);
        put(body, "limit", 100);
        put(body, "only_local", false);
        send("getChatHistory", body, messages -> {
            if ("error".equals(messages.optString("@type"))) {
                // Release the UI's paging spinner and let an explicit pull-to-refresh
                // retry this transient Telegram/network failure. Do not discard the
                // already indexed messages.
                hasMoreHistory = false;
                notifyFilesLoaded();
                listener.onError(safeTelegramError(messages.optString("message", "")));
                finishHistoryLoad();
                return;
            }
            org.json.JSONArray items = messages.optJSONArray("messages");
            long oldestMessageId = 0;
            if (items != null) {
                for (int i = 0; i < items.length(); i++) {
                    JSONObject message = items.optJSONObject(i);
                    if (message == null) continue;
                    long messageId = message.optLong("id");
                    if (messageId == 0) continue;
                    if (oldestMessageId == 0 || messageId < oldestMessageId) oldestMessageId = messageId;
                    JSONObject content = message.optJSONObject("content");
                    if (content == null) continue;
                    String contentType = content.optString("@type", "");
                    if ("messageText".equals(contentType)) {
                        StoredFolder folder = parseFolderMessage(message, content);
                        if (folder != null) loadedFoldersByMessageId.put(messageId, folder);
                        continue;
                    }
                    StoredFile storedFile = parseSavedMedia(message, content);
                    if (storedFile != null) loadedFilesByMessageId.put(messageId, storedFile);
                }
            }
            if (items == null || items.length() == 0) {
                hasMoreHistory = false;
            } else {
                if (oldestLoadedMessageId == 0 || oldestMessageId < oldestLoadedMessageId) {
                    oldestLoadedMessageId = oldestMessageId;
                }
                // TDLib may return fewer than the requested limit even when older messages remain.
                // Keep paging until an empty response or a cursor that cannot move farther back.
                hasMoreHistory = oldestMessageId > 0 && (!olderPage || oldestMessageId < cursor);
            }
            notifyFilesLoaded();
            finishHistoryLoad();
        });
    }

    private void notifyFilesLoaded() {
        ArrayList<StoredFile> files = new ArrayList<>(loadedFilesByMessageId.values());
        ArrayList<StoredFolder> folders = new ArrayList<>(loadedFoldersByMessageId.values());
        files.sort(Comparator.comparingLong((StoredFile file) -> file.messageId).reversed());
        folders.sort(Comparator.comparingLong((StoredFolder folder) -> folder.messageId).reversed());
        listener.onFilesLoaded(folders, files, hasMoreHistory);
    }

    private void finishHistoryLoad() {
        loadingFiles.set(false);
        if (reloadFilesRequested.getAndSet(false)) loadFiles();
        else if (loadMoreFilesRequested.getAndSet(false)) loadMoreFiles();
    }

    private StoredFolder parseFolderMessage(JSONObject message, JSONObject content) {
        JSONObject textObject = content.optJSONObject("text");
        String text = textObject == null ? "" : textObject.optString("text", "");
        String marker = "CLOUDNEST_FOLDER_V1\n";
        if (text.startsWith("📁 CloudNest folder\nCLOUDNEST_FOLDER_V2\n")) marker = "📁 CloudNest folder\nCLOUDNEST_FOLDER_V2\n";
        if (!text.startsWith(marker)) return null;
        String[] lines = text.substring(marker.length()).split("\\n", 2);
        if (lines.length < 2 || lines[0].isEmpty()) return null;
        String name = decodeMetadata(lines[1]);
        if (name.isEmpty()) return null;
        return new StoredFolder(lines[0], name, message.optLong("id"), message.optLong("date"));
    }

    private StoredFile parseSavedMedia(JSONObject message, JSONObject content) {
        return parseStorageMedia(message, content, savedMessagesChatId, false);
    }

    private StoredFile parseStorageMedia(JSONObject message, JSONObject content, long expectedChatId, boolean cloudNestChannel) {
        String type = content.optString("@type", "");
        long messageId = message.optLong("id");
        long chatId = message.optLong("chat_id");
        long date = message.optLong("date");
        if (expectedChatId == 0 || chatId != expectedChatId) return null;
        String channelFolderId = cloudNestChannel ? "tg:" + chatId : "";
        if ("messageDocument".equals(type)) {
            JSONObject caption = content.optJSONObject("caption");
            String captionText = caption == null ? "" : caption.optString("text", "");
            String[] metadata = parseFileMarker(captionText);
            if (metadata == null) metadata = new String[]{"", "", "", "false"};
            JSONObject document = content.optJSONObject("document");
            JSONObject file = document == null ? null : document.optJSONObject("document");
            if (document == null || file == null) return null;
            JSONObject thumbnail = document.optJSONObject("thumbnail");
            JSONObject thumbFile = thumbnail == null ? null : thumbnail.optJSONObject("file");
            String telegramName = document.optString("file_name", "");
            String name = metadata[1].isEmpty() ? telegramName : metadata[1];
            if (name.isEmpty()) name = "file_" + messageId;
            return new StoredFile(file.optInt("id"), name,
                    document.optString("mime_type", "application/octet-stream"), file.optLong("size"),
                    messageId, chatId, date, cloudNestChannel ? channelFolderId : metadata[0], metadata[2],
                    thumbFile == null ? 0 : thumbFile.optInt("id"), cloudNestChannel || Boolean.parseBoolean(metadata[3]));
        }
        if ("messageAudio".equals(type)) {
            JSONObject audio = content.optJSONObject("audio");
            JSONObject file = audio == null ? null : audio.optJSONObject("audio");
            if (audio == null || file == null) return null;
            String mime = audio.optString("mime_type", "audio/mpeg");
            String name = audio.optString("file_name", "");
            if (name.isEmpty()) {
                String title = audio.optString("title", "").trim();
                String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
                if (extension == null || extension.isEmpty()) extension = "audio";
                name = (title.isEmpty() ? "audio_" + messageId : title) + "." + extension;
            }
            return new StoredFile(file.optInt("id"), name, mime, file.optLong("size"),
                    messageId, chatId, date, channelFolderId, "", 0, cloudNestChannel);
        }
        if ("messageVoiceNote".equals(type)) {
            JSONObject voice = content.optJSONObject("voice_note");
            JSONObject file = voice == null ? null : voice.optJSONObject("voice");
            if (voice == null || file == null) return null;
            String mime = voice.optString("mime_type", "audio/ogg");
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
            if (extension == null || extension.isEmpty()) extension = "ogg";
            return new StoredFile(file.optInt("id"), "voice_" + messageId + "." + extension,
                    mime, file.optLong("size"), messageId, chatId, date, channelFolderId, "", 0, cloudNestChannel);
        }
        if ("messagePhoto".equals(type)) {
            JSONObject photo = content.optJSONObject("photo");
            org.json.JSONArray sizes = photo == null ? null : photo.optJSONArray("sizes");
            if (sizes == null || sizes.length() == 0) return null;
            JSONObject largest = null, smallest = null, preview = null;
            long largestArea = -1, smallestArea = Long.MAX_VALUE, previewArea = -1;
            for (int i = 0; i < sizes.length(); i++) {
                JSONObject size = sizes.optJSONObject(i);
                JSONObject file = size == null ? null : size.optJSONObject("photo");
                if (file == null || file.optInt("id") <= 0) continue;
                long area = (long) size.optInt("width") * size.optInt("height");
                if (area > largestArea) { largest = file; largestArea = area; }
                if (area < smallestArea) { smallest = file; smallestArea = area; }
                if (area <= 512L * 512 && area > previewArea) { preview = file; previewArea = area; }
            }
            if (largest == null) return null;
            if (preview == null) preview = smallest;
            String name = "photo_" + new java.text.SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT)
                    .format(new java.util.Date(date * 1000L)) + "_" + messageId + ".jpg";
            return new StoredFile(largest.optInt("id"), name, "image/jpeg", largest.optLong("size"),
                    messageId, chatId, date, channelFolderId, "", preview == null ? 0 : preview.optInt("id"), cloudNestChannel);
        }
        if ("messageVideo".equals(type) || "messageAnimation".equals(type) || "messageVideoNote".equals(type)) {
            String key = "messageVideo".equals(type) ? "video" : ("messageAnimation".equals(type) ? "animation" : "video_note");
            JSONObject media = content.optJSONObject(key);
            if (media == null) return null;
            String fileKey = "messageVideoNote".equals(type) ? "video" : key;
            JSONObject file = media.optJSONObject(fileKey);
            if (file == null) return null;
            JSONObject thumbnail = media.optJSONObject("thumbnail");
            JSONObject thumbFile = thumbnail == null ? null : thumbnail.optJSONObject("file");
            String name = media.optString("file_name", "");
            if (name.isEmpty()) name = "video_" + messageId + ".mp4";
            String mime = media.optString("mime_type", "video/mp4");
            return new StoredFile(file.optInt("id"), name, mime, file.optLong("size"), messageId, chatId,
                    date, channelFolderId, "", thumbFile == null ? 0 : thumbFile.optInt("id"), cloudNestChannel);
        }
        return null;
    }

    private TelegramMessage parseTelegramMessage(JSONObject message) {
        if (message == null) return null;
        JSONObject content = message.optJSONObject("content");
        if (content == null) return null;
        String type = content.optString("@type", "");
        String text = "";
        if ("messageText".equals(type)) {
            JSONObject formatted = content.optJSONObject("text");
            text = formatted == null ? "" : formatted.optString("text", "");
        } else {
            JSONObject caption = content.optJSONObject("caption");
            if (caption == null) caption = content.optJSONObject("text");
            String captionText = caption == null ? "" : caption.optString("text", "").trim();
            String label = "";
            if ("messagePhoto".equals(type)) label = "📷 Photo";
            else if ("messageVideo".equals(type) || "messageVideoNote".equals(type)) {
                JSONObject video = content.optJSONObject("video");
                label = "▶ " + (video == null ? "Video" : video.optString("file_name", "Video"));
            } else if ("messageAnimation".equals(type)) label = "GIF";
            else if ("messageDocument".equals(type)) {
                JSONObject document = content.optJSONObject("document");
                label = "📎 " + (document == null ? "File" : document.optString("file_name", "File"));
            } else if ("messageAudio".equals(type)) label = "🎵 Audio";
            else if ("messageVoiceNote".equals(type)) label = "🎙 Voice message";
            else if ("messageSticker".equals(type)) label = "Sticker";
            else if ("messageContact".equals(type)) label = "Contact";
            else if ("messageLocation".equals(type) || "messageVenue".equals(type)) label = "Location";
            else if ("messagePoll".equals(type)) label = "Poll";
            else if ("messageCall".equals(type)) label = "Call";
            else if ("messageService".equals(type)) label = "Telegram service message";
            text = captionText.isEmpty() ? label : label.isEmpty() ? captionText : label + "\n" + captionText;
        }
        if (text.trim().isEmpty()) return null;
        return new TelegramMessage(message.optLong("id"), message.optLong("chat_id"),
                message.optLong("date"), message.optBoolean("is_outgoing"), text);
    }

    /** Returns {folder id, display name, stable backup key, app-managed flag}. */
    private String[] parseFileMarker(String text) {
        if ("CLOUDNEST_FILE_V1".equals(text)) return new String[]{"", "", "", "true"};
        String friendlyPrefix = "☁ CloudNest backup\nCLOUDNEST_FILE_V3\n";
        if (text.startsWith(friendlyPrefix)) {
            String[] lines = text.substring(friendlyPrefix.length()).split("\\n", 3);
            if (lines.length < 3) return null;
            return new String[]{lines[0], decodeMetadata(lines[1]), lines[2], "true"};
        }
        if (!text.startsWith("CLOUDNEST_FILE_V2\n")) return null;
        String[] lines = text.split("\\n", 4);
        if (lines.length < 4) return null;
        return new String[]{lines[1], decodeMetadata(lines[2]), lines[3], "true"};
    }

    static String encodeMetadata(String value) {
        return Base64.encodeToString((value == null ? "" : value).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING);
    }

    private String decodeMetadata(String value) {
        try {
            return new String(Base64.decode(value, Base64.URL_SAFE | Base64.NO_WRAP), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ignored) { return ""; }
    }

    void uploadFile(String path) {
        File file = new File(path);
        uploadFile(path, "", file.getName(), "", null);
    }

    void uploadFile(String path, String folderId, String displayName, String backupKey, UploadCallback callback) {
        if (savedMessagesChatId == 0) {
            finishUploadCallback(callback, false, -1, "Telegram Saved Messages এখনো প্রস্তুত হয়নি।");
            return;
        }
        long destinationChatId = chatIdForFolder(folderId);
        if (destinationChatId == 0) {
            finishUploadCallback(callback, false, -1, "Telegram folder পাওয়া যায়নি। Files থেকে folder-টি আবার refresh করুন।");
            return;
        }
        File localFile = new File(path);
        if (!localFile.isFile()) {
            finishUploadCallback(callback, false, -1, "আপলোডের জন্য নির্বাচিত ফাইলটি পড়া যায়নি।");
            return;
        }
        String thumbnailPath = null;
        try {
            String cleanName = displayName == null || displayName.trim().isEmpty() ? localFile.getName() : displayName.trim();
            JSONObject thumbnail = createThumbnailInput(localFile, cleanName);
            if (thumbnail != null) thumbnailPath = thumbnail.optJSONObject("thumbnail").optString("path", null);
            final String stagedThumbnailPath = thumbnailPath;
            JSONObject local = new JSONObject();
            local.put("@type", "inputFileLocal");
            local.put("path", localFile.getAbsolutePath());
            JSONObject inputDocument = new JSONObject();
            inputDocument.put("@type", "inputDocument");
            inputDocument.put("document", local);
            inputDocument.put("thumbnail", thumbnail == null ? JSONObject.NULL : thumbnail);
            inputDocument.put("disable_content_type_detection", false);
            JSONObject caption = new JSONObject();
            caption.put("@type", "formattedText");
            String visibleLabel = "☁ CloudNest backup\n";
            String metadataText = "CLOUDNEST_FILE_V3\n" + (folderId == null ? "" : folderId) + "\n"
                    + encodeMetadata(cleanName) + "\n" + (backupKey == null ? "" : backupKey);
            caption.put("text", visibleLabel + metadataText);
            caption.put("entities", spoilerEntity(visibleLabel.length(), metadataText.length()));
            JSONObject content = new JSONObject();
            content.put("@type", "inputMessageDocument");
            content.put("document", inputDocument);
            content.put("caption", caption);
            JSONObject body = baseSendMessage(destinationChatId, content);
            listener.onStorageStatus(destinationChatId == savedMessagesChatId
                    ? "Telegram Saved Messages-এ আপলোড শুরু হয়েছে…" : "Telegram folder-এ আপলোড শুরু হয়েছে…");
            send("sendMessage", body, sent -> {
                if ("error".equals(sent.optString("@type"))) {
                    String detail = safeTelegramError(sent.optString("message", ""));
                    cleanupStagedFiles(localFile.getAbsolutePath(), stagedThumbnailPath);
                    listener.onTransferStatus(-1, "upload", cleanName, -1, false);
                    listener.onError(detail);
                    finishUploadCallback(callback, false, -1, detail);
                    return;
                }
                JSONObject sentContent = sent.optJSONObject("content");
                JSONObject sentDocument = sentContent == null ? null : sentContent.optJSONObject("document");
                JSONObject sentFile = sentDocument == null ? null : sentDocument.optJSONObject("document");
                if (sentFile != null) {
                    int fileId = sentFile.optInt("id");
                    long messageId = sent.optLong("id");
                    JSONObject remote = sentFile.optJSONObject("remote");
                    if (remote != null && remote.optBoolean("is_uploading_completed")) {
                        cleanupStagedFiles(localFile.getAbsolutePath(), stagedThumbnailPath);
                        listener.onStorageStatus("Telegram-এ ফাইল আপলোড সম্পন্ন হয়েছে।");
                        listener.onTransferStatus(fileId, "upload", cleanName, 100, false);
                        finishUploadCallback(callback, true, fileId, "Telegram-এ ব্যাকআপ সম্পন্ন হয়েছে।");
                    } else if (fileId > 0) {
                        stagedUploads.put(fileId, new StagedUpload(localFile.getAbsolutePath(), stagedThumbnailPath, callback, messageId));
                        if (messageId != 0) uploadByMessageId.put(messageId, fileId);
                        listener.onTransferStatus(fileId, "upload", cleanName, 0, true);
                        listener.onStorageStatus("Telegram-এ ফাইল আপলোড চলছে…");
                    } else {
                        cleanupStagedFiles(localFile.getAbsolutePath(), stagedThumbnailPath);
                        finishUploadCallback(callback, false, -1, "Telegram আপলোডের ফাইল আইডি ফেরত দেয়নি।");
                    }
                } else {
                    cleanupStagedFiles(localFile.getAbsolutePath(), stagedThumbnailPath);
                    listener.onTransferStatus(-1, "upload", cleanName, -1, false);
                    finishUploadCallback(callback, false, -1, "Telegram ফাইল বার্তার তথ্য ফেরত দেয়নি।");
                }
                if (destinationChatId == savedMessagesChatId) loadFiles();
                else loadCloudNestFolderFiles(destinationChatId, false);
            });
        } catch (Exception error) {
            cleanupStagedFiles(localFile.getAbsolutePath(), thumbnailPath);
            finishUploadCallback(callback, false, -1, "ফাইল আপলোডের অনুরোধ তৈরি করা যায়নি।");
            listener.onError("ফাইল আপলোডের অনুরোধ তৈরি করা যায়নি।");
        }
    }

    private void finishUploadCallback(UploadCallback callback, boolean success, int fileId, String message) {
        if (callback != null) callback.onComplete(success, fileId, message);
    }

    private long chatIdForFolder(String folderId) {
        if (folderId != null && folderId.startsWith("tg:")) {
            try {
                long chatId = Long.parseLong(folderId.substring(3));
                return cloudNestChannelIds.contains(chatId) ? chatId : 0;
            } catch (NumberFormatException ignored) { return 0; }
        }
        return savedMessagesChatId;
    }

    void createFolder(String id, String name, FolderCallback callback) { createCloudNestFolder(name, callback); }

    void editFileMetadata(StoredFile file, String folderId, String displayName, OperationCallback callback) {
        if (file == null || file.messageId == 0 || savedMessagesChatId == 0) {
            callback.onComplete(false, "এই ফাইলের তথ্য পরিবর্তন করা যায়নি.");
            return;
        }
        try {
            JSONObject caption = new JSONObject();
            caption.put("@type", "formattedText");
            String visibleLabel = "☁ CloudNest backup\n";
            String metadataText = "CLOUDNEST_FILE_V3\n" + (folderId == null ? "" : folderId) + "\n"
                    + encodeMetadata(displayName) + "\n" + (file.backupKey == null ? "" : file.backupKey);
            caption.put("text", visibleLabel + metadataText);
            caption.put("entities", spoilerEntity(visibleLabel.length(), metadataText.length()));
            JSONObject body = new JSONObject();
            body.put("chat_id", file.chatId);
            body.put("message_id", file.messageId);
            body.put("reply_markup", JSONObject.NULL);
            body.put("caption", caption);
            body.put("show_caption_above_media", false);
            send("editMessageCaption", body, response -> {
                boolean success = !"error".equals(response.optString("@type"));
                if (success) {
                    String updatedFolderId = cloudNestChannelIds.contains(file.chatId)
                            ? "tg:" + file.chatId : (folderId == null ? "" : folderId);
                    StoredFile updated = new StoredFile(file.fileId,
                            displayName == null || displayName.isEmpty() ? file.name : displayName,
                            file.mimeType, file.size, file.messageId, file.chatId, file.createdAt,
                            updatedFolderId, file.backupKey, file.thumbnailFileId, file.cloudNestManaged);
                    if (cloudNestChannelIds.contains(file.chatId)) {
                        ChannelHistoryState state = cloudNestChannelHistory.get(file.chatId);
                        if (state != null) synchronized (state) { state.filesByMessageId.put(file.messageId, updated); }
                        listener.onCloudNestChannelFilesLoaded(file.chatId,
                                state == null ? java.util.Collections.singletonList(updated) : snapshotChannelFiles(state),
                                state != null && state.hasMore, "");
                    } else {
                        loadedFilesByMessageId.put(file.messageId, updated);
                        notifyFilesLoaded();
                        loadFiles();
                    }
                }
                callback.onComplete(success, success ? "ফাইলের তথ্য আপডেট হয়েছে।" : safeTelegramError(response.optString("message", "")));
            });
        } catch (Exception error) { callback.onComplete(false, "ফাইলের তথ্য আপডেট করা যায়নি।"); }
    }

    private JSONObject baseSendMessage(JSONObject content) throws Exception {
        return baseSendMessage(savedMessagesChatId, content);
    }

    private JSONObject baseSendMessage(long chatId, JSONObject content) throws Exception {
        JSONObject body = new JSONObject();
        body.put("chat_id", chatId);
        body.put("topic_id", JSONObject.NULL);
        body.put("reply_to", JSONObject.NULL);
        body.put("options", JSONObject.NULL);
        body.put("reply_markup", JSONObject.NULL);
        body.put("input_message_content", content);
        return body;
    }

    void deleteFile(StoredFile file, OperationCallback callback) {
        if (file == null || file.messageId == 0 || file.chatId == 0) {
            callback.onComplete(false, "এই ফাইলটি মুছে ফেলা যায়নি।");
            return;
        }
        org.json.JSONArray messageIds = new org.json.JSONArray();
        messageIds.put(file.messageId);
        JSONObject body = new JSONObject();
        put(body, "chat_id", file.chatId);
        put(body, "message_ids", messageIds);
        put(body, "revoke", true);
        send("deleteMessages", body, response -> {
            boolean success = "ok".equals(response.optString("@type"));
            if (success) {
                removeDeletedFromStorage(file.chatId, java.util.Collections.singletonList(file.messageId));
            }
            callback.onComplete(success, success ? "Telegram storage থেকে ফাইলটি মুছে ফেলা হয়েছে।"
                    : safeTelegramError(response.optString("message", "")));
        });
    }

    private void removeDeletedFromStorage(long chatId, List<Long> messageIds) {
        if (chatId == savedMessagesChatId) {
            for (Long messageId : messageIds) {
                if (messageId != null) {
                    loadedFilesByMessageId.remove(messageId);
                    loadedFoldersByMessageId.remove(messageId);
                }
            }
            listener.onMessagesDeleted(messageIds);
            notifyFilesLoaded();
            loadFiles();
            return;
        }
        ChannelHistoryState state = cloudNestChannelHistory.get(chatId);
        if (state != null) synchronized (state) {
            for (Long messageId : messageIds) if (messageId != null) state.filesByMessageId.remove(messageId);
        }
        listener.onCloudNestMessagesDeleted(chatId, messageIds);
        loadCloudNestFolderFiles(chatId, false);
    }

    void deleteFiles(List<StoredFile> files, OperationCallback callback) {
        if (files == null || files.isEmpty()) {
            callback.onComplete(false, "ডিলিট করার জন্য কোনো ফাইল বাছাই করা হয়নি।");
            return;
        }
        Map<Long, ArrayList<Long>> messageIdsByChat = new LinkedHashMap<>();
        for (StoredFile file : files) {
            if (file == null || file.messageId <= 0 || file.chatId == 0) continue;
            messageIdsByChat.computeIfAbsent(file.chatId, ignored -> new ArrayList<>()).add(file.messageId);
        }
        if (messageIdsByChat.isEmpty()) {
            callback.onComplete(false, "বাছাই করা ফাইলগুলো Telegram থেকে ডিলিট করা যায়নি।");
            return;
        }
        deleteFilesFromChats(new ArrayList<>(messageIdsByChat.entrySet()), 0, 0, 0, callback);
    }

    private void deleteFilesFromChats(List<Map.Entry<Long, ArrayList<Long>>> chats, int index,
                                     int deletedCount, int failedCount, OperationCallback callback) {
        if (index >= chats.size()) {
            callback.onComplete(failedCount == 0, deletedCount + "টি ফাইল ডিলিট হয়েছে; " + failedCount + "টি ব্যর্থ হয়েছে।");
            return;
        }
        Map.Entry<Long, ArrayList<Long>> entry = chats.get(index);
        deleteMessageChunk(entry.getKey(), entry.getValue(), 0, 0, 0, (success, message) -> {
            int deleted = deletedCount;
            int failed = failedCount;
            java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("(\\d+)টি ফাইল ডিলিট হয়েছে; (\\d+)টি ব্যর্থ হয়েছে\\.").matcher(message == null ? "" : message);
            if (matcher.find()) {
                deleted += Integer.parseInt(matcher.group(1));
                failed += Integer.parseInt(matcher.group(2));
            } else if (success) deleted += entry.getValue().size();
            else failed += entry.getValue().size();
            deleteFilesFromChats(chats, index + 1, deleted, failed, callback);
        });
    }

    private void deleteMessageChunk(long chatId, List<Long> messageIds, int offset,
                                   int deletedCount, int failedCount, OperationCallback callback) {
        if (offset >= messageIds.size()) {
            if (deletedCount > 0) {
                if (chatId == savedMessagesChatId) {
                    notifyFilesLoaded();
                    loadFiles();
                } else loadCloudNestFolderFiles(chatId, false);
            }
            boolean success = failedCount == 0;
            callback.onComplete(success, deletedCount + "টি ফাইল ডিলিট হয়েছে; " + failedCount + "টি ব্যর্থ হয়েছে.");
            return;
        }
        int end = Math.min(offset + 100, messageIds.size());
        org.json.JSONArray chunk = new org.json.JSONArray();
        for (int i = offset; i < end; i++) chunk.put(messageIds.get(i));
        JSONObject body = new JSONObject();
        put(body, "chat_id", chatId);
        put(body, "message_ids", chunk);
        put(body, "revoke", true);
        send("deleteMessages", body, response -> {
            boolean succeeded = "ok".equals(response.optString("@type"));
            int nextDeleted = deletedCount;
            int nextFailed = failedCount;
            if (succeeded) {
                ArrayList<Long> deletedIds = new ArrayList<>();
                for (int i = offset; i < end; i++) {
                    Long messageId = messageIds.get(i);
                    if (chatId == savedMessagesChatId) loadedFilesByMessageId.remove(messageId);
                    else {
                        ChannelHistoryState state = cloudNestChannelHistory.get(chatId);
                        if (state != null) synchronized (state) { state.filesByMessageId.remove(messageId); }
                    }
                    deletedIds.add(messageId);
                }
                if (chatId == savedMessagesChatId) listener.onMessagesDeleted(deletedIds);
                else listener.onCloudNestMessagesDeleted(chatId, deletedIds);
                nextDeleted += end - offset;
            } else nextFailed += end - offset;
            deleteMessageChunk(chatId, messageIds, end, nextDeleted, nextFailed, callback);
        });
    }

    private org.json.JSONArray spoilerEntity(int offset, int length) throws Exception {
        org.json.JSONArray entities = new org.json.JSONArray();
        if (length <= 0) return entities;
        JSONObject type = new JSONObject();
        type.put("@type", "textEntityTypeSpoiler");
        JSONObject entity = new JSONObject();
        entity.put("@type", "textEntity");
        entity.put("offset", offset);
        entity.put("length", length);
        entity.put("type", type);
        entities.put(entity);
        return entities;
    }

    private JSONObject createThumbnailInput(File source, String displayName) throws Exception {
        String extension = "";
        int dot = displayName.lastIndexOf('.');
        if (dot >= 0 && dot < displayName.length() - 1) extension = displayName.substring(dot + 1).toLowerCase(Locale.ROOT);
        String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        Bitmap bitmap = null;
        if (mime != null && mime.startsWith("image/")) {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(source.getAbsolutePath(), bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            while (Math.max(bounds.outWidth / sample, bounds.outHeight / sample) > 320) sample *= 2;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            bitmap = BitmapFactory.decodeFile(source.getAbsolutePath(), options);
        } else if (mime != null && mime.startsWith("video/")) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(source.getAbsolutePath());
                bitmap = retriever.getFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                if (bitmap == null) bitmap = retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
            } catch (RuntimeException ignored) {
                return null;
            } finally {
                try { retriever.release(); } catch (RuntimeException ignored) { }
            }
        }
        if (bitmap == null) return null;
        int width = bitmap.getWidth(), height = bitmap.getHeight();
        int max = Math.max(width, height);
        if (max > 320) {
            float scale = 320f / max;
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, Math.max(1, Math.round(width * scale)),
                    Math.max(1, Math.round(height * scale)), true);
            if (scaled != bitmap) bitmap.recycle();
            bitmap = scaled;
            width = bitmap.getWidth(); height = bitmap.getHeight();
        }
        File thumbnailFile = new File(source.getParentFile(), "cloudnest_thumbnail.jpg");
        boolean saved;
        try (FileOutputStream output = new FileOutputStream(thumbnailFile)) {
            saved = bitmap.compress(Bitmap.CompressFormat.JPEG, 82, output);
        } finally { bitmap.recycle(); }
        if (!saved || !thumbnailFile.isFile() || thumbnailFile.length() == 0) return null;
        JSONObject input = new JSONObject();
        input.put("@type", "inputThumbnail");
        JSONObject thumbnail = new JSONObject();
        thumbnail.put("@type", "inputFileLocal");
        thumbnail.put("path", thumbnailFile.getAbsolutePath());
        input.put("thumbnail", thumbnail);
        input.put("width", width);
        input.put("height", height);
        return input;
    }

    private void cleanupStagedFiles(String path, String thumbnailPath) {
        if (thumbnailPath != null && !thumbnailPath.isEmpty()) new File(thumbnailPath).delete();
        deleteStagedFile(path);
    }

    void downloadFile(int fileId) {
        downloadFile(fileId, "File");
    }

    void downloadFile(int fileId, String name) {
        downloadFile(fileId, 32, true, true, name);
    }

    void downloadFileSilently(int fileId) {
        downloadFile(fileId, 32, false, true, "File");
    }

    void downloadFileForPreview(int fileId) {
        downloadFile(fileId, 2, false, false, "");
    }

    void deleteFileFromCache(int fileId, OperationCallback callback) {
        if (fileId <= 0) {
            callback.onComplete(false, "এই ছবির Telegram file ID পাওয়া যায়নি।");
            return;
        }
        JSONObject body = new JSONObject();
        put(body, "file_id", fileId);
        send("deleteFile", body, response -> {
            boolean success = "ok".equals(response.optString("@type"));
            if (success) {
                fileStates.remove(fileId);
                requestedFullFileIds.remove(fileId);
                activeDownloads.remove(fileId);
                downloadedThumbnailPaths.remove(fileId);
                downloadedThumbnailFileIds.remove(fileId);
                thumbnailFileIds.remove(fileId);
                activeThumbnailFileIds.remove(fileId);
            }
            callback.onComplete(success, success ? "" : safeTelegramError(response.optString("message", "")));
        });
    }

    private void downloadFile(int fileId, int priority, boolean reportStatus, boolean fullFileRequest, String name) {
        if (fullFileRequest) requestedFullFileIds.add(fileId);
        if (reportStatus) {
            String transferName = name == null || name.trim().isEmpty() ? "File" : name;
            activeDownloads.put(fileId, transferName);
            listener.onTransferStatus(fileId, "download", transferName, 0, true);
        }
        JSONObject body = new JSONObject();
        put(body, "file_id", fileId);
        put(body, "priority", priority);
        put(body, "offset", 0);
        put(body, "limit", 0);
        put(body, "synchronous", false);
        if (reportStatus) listener.onStorageStatus("Telegram থেকে ফাইল নামানো হচ্ছে…");
        send("downloadFile", body, response -> {
            if ("error".equals(response.optString("@type"))) {
                if (fullFileRequest) requestedFullFileIds.remove(fileId);
                String failedName = activeDownloads.remove(fileId);
                if (reportStatus) listener.onTransferStatus(fileId, "download", failedName == null ? name : failedName, -1, false);
            }
            else reportDownloadedFile(response);
        });
    }

    FileState getFileState(int fileId) { return fileStates.get(fileId); }

    FileState awaitFileStateChange(int fileId, long knownVersion, long timeoutMs) throws InterruptedException {
        Object lock = fileStateLocks.computeIfAbsent(fileId, ignored -> new Object());
        synchronized (lock) {
            FileState current = fileStates.get(fileId);
            if (current == null || current.version <= knownVersion) lock.wait(timeoutMs);
            return fileStates.get(fileId);
        }
    }

    void downloadFileRange(int fileId, long offset, long limit) {
        if (fileId <= 0 || offset < 0 || limit <= 0) return;
        StreamRange range = new StreamRange(offset, limit);
        StreamRange previous = requestedStreamRanges.put(fileId, range);
        if (range.equals(previous)) return;
        JSONObject body = new JSONObject();
        put(body, "file_id", fileId);
        put(body, "priority", 32);
        put(body, "offset", offset);
        put(body, "limit", limit);
        put(body, "synchronous", false);
        send("downloadFile", body, response -> {
            if ("error".equals(response.optString("@type"))) {
                if (requestedStreamRanges.remove(fileId, range)) publishFileState(fileId, "Telegram ভিডিওর অংশ আনতে পারেনি।");
            } else reportDownloadedFile(response);
        });
    }

    FileState awaitFileRange(int fileId, long position, long timeoutMs) throws InterruptedException {
        FileState current = fileStates.get(fileId);
        if (current != null && current.hasBytesAt(position)) return current;
        long offset = (position / STREAM_CHUNK_BYTES) * STREAM_CHUNK_BYTES;
        long limit = STREAM_CHUNK_BYTES;
        long knownSize = current == null ? 0 : current.size;
        if (knownSize > 0) limit = Math.min(limit, Math.max(1, knownSize - offset));
        downloadFileRange(fileId, offset, limit);
        return awaitFileStateChange(fileId, current == null ? -1 : current.version, timeoutMs);
    }

    private static final long STREAM_CHUNK_BYTES = 1024L * 1024L;

    private void publishFileState(int fileId, String error) {
        FileState previous = fileStates.get(fileId);
        FileState next = new FileState(fileId,
                previous == null ? "" : previous.path,
                previous == null ? 0 : previous.size,
                previous != null && previous.complete,
                previous == null ? 0 : previous.downloadOffset,
                previous == null ? 0 : previous.downloadedPrefixSize,
                error,
                fileStateVersion.incrementAndGet());
        fileStates.put(fileId, next);
        Object lock = fileStateLocks.computeIfAbsent(fileId, ignored -> new Object());
        synchronized (lock) { lock.notifyAll(); }
    }

    private void publishFileState(JSONObject file) {
        int fileId = file.optInt("id");
        JSONObject local = file.optJSONObject("local");
        if (fileId <= 0 || local == null) return;
        FileState next = new FileState(fileId, local.optString("path", ""), expectedSize(file),
                local.optBoolean("is_downloading_completed"), local.optLong("download_offset"),
                local.optLong("downloaded_prefix_size"), "", fileStateVersion.incrementAndGet());
        fileStates.put(fileId, next);
        StreamRange range = requestedStreamRanges.get(fileId);
        if (range != null && (next.complete || (next.downloadOffset <= range.offset
                && next.downloadOffset + next.downloadedPrefixSize >= range.offset + range.limit))) {
            requestedStreamRanges.remove(fileId, range);
        }
        Object lock = fileStateLocks.computeIfAbsent(fileId, ignored -> new Object());
        synchronized (lock) { lock.notifyAll(); }
    }

    void downloadThumbnail(int fileId) {
        if (fileId <= 0) return;
        String cachedPath = downloadedThumbnailPaths.get(fileId);
        if (cachedPath != null) {
            File cachedFile = new File(cachedPath);
            if (cachedFile.isFile() && cachedFile.length() > 0) {
                // A previous Activity may have gone away before it could persist this preview.
                // Re-deliver the completed TDLib path to whichever Activity is listening now.
                listener.onThumbnailDownloaded(fileId, cachedPath);
                return;
            }
            downloadedThumbnailPaths.remove(fileId, cachedPath);
            downloadedThumbnailFileIds.remove(fileId);
            thumbnailFileIds.remove(fileId);
        }
        if (downloadedThumbnailFileIds.contains(fileId) || !thumbnailFileIds.add(fileId)) return;
        synchronized (thumbnailQueue) { thumbnailQueue.add(fileId); }
        dispatchThumbnailDownloads();
    }

    private void dispatchThumbnailDownloads() {
        ArrayList<Integer> starting = new ArrayList<>();
        synchronized (thumbnailQueue) {
            while (activeThumbnailFileIds.size() < MAX_ACTIVE_THUMBNAIL_DOWNLOADS && !thumbnailQueue.isEmpty()) {
                Integer fileId = thumbnailQueue.poll();
                if (fileId != null && activeThumbnailFileIds.add(fileId)) starting.add(fileId);
            }
        }
        for (int fileId : starting) startThumbnailDownload(fileId);
    }

    private void startThumbnailDownload(int fileId) {
        JSONObject body = new JSONObject();
        put(body, "file_id", fileId);
        put(body, "priority", 8);
        put(body, "offset", 0);
        put(body, "limit", 0);
        put(body, "synchronous", false);
        send("downloadFile", body, response -> {
            if ("error".equals(response.optString("@type"))) {
                thumbnailFileIds.remove(fileId);
                activeThumbnailFileIds.remove(fileId);
                dispatchThumbnailDownloads();
            } else reportDownloadedFile(response);
        });
    }

    void close() {
        if (running.get()) send("close", new JSONObject());
        running.set(false);
        if (receiver != null) receiver.interrupt();
    }

    private void receiveLoop() {
        while (running.get()) {
            try {
                String update = JsonClient.receive(1.0);
                if (update == null || update.isEmpty()) continue;
                handle(update);
            } catch (UnsatisfiedLinkError error) {
                running.set(false);
                listener.onError("Telegram-এর native TDLib লাইব্রেরি লোড হয়নি।");
            } catch (Exception ignored) {
                // Never log raw TDLib updates: authentication responses can include user data.
            }
        }
    }

    private void handle(String raw) throws Exception {
        JSONObject update = new JSONObject(raw);
        String type = update.optString("@type", "");
        if ("updateNewChat".equals(type)) {
            JSONObject chat = update.optJSONObject("chat");
            if (chat != null) rememberShareChat(chat);
            publishShareChatsIfLoaded();
            return;
        }
        if ("updateChatTitle".equals(type)) {
            long chatId = update.optLong("chat_id");
            TelegramChat old = shareChatsById.get(chatId);
            if (old != null) shareChatsById.put(chatId,
                    new TelegramChat(chatId, update.optString("title", old.title), old.lastMessageAt,
                            old.hasHistory, old.inDialogList, old.isChannel));
            publishShareChatsIfLoaded();
            return;
        }
        if ("updateChatLastMessage".equals(type)) {
            long chatId = update.optLong("chat_id");
            TelegramChat old = shareChatsById.get(chatId);
            if (old != null) {
                JSONObject lastMessage = update.optJSONObject("last_message");
                long lastMessageAt = lastMessage == null ? old.lastMessageAt
                        : lastMessage.optLong("date", old.lastMessageAt);
                org.json.JSONArray positions = update.optJSONArray("positions");
                boolean inDialogList = positions == null ? old.inDialogList : hasDialogPosition(positions);
                shareChatsById.put(chatId, new TelegramChat(chatId, old.title, lastMessageAt,
                        old.hasHistory || lastMessage != null, inDialogList, old.isChannel));
            }
            publishShareChatsIfLoaded();
            return;
        }
        if ("updateChatPosition".equals(type)) {
            long chatId = update.optLong("chat_id");
            TelegramChat old = shareChatsById.get(chatId);
            if (old != null) {
                JSONObject position = update.optJSONObject("position");
                JSONObject list = position == null ? null : position.optJSONObject("list");
                String listType = list == null ? "" : list.optString("@type", "");
                boolean activeDialogPosition = ("chatListMain".equals(listType)
                        || "chatListArchive".equals(listType)) && position.optLong("order") != 0;
                shareChatsById.put(chatId, new TelegramChat(chatId, old.title, old.lastMessageAt,
                        old.hasHistory || activeDialogPosition, old.inDialogList || activeDialogPosition, old.isChannel));
            }
            publishShareChatsIfLoaded();
            return;
        }
        if ("updateAuthorizationState".equals(type)) {
            JSONObject stateObject = update.optJSONObject("authorization_state");
            if (stateObject == null) return;
            String state = stateObject.optString("@type", "");
            lastState = state;
            if ("authorizationStateWaitTdlibParameters".equals(state)) {
                initializeTdlib();
                return;
            }
            listener.onAuthorizationState(state, statusFor(stateObject));
            return;
        }
        if ("updateNewMessage".equals(type)) {
            JSONObject message = update.optJSONObject("message");
            if (message != null) {
                long chatId = message.optLong("chat_id");
                if (chatId == savedMessagesChatId) loadFiles();
                else if (cloudNestChannelIds.contains(chatId)) loadCloudNestFolderFiles(chatId, false);
                else {
                    TelegramChat old = shareChatsById.get(chatId);
                    if (old != null) shareChatsById.put(chatId, new TelegramChat(chatId, old.title,
                            Math.max(old.lastMessageAt, message.optLong("date")), true, old.inDialogList, old.isChannel));
                    publishShareChatsIfLoaded();
                    listener.onChatMessagesChanged(chatId);
                }
            }
            return;
        }
        if ("updateDeleteMessages".equals(type)) {
            long chatId = update.optLong("chat_id");
            if (chatId == savedMessagesChatId) {
                org.json.JSONArray deleted = update.optJSONArray("message_ids");
                if (deleted != null) {
                    ArrayList<Long> deletedIds = new ArrayList<>();
                    for (int i = 0; i < deleted.length(); i++) {
                        long messageId = deleted.optLong(i);
                        loadedFilesByMessageId.remove(messageId);
                        loadedFoldersByMessageId.remove(messageId);
                        if (messageId > 0) deletedIds.add(messageId);
                    }
                    if (!deletedIds.isEmpty()) listener.onMessagesDeleted(deletedIds);
                    notifyFilesLoaded();
                }
            } else if (cloudNestChannelIds.contains(chatId)) {
                org.json.JSONArray deleted = update.optJSONArray("message_ids");
                ChannelHistoryState state = cloudNestChannelHistory.get(chatId);
                if (deleted != null && state != null) {
                    ArrayList<Long> deletedIds = new ArrayList<>();
                    synchronized (state) {
                        for (int i = 0; i < deleted.length(); i++) {
                            long messageId = deleted.optLong(i);
                            state.filesByMessageId.remove(messageId);
                            if (messageId > 0) deletedIds.add(messageId);
                        }
                    }
                    if (!deletedIds.isEmpty()) listener.onCloudNestMessagesDeleted(chatId, deletedIds);
                    listener.onCloudNestChannelFilesLoaded(chatId, snapshotChannelFiles(state), state.hasMore, "");
                }
            }
            return;
        }
        if ("updateFile".equals(type)) {
            JSONObject file = update.optJSONObject("file");
            if (file != null) reportDownloadedFile(file);
            return;
        }
        if ("updateMessageSendFailed".equals(type)) {
            long messageId = update.optLong("message_id");
            Integer fileId = uploadByMessageId.remove(messageId);
            StagedUpload staged = fileId == null ? null : stagedUploads.remove(fileId);
            if (staged != null) {
                cleanupStagedFiles(staged.path, staged.thumbnailPath);
                String detail = safeTelegramError(update.optString("error_message", ""));
                listener.onTransferStatus(fileId == null ? -1 : fileId, "upload", new File(staged.path).getName(), -1, false);
                listener.onError(detail);
                finishUploadCallback(staged.callback, false, fileId, detail);
            }
            return;
        }
        String extra = update.optString("@extra", "");
        ResponseHandler response = extra.isEmpty() ? null : responses.remove(extra);
        boolean suppressGlobalError = suppressGlobalErrors.remove(extra);
        if ("error".equals(type)) {
            if (response != null) response.onResponse(update);
            if (suppressGlobalError) return;
            String detail = update.optString("message", "Telegram অনুরোধটি গ্রহণ করেনি।");
            listener.onError(safeTelegramError(detail));
            return;
        }
        if (response != null) response.onResponse(update);
    }

    private void initializeTdlib() {
        File database = new File(context.getFilesDir(), "telegram/database");
        File files = new File(context.getFilesDir(), "telegram/files");
        database.mkdirs();
        files.mkdirs();
        JSONObject params = new JSONObject();
        put(params, "use_test_dc", false);
        put(params, "database_directory", database.getAbsolutePath());
        put(params, "files_directory", files.getAbsolutePath());
        try {
            put(params, "database_encryption_key", DatabaseKeyProvider.getBase64Key(context));
        } catch (Exception error) {
            listener.onError("এই ফোনে Telegram-এর encrypted session database প্রস্তুত করা যায়নি।");
            return;
        }
        put(params, "use_file_database", true);
        put(params, "use_chat_info_database", true);
        put(params, "use_message_database", true);
        put(params, "use_secret_chats", false);
        put(params, "api_id", BuildConfig.TELEGRAM_API_ID);
        put(params, "api_hash", BuildConfig.TELEGRAM_API_HASH);
        put(params, "system_language_code", Locale.getDefault().getLanguage());
        put(params, "device_model", Build.MODEL == null ? "Android" : Build.MODEL);
        put(params, "system_version", Build.VERSION.RELEASE == null ? "Android" : Build.VERSION.RELEASE);
        put(params, "application_version", BuildConfig.VERSION_NAME);
        send("setTdlibParameters", params);
    }

    private void send(String type, JSONObject body) {
        send(type, body, null);
    }

    private void send(String type, JSONObject body, ResponseHandler responseHandler) {
        send(type, body, responseHandler, false);
    }

    private void send(String type, JSONObject body, ResponseHandler responseHandler, boolean suppressGlobalError) {
        String requestId = "";
        try {
            requestId = Long.toString(requestIds.incrementAndGet());
            body.put("@type", type);
            body.put("@extra", requestId);
            if (responseHandler != null) responses.put(requestId, responseHandler);
            if (suppressGlobalError) suppressGlobalErrors.add(requestId);
            JsonClient.send(clientId, body.toString());
        } catch (Exception error) {
            responses.remove(requestId);
            suppressGlobalErrors.remove(requestId);
            listener.onError("Telegram অনুরোধ পাঠানো যায়নি।");
        }
    }

    private void rememberShareChat(JSONObject chat) {
        long chatId = chat.optLong("id");
        if (chatId == 0 || chatId == savedMessagesChatId || chatId == selfUserId) return;
        JSONObject chatType = chat.optJSONObject("type");
        if (chatType == null) return;
        String type = chatType.optString("@type", "");
        boolean eligible = "chatTypePrivate".equals(type) || "chatTypeBasicGroup".equals(type);
        if ("chatTypeSupergroup".equals(type)) eligible = true;
        if (!eligible) return;
        JSONObject supergroup = chatType.optJSONObject("supergroup");
        boolean isChannel = "chatTypeSupergroup".equals(type)
                && (chatType.optBoolean("is_channel") || (supergroup != null && supergroup.optBoolean("is_channel")));
        TelegramChat old = shareChatsById.get(chatId);
        String title = chat.optString("title", "").trim();
        if (title.isEmpty() && old != null) title = old.title;
        if (title.isEmpty()) title = "Telegram chat " + chatId;
        JSONObject lastMessage = chat.optJSONObject("last_message");
        long lastMessageAt = lastMessage == null ? (old == null ? 0 : old.lastMessageAt)
                : lastMessage.optLong("date", old == null ? 0 : old.lastMessageAt);
        org.json.JSONArray positions = chat.optJSONArray("positions");
        boolean inDialogList = positions == null ? old != null && old.inDialogList : hasDialogPosition(positions);
        shareChatsById.put(chatId, new TelegramChat(chatId, title, lastMessageAt,
                lastMessage != null || (old != null && old.hasHistory), inDialogList, isChannel || (old != null && old.isChannel)));
    }

    private boolean hasDialogPosition(org.json.JSONArray positions) {
        if (positions == null) return false;
        for (int i = 0; i < positions.length(); i++) {
            JSONObject position = positions.optJSONObject(i);
            if (position == null || position.optLong("order") == 0) continue;
            JSONObject list = position.optJSONObject("list");
            String listType = list == null ? "" : list.optString("@type", "");
            if ("chatListMain".equals(listType) || "chatListArchive".equals(listType)) return true;
        }
        return false;
    }

    private void publishShareChatsIfLoaded() {
        if (shareChatsSnapshotLoaded && !loadingContactChats.get()) publishShareChatsSnapshot();
        if (shareChatsSnapshotLoaded) publishCloudNestFolders("");
    }

    private void publishShareChatsSnapshot() {
        if (shareChatsSnapshotLoaded) listener.onShareChatsLoaded(snapshotShareChats(), "", shareContactsLoaded);
    }

    private void reportDownloadedFile(JSONObject file) {
        int fileId = file.optInt("id");
        publishFileState(file);
        JSONObject remote = file.optJSONObject("remote");
        StagedUpload uploading = stagedUploads.get(fileId);
        if (uploading != null && remote != null && remote.optBoolean("is_uploading_active")) {
            String uploadName = new File(uploading.path).getName();
            listener.onTransferStatus(fileId, "upload", uploadName,
                    transferPercent(remote.optLong("uploaded_size"), expectedSize(file)), true);
        }
        if (remote != null && remote.optBoolean("is_uploading_completed")) {
            StagedUpload staged = stagedUploads.remove(fileId);
            if (staged != null) {
                if (staged.messageId != 0) uploadByMessageId.remove(staged.messageId);
                cleanupStagedFiles(staged.path, staged.thumbnailPath);
                listener.onStorageStatus("Telegram-এ ফাইল আপলোড সম্পন্ন হয়েছে।");
                listener.onTransferStatus(fileId, "upload", new File(staged.path).getName(), 100, false);
                finishUploadCallback(staged.callback, true, fileId, "Telegram-এ ব্যাকআপ সম্পন্ন হয়েছে।");
            }
        }
        JSONObject local = file.optJSONObject("local");
        String activeDownloadName = activeDownloads.get(fileId);
        if (local != null && activeDownloadName != null && local.optBoolean("is_downloading_active")) {
            listener.onTransferStatus(fileId, "download", activeDownloadName,
                    transferPercent(local.optLong("downloaded_size"), expectedSize(file)), true);
        }
        if (local != null && local.optBoolean("is_downloading_completed")) {
            String path = local.optString("path", "");
            if (!path.isEmpty()) {
                String completedDownloadName = activeDownloads.remove(fileId);
                boolean fullFileRequested = requestedFullFileIds.remove(fileId);
                if (completedDownloadName != null) listener.onTransferStatus(fileId, "download", completedDownloadName, 100, false);
                if (thumbnailFileIds.contains(fileId)) {
                    downloadedThumbnailPaths.put(fileId, path);
                    if (downloadedThumbnailFileIds.add(fileId)) listener.onThumbnailDownloaded(fileId, path);
                    activeThumbnailFileIds.remove(fileId);
                    dispatchThumbnailDownloads();
                    // Telegram can use the same TDLib file ID for the preview and the full media.
                    // Deliver both roles so the viewer can upgrade from preview to original.
                    if (fullFileRequested) listener.onFileDownloaded(fileId, path);
                } else listener.onFileDownloaded(fileId, path);
            }
        }
    }

    private int transferPercent(long completed, long expected) {
        if (completed <= 0 || expected <= 0) return 0;
        return (int) Math.max(0, Math.min(99, (completed * 100L) / expected));
    }

    private long expectedSize(JSONObject file) {
        long expected = file.optLong("expected_size");
        return expected > 0 ? expected : file.optLong("size");
    }

    private void deleteStagedFile(String path) {
        File staged = new File(path);
        File parent = staged.getParentFile();
        staged.delete();
        if (parent != null) parent.delete();
    }

    private String statusFor(JSONObject state) {
        if ("authorizationStateWaitCode".equals(lastState)) {
            JSONObject info = state.optJSONObject("code_info");
            if (info != null) {
                JSONObject codeType = info.optJSONObject("type");
                if (codeType != null) {
                    String kind = codeType.optString("@type", "");
                    if ("authenticationCodeTypeSms".equals(kind)) return "Telegram SMS-এর মাধ্যমে কোড পাঠিয়েছে।";
                    if ("authenticationCodeTypeTelegramMessage".equals(kind)) return "Telegram অ্যাপে আসা যাচাই কোডটি লিখুন।";
                    if ("authenticationCodeTypeCall".equals(kind)) return "Telegram-এর automated call-এ আসা কোডটি লিখুন।";
                    if ("authenticationCodeTypeFragmentSms".equals(kind)) return "Telegram-এর নির্দেশিত verification পদ্ধতিতে আসা কোডটি লিখুন।";
                }
            }
            return "Telegram অ্যাপ বা Telegram-এর নির্দেশিত পদ্ধতিতে আসা কোডটি লিখুন।";
        }
        if ("authorizationStateWaitPhoneNumber".equals(lastState)) return "দেশের কোডসহ ফোন নম্বর লিখুন।";
        if ("authorizationStateWaitPassword".equals(lastState)) return "Telegram 2-Step Verification চালু আছে।";
        if ("authorizationStateReady".equals(lastState)) return "আপনার Telegram account যুক্ত হয়েছে।";
        return "";
    }

    private String safeTelegramError(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        if (lower.contains("phone number invalid")) return "ফোন নম্বরটি সঠিক আন্তর্জাতিক ফরম্যাটে লিখুন।";
        if (lower.contains("phone code invalid")) return "কোডটি সঠিক নয়। Telegram থেকে আসা নতুন কোডটি আবার লিখুন।";
        if (lower.contains("phone code expired")) return "কোডটির মেয়াদ শেষ। নতুন কোডের জন্য আবার চেষ্টা করুন।";
        if (lower.contains("password hash invalid")) return "2-Step Verification পাসওয়ার্ডটি সঠিক নয়।";
        if (lower.contains("flood")) return "অনেকবার চেষ্টা হয়েছে। কিছুক্ষণ অপেক্ষা করে আবার চেষ্টা করুন।";
        return "Telegram অনুরোধটি গ্রহণ করেনি। নম্বর/কোড যাচাই করে আবার চেষ্টা করুন।";
    }

    private static void put(JSONObject object, String key, Object value) {
        try { object.put(key, value); } catch (Exception ignored) { }
    }
}
