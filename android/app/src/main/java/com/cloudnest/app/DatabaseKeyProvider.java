package com.cloudnest.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.ByteBuffer;
import java.security.KeyStore;
import java.security.SecureRandom;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Keeps TDLib's database key encrypted at rest under an Android Keystore key. */
final class DatabaseKeyProvider {
    private static final String ALIAS = "cloudnest_tdlib_database_wrap_v1";
    private static final String PREFS = "cloudnest_private_state";
    private static final String KEY = "wrapped_tdlib_database_key";

    private DatabaseKeyProvider() { }

    static synchronized String getBase64Key(Context context) throws Exception {
        SecretKey wrappingKey = getOrCreateWrappingKey();
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String wrapped = preferences.getString(KEY, null);
        byte[] databaseKey;
        if (wrapped == null) {
            databaseKey = new byte[32];
            new SecureRandom().nextBytes(databaseKey);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, wrappingKey);
            byte[] iv = cipher.getIV();
            byte[] encrypted = cipher.doFinal(databaseKey);
            ByteBuffer payload = ByteBuffer.allocate(iv.length + encrypted.length);
            payload.put(iv).put(encrypted);
            boolean saved = preferences.edit().putString(KEY, Base64.encodeToString(payload.array(), Base64.NO_WRAP)).commit();
            if (!saved) throw new IllegalStateException("Could not protect the local Telegram database key.");
        } else {
            byte[] payload = Base64.decode(wrapped, Base64.NO_WRAP);
            if (payload.length <= 12) throw new IllegalStateException("The local Telegram database key is incomplete.");
            ByteBuffer buffer = ByteBuffer.wrap(payload);
            byte[] iv = new byte[12];
            buffer.get(iv);
            byte[] encrypted = new byte[buffer.remaining()];
            buffer.get(encrypted);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, wrappingKey, new GCMParameterSpec(128, iv));
            databaseKey = cipher.doFinal(encrypted);
        }
        return Base64.encodeToString(databaseKey, Base64.NO_WRAP);
    }

    private static SecretKey getOrCreateWrappingKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance("AndroidKeyStore");
        keyStore.load(null);
        if (keyStore.containsAlias(ALIAS)) return (SecretKey) keyStore.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build());
        return generator.generateKey();
    }
}
