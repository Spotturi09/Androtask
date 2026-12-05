package com.androtask.app.ai

import android.content.Context

/** How AI features are paid for. */
enum class AiMode {
    /** The user's own Gemini API key: free for them, nothing goes through the app's servers. */
    OWN_KEY,

    /** "AI Pro": the app's Firebase AI Logic project, paid with credits. No key needed. */
    PRO,
}

/**
 * AI settings stored in app-private preferences on this device. The Gemini key never leaves
 * the device (excluded from backups); the AI Pro key never reaches the device at all, it stays
 * in the app's Firebase project.
 */
class AiSettings(private val context: Context, val credits: AiCredits = AiCredits(context)) {
    private val prefs = context.getSharedPreferences("ai_settings", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString("api_key", "").orEmpty()
        set(v) = prefs.edit().putString("api_key", v.trim()).apply()

    var model: String
        get() = prefs.getString("model", null)?.takeIf { it.isNotBlank() } ?: GeminiClient.DEFAULT_MODEL
        set(v) = prefs.edit().putString("model", v.trim()).apply()

    /** After a reinstall the mode isn't restored but credits are, so credits imply AI Pro. */
    var mode: AiMode
        get() = prefs.getString("mode", null)?.let { runCatching { AiMode.valueOf(it) }.getOrNull() }
            ?: if (apiKey.isBlank() && credits.balance > 0) AiMode.PRO else AiMode.OWN_KEY
        set(v) = prefs.edit().putString("mode", v.name).apply()

    /** Whether AI Pro can be offered in this build (the Firebase project is set up). */
    val proAvailable: Boolean get() = FirebaseAi.isAvailable(context)

    /** True when an AI action can run right now; otherwise the app opens AI settings first. */
    val configured: Boolean
        get() = when (mode) {
            AiMode.OWN_KEY -> apiKey.isNotBlank()
            AiMode.PRO -> proAvailable && credits.balance > 0
        }

    fun backend(): AiBackend = when (mode) {
        AiMode.OWN_KEY -> GeminiClient(apiKey, model)
        AiMode.PRO -> CreditedBackend(FirebaseAi.backend(context), credits)
    }
}
