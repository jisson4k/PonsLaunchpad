package app.flash.execution

import app.flash.crypto.EvmRpcClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.math.BigInteger
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-chain pending nonce cache. The next nonce is allocated under a lock so concurrent trades
 * on the same chain/account never reuse a nonce; on a send error the cache is resynced from RPC.
 */
class NonceManager(private val fetch: suspend (Long, String, String) -> BigInteger = { _, _, _ -> BigInteger.ZERO }) {
    private val lock = Mutex()
    private val nextByKey = ConcurrentHashMap<String, BigInteger>()

    private fun key(chainId: Long, address: String) = "${chainId}_${address.lowercase()}"

    suspend fun next(chainId: Long, rpcUrl: String, address: String): BigInteger = lock.withLock {
        val k = key(chainId, address)
        val cached = nextByKey[k]
        if (cached != null) {
            nextByKey[k] = cached + BigInteger.ONE
            return cached
        }
        val fetched = fetch(chainId, rpcUrl, address)
        nextByKey[k] = fetched + BigInteger.ONE
        fetched
    }

    fun resync(chainId: Long, address: String) {
        nextByKey.remove(key(chainId, address))
    }

    fun peek(chainId: Long, address: String): BigInteger? = nextByKey[key(chainId, address)]

    companion object {
        fun withRpc(rpc: EvmRpcClient): NonceManager =
            NonceManager { _, rpcUrl, address -> rpc.getNonce(rpcUrl, address).getOrThrow() }
    }
}
