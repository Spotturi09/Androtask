package com.androtask.app

import androidx.test.core.app.ApplicationProvider
import com.androtask.app.ai.AiCredits
import com.androtask.app.ai.AiException
import com.androtask.app.ai.AiMode
import com.androtask.app.ai.AiSettings
import com.androtask.app.ai.CreditPack
import com.androtask.app.ai.FirebaseAi
import com.androtask.app.ai.GeminiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = TestApp::class)
class AiProTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.app.Application>()

    @Test fun eachPurchaseIsCountedOnce() {
        val credits = AiCredits(ctx)
        assertTrue(credits.grant("token-1", CreditPack.SMALL.credits))
        assertFalse(credits.grant("token-1", CreditPack.SMALL.credits)) // Play re-delivered the same purchase
        assertTrue(credits.grant("token-2", CreditPack.LARGE.credits))
        assertEquals(200, credits.balance)
        assertEquals(200, credits.flow.value)
        credits.spend()
        assertEquals(199, AiCredits(ctx).balance) // persisted
    }

    @Test fun spendingNeverGoesBelowZero() {
        val credits = AiCredits(ctx)
        credits.spend()
        assertEquals(0, credits.balance)
    }

    @Test fun modeAndReadiness() {
        val s = AiSettings(ctx)
        assertEquals(AiMode.OWN_KEY, s.mode)
        assertFalse(s.configured)
        s.apiKey = "my-key"
        assertTrue(s.configured)
        assertTrue(s.backend() is GeminiClient)

        // No google-services.json in tests: AI Pro is unavailable even with credits.
        s.mode = AiMode.PRO
        s.credits.grant("t", 50)
        assertFalse(s.proAvailable)
        assertFalse(s.configured)
        assertEquals(AiException.Kind.NOT_AVAILABLE, assertThrows(AiException::class.java) { s.backend() }.kind)
    }

    @Test fun creditsAfterReinstallImplyAiPro() {
        AiCredits(ctx).grant("t", 50) // restored by Android backup; the mode (ai_settings.xml) is not
        assertEquals(AiMode.PRO, AiSettings(ctx).mode)
    }

    @Test fun firebaseErrorsBecomePlainMessages() {
        class QuotaExceededException(msg: String) : Exception(msg)
        class PromptBlockedException(msg: String) : Exception(msg)
        assertEquals(AiException.Kind.QUOTA, FirebaseAi.toAiException(QuotaExceededException("quota")).kind)
        assertEquals(AiException.Kind.BLOCKED, FirebaseAi.toAiException(PromptBlockedException("blocked")).kind)
        assertEquals(AiException.Kind.NETWORK, FirebaseAi.toAiException(RuntimeException("x", java.net.UnknownHostException())).kind)
        assertEquals(AiException.Kind.NOT_AVAILABLE, FirebaseAi.toAiException(RuntimeException("App Check token is invalid")).kind)
    }
}
