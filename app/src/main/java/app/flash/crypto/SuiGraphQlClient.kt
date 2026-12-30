package app.flash.crypto

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.math.BigInteger
import java.util.concurrent.TimeUnit

/**
 * Sui GraphQL client (https://graphql.mainnet.sui.io/graphql).
 * Legacy Sui JSON-RPC endpoints are deprecated and return -32601 / -32000.
 */
class SuiGraphQlClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json".toMediaType()

    private suspend fun query(endpoint: String, gql: String): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("query", gql)
                val req = Request.Builder()
                    .url(endpoint)
                    .post(payload.toString().toRequestBody(jsonMedia))
                    .header("User-Agent", "PonsFlash/2.0 (Android)")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    val obj = JSONObject(body)
                    val errors = obj.optJSONArray("errors")
                    if (errors != null && errors.length() > 0) {
                        error(errors.getJSONObject(0).optString("message", "Sui GraphQL error"))
                    }
                    obj.getJSONObject("data")
                }
            }
        }

    suspend fun getLatestCheckpoint(endpoint: String): Result<Long> =
        query(endpoint, "{ checkpoint { sequenceNumber } }").mapCatching { data ->
            data.getJSONObject("checkpoint").getLong("sequenceNumber")
        }

    suspend fun getSuiBalanceMist(endpoint: String, address: String): Result<BigInteger> {
        val clean = address.trim()
        require(SuiSigner.isValidAddress(clean)) { "Invalid Sui address" }
        val q = """{ address(address: "$clean") { balance(coinType: "0x2::sui::SUI") { totalBalance } } }"""
        return query(endpoint, q).map { data ->
            val raw = data.optJSONObject("address")
                ?.optJSONObject("balance")
                ?.optString("totalBalance")
                .orEmpty()
            raw.toBigIntegerOrNull() ?: BigInteger.ZERO
        }
    }

    suspend fun verifyMovePackage(endpoint: String, packageId: String): Result<List<String>> {
        val q = """{ object(address: "$packageId") { asMovePackage { modules(first: 20) { nodes { name } } } } }"""
        return query(endpoint, q).map { data ->
            val nodes = data.optJSONObject("object")
                ?.optJSONObject("asMovePackage")
                ?.optJSONObject("modules")
                ?.optJSONArray("nodes") ?: return@map emptyList()
            buildList {
                for (i in 0 until nodes.length()) {
                    add(nodes.getJSONObject(i).optString("name"))
                }
            }
        }
    }
}
