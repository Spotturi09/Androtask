package com.androtask.app

import com.androtask.app.ai.AiBackend
import com.androtask.app.ai.AiException
import com.androtask.app.ai.CreditBalance
import com.androtask.app.ai.CreditedBackend
import com.androtask.app.ai.Part
import com.androtask.app.ai.ResumeAi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CreditedBackendTest {
    private class Wallet(override var balance: Int) : CreditBalance {
        override fun spend() { balance = (balance - 1).coerceAtLeast(0) }
    }

    private class Fake(var answer: () -> String) : AiBackend {
        var calls = 0
        override fun generate(parts: List<Part>, jsonOutput: Boolean, temperature: Double): String { calls++; return answer() }
    }

    @Test fun eachAnsweredActionCostsOneCredit() {
        val wallet = Wallet(2)
        val ai = ResumeAi(CreditedBackend(Fake { "A strong summary." }, wallet))
        assertEquals("A strong summary.", ai.improveSummary(SampleData.resume()))
        assertEquals(1, wallet.balance)
        ai.improveSummary(SampleData.resume())
        assertEquals(0, wallet.balance)
    }

    @Test fun failedRequestsAreFree() {
        val wallet = Wallet(1)
        val fake = Fake { throw AiException("offline", AiException.Kind.NETWORK) }
        assertThrows(AiException::class.java) { CreditedBackend(fake, wallet).generate(listOf(Part.Text("hi"))) }
        assertEquals(1, wallet.balance)
    }

    @Test fun noCreditsStopsBeforeCallingGemini() {
        val fake = Fake { "never" }
        val e = assertThrows(AiException::class.java) { CreditedBackend(fake, Wallet(0)).generate(listOf(Part.Text("hi"))) }
        assertEquals(AiException.Kind.NO_CREDITS, e.kind)
        assertTrue(e.fixInSettings)
        assertEquals(0, fake.calls)
    }
}
