package app.flash

import app.flash.crypto.ChainRegistry
import app.flash.data.FlashSettings
import app.flash.data.FlashStrategy
import app.flash.data.ScanSizes
import app.flash.net.SourceRateLimiter
import app.flash.net.TokenBucket
import app.flash.scanner.ScanRequest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Scanner-side pure logic: rate limiter backoff/skip, scan request carries no owner limits. */
class ScannerLogicTest {

    @Test
    fun tokenBucketGrantsUpToCapacityThenWaits() = runBlocking {
        var now = 1_000_000L
        val bucket = TokenBucket(refillPerSec = 1.0, capacity = 2.0, baseBackoffMs = 500L, maxBackoffMs = 5_000L, clock = { now })
        assertTrue(bucket.acquire())
        assertTrue(bucket.acquire())
        // Third token needs refill; blocked-until is 0, so it waits. Advance clock inside a launcher.
        now += 2_000L
        assertTrue(bucket.acquire())
    }

    @Test
    fun rateLimitBlocksSourceForBackoffThenRecovers() = runBlocking {
        var now = 5_000_000L
        val bucket = TokenBucket(refillPerSec = 10.0, capacity = 10.0, baseBackoffMs = 500L, maxBackoffMs = 5_000L, clock = { now })
        bucket.onRateLimited()
        assertTrue(bucket.isBlocked())
        assertFalse(bucket.acquire())
        assertTrue(bucket.status().contains("rate-limited"))
        now += 70_000L
        assertFalse(bucket.isBlocked())
        assertTrue(bucket.acquire())
        bucket.onSuccess()
        assertEquals("ok", bucket.status())
    }

    @Test
    fun sourceRateLimiterNamesSources() {
        val limiter = SourceRateLimiter()
        assertTrue(limiter.bucket("kyber") === limiter.bucket("kyber"))
        assertTrue(limiter.bucket("paraswap") !== limiter.bucket("kyber"))
    }

    @Test
    fun scanRequestDefaultsMatchAutoModeAndStrategyChip() {
        // Auto mode: full ladder + both strategies, 10 bps per-leg slippage, 12 s cycle deadline.
        val req = ScanRequest(enabledChainIds = FlashSettings().enabledChainIds)
        assertEquals(setOf("eth", "base", "arb"), req.enabledChainIds)
        assertEquals(setOf(FlashStrategy.ARBITRAGE, FlashStrategy.TRIANGULAR), req.strategies)
        assertEquals(null, req.manualLoanSizeUsd)
        assertEquals(10, req.slippageBps)
        assertEquals(12_000L, req.cycleDeadlineMs)
        // C3: Manual mode carries the owner's single loan size, slippage and min net.
        val manual = FlashSettings(
            executionMode = app.flash.data.ExecutionMode.MANUAL,
            manualLoanSizeUsd = 5_000.0,
            manualSlippageBps = 25,
            manualMinNetUsd = 2.0
        )
        assertEquals(5_000.0, manual.manualSizedLoanUsd!!, 0.0)
        assertEquals(25, manual.effectiveSlippageBps)
        assertEquals(2.0, manual.effectiveMinNetUsd, 0.0)
        assertEquals(5, ScanSizes.LADDER_USD.size)
        assertTrue(ScanSizes.LADDER_USD.first() == 1_000.0)
        assertTrue(ScanSizes.LADDER_USD.last() == 100_000.0)
    }

    @Test
    fun defaultChainsAllExistInRegistry() {
        val ids = ChainRegistry.CHAINS.map { it.id }.toSet()
        assertEquals(setOf("eth", "base", "arb"), FlashSettings().enabledChainIds.filter { it in ids }.toSet())
        assertEquals(3, FlashSettings().enabledChainIds.size)
    }
}
