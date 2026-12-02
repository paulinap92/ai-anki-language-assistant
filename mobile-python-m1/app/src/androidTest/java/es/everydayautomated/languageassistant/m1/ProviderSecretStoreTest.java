package es.everydayautomated.languageassistant.m1;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class ProviderSecretStoreTest {
    private Context context() {
        return InstrumentationRegistry.getInstrumentation().getTargetContext();
    }

    @Test public void singleCredentialRoundTripAndReplacement() throws Exception {
        ProviderSecretStore store = new ProviderSecretStore(context());
        store.clear();
        try {
            assertNull(store.load());
            store.save("Gemini", "synthetic-gemini-test-only");
            ProviderSecretStore reopened = new ProviderSecretStore(context());
            assertEquals("Gemini", reopened.load().provider);
            assertEquals("synthetic-gemini-test-only", reopened.load().apiKey);
            assertFalse(reopened.load().toString().contains("synthetic"));
            String old = context().getSharedPreferences("provider_secrets_v1", 0)
                    .getString("active_credential", "");
            assertFalse(old.contains("synthetic"));
            assertFalse(old.contains("Gemini"));
            store.save("Gemini", "synthetic-gemini-test-only");
            String next = context().getSharedPreferences("provider_secrets_v1", 0)
                    .getString("active_credential", "");
            assertNotEquals(new JSONObject(old).getString("iv"), new JSONObject(next).getString("iv"));
            store.save("OpenAI", "synthetic-openai-test-only");
            assertEquals("OpenAI", reopened.load().provider);
            assertEquals("synthetic-openai-test-only", reopened.load().apiKey);
            try {
                store.save("ElevenLabs", "fake");
                fail("Unsupported provider accepted");
            } catch (IllegalArgumentException expected) {}
            assertEquals("OpenAI", reopened.load().provider);
        } finally {
            store.clear();
        }
        assertNull(store.load());
    }

    @Test public void corruptedCredentialFailsClosed() throws Exception {
        ProviderSecretStore store = new ProviderSecretStore(context());
        store.clear();
        try {
            store.save("OpenAI", "synthetic-test-only");
            context().getSharedPreferences("provider_secrets_v1", 0).edit()
                    .putString("active_credential", "{\"iv\":\"AAAA\",\"ciphertext\":\"AAAA\"}").commit();
            try {
                store.load();
                fail("Corrupted credential accepted");
            } catch (IllegalStateException expected) {
                assertFalse(expected.getMessage().contains("synthetic"));
            }
        } finally {
            store.clear();
        }
    }
}
