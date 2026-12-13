package com.cloudnest.app;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Encrypted local index so the last known Telegram file list can render offline. */
final class StorageMetadataCache {
    private static final String KEY_ALIAS = "cloudnest.storage.metadata.v1";
    private static final int NONCE_BYTES = 12;
    private final AtomicFile file;

    static final class Snapshot {
        final List<TdlibClient.StoredFolder> folders;
        final List<TdlibClient.StoredFile> files;
        final boolean canLoadMore;

        Snapshot(List<TdlibClient.StoredFolder> folders, List<TdlibClient.StoredFile> files, boolean canLoadMore) {
            this.folders = folders;
            this.files = files;
            this.canLoadMore = canLoadMore;
        }
    }

    StorageMetadataCache(Context context) {
        File cacheFile = new File(context.getFilesDir(), "cloudnest/storage_metadata.enc");
        File parent = cacheFile.getParentFile();
        if (parent != null) parent.mkdirs();
        file = new AtomicFile(cacheFile);
    }

    synchronized Snapshot load() {
        if (!file.getBaseFile().isFile()) return null;
        try (InputStream input = file.openRead(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) bytes.write(buffer, 0, count);
            byte[] encrypted = bytes.toByteArray();
            if (encrypted.length <= NONCE_BYTES) return null;
            byte[] nonce = new byte[NONCE_BYTES];
            System.arraycopy(encrypted, 0, nonce, 0, NONCE_BYTES);
            byte[] ciphertext = new byte[encrypted.length - NONCE_BYTES];
            System.arraycopy(encrypted, NONCE_BYTES, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), new GCMParameterSpec(128, nonce));
            JSONObject root = new JSONObject(new String(cipher.doFinal(ciphertext), java.nio.charset.StandardCharsets.UTF_8));
            ArrayList<TdlibClient.StoredFolder> folders = new ArrayList<>();
            JSONArray folderRows = root.optJSONArray("folders");
            if (folderRows != null) for (int i = 0; i < folderRows.length(); i++) {
                JSONObject row = folderRows.optJSONObject(i);
                if (row != null) {
                    boolean legacyChannel = row.has("isBroadcastChannel")
                            ? row.optBoolean("isBroadcastChannel", false) : row.optString("id").startsWith("tg:");
                    folders.add(new TdlibClient.StoredFolder(row.optString("id"), row.optString("name"),
                            row.optLong("messageId"), row.optLong("createdAt"), legacyChannel));
                }
            }
            ArrayList<TdlibClient.StoredFile> files = new ArrayList<>();
            JSONArray fileRows = root.optJSONArray("files");
            if (fileRows != null) for (int i = 0; i < fileRows.length(); i++) {
                JSONObject row = fileRows.optJSONObject(i);
                if (row != null) files.add(new TdlibClient.StoredFile(row.optInt("fileId"), row.optString("name"),
                        row.optString("mimeType"), row.optLong("size"), row.optLong("messageId"), row.optLong("chatId"),
                        row.optLong("createdAt"), row.optString("folderId"), row.optString("backupKey"),
                        row.optInt("thumbnailFileId"), row.optBoolean("cloudNestManaged")));
            }
            return new Snapshot(folders, files, root.optBoolean("canLoadMore", true));
        } catch (Exception error) {
            file.delete();
            return null;
        }
    }

    synchronized void save(List<TdlibClient.StoredFolder> folders, List<TdlibClient.StoredFile> files, boolean canLoadMore) {
        FileOutputStream output = null;
        try {
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("canLoadMore", canLoadMore);
            JSONArray folderRows = new JSONArray();
            for (TdlibClient.StoredFolder folder : folders) {
                JSONObject row = new JSONObject();
                row.put("id", folder.id); row.put("name", folder.name);
                row.put("messageId", folder.messageId); row.put("createdAt", folder.createdAt);
                row.put("isBroadcastChannel", folder.isBroadcastChannel);
                folderRows.put(row);
            }
            JSONArray fileRows = new JSONArray();
            for (TdlibClient.StoredFile stored : files) {
                JSONObject row = new JSONObject();
                row.put("fileId", stored.fileId); row.put("name", stored.name); row.put("mimeType", stored.mimeType);
                row.put("size", stored.size); row.put("messageId", stored.messageId); row.put("chatId", stored.chatId);
                row.put("createdAt", stored.createdAt); row.put("folderId", stored.folderId); row.put("backupKey", stored.backupKey);
                row.put("thumbnailFileId", stored.thumbnailFileId); row.put("cloudNestManaged", stored.cloudNestManaged);
                fileRows.put(row);
            }
            root.put("folders", folderRows);
            root.put("files", fileRows);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(), new SecureRandom());
            byte[] nonce = cipher.getIV();
            byte[] plaintext = root.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            byte[] ciphertext = cipher.doFinal(plaintext);
            output = file.startWrite();
            output.write(nonce);
            output.write(ciphertext);
            file.finishWrite(output);
            output = null;
        } catch (Exception error) {
            if (output != null) file.failWrite(output);
        }
    }

    synchronized void clear() { file.delete(); }

    private SecretKey getOrCreateKey() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY_ALIAS)) return (SecretKey) store.getKey(KEY_ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}
