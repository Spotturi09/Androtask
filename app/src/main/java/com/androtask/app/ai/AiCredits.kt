package com.androtask.app.ai

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Credit packs sold in Google Play. Product ids must match the in-app products in Play Console. */
enum class CreditPack(val productId: String, val credits: Int) {
    SMALL("credits_50", 50),
    LARGE("credits_150", 150);

    companion object {
        fun forProduct(id: String) = entries.firstOrNull { it.productId == id }
    }
}

/**
 * The AI Pro credit balance, kept on this device. Each Play purchase is counted once, by its
 * purchase token, so a purchase re-delivered by Google Play never adds credits twice.
 * Stored outside ai_settings.xml so Android backup restores it after a reinstall.
 */
class AiCredits(context: Context) : CreditBalance {
    private val prefs = context.getSharedPreferences("ai_credits", Context.MODE_PRIVATE)
    private val _flow = MutableStateFlow(prefs.getInt(BALANCE, 0))

    /** The balance, for the UI. */
    val flow: StateFlow<Int> = _flow.asStateFlow()

    override val balance: Int get() = prefs.getInt(BALANCE, 0)

    @Synchronized override fun spend() {
        set((balance - 1).coerceAtLeast(0))
    }

    /** Adds [credits] for the purchase [token]. Returns false if that purchase was already counted. */
    @Synchronized fun grant(token: String, credits: Int): Boolean {
        val seen = prefs.getStringSet(TOKENS, emptySet()).orEmpty()
        if (token in seen) return false
        val total = balance + credits
        prefs.edit().putInt(BALANCE, total).putStringSet(TOKENS, seen + token).commit()
        _flow.value = total
        return true
    }

    private fun set(v: Int) {
        prefs.edit().putInt(BALANCE, v).commit()
        _flow.value = v
    }

    private companion object {
        const val BALANCE = "balance"
        const val TOKENS = "counted_purchases"
    }
}
