package com.rakshaka.app.security;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Provides Android Keystore AES-256-GCM encryption for sensitive local fields,
 * SHA-256 integrity hashing, and persistent device identity.
 */
public final class SecurityManager {
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String KEY_ALIAS = "rakshaka_master_key_v1";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private static final String PREFS_NAME = "rakshaka_secure_prefs";
    private static final String KEY_DEVICE_ID = "device_id_enc";

    private final SharedPreferences prefs;
    private final SecureRandom secureRandom = new SecureRandom();
    private boolean keystoreReady;

    public SecurityManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        this.keystoreReady = ensureMasterKeyExists();
    }

    private boolean ensureMasterKeyExists() {
        try {
            KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
            keyStore.load(null);
            if (!keyStore.containsAlias(KEY_ALIAS)) {
                KeyGenerator keyGenerator = KeyGenerator.getInstance(
                        KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE);
                KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .build();
                keyGenerator.init(spec);
                keyGenerator.generateKey();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public boolean isKeystoreReady() {
        return keystoreReady;
    }

    public String encryptString(String plaintext) throws Exception {
        if (plaintext == null) {
            return null;
        }
        SecretKey key = loadKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.ENCRYPT_MODE, key);
        byte[] iv = cipher.getIV();
        byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
        ByteBuffer buffer = ByteBuffer.allocate(1 + iv.length + encrypted.length);
        buffer.put((byte) iv.length);
        buffer.put(iv);
        buffer.put(encrypted);
        return Base64.encodeToString(buffer.array(), Base64.NO_WRAP);
    }

    public String decryptString(String encoded) throws Exception {
        if (encoded == null) {
            return null;
        }
        byte[] raw = Base64.decode(encoded, Base64.NO_WRAP);
        ByteBuffer buffer = ByteBuffer.wrap(raw);
        int ivLength = buffer.get() & 0xFF;
        if (ivLength != GCM_IV_LENGTH) {
            throw new IllegalArgumentException("Unexpected IV length: " + ivLength);
        }
        byte[] iv = new byte[ivLength];
        buffer.get(iv);
        byte[] cipherBytes = new byte[buffer.remaining()];
        buffer.get(cipherBytes);

        SecretKey key = loadKey();
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(GCM_TAG_BITS, iv));
        byte[] plain = cipher.doFinal(cipherBytes);
        return new String(plain, StandardCharsets.UTF_8);
    }

    private SecretKey loadKey() throws Exception {
        KeyStore keyStore = KeyStore.getInstance(ANDROID_KEYSTORE);
        keyStore.load(null);
        KeyStore.Entry entry = keyStore.getEntry(KEY_ALIAS, null);
        if (!(entry instanceof KeyStore.SecretKeyEntry)) {
            throw new IllegalStateException("Keystore master key missing");
        }
        return ((KeyStore.SecretKeyEntry) entry).getSecretKey();
    }

    public synchronized String getOrCreateDeviceId() {
        String stored = prefs.getString(KEY_DEVICE_ID, null);
        if (stored != null) {
            try {
                if (keystoreReady) {
                    return decryptString(stored);
                }
            } catch (Exception ignored) {
                // Fall through to regenerate if keystore key was invalidated
            }
        }
        String newId = "RAK-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        if (keystoreReady) {
            try {
                prefs.edit().putString(KEY_DEVICE_ID, encryptString(newId)).apply();
                return newId;
            } catch (Exception ignored) {
                // Do not store sensitive secrets in plain text; return ephemeral ID if keystore fails
            }
        }
        return newId;
    }

    public void putEncryptedPreference(String key, String plaintext) {
        if (!keystoreReady || plaintext == null) {
            return;
        }
        try {
            prefs.edit().putString(key, encryptString(plaintext)).apply();
        } catch (Exception ignored) {
        }
    }

    public String getEncryptedPreference(String key, String fallback) {
        String raw = prefs.getString(key, null);
        if (raw == null || !keystoreReady) {
            return fallback;
        }
        try {
            return decryptString(raw);
        } catch (Exception e) {
            return fallback;
        }
    }

    public void removePreference(String key) {
        prefs.edit().remove(key).apply();
    }

    public String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return "hash-unavailable";
        }
    }

    public boolean runCryptoSelfTest() {
        if (!keystoreReady) {
            return false;
        }
        try {
            byte[] nonce = new byte[8];
            secureRandom.nextBytes(nonce);
            String sample = "rakshaka-integrity-check-" + Base64.encodeToString(nonce, Base64.NO_WRAP);
            String cipher = encryptString(sample);
            String decrypted = decryptString(cipher);
            return sample.equals(decrypted);
        } catch (Exception e) {
            return false;
        }
    }
}
