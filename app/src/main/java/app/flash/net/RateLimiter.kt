package app.flash.net

import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom

/**
 * Per-source token bucket. Each source gets a bucket set to a conservative free-tier rate.
 * A 429 starts an exponential backoff with jitter (SecureRandom, never kotlin.random) and the
 * bucket reports itself blocked so the cycle skips that source instead of failing the pair.
 */
class TokenBucket(
    val refillPerSec: Double,
    val capacity: Double,
    private val baseBackoffMs: Long = 600L,
    private val maxBackoffMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    private var tokens: Double = capacity
    private var lastRefillMs: Long = clock()
    private var streak: Int = 0
    @Volatile private var blockedUntilMs: Long = 0L
    @Volatile var lastError: String? = null
    private val rng = SecureRandom()

    /** Waits for a token. Returns false when the source is in backoff and must be skipped this cycle. */
    suspend fun acquire(): Boolean {
        while (true) {
            val waitMs: Long
            mutex.withLock {
                val now = clock()
                if (now < blockedUntilMs) return false
                refill(now)
                if (tokens >= 1.0) {
                    tokens -= 1.0
                    return true
                }
                waitMs = (((1.0 - tokens) / refillPerSec) * 1000.0).toLong().coerceAtLeast(1L)
            }
            delay(waitMs)
        }
    }

    private fun refill(now: Long) {
        val elapsed = (now - lastRefillMs).coerceAtLeast(0L)
        if (elapsed > 0) {
            tokens = (tokens + elapsed / 1000.0 * refillPerSec).coerceAtMost(capacity)
            lastRefillMs = now
        }
    }

    fun onSuccess() {
        streak = 0
        lastError = null
    }

    fun onRateLimited(retryAfterMs: Long? = null) {
        val now = clock()
        streak += 1
        val exp = (baseBackoffMs shl (streak - 1).coerceAtMost(8)).coerceAtMost(maxBackoffMs)
        val jitter = (rng.nextDouble() * 0.4 + 0.8) * exp
        val backoff = (retryAfterMs ?: jitter.toLong()).coerceIn(baseBackoffMs, maxBackoffMs)
        blockedUntilMs = now + backoff
        tokens = 0.0
        lastError = "rate-limited (backoff ${backoff / 1000}s)"
    }

    fun onFailure(message: String) {
        lastError = message
    }

    fun isBlocked(): Boolean = clock() < blockedUntilMs

    fun status(): String = when {
        isBlocked() -> lastError ?: "rate-limited"
        lastError != null -> lastError!!
        else -> "ok"
    }
}

/** One bucket per quote source (paraswap, kyber, uni, oneinch, 0x). */
class SourceRateLimiter(
    private val clock: () -> Long = System::currentTimeMillis
) {
    // Conservative limits: round-5 pacing worked at ParaSwap ~8/s and KyberSwap ~4/s on public hosts.
    private val buckets: Map<String, TokenBucket> = mapOf(
        "paraswap" to TokenBucket(6.0, 4.0, clock = clock),
        "kyber" to TokenBucket(4.0, 3.0, clock = clock),
        "uni" to TokenBucket(12.0, 8.0, clock = clock),
        // Round 10: local v2 pair-reserve quotes (one eth_call per block per pair, local math).
        "uni2" to TokenBucket(12.0, 8.0, clock = clock),
        "sushi2" to TokenBucket(12.0, 8.0, clock = clock),
        "cake2" to TokenBucket(12.0, 8.0, clock = clock),
        "baseswap" to TokenBucket(12.0, 8.0, clock = clock),
        "oneinch" to TokenBucket(2.0, 2.0, clock = clock),
        "0x" to TokenBucket(3.0, 3.0, clock = clock),
        "rpc" to TokenBucket(20.0, 12.0, clock = clock),
        "price" to TokenBucket(2.0, 2.0, clock = clock)
    )

    fun bucket(id: String): TokenBucket =
        buckets[id] ?: buckets.getValue("rpc")
}
