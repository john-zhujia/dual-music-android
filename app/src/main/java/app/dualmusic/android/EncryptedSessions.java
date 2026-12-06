package app.dualmusic.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import app.dualmusic.core.SessionStore;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Provider-separated ciphertext only; the encryption keys stay in Android Keystore. */
public final class EncryptedSessions implements SessionStore {
    private final Context context;

    public EncryptedSessions(Context context) { this.context = context.getApplicationContext(); }

    @Override public synchronized String get(String provider, String key) {
        validate(provider, key);
        String stored = preferences(provider).getString(key, null);
        if (stored == null) return "";
        try {
            String[] parts = stored.split(":", -1);
            if (parts.length != 3 || !"v1".equals(parts[0])) throw new IllegalStateException();
            byte[] iv = Base64.decode(parts[1], Base64.NO_WRAP);
            if (iv.length != 12) throw new IllegalStateException();
            SecretKey secret = key(provider, false);
            if (secret == null) throw new IllegalStateException();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, secret, new GCMParameterSpec(128, iv));
            cipher.updateAAD(aad(provider, key));
            return new String(cipher.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception unavailable) {
            // Never return plaintext, create a replacement key, or silently pretend this is logged out.
            throw new IllegalStateException("登录数据已损坏或设备密钥不可用，请退出此平台后重新登录。");
        }
    }

    @Override public synchronized void put(String provider, String name, String value) {
        validate(provider, name);
        SharedPreferences preferences = preferences(provider);
        if (value == null || value.length() == 0) {
            if (!preferences.edit().remove(name).commit()) throw new IllegalStateException("无法更新本地登录数据。");
            return;
        }
        try {
            SecretKey secret = key(provider, false);
            if (secret == null) {
                if (!preferences.getAll().isEmpty()) throw new IllegalStateException();
                secret = key(provider, true);
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, secret);
            cipher.updateAAD(aad(provider, name));
            byte[] encrypted = cipher.doFinal(value.getBytes(StandardCharsets.UTF_8));
            String record = "v1:" + Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(encrypted, Base64.NO_WRAP);
            if (!preferences.edit().putString(name, record).commit()) throw new IllegalStateException();
        } catch (Exception unavailable) {
            throw new IllegalStateException("无法安全保存登录数据，请退出此平台后重新登录。");
        }
    }

    @Override public synchronized void clear(String provider) {
        validate(provider, "clear");
        // Remove the ciphertext first; a failed key deletion must not leave an active session.
        if (!preferences(provider).edit().clear().commit()) throw new IllegalStateException("无法清除本地登录数据。");
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            store.deleteEntry(alias(provider));
        } catch (Exception unavailable) { throw new IllegalStateException("登录数据已清除，但设备密钥清理失败。"); }
    }

    private SharedPreferences preferences(String provider) {
        return context.getSharedPreferences("encrypted_sessions_" + provider, Context.MODE_PRIVATE);
    }

    private SecretKey key(String provider, boolean create) throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(alias(provider))) return (SecretKey) store.getKey(alias(provider), null);
        if (!create) return null;
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias(provider),
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build());
        return generator.generateKey();
    }

    private static String alias(String provider) { return "dualmusic.session.v1." + provider; }
    private static byte[] aad(String provider, String key) {
        return ("dualmusic/v1/" + provider + "\u0000" + key).getBytes(StandardCharsets.UTF_8);
    }
    private static void validate(String provider, String key) {
        if (provider == null || !provider.matches("[a-z0-9_-]{1,32}") || key == null || key.length() == 0) {
            throw new IllegalArgumentException("Invalid session namespace.");
        }
    }
}
