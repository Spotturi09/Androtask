package com.androtask.app.ai

/**
 * Something that can answer a Gemini prompt. Two implementations: [GeminiClient] (the user's own
 * API key) and the app's Firebase AI Logic backend ("AI Pro", paid with credits).
 * Calls are blocking; run them off the main thread.
 */
interface AiBackend {
    /** Sends [parts] and returns the model's text answer, or throws an [AiException]. */
    fun generate(parts: List<Part>, jsonOutput: Boolean = false, temperature: Double = 0.3): String
}

/** A balance of prepaid AI credits. */
interface CreditBalance {
    val balance: Int

    /** Takes one credit (never below zero). */
    fun spend()
}

/**
 * Charges one credit per answered request. Every AI feature makes exactly one request, so
 * one credit = one AI action. Failed requests (network, blocked, bad answer) cost nothing.
 */
class CreditedBackend(private val inner: AiBackend, private val credits: CreditBalance) : AiBackend {
    override fun generate(parts: List<Part>, jsonOutput: Boolean, temperature: Double): String {
        if (credits.balance <= 0) throw AiException(
            "You've used all your AI credits. Buy a credit pack in AI settings to continue.",
            AiException.Kind.NO_CREDITS,
        )
        val answer = inner.generate(parts, jsonOutput, temperature)
        credits.spend()
        return answer
    }
}
