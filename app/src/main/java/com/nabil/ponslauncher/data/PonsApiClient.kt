package com.nabil.ponslauncher.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PonsStatusResponse(
    val acceptingLaunches: Boolean,
    val keysOpen: Boolean,
    val gasPriceGwei: Double?,
    val gasCapGwei: Double?,
    val gasAboveCap: Boolean,
    val queueLength: Int?,
    val sponsorPaused: Boolean
)

data class PonsQuoteAssetDto(
    val address: String,
    val symbol: String,
    val name: String,
    val decimals: Int = 18,
    val category: String? = null,
    val logoUrl: String? = null
)

data class PonsLimitsResponse(
    val dailyLimit: Int?,
    val nextLaunchInSecs: Int,
    val budgetRemainingUsd: Double?,
    val budgetResetsInSecs: Int?,
    val walletLaunchesToday: Int,
    val walletSpentTodayUsd: Double?
)

data class PonsLaunchSubmitRequest(
    val name: String,
    val symbol: String,
    val imageBase64: String,
    val pairToken: String,
    val creatorTaxBps: Int,
    val buybackEnabled: Boolean,
    val socials: SocialLinks
)

data class PonsLaunchAcceptedResponse(
    val id: String,
    val status: String,
    val logo: String?,
    val predictedToken: String?,
    val expiresAt: String?,
    val pollAfterMs: Long
)

data class PonsLaunchDetailResponse(
    val id: String,
    val status: String,
    val heldForGas: Boolean,
    val name: String,
    val symbol: String,
    val pairToken: String?,
    val pairSymbol: String?,
    val creatorTaxBps: Int?,
    val buybackEnabled: Boolean?,
    val logo: String?,
    val token: String?,
    val poolId: String?,
    val txHash: String?,
    val block: Long?,
    val gasCostUsd: Double?,
    val errorCode: String?,
    val errorMessage: String?,
    val createdAt: String?,
    val pollAfterMs: Long
)

data class PonsLaunchesPage(
    val items: List<PonsLaunchDetailResponse>,
    val nextCursor: String?
)

data class PonsApiError(
    val code: String,
    val rawMessage: String,
    val userMessage: String,
    val retryAfterSecs: Int? = null,
    val httpStatus: Int = 0
)

sealed class PonsApiResult<out T> {
    data class Ok<T>(val data: T) : PonsApiResult<T>()
    data class Err(val error: PonsApiError) : PonsApiResult<Nothing>()
}

/**
 * Real OkHttp client for the Pons Launch API (https://launchapi.ponsfamily.com/v1/).
 * Sends User-Agent on every request and Bearer auth on private endpoints.
 */
class PonsApiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    suspend fun getStatus(): PonsApiResult<PonsStatusResponse> = withContext(Dispatchers.IO) {
        val req = baseRequest("$BASE_URL/status").get().build()
        executeJson(req) { json ->
            PonsStatusResponse(
                acceptingLaunches = json.optBoolean("accepting_launches", false),
                keysOpen = json.optBoolean("keys_open", false),
                gasPriceGwei = json.optNullableDouble("gas_price_gwei"),
                gasCapGwei = json.optNullableDouble("gas_cap_gwei"),
                gasAboveCap = json.optBoolean("gas_above_cap", false),
                queueLength = json.optNullableInt("queue_length"),
                sponsorPaused = json.optBoolean("sponsor_paused", false)
            )
        }
    }

    suspend fun getQuoteAssets(): PonsApiResult<List<PonsQuoteAssetDto>> = withContext(Dispatchers.IO) {
        val req = baseRequest("$BASE_URL/quote-assets").get().build()
        executeRaw(req) { body ->
            val arr = when {
                body.trim().startsWith("[") -> JSONArray(body)
                else -> {
                    val obj = JSONObject(body)
                    obj.optJSONArray("assets")
                        ?: obj.optJSONArray("quote_assets")
                        ?: obj.optJSONArray("data")
                        ?: JSONArray()
                }
            }
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val symbol = o.optString("symbol").ifBlank { continue }
                    // Pons returns the pair as "pair_token": "ETH" for native ETH, else the ERC-20 address.
                    val rawPair = o.optString("pair_token")
                        .ifBlank { o.optString("address") }
                        .ifBlank { o.optString("token") }
                    val address = if (rawPair.equals("ETH", ignoreCase = true)) {
                        PairAssetsCatalog.ZERO_ADDRESS
                    } else rawPair
                    add(
                        PonsQuoteAssetDto(
                            address = address,
                            symbol = symbol,
                            name = o.optString("name", symbol),
                            decimals = o.optInt("decimals", 18),
                            category = o.optString("category").takeIf { it.isNotBlank() },
                            logoUrl = o.optString("logo")
                                .ifBlank { o.optString("icon") }
                                .ifBlank { o.optString("image") }
                                .takeIf { it.isNotBlank() }
                        )
                    )
                }
            }
        }
    }

    suspend fun getAccountLimits(apiKey: String): PonsApiResult<PonsLimitsResponse> = withContext(Dispatchers.IO) {
        val req = baseRequest("$BASE_URL/account/limits", apiKey).get().build()
        executeJson(req) { json ->
            val daily = json.optNullableInt("daily_limit")
                ?: json.optNullableInt("wallet_daily_limit")
                ?: json.optNullableInt("launches_per_day")
            PonsLimitsResponse(
                dailyLimit = daily,
                nextLaunchInSecs = json.optInt("next_launch_in_secs", 0).coerceAtLeast(0),
                budgetRemainingUsd = json.optNullableDouble("budget_remaining_usd"),
                budgetResetsInSecs = json.optNullableInt("budget_resets_in_secs"),
                walletLaunchesToday = json.optInt("wallet_launches_today", 0).coerceAtLeast(0),
                walletSpentTodayUsd = json.optNullableDouble("wallet_spent_today_usd")
            )
        }
    }

    suspend fun previewLaunch(
        apiKey: String,
        body: PonsLaunchSubmitRequest
    ): PonsApiResult<String> = withContext(Dispatchers.IO) {
        val jsonBody = buildLaunchJson(body).toString()
        val req = baseRequest("$BASE_URL/launches/preview", apiKey)
            .post(jsonBody.toRequestBody(jsonMedia))
            .build()
        executeJson(req) { json ->
            json.optString("message").ifBlank { "Preview passed — ready to launch." }
        }
    }

    suspend fun submitLaunch(
        apiKey: String,
        idempotencyKey: String,
        body: PonsLaunchSubmitRequest
    ): PonsApiResult<PonsLaunchAcceptedResponse> = withContext(Dispatchers.IO) {
        val jsonBody = buildLaunchJson(body).toString()
        val req = baseRequest("$BASE_URL/launches", apiKey)
            .header("Idempotency-Key", idempotencyKey)
            .post(jsonBody.toRequestBody(jsonMedia))
            .build()
        executeJson(req) { json ->
            PonsLaunchAcceptedResponse(
                id = json.optString("id"),
                status = json.optString("status", "queued"),
                logo = json.optString("logo").takeIf { it.isNotBlank() },
                predictedToken = json.optString("predicted_token").takeIf { it.isNotBlank() },
                expiresAt = json.optString("expires_at").takeIf { it.isNotBlank() },
                pollAfterMs = json.optLong("poll_after_ms", 2000L).coerceAtLeast(500L)
            )
        }
    }

    suspend fun getLaunch(
        apiKey: String,
        launchId: String
    ): PonsApiResult<PonsLaunchDetailResponse> = withContext(Dispatchers.IO) {
        val req = baseRequest("$BASE_URL/launches/$launchId", apiKey).get().build()
        executeJson(req) { json -> parseLaunchDetail(json) }
    }

    suspend fun listLaunches(
        apiKey: String,
        limit: Int = 100,
        cursor: String? = null
    ): PonsApiResult<PonsLaunchesPage> = withContext(Dispatchers.IO) {
        val urlBuilder = "$BASE_URL/launches".toHttpUrl().newBuilder()
            .addQueryParameter("limit", limit.toString())
        if (!cursor.isNullOrBlank()) {
            urlBuilder.addQueryParameter("cursor", cursor)
        }
        val req = baseRequest(urlBuilder.build().toString(), apiKey).get().build()
        executeJson(req) { json ->
            val arr = json.optJSONArray("launches")
                ?: json.optJSONArray("items")
                ?: json.optJSONArray("data")
                ?: JSONArray()
            val items = buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { add(parseLaunchDetail(it)) }
                }
            }
            val next = json.optString("next_cursor")
                .ifBlank { json.optString("cursor") }
                .takeIf { it.isNotBlank() && it != "null" }
            PonsLaunchesPage(items = items, nextCursor = next)
        }
    }

    private fun parseLaunchDetail(json: JSONObject): PonsLaunchDetailResponse {
        val errObj = json.optJSONObject("error")
        return PonsLaunchDetailResponse(
            id = json.optString("id"),
            status = json.optString("status", "queued"),
            heldForGas = json.optBoolean("held_for_gas", false),
            name = json.optString("name", ""),
            symbol = json.optString("symbol", ""),
            pairToken = json.optString("pair_token").takeIf { it.isNotBlank() && it != "null" },
            pairSymbol = json.optString("pair_symbol")
                .ifBlank { json.optString("quote_symbol") }
                .takeIf { it.isNotBlank() && it != "null" },
            creatorTaxBps = json.optNullableInt("creator_tax_bps"),
            buybackEnabled = if (json.has("buyback_enabled") && !json.isNull("buyback_enabled")) {
                json.optBoolean("buyback_enabled")
            } else null,
            logo = json.optString("logo").takeIf { it.isNotBlank() && it != "null" },
            token = json.optString("token")
                .ifBlank { json.optString("predicted_token") }
                .takeIf { it.isNotBlank() && it != "null" },
            poolId = json.optString("pool_id").takeIf { it.isNotBlank() && it != "null" },
            txHash = json.optString("tx_hash").takeIf { it.isNotBlank() && it != "null" },
            block = json.optNullableLong("block"),
            gasCostUsd = json.optNullableDouble("gas_cost_usd"),
            errorCode = errObj?.optString("code")?.takeIf { it.isNotBlank() },
            errorMessage = errObj?.optString("message")?.takeIf { it.isNotBlank() },
            createdAt = json.optString("created_at").takeIf { it.isNotBlank() && it != "null" },
            pollAfterMs = json.optLong("poll_after_ms", 2000L).coerceAtLeast(500L)
        )
    }

    private fun buildLaunchJson(req: PonsLaunchSubmitRequest): JSONObject = JSONObject().apply {
        put("name", req.name.trim())
        put("symbol", req.symbol.trim().uppercase())
        if (req.imageBase64.isNotBlank()) {
            put("image_base64", req.imageBase64)
        }
        put("pair_token", req.pairToken)
        put("creator_tax_bps", req.creatorTaxBps)
        put("buyback_enabled", req.buybackEnabled)
        put("socials", JSONObject().apply {
            if (req.socials.x.isNotBlank()) put("twitter", req.socials.x.trim())
            if (req.socials.telegram.isNotBlank()) put("telegram", req.socials.telegram.trim())
            if (req.socials.discord.isNotBlank()) put("discord", req.socials.discord.trim())
            if (req.socials.website.isNotBlank()) put("website", req.socials.website.trim())
            if (req.socials.farcaster.isNotBlank()) put("farcaster", req.socials.farcaster.trim())
        })
    }

    private fun baseRequest(url: String, apiKey: String? = null): Request.Builder {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
        if (!apiKey.isNullOrBlank()) {
            builder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        return builder
    }

    private fun <T> executeJson(request: Request, parse: (JSONObject) -> T): PonsApiResult<T> =
        executeRaw(request) { body ->
            val json = if (body.isBlank()) JSONObject() else JSONObject(body)
            parse(json)
        }

    private fun <T> executeRaw(request: Request, parse: (String) -> T): PonsApiResult<T> {
        return try {
            http.newCall(request).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    PonsApiResult.Ok(parse(text))
                } else {
                    PonsApiResult.Err(parseError(resp.code, text))
                }
            }
        } catch (e: IOException) {
            PonsApiResult.Err(
                PonsApiError(
                    code = "unavailable",
                    rawMessage = e.message ?: "Network error",
                    userMessage = "Could not reach Pons API. Check your connection and try again."
                )
            )
        } catch (e: Exception) {
            PonsApiResult.Err(
                PonsApiError(
                    code = "internal",
                    rawMessage = e.message ?: "Parse error",
                    userMessage = "Unexpected response from Pons API: ${e.message?.take(80) ?: "error"}"
                )
            )
        }
    }

    private fun parseError(httpStatus: Int, body: String): PonsApiError {
        var code = if (httpStatus == 401 || httpStatus == 403) "unauthorized" else "internal"
        var message = body.take(160)
        var retryAfter: Int? = null
        runCatching {
            val root = JSONObject(body)
            val err = root.optJSONObject("error") ?: root
            err.optString("code").takeIf { it.isNotBlank() }?.let { code = it }
            err.optString("message").takeIf { it.isNotBlank() }?.let { message = it }
            if (err.has("retry_after") && !err.isNull("retry_after")) {
                retryAfter = err.optInt("retry_after")
            }
        }
        return PonsApiError(
            code = code,
            rawMessage = message,
            userMessage = mapErrorCode(code, message, retryAfter),
            retryAfterSecs = retryAfter,
            httpStatus = httpStatus
        )
    }

    companion object {
        const val BASE_URL = "https://launchapi.ponsfamily.com/v1"
        const val USER_AGENT = "PonsLauncher/1.0 (Android)"
        const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        const val MAX_IMAGE_DIMENSION = 4096

        fun validateName(name: String): String? {
            val trimmed = name.trim()
            if (trimmed.isEmpty()) return "Token name is required."
            if (trimmed.length > 32) return "Name must be 32 characters or fewer."
            if (!trimmed.matches(Regex("^[A-Za-z0-9]+( [A-Za-z0-9]+)*$"))) {
                return "Name can only use letters, digits, and single spaces."
            }
            return null
        }

        fun validateSymbol(symbol: String): String? {
            val trimmed = symbol.trim().uppercase()
            if (trimmed.isEmpty()) return "Ticker symbol is required."
            if (trimmed.length > 10) return "Ticker must be 10 characters or fewer."
            if (!trimmed.matches(Regex("^[A-Z0-9]+$"))) {
                return "Ticker can only use letters and digits."
            }
            return null
        }

        fun validateTaxBps(bps: Int): String? {
            if (bps < 0 || bps > 1000) return "Creator tax must be between 0% and 10%."
            return null
        }

        fun mapErrorCode(code: String, rawMessage: String, retryAfter: Int?): String =
            when (code.lowercase()) {
                "unauthorized" -> "API key rejected by Pons. Check or replace this wallet's key."
                "invalid_params" -> "Invalid launch parameters: ${rawMessage.ifBlank { "check your fields" }}"
                "name_blocked" -> "This token name or ticker is blocked by Pons."
                "pair_not_approved" -> "This pair asset is not currently approved by Pons."
                "duplicate_launch" -> "A matching launch was already submitted."
                "idempotency_conflict" -> "This draft's idempotency key was already used with different settings."
                "economics_changed" -> "Pair economics changed on Pons. Run Preview again."
                "rate_limited" -> if (retryAfter != null && retryAfter > 0) {
                    "Rate limited. Try again in ${retryAfter}s."
                } else {
                    "Rate limited (1 launch every 5s). Wait a moment and retry."
                }
                "budget_exhausted" -> "Daily sponsored gas budget is exhausted until 00:00 UTC."
                "daily_limit_reached" -> "This wallet reached its daily launch limit."
                "sponsor_paused" -> "Pons sponsored launches are paused right now."
                "unsupported_image" -> "Image format not supported. Use PNG, JPEG, or WebP."
                "image_too_large" -> "Image is too large. Max 5 MB and 4096×4096 px."
                "moderation_rejected" -> "Image or metadata was rejected by moderation."
                "upload_unavailable" -> "Image upload service is temporarily unavailable."
                "gas_too_high" -> "Network gas is above the sponsor cap right now."
                "expired" -> "Launch request expired before it could be mined."
                "reverted" -> "Launch transaction reverted on-chain."
                "send_refused" -> "RPC refused the launch transaction. Try again shortly."
                "busy" -> "Launch queue is busy right now. Try again shortly."
                "unavailable" -> "Pons Launch API is temporarily unavailable."
                "internal" -> "Pons server error: ${rawMessage.ifBlank { "try again later" }}"
                else -> rawMessage.ifBlank { "Launch error ($code)" }
            }
    }
}

private fun JSONObject.optNullableDouble(key: String): Double? {
    if (!has(key) || isNull(key)) return null
    val v = optDouble(key)
    return if (v.isNaN() || v.isInfinite()) null else v
}

private fun JSONObject.optNullableInt(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun JSONObject.optNullableLong(key: String): Long? =
    if (!has(key) || isNull(key)) null else optLong(key)
