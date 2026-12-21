package gr.fourthway.brainlink2;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.KeyStore;
import java.util.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** AiConfig 307–327, 525–670. Preferences contain only ciphertext and its origin. */
final class AiStore {
    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore", KEYSTORE_ALIAS = "fourthway_ai_key_v1";
    private final SharedPreferences prefs;
    AiStore(Context c) { prefs = c.getSharedPreferences("ai_config", Context.MODE_PRIVATE); }
    String apiUrl() { return prefs.getString("api_url",Ai.DEFAULT_URL); }
    String model() { return prefs.getString("model",Ai.DEFAULT_MODEL); }
    String reasoningEffort() { return prefs.getString("reasoning_effort",Ai.DEFAULT_EFFORT); }
    String systemPrompt() { return prefs.getString("system_prompt",Ai.DEFAULT_PROMPT); }
    String modelSummary() { return model() + ("off".equals(reasoningEffort()) ? "" : " ("+reasoningEffort()+")"); }
    private String keyOrigin() { return prefs.getString("api_key_origin",""); }
    private String key() {
        String enc = prefs.getString("api_key_enc","");
        if (enc.isEmpty() || !keyOrigin().equals(Ai.endpointOrigin(apiUrl()))) return "";
        try { return Ai.resolveKeyForOrigin(Ai.decryptWithKey(getOrCreateKeystoreKey(),enc),keyOrigin(),apiUrl()); }
        catch (Exception unavailable) { return ""; }
    }
    boolean hasApiKey() { return !key().isEmpty(); }
    String maskedKey() { return Ai.maskedKey(key()); }

    /** Capture the exact request configuration before asking for consent, including the credential's original binding. */
    static final class Request {
        final String url, key, origin, model, effort, prompt;
        Request(AiStore s) { url=s.apiUrl(); origin=s.keyOrigin(); key=s.key(); model=s.model(); effort=s.reasoningEffort(); prompt=s.systemPrompt(); }
    }

    Ai.KeySavePlan save(String url, String key, boolean clear, String model, String effort, String prompt) {
        Ai.KeySavePlan plan = Ai.planKeySave(apiUrl(),keyOrigin(),prefs.contains("api_key_enc"),url,key,clear,value -> {
            try { return Ai.encryptWithKey(getOrCreateKeystoreKey(),value); }
            catch (Exception unavailable) { return null; }
        });
        if (!plan.ok) return plan;
        SharedPreferences.Editor e = prefs.edit().putString("api_url",url.isEmpty() ? Ai.DEFAULT_URL : url)
            .putString("model",model.trim().isEmpty() ? Ai.DEFAULT_MODEL : model.trim())
            .putString("reasoning_effort",Arrays.asList(Ai.EFFORT_VALUES).contains(effort) ? effort : Ai.DEFAULT_EFFORT)
            .putString("system_prompt",prompt.trim().isEmpty() ? Ai.DEFAULT_PROMPT : prompt.trim());
        if (plan.clearStoredKey) e.remove("api_key_enc").remove("api_key_origin");
        else if (plan.encryptedValue != null) e.putString("api_key_enc",plan.encryptedValue).putString("api_key_origin",plan.boundOrigin);
        return e.commit() ? plan : null;
    }

    boolean hasConsentFor(String url) {
        return prefs.getStringSet("ai_consent_origins",Collections.emptySet()).contains(Ai.endpointOrigin(url));
    }
    void recordConsentFor(String url) {
        Set<String> origins = new LinkedHashSet<>(prefs.getStringSet("ai_consent_origins",Collections.emptySet()));
        origins.add(Ai.endpointOrigin(url));
        prefs.edit().putStringSet("ai_consent_origins",origins).apply();
    }
    private static SecretKey getOrCreateKeystoreKey() throws Exception {
        KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
        ks.load(null);
        KeyStore.Entry entry = ks.getEntry(KEYSTORE_ALIAS, null);
        if (entry instanceof KeyStore.SecretKeyEntry) {
            SecretKey existing = ((KeyStore.SecretKeyEntry) entry).getSecretKey();
            if (existing != null) return existing;
        }
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
            KEYSTORE_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build();
        gen.init(spec);
        return gen.generateKey();
    }
}
