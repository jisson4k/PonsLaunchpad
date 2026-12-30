package app.flash.crypto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SolanaSignatureStatus(
    val confirmed: Boolean,
    val err: String?
)

/**
 * Solana JSON-RPC client (slot, balance, executable program verification, signature status).
 */
class SolanaRpcClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json".toMediaType()

    private suspend fun rpcCall(rpcUrl: String, method: String, params: JSONArray): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", 1)
                    put("method", method)
                    put("params", params)
                }
                val req = Request.Builder()
                    .url(rpcUrl)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("User-Agent", "PonsFlash/2.0 (Android)")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val obj = JSONObject(body)
                    if (obj.has("error") && !obj.isNull("error")) {
                        error(obj.getJSONObject("error").optString("message", "Solana RPC error"))
                    }
                    obj
                }
            }
        }

    suspend fun getSlot(rpcUrl: String): Result<Long> =
        rpcCall(rpcUrl, "getSlot", JSONArray()).map { it.optLong("result") }

    suspend fun getBalanceLamports(rpcUrl: String, pubkey: String): Result<Long> =
        rpcCall(rpcUrl, "getBalance", JSONArray().put(pubkey)).map {
            it.optJSONObject("result")?.optLong("value") ?: 0L
        }

    suspend fun isProgramExecutable(rpcUrl: String, programId: String): Result<Boolean> {
        val params = JSONArray()
            .put(programId)
            .put(JSONObject().put("encoding", "base64"))
        return rpcCall(rpcUrl, "getAccountInfo", params).map {
            it.optJSONObject("result")?.optJSONObject("value")?.optBoolean("executable") == true
        }
    }

    suspend fun getLatestBlockhash(rpcUrl: String): Result<String> {
        val params = JSONArray().put(JSONObject().put("commitment", "confirmed"))
        return rpcCall(rpcUrl, "getLatestBlockhash", params).mapCatching { obj ->
            obj.optJSONObject("result")?.optJSONObject("value")?.optString("blockhash")
                ?.takeIf { it.isNotBlank() } ?: error("Missing blockhash")
        }
    }

    suspend fun getMedianPrioritizationFee(rpcUrl: String): Result<Long> =
        rpcCall(rpcUrl, "getRecentPrioritizationFees", JSONArray().put(JSONArray())).map { obj ->
            val arr = obj.optJSONArray("result") ?: return@map 0L
            val fees = buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i)?.optLong("prioritizationFee", 0L) ?: 0L
                    if (f > 0L) add(f)
                }
            }.sorted()
            if (fees.isEmpty()) 0L else fees[fees.size / 2]
        }

    data class SolanaSimulationOutcome(val ok: Boolean, val err: String? = null, val unitsConsumed: Long = 0L)

    suspend fun simulateTransaction(rpcUrl: String, txBase64: String): Result<SolanaSimulationOutcome> {
        val cfg = JSONObject()
            .put("encoding", "base64")
            .put("sigVerify", false)
            .put("replaceRecentBlockhash", false)
        val params = JSONArray().put(txBase64).put(cfg)
        return rpcCall(rpcUrl, "simulateTransaction", params).map { obj ->
            val value = obj.optJSONObject("result")?.optJSONObject("value")
            val errObj = value?.opt("err")
            val errStr = if (errObj == null || errObj == JSONObject.NULL) null else errObj.toString()
            SolanaSimulationOutcome(
                ok = value != null && errStr == null,
                err = errStr,
                unitsConsumed = value?.optLong("unitsConsumed", 0L) ?: 0L
            )
        }
    }

    suspend fun sendTransaction(rpcUrl: String, signedTxBase64: String): Result<String> {
        val cfg = JSONObject().put("encoding", "base64").put("preflightCommitment", "confirmed")
        val params = JSONArray().put(signedTxBase64).put(cfg)
        return rpcCall(rpcUrl, "sendTransaction", params).mapCatching { obj ->
            obj.optString("result").takeIf { it.isNotBlank() } ?: error("Empty Solana tx signature")
        }
    }

    suspend fun getSignatureStatus(rpcUrl: String, signature: String): Result<SolanaSignatureStatus?> {
        val params = JSONArray().put(JSONArray().put(signature))
        return rpcCall(rpcUrl, "getSignatureStatuses", params).map { obj ->
            val arr = obj.optJSONObject("result")?.optJSONArray("value") ?: return@map null
            val valObj = arr.optJSONObject(0) ?: return@map null
            val err = if (valObj.isNull("err")) null else valObj.opt("err")?.toString()
            val conf = valObj.optString("confirmationStatus")
            SolanaSignatureStatus(
                confirmed = conf == "confirmed" || conf == "finalized",
                err = err
            )
        }
    }
}
