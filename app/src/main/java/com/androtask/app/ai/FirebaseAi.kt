package com.androtask.app.ai

import android.app.Application
import android.content.Context
import android.util.Log
import com.androtask.app.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.AppCheckProviderFactory
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * "AI Pro": Gemini through the app's own Firebase project (Firebase AI Logic, Gemini Developer
 * API). The Gemini key stays in Firebase; the app proves it is the genuine, unmodified app from
 * Google Play with App Check (Play Integrity), so the key can't be used by anyone else.
 *
 * Without app/google-services.json the build still works and AI Pro is simply unavailable.
 */
object FirebaseAi {
    private const val TAG = "FirebaseAi"

    fun isAvailable(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** Called from Application.onCreate: App Check must be installed before the first AI request. */
    fun installAppCheck(app: Application) {
        if (!isAvailable(app)) return
        val factory: AppCheckProviderFactory = debugFactory() ?: PlayIntegrityAppCheckProviderFactory.getInstance()
        FirebaseAppCheck.getInstance().installAppCheckProviderFactory(factory)
    }

    /**
     * Debug builds use the App Check debug provider (only on the debug classpath). It logs a debug
     * token to Logcat once; add that token in Firebase console → App Check → Manage debug tokens.
     */
    private fun debugFactory(): AppCheckProviderFactory? {
        if (!BuildConfig.DEBUG) return null
        return runCatching {
            Class.forName("com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory")
                .getMethod("getInstance").invoke(null) as AppCheckProviderFactory
        }.onFailure { Log.w(TAG, "App Check debug provider missing", it) }.getOrNull()
    }

    fun backend(context: Context): AiBackend {
        if (!isAvailable(context)) throw AiException(
            "AI Pro isn't available in this version of the app yet. Use your own Gemini key in AI settings.",
            AiException.Kind.NOT_AVAILABLE,
        )
        return Backend(BuildConfig.FIREBASE_AI_MODEL)
    }

    private class Backend(private val modelName: String) : AiBackend {
        override fun generate(parts: List<Part>, jsonOutput: Boolean, temperature: Double): String {
            val model = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
                modelName = modelName,
                generationConfig = generationConfig {
                    this.temperature = temperature.toFloat()
                    if (jsonOutput) responseMimeType = "application/json"
                },
            )
            val prompt = content {
                parts.forEach { p ->
                    when (p) {
                        is Part.Text -> text(p.text)
                        is Part.File -> inlineData(p.bytes, p.mimeType)
                    }
                }
            }
            val answer = try {
                runBlocking { model.generateContent(prompt) }.text
            } catch (e: AiException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "AI Pro request failed", e)
                throw toAiException(e)
            }
            if (answer.isNullOrBlank()) throw AiException("Gemini returned an empty answer. Try again.", AiException.Kind.BAD_RESPONSE)
            return answer
        }
    }

    /** Maps Firebase AI Logic errors (matched by name, so SDK updates can't break the build) to messages. */
    internal fun toAiException(e: Throwable): AiException {
        val name = e.javaClass.simpleName
        val causes = generateSequence(e) { it.cause }.toList()
        return when {
            name == "PromptBlockedException" || name == "ResponseStoppedException" ->
                AiException("Gemini declined this request. Try different wording.", AiException.Kind.BLOCKED, e)
            name == "QuotaExceededException" ->
                AiException("AI Pro is busy right now. Wait a minute and try again. No credit was used.", AiException.Kind.QUOTA, e)
            name == "RequestTimeoutException" || causes.any { it is java.net.SocketTimeoutException } ->
                AiException("Gemini took too long to answer. Try again; no credit was used.", AiException.Kind.NETWORK, e)
            causes.any { it is IOException } ->
                AiException("Couldn't reach AI Pro. Check your internet connection. No credit was used.", AiException.Kind.NETWORK, e)
            name == "ServiceDisabledException" || name == "InvalidAPIKeyException" ||
                name == "UnsupportedUserLocationException" || causes.any { "App Check" in (it.message ?: "") } ->
                AiException("AI Pro isn't working right now (${e.message?.take(120)}). Try again later, or use your own " +
                    "Gemini key in AI settings. No credit was used.", AiException.Kind.NOT_AVAILABLE, e)
            else -> AiException("AI Pro couldn't finish: ${e.message?.take(200)}. No credit was used.", AiException.Kind.BAD_RESPONSE, e)
        }
    }
}
