package com.bililite.ainotes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AiTokenAccountingTest {
    @Test
    fun defaultsAreConfigurableButNeverContainAnApiKey() {
        val settings = AiModelSettings()
        assertEquals("https://api.tokenfree.dev/v1", settings.endpoint)
        assertEquals("gpt-6.2-sol", settings.model)
        assertTrue(settings.apiKey.isEmpty())
    }

    @Test
    fun endpointRequiresHttpsAndRejectsCredentialOrParameterLeakage() {
        assertEquals(
            "https://api.tokenfree.dev/v1",
            AiEndpointPolicy.normalizeAndValidate("  https://api.tokenfree.dev/v1/  ")
        )
        listOf(
            "http://example.com/v1",
            "https://name:secret@example.com/v1",
            "https://example.com/v1?api_key=secret",
            "https://example.com/v1#fragment",
            "not a URL"
        ).forEach { endpoint ->
            assertThrows(AiNotesException::class.java) { AiEndpointPolicy.normalizeAndValidate(endpoint) }
        }
    }

    @Test
    fun keyIsRedactedFromSettingsStringRepresentation() {
        val marker = "demo-key-must-not-print"
        val printed = AiModelSettings(apiKey = marker).toString()
        assertFalse(printed.contains(marker))
        assertTrue(printed.contains("<redacted>"))
    }

    @Test
    fun builtInModeIsDefaultAndHoldsNoInlineKey() {
        val defaults = AiModelSettings()
        assertTrue(defaults.builtIn)
        assertTrue(defaults.apiKey.isEmpty())
        assertTrue(AiEndpointPolicy.BUILTIN_KEY.isEmpty())
    }

    @Test
    fun reserveEstimateUsesOneTokenPerRequestBytePlusOutputAllowance() {
        assertEquals(AiTokenAccounting.OUTPUT_ESTIMATE_TOKENS, AiTokenAccounting.reserveEstimate(0))
        assertEquals(1_736, AiTokenAccounting.reserveEstimate(200, 1_536))
        assertEquals(Int.MAX_VALUE, AiTokenAccounting.reserveEstimate(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(Int.MAX_VALUE, AiTokenAccounting.MONTHLY_LIMIT)
    }

    @Test
    fun latexMathOnlyRetainsKnownMathSyntax() {
        assertTrue(AiLatexMath.isSafe("x^2 + \\frac{1}{\\sqrt{2}}"))
        assertTrue(AiLatexMath.isSafe("\\sum_{k=1}^{n} k"))
        assertFalse(AiLatexMath.isSafe("\\input{notes}"))
        assertFalse(AiLatexMath.isSafe("\\csname input\\endcsname"))
        assertFalse(AiLatexMath.isSafe("^^5cinput{notes}"))
        assertFalse(AiLatexMath.isSafe("\\frac{1}{2"))
    }

    @Test
    fun cachedPromptUsageIsExcludedOnlyWhenProviderReportsIt() {
        assertEquals(700, AiTokenAccounting.uncachedUsage(1_000, 200, 500))
        assertEquals(1_200, AiTokenAccounting.uncachedUsage(1_000, 200, null))
        assertEquals(1_200, AiTokenAccounting.uncachedUsage(1_000, 200, 2_000))
        assertEquals(1_200, AiTokenAccounting.uncachedUsage(1_000, 200, -1))
        assertNull(AiTokenAccounting.uncachedUsage(null, 200, null))
        assertNull(AiTokenAccounting.uncachedUsage(1_000, null, null))
    }
}
