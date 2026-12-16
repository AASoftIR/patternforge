package ir.aasoft.patternforge

import io.ktor.client.HttpClient
import io.ktor.client.engine.ProxyBuilder
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.Url
import io.ktor.http.contentType
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.TimeSource

enum class ProxyMode(val label: String) { SYSTEM("سیستم"), DIRECT("مستقیم"), HTTP("HTTP"), SOCKS5("SOCKS5") }

data class NetworkSettings(
    val proxyMode: ProxyMode = ProxyMode.SYSTEM,
    val host: String = "127.0.0.1",
    val port: Int = 10808,
    val timeoutSeconds: Int = 25,
) {
    fun validate(): String? = when {
        timeoutSeconds !in 5..120 -> "زمان انتظار باید بین ۵ تا ۱۲۰ ثانیه باشد"
        port !in 1..65535 -> "درگاه پروکسی معتبر نیست"
        host.length !in 1..253 || !host.matches(Regex("[a-zA-Z0-9.:-]+")) -> "میزبان پروکسی معتبر نیست"
        else -> null
    }
}

object NetworkSettingsCodec {
    fun encode(s: NetworkSettings): String = "${s.proxyMode.name}|${s.host}|${s.port}|${s.timeoutSeconds}"
    fun decode(raw: String): NetworkSettings? {
        val parts = raw.trim().split('|')
        if (parts.size != 4) return null
        val mode = ProxyMode.entries.firstOrNull { it.name == parts[0] } ?: return null
        val config = NetworkSettings(mode, parts[1], parts[2].toIntOrNull() ?: return null,
            parts[3].toIntOrNull() ?: return null)
        return config.takeIf { it.validate() == null }
    }
}

object Network {
    private val clientLock = Mutex()
    private var active = buildClient(NetworkSettings())

    private fun buildClient(settings: NetworkSettings): HttpClient = HttpClient(OkHttp) {
        expectSuccess = true
        followRedirects = false
        engine {
            val hostForUrl = if (settings.host.count { it == ':' } > 1) "[${settings.host}]" else settings.host
            when (settings.proxyMode) {
                ProxyMode.HTTP -> proxy = ProxyBuilder.http(Url("http://$hostForUrl:${settings.port}"))
                ProxyMode.SOCKS5 -> proxy = ProxyBuilder.socks(settings.host, settings.port)
                ProxyMode.DIRECT -> proxy = directProxyConfig()
                ProxyMode.SYSTEM -> Unit
            }
        }
        install(HttpTimeout) {
            requestTimeoutMillis = settings.timeoutSeconds * 1000L
            connectTimeoutMillis = minOf(settings.timeoutSeconds * 1000L, 15_000L)
        }
    }

    suspend fun configure(settings: NetworkSettings) {
        settings.validate()?.let { throw IllegalArgumentException(it) }
        val replacement = buildClient(settings)
        clientLock.withLock {
            val previous = active
            active = replacement
            previous.close()
        }
    }

    private suspend fun client(): HttpClient = clientLock.withLock { active }

    suspend fun testConnection(): Long {
        val start = TimeSource.Monotonic.markNow()
        client().get("https://data-api.binance.vision/api/v3/ping")
        return start.elapsedNow().inWholeMilliseconds
    }
    private val json = Json { ignoreUnknownKeys = true }

    /** Exchange-specific spot candles, not a generic forex/stock feed.
     *  API access, location availability and data usage terms are the user's responsibility.
     */
    suspend fun binanceSpot(symbol: String, interval: String, startMs: Long, endMs: Long): List<Candle> {
        require(symbol.matches(Regex("[A-Z0-9]{4,20}"))) { "نماد رمزارز معتبر نیست" }
        require(interval in setOf("1m", "5m", "15m", "1h", "4h", "1d"))
        require(endMs > startMs && endMs - startMs <= 370L * 86_400_000L)
        val candles = mutableListOf<Candle>()
        var cursor = startMs
        var pages = 0
        while (cursor < endMs && pages < 400) {
            val result = client().get("https://data-api.binance.vision/api/v3/klines") {
                parameter("symbol", symbol)
                parameter("interval", interval)
                parameter("startTime", cursor)
                parameter("endTime", endMs)
                parameter("limit", 1000)
            }
            val batch = json.parseToJsonElement(result.bodyAsText()).jsonArray
            if (batch.isEmpty()) break
            for (item in batch) {
                val row = item.jsonArray
                if (row.size < 6) continue
                val candle = Candle(
                    row[0].jsonPrimitive.content.toLong(),
                    row[1].jsonPrimitive.content.toDouble(),
                    row[2].jsonPrimitive.content.toDouble(),
                    row[3].jsonPrimitive.content.toDouble(),
                    row[4].jsonPrimitive.content.toDouble(),
                    row[5].jsonPrimitive.content.toDouble(),
                )
                if (candle.valid() && candle.time in startMs until endMs) candles += candle
            }
            val last = batch.last().jsonArray[0].jsonPrimitive.content.toLong()
            if (last < cursor) break
            cursor = last + 1
            pages++
        }
        require(pages < 400 || cursor >= endMs) {
            "سقف صفحه‌های داده برای این بازه/تایم‌فریم پر شد؛ دوره کوتاه‌تری انتخاب کنید"
        }
        return candles.distinctBy { it.time }.sortedBy { it.time }
    }

    /** One bounded UTC page for the resumable research pipeline; reject invalid rows instead of silently dropping. */
    suspend fun researchPage(symbol:String,start:Long,end:Long):List<Candle> {
        require(symbol.matches(Regex("[A-Z0-9]{4,20}")) && end>start && end-start<=1000L*RESEARCH_HOUR)
        val response=client().get("https://data-api.binance.vision/api/v3/klines") {
            parameter("symbol",symbol);parameter("interval","1h");parameter("startTime",start);parameter("endTime",end-1);parameter("limit",1000)
        }
        return json.parseToJsonElement(response.bodyAsText()).jsonArray.map { item ->
            val row=item.jsonArray;require(row.size>=7){"پاسخ ناقص منبع"}
            val c=Candle(row[0].jsonPrimitive.content.toLong(),row[1].jsonPrimitive.content.toDouble(),row[2].jsonPrimitive.content.toDouble(),row[3].jsonPrimitive.content.toDouble(),row[4].jsonPrimitive.content.toDouble(),row[5].jsonPrimitive.content.toDouble())
            require(row[6].jsonPrimitive.content.toLong()==c.time+RESEARCH_HOUR-1){"زمان پایان کندل نامعتبر"};c
        }.also { ResearchDownloads.validate(it,start,end) }
    }

    /** Historical midpoint candles only. Fixed practice host; no account/order endpoints. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun oandaResearchPage(symbol:String,start:Long,end:Long,token:String):List<Candle> {
        require(symbol in setOf("EUR_USD","GBP_USD","USD_JPY"))
        require(token.length in 10..512 && token.all { it.code in 33..126 }) { "توکن معتبر OANDA لازم است" }
        require(end>start && end-start<=720L*RESEARCH_HOUR)
        val response=client().get("https://api-fxpractice.oanda.com/v3/instruments/$symbol/candles") {
            header(HttpHeaders.Authorization,"Bearer $token")
            header("Accept-Datetime-Format","RFC3339")
            parameter("price","M");parameter("granularity","H1");parameter("smooth",false)
            parameter("from",kotlin.time.Instant.fromEpochMilliseconds(start).toString())
            parameter("to",kotlin.time.Instant.fromEpochMilliseconds(end).toString())
            parameter("includeFirst",true)
        }
        val root=json.parseToJsonElement(response.bodyAsText()).jsonObject
        require(root["instrument"]?.jsonPrimitive?.content==symbol && root["granularity"]?.jsonPrimitive?.content=="H1") { "منبع یا تایم‌فریم پاسخ نادرست است" }
        return requireNotNull(root["candles"]).jsonArray.mapNotNull { item ->
            val row=item.jsonObject
            val time=kotlin.time.Instant.parse(requireNotNull(row["time"]).jsonPrimitive.content).toEpochMilliseconds()
            val complete=requireNotNull(row["complete"]).jsonPrimitive.content.toBooleanStrict()
            if(time==end || !complete) null else {
                val mid=requireNotNull(row["mid"]).jsonObject
                fun price(key:String)=requireNotNull(mid[key]).jsonPrimitive.content.toDouble()
                Candle(time,price("o"),price("h"),price("l"),price("c"),requireNotNull(row["volume"]).jsonPrimitive.content.toDouble())
            }
        }.also { ResearchDownloads.validate(it,start,end) }
    }

    /** Twelve Data supports multiple asset classes, subject to the key's access plan. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    suspend fun twelveData(symbol: String, interval: String, apiKey: String, startMs: Long): List<Candle> {
        require(apiKey.isNotBlank()) { "کلید API مورد نیاز است" }
        require(symbol.length in 2..35 && !symbol.contains('\n'))
        val response = client().get("https://api.twelvedata.com/time_series") {
            parameter("symbol", symbol)
            parameter("interval", interval)
            parameter("outputsize", 5000)
            parameter("timezone", "UTC")
            parameter("apikey", apiKey)
        }
        val root = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val values = root["values"] as? JsonArray ?: error(root["message"]?.jsonPrimitive?.content ?: "داده‌ای برنگشت")
        val rows = values.mapNotNull { value ->
            val it = value.jsonObject
            val time = it["datetime"]?.jsonPrimitive?.content ?: return@mapNotNull null
            try {
                // Twelve Data may return naive UTC timestamps for intraday/EOD values.
                val formattedTime = when {
                    time.length == 10 -> "${time}T00:00:00Z"
                    time.endsWith('Z') || time.contains('+') -> time.replace(' ', 'T')
                    else -> time.replace(' ', 'T') + "Z"
                }
                val stamp = kotlin.time.Instant.parse(formattedTime).toEpochMilliseconds()
                Candle(
                    stamp,
                    it.getValue("open").jsonPrimitive.content.toDouble(),
                    it.getValue("high").jsonPrimitive.content.toDouble(),
                    it.getValue("low").jsonPrimitive.content.toDouble(),
                    it.getValue("close").jsonPrimitive.content.toDouble(),
                    it["volume"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: 0.0,
                ).takeIf { candle -> candle.valid() }
            } catch (_: Exception) { null }
        }
        require(rows.size >= 3) { "کندل معتبر کافی از ارائه‌دهنده دریافت نشد" }
        val selected = rows.distinctBy { it.time }.filter { it.time >= startMs }.sortedBy { it.time }
        require(selected.size >= 3) { "داده کافی در دوره انتخاب‌شده وجود ندارد؛ بازه یا تایم‌فریم را تغییر دهید" }
        return selected
    }

    suspend fun aiExplain(message: String, providers: List<AiProvider>): String {
        require(message.length in 3..4000)
        var lastError: Exception? = null
        for (provider in providers.filter { it.key.isNotBlank() }) {
            try {
                return aiRequest(provider, message)
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalArgumentException("ابتدا کلید یک سرویس هوش مصنوعی را وارد کنید")
    }

    private suspend fun aiRequest(provider: AiProvider, userText: String): String {
        val endpoint = when (provider.kind) {
            AiKind.OPENROUTER -> "https://openrouter.ai/api/v1/chat/completions"
            AiKind.GROQ -> "https://api.groq.com/openai/v1/chat/completions"
            AiKind.NVIDIA -> "https://integrate.api.nvidia.com/v1/chat/completions"
        }
        val payload = buildJsonObject {
            put("model", provider.model)
            put("temperature", 0.15)
            put("max_tokens", 1100)
            put("messages", buildJsonArray {
                add(buildJsonObject {
                    put("role", "system")
                    put("content", "You explain trading-strategy logic in Persian. Never claim guaranteed returns or fabricate price history. Clarify entry, exit, timeframe, risk, fees and ambiguities. You are educational, not a financial advisor. Avoid actionable trade recommendations.")
                })
                add(buildJsonObject { put("role", "user"); put("content", userText) })
            })
        }
        val response = client().post(endpoint) {
            header(HttpHeaders.Authorization, "Bearer ${provider.key}")
            contentType(ContentType.Application.Json)
            setBody(payload.toString())
        }
        val answer = json.parseToJsonElement(response.bodyAsText()).jsonObject
        return answer.getValue("choices").jsonArray.first().jsonObject
            .getValue("message").jsonObject.getValue("content").jsonPrimitive.content
            .takeIf { it.isNotBlank() } ?: error("پاسخ مدل خالی بود")
    }
}

enum class AiKind { OPENROUTER, GROQ, NVIDIA }

data class AiProvider(val kind: AiKind, val key: String, val model: String)

