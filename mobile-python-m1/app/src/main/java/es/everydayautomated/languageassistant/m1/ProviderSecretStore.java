package es.everydayautomated.languageassistant.m1;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** One active BYOK credential, encrypted with a non-exportable AndroidKeyStore key.
 * No cloud storage, logs, network calls or automatic fallback. */
final class ProviderSecretStore {
    private static final String ALIAS = "language_assistant_provider_aes_v1";
    private static final String ENTRY = "active_credential";
    private static final String TRANSFORM = "AES/GCM/NoPadding";
    private final SharedPreferences prefs;

    ProviderSecretStore(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(
                "provider_secrets_v1", Context.MODE_PRIVATE);
    }

    static final class Credential {
        final String provider;
        final String apiKey;
        Credential(String provider, String apiKey) {
            this.provider = provider;
            this.apiKey = apiKey;
        }
        @Override public String toString() { return "Credential(redacted)"; }
    }

    private static boolean allowed(String provider) {
        return "Gemini".equals(provider) || "OpenAI".equals(provider);
    }

    private static KeyStore keyStore() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return ks;
    }

    private static SecretKey getKey(boolean create) throws Exception {
        KeyStore ks = keyStore();
        if (!ks.containsAlias(ALIAS)) {
            if (!create) throw new IllegalStateException("Credential key unavailable");
            KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            gen.init(new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setRandomizedEncryptionRequired(true)
                    .build());
            return gen.generateKey();
        }
        return (SecretKey) ks.getKey(ALIAS, null);
    }

    synchronized void save(String provider, String apiKey) throws Exception {
        if (!allowed(provider) || apiKey == null || apiKey.trim().isEmpty()
                || apiKey.length() > 4096) {
            throw new IllegalArgumentException("Invalid provider or credential");
        }
        JSONObject secret = new JSONObject();
        secret.put("provider", provider);
        secret.put("key", apiKey.trim());
        Cipher cipher = Cipher.getInstance(TRANSFORM);
        cipher.init(Cipher.ENCRYPT_MODE, getKey(true));
        byte[] ciphertext = cipher.doFinal(secret.toString().getBytes(StandardCharsets.UTF_8));
        JSONObject envelope = new JSONObject();
        envelope.put("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP));
        envelope.put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP));
        if (!prefs.edit().putString(ENTRY, envelope.toString()).commit()) {
            throw new IllegalStateException("Could not save credential");
        }
    }

    synchronized Credential load() throws Exception {
        String value = prefs.getString(ENTRY, null);
        if (value == null) return null;
        try {
            JSONObject envelope = new JSONObject(value);
            byte[] iv = Base64.decode(envelope.getString("iv"), Base64.NO_WRAP);
            byte[] bytes = Base64.decode(envelope.getString("ciphertext"), Base64.NO_WRAP);
            if (iv.length != 12) throw new IllegalStateException("Invalid encrypted credential");
            Cipher cipher = Cipher.getInstance(TRANSFORM);
            cipher.init(Cipher.DECRYPT_MODE, getKey(false), new GCMParameterSpec(128, iv));
            JSONObject secret = new JSONObject(new String(cipher.doFinal(bytes), StandardCharsets.UTF_8));
            String provider = secret.getString("provider");
            String key = secret.getString("key");
            if (!allowed(provider) || key.trim().isEmpty()) throw new IllegalStateException();
            return new Credential(provider, key);
        } catch (Exception e) {
            // Do not leak SDK, plaintext or ciphertext values via error messages.
            throw new IllegalStateException("Stored credential unavailable; enter the key again");
        }
    }

    synchronized void clear() throws Exception {
        if (!prefs.edit().remove(ENTRY).commit()) throw new IllegalStateException("Could not clear credential");
        KeyStore ks = keyStore();
        if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
    }
}
