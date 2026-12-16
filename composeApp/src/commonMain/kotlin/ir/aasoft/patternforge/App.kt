package ir.aasoft.patternforge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val BG = Palette.bg
private val PANEL = Palette.panel
private val BORDER = Palette.border
private val GREEN = Palette.green
private val RED = Palette.red
private val TEXT = Palette.text
private val DIM = Palette.dim
private val MARKET_PRESETS = linkedMapOf(
    "فارکس" to listOf("EUR/USD", "GBP/USD", "USD/JPY", "USD/CHF", "AUD/USD", "USD/CAD", "NZD/USD"),
    "رمزارز" to listOf("BTCUSDT", "ETHUSDT", "SOLUSDT", "BNBUSDT", "XRPUSDT", "DOGEUSDT"),
    "فلزات و کالا" to listOf("XAU/USD", "XAG/USD", "WTI", "BRENT", "HG"),
    "سهام و شاخص" to listOf("AAPL", "MSFT", "NVDA", "TSLA", "AMZN", "SPY", "QQQ", "^GSPC"),
)

internal enum class Screen(val title: String, val shortTitle: String, val symbol: String) {
    MARKETS("بازار و نمودار", "بازار", "◈"),
    RESEARCH("آزمایشگاه الگو", "الگو", "⌖"),
    STRATEGY("ساخت استراتژی", "قوانین", "◇"),
    RESULTS("نتایج بک‌تست", "نتایج", "▤"),
    ANALYTICS("آمار و تاریخچه", "آمار", "▦"),
    REPLAY("بازپخش و تمرین", "تمرین", "▶"),
    AI("دستیار هوشمند", "هوش", "✦"),
    NETWORK("شبکه و پروکسی", "شبکه", "⚙"),
    ABOUT("راهنمای برنامه", "راهنما", "ⓘ")
}

/** The same shared UI runs in Android and JVM desktop, with platform-native file pickers. */
@Composable
fun PatternForgeApp(
    pickCsv: (callback: (String) -> Unit) -> Unit,
    loadCsv: () -> String?,
    saveCsv: (String) -> Unit,
    exportCsv: (String) -> Unit,
    loadDrawings: () -> String?,
    saveDrawings: (String) -> Unit,
    loadNetwork: () -> String?,
    saveNetwork: (String) -> Unit,
    researchStorage: ResearchStorage,
    nowMillis: () -> Long,
    onFullscreenChanged: (Boolean) -> Unit = {},
    loadResearchLocks: () -> String = { "" },
    appendResearchLock: (String) -> Unit = { error("ذخیره قفل آزمون پشتیبانی نمی‌شود") },
) {
    var screen by remember { mutableStateOf(Screen.MARKETS) }
    var candles by remember { mutableStateOf(DemoCandles.create()) }
    var source by remember { mutableStateOf("داده ساختگی برای نمایش و آموزش") }
    var symbol by remember { mutableStateOf("BTCUSDT") }
    var loadedSymbol by remember { mutableStateOf("شبیه‌سازی") }
    var marketGroup by remember { mutableStateOf("رمزارز") }
    var interval by remember { mutableStateOf("1h") }
    var periodMonths by remember { mutableIntStateOf(6) }
    var twelveKey by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var strategy by remember { mutableStateOf(StrategyConfig()) }
    var result by remember { mutableStateOf<BacktestResult?>(null) }
    var drawings by remember { mutableStateOf<List<ChartDrawing>>(emptyList()) }
    var saveDrawingsJob by remember { mutableStateOf<Job?>(null) }
    var quality by remember { mutableStateOf(MarketDataQuality.inspect(candles)) }
    var networkSettings by remember { mutableStateOf(NetworkSettings()) }
    var networkDraft by remember { mutableStateOf(NetworkSettings()) }
    var connectionResult by remember { mutableStateOf("") }
    var showFastAverage by remember { mutableStateOf(true) }
    var showSlowAverage by remember { mutableStateOf(true) }
    var showEma by remember { mutableStateOf(false) }
    var showBollinger by remember { mutableStateOf(false) }
    var showRsi by remember { mutableStateOf(false) }
    var showVolume by remember { mutableStateOf(true) }
    var showMobileData by remember { mutableStateOf(false) }
    var indicatorsOpen by remember { mutableStateOf(false) }
    var showQuickStats by remember { mutableStateOf(false) }
    var chartFullscreen by remember { mutableStateOf(false) }
    var dateFromDraft by remember { mutableStateOf("") }
    var dateToDraft by remember { mutableStateOf("") }
    var activeFrom by remember { mutableStateOf<Long?>(null) }
    var activeTo by remember { mutableStateOf<Long?>(null) }
    var aiPrompt by remember { mutableStateOf("اگر RSI زیر ۳۰ بود، بخر و در ۷۰ بفروش؛ نقاط ضعف این روش چیست؟") }
    var aiResponse by remember { mutableStateOf("") }
    var routerKey by remember { mutableStateOf("") }
    var groqKey by remember { mutableStateOf("") }
    var nvidiaKey by remember { mutableStateOf("") }
    var rsiModel by remember { mutableStateOf("llama-3.1-8b-instant") }
    val scope = rememberCoroutineScope()
    val chartCandles = remember(candles, activeFrom, activeTo) {
        candlesInDateRange(candles, activeFrom, activeTo)
    }
    val pendingRangeQuality by produceState<Pair<List<Candle>, DataQuality>?>(null, chartCandles) {
        value = null
        val current = chartCandles
        value = current to withContext(Dispatchers.Default) { MarketDataQuality.inspect(current) }
    }
    val chartQuality = pendingRangeQuality?.takeIf { it.first === chartCandles }?.second ?: quality
    val pendingMarketStats by produceState<Pair<List<Candle>, MarketStats?>?>(null, chartCandles) {
        value = null
        val current = chartCandles
        value = current to withContext(Dispatchers.Default) { MarketAnalytics.calculate(current) }
    }
    val chartStats = pendingMarketStats?.takeIf { it.first === chartCandles }?.second

    fun setFullscreen(value: Boolean) {
        chartFullscreen = value
        onFullscreenChanged(value)
    }
    FullscreenBackHandler(chartFullscreen) { setFullscreen(false) }

    fun useDateRange(start: Long?, end: Long?) {
        activeFrom = start
        activeTo = end
        result = null // Never show a report for a different research window.
    }

    LaunchedEffect(Unit) {
        try {
            val raw = withContext(Dispatchers.IO) { loadCsv() }
            raw?.let { cached ->
                val restored = withContext(Dispatchers.Default) { CsvMarketData.parse(cached) }
                candles = restored
                loadedSymbol = "کش محلی"
                quality = withContext(Dispatchers.Default) { MarketDataQuality.inspect(restored) }
                source = "داده ذخیره‌شده محلی"
            }
        } catch (e: Exception) {
            message = "فایل ذخیره‌شده قابل خواندن نبود: ${e.message}"
        }
        drawings = withContext(Dispatchers.IO) { runCatching { DrawingCodec.decode(loadDrawings().orEmpty()) }.getOrDefault(emptyList()) }
        val restoredNetwork = withContext(Dispatchers.IO) { runCatching { loadNetwork()?.let(NetworkSettingsCodec::decode) }.getOrNull() }
        restoredNetwork?.let { networkSettings = it; networkDraft = it }
        runCatching { Network.configure(networkSettings) }
    }

    fun updateData(values: List<Candle>, label: String, instrument: String = symbol) {
        candles = values
        loadedSymbol = instrument
        useDateRange(null, null)
        dateFromDraft = ""
        dateToDraft = ""
        source = label
        result = null
        drawings = emptyList()
        saveDrawingsJob?.cancel()
        saveDrawingsJob = scope.launch { withContext(Dispatchers.IO) { saveDrawings(DrawingCodec.encode(emptyList())) } }
        message = "${values.size} کندل با موفقیت بارگذاری شد"
        scope.launch {
            try {
                quality = withContext(Dispatchers.Default) { MarketDataQuality.inspect(values) }
                val encoded = withContext(Dispatchers.Default) { CsvMarketData.encode(values) }
                withContext(Dispatchers.IO) { saveCsv(encoded) }
            }
            catch (e: Exception) { message = "ذخیره محلی ناموفق بود: ${e.message}" }
        }
    }

    fun updateDrawings(next: List<ChartDrawing>) {
        drawings = next
        saveDrawingsJob?.cancel()
        saveDrawingsJob = scope.launch {
            delay(250)
            val text = withContext(Dispatchers.Default) { DrawingCodec.encode(next) }
            withContext(Dispatchers.IO) { saveDrawings(text) }
        }
    }

    val researchWorkspace = remember { ResearchWorkspaceState() }
    val chartUiState = remember { ChartUiState() }
    val chartWidget: @Composable (Boolean, Dp) -> Unit = { immersive, height ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        TradingChart(chartCandles, strategy.fast, strategy.slow, showFastAverage, showSlowAverage,
            drawings, onDrawingsChanged = ::updateDrawings,
            onCreateRule = { drawing ->
                strategy = strategy.copy(kind = StrategyKind.LEVEL_BREAKOUT,
                    breakoutLevel = drawing.first.price, breakoutAvailableAfter = drawing.first.time)
                if (chartFullscreen) setFullscreen(false)
                screen = Screen.STRATEGY
                message = "قانون شکست سطح ${format(drawing.first.price)} از روی نمودار ساخته شد."
            },
            onCreateTrendRule = { drawing ->
                strategy = strategy.copy(kind = StrategyKind.TREND_BREAKOUT,
                    trendStartTime = drawing.first.time, trendStartPrice = drawing.first.price,
                    trendEndTime = drawing.second.time, trendEndPrice = drawing.second.price)
                if (chartFullscreen) setFullscreen(false)
                screen = Screen.STRATEGY
                message = "قانون شکست خط روند ساخته شد؛ سیگنال‌ها فقط پس از ثبت هر دو نقطه معتبرند."
            },
            onCreateZoneRule = { drawing ->
                strategy = strategy.copy(kind = StrategyKind.ZONE_BREAKOUT,
                    zoneLow = min(drawing.first.price, drawing.second.price),
                    zoneHigh = max(drawing.first.price, drawing.second.price),
                    zoneAvailableAfter = max(drawing.first.time, drawing.second.time))
                if (chartFullscreen) setFullscreen(false)
                screen = Screen.STRATEGY
                message = "قانون شکست ناحیهٔ قیمتی ساخته شد."
            },
            onConfigureRisk = { percent ->
                strategy = strategy.copy(stopLossPercent = percent, takeProfitPercent = percent)
                if (chartFullscreen) setFullscreen(false)
                screen = Screen.STRATEGY
                message = "حد سود و حد ضرر ${format(percent)}٪ از رسم ریسک/سود اعمال شد."
            },
            onSetRangeStart = { time ->
                dateFromDraft = candleDateUtc(time).take(10)
                useDateRange(time, activeTo?.takeIf { it >= time })
                message = "شروع بازه از روی خط تاریخ انتخاب شد."
            },
            onSetRangeEnd = { time ->
                dateToDraft = candleDateUtc(time).take(10)
                useDateRange(activeFrom?.takeIf { it <= time }, time)
                message = "پایان بازه از روی خط تاریخ انتخاب شد."
            },
            showEma = showEma, showBollinger = showBollinger,
            showRsi = showRsi, showVolume = showVolume,
            fullscreen = immersive, chartHeight = height, uiState = chartUiState, forceCompact = maxWidth < 590.dp,
        )
        }
    }

    val indicatorToolbar: @Composable (Boolean) -> Unit = { immersive ->
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth < 590.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { indicatorsOpen = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 6.dp)) { Text("اندیکاتورها (${listOf(showFastAverage, showSlowAverage, showEma, showBollinger, showRsi, showVolume).count { it }})", style = MaterialTheme.typography.labelSmall) }
                FilledTonalButton(onClick = { setFullscreen(!immersive) }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text(if (immersive) "خروج ⛶" else "⛶ تمام‌صفحه", style = MaterialTheme.typography.labelSmall) }
            }
            if (indicatorsOpen) AlertDialog(onDismissRequest = { indicatorsOpen = false }, title = { Text("اندیکاتورها") },
                text = { Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    IndicatorToggle("SMA ${strategy.fast}", showFastAverage) { showFastAverage = it }
                    IndicatorToggle("SMA ${strategy.slow}", showSlowAverage) { showSlowAverage = it }
                    IndicatorToggle("EMA 20", showEma) { showEma = it }
                    IndicatorToggle("Bollinger 20", showBollinger) { showBollinger = it }
                    IndicatorToggle("RSI 14", showRsi) { showRsi = it }
                    IndicatorToggle("حجم معاملات", showVolume) { showVolume = it }
                } }, confirmButton = { TextButton(onClick = { indicatorsOpen = false }) { Text("انجام شد") } })
        } else Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(showFastAverage, onClick = { showFastAverage = !showFastAverage }, label = { Text("SMA ${strategy.fast}") })
            FilterChip(showSlowAverage, onClick = { showSlowAverage = !showSlowAverage }, label = { Text("SMA ${strategy.slow}") })
            FilterChip(showEma, onClick = { showEma = !showEma }, label = { Text("EMA 20") })
            FilterChip(showBollinger, onClick = { showBollinger = !showBollinger }, label = { Text("BB 20") })
            FilterChip(showRsi, onClick = { showRsi = !showRsi }, label = { Text("RSI") })
            FilterChip(showVolume, onClick = { showVolume = !showVolume }, label = { Text("حجم") })
            Text("${drawings.size} رسم", color = DIM, style = MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick = { setFullscreen(!immersive) }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                Text(if (immersive) "خروج از تمام‌صفحه" else "⛶ تمام‌صفحه")
            }
        }
        }
    }

    if (screen == Screen.RESEARCH) {
        ResearchWorkspace(researchWorkspace, pickCsv, exportCsv, nowMillis, onFullscreenChanged,
            loadResearchLocks, appendResearchLock, researchStorage, onExit = { screen = Screen.MARKETS })
    } else if (chartFullscreen) {
        MaterialTheme(colorScheme = darkColorScheme(primary = Palette.green, onPrimary = Palette.bg,
            background = Palette.bg, onBackground = Palette.text, surface = Palette.panel,
            onSurface = Palette.text, surfaceVariant = Palette.panelRaised, outline = Palette.border,
            secondary = Palette.blue, error = Palette.red)) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                BoxWithConstraints(Modifier.fillMaxSize().background(BG).onPreviewKeyEvent {
                    if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                        setFullscreen(false); true
                    } else false
                }) {
                    val fullChartHeight = (maxHeight - (if (maxWidth < 590.dp) 200.dp else 280.dp) - (if (showVolume) 72.dp else 0.dp) - (if (showRsi) 90.dp else 0.dp)).coerceAtLeast(180.dp)
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("$loadedSymbol  ·  ${chartCandles.size} کندل", color = TEXT,
                                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = { setFullscreen(false) }) { Text("✕ بازگشت") }
                        }
                        indicatorToolbar(true)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(selected = showQuickStats, onClick = { showQuickStats = !showQuickStats },
                                label = { Text("▦ آمار سریع") })
                            TextButton(onClick = { setFullscreen(false); screen = Screen.ANALYTICS }) { Text("گزارش کامل") }
                        }
                        if (showQuickStats && chartStats != null) {
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("بازده ${format(chartStats.changePercent)}٪", color = if (chartStats.changePercent >= 0) GREEN else RED)
                                Text("بیشترین ${format(chartStats.high)}", color = TEXT)
                                Text("کمترین ${format(chartStats.low)}", color = TEXT)
                                Text("نوسان ${format(chartStats.returnVolatilityPercent)}٪", color = Palette.blue)
                            }
                        }
                        chartWidget(true, fullChartHeight)
                        if (message.isNotBlank()) Text(message, color = Palette.dim,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    } else PatternForgeShell(screen = screen, busy = busy, message = message, navigate = { screen = it }) {
                when (screen) {
                    Screen.RESEARCH -> Unit // Dedicated workspace above the shell.
                    Screen.MARKETS -> {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("دیدبان بازار", color = TEXT, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
                                Text("داده، نمودار و آزمایش در یک محیط", color = DIM, style = MaterialTheme.typography.bodySmall)
                            }
                            FilledTonalButton(onClick = { screen = Screen.RESEARCH }) { Text("⌖ آزمایشگاه الگو") }
                        }
                        val chartPane: @Composable () -> Unit = {
                            Section("نمودار و اندیکاتورها") {
                                val last = chartCandles.lastOrNull()
                                val previous = chartCandles.getOrNull(chartCandles.lastIndex - 1)
                                val change = if (last != null && previous != null && previous.close > 0.0)
                                    (last.close / previous.close - 1.0) * 100.0 else 0.0
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(loadedSymbol, color = DIM, style = MaterialTheme.typography.labelMedium)
                                        Text(last?.close?.let { formatMarketPrice(it) } ?: "—", color = TEXT, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("${if (change >= 0) "+" else ""}${format(change)}٪", color = if (change >= 0) GREEN else RED, fontWeight = FontWeight.Bold)
                                        Text("${chartCandles.size} کندل", color = DIM, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                HorizontalDivider(color = BORDER)
                                indicatorToolbar(false)
                                chartWidget(false, 350.dp)
                            }
                        }
                        val dataPane: @Composable () -> Unit = {
                            Section("تاریخچه بازار") {
                                Text("منبع: $source", color = if (source.contains("ساختگی")) Color(0xFFFFCB72) else GREEN,
                                    style = MaterialTheme.typography.bodySmall)
                                Text("${chartCandles.size} از ${candles.size} کندل · ${chartCandles.firstOrNull()?.let { candleDateUtc(it.time) } ?: "—"} تا ${chartCandles.lastOrNull()?.let { candleDateUtc(it.time) } ?: "—"} UTC",
                                    color = DIM, style = MaterialTheme.typography.labelSmall)
                                chartQuality.warnings.forEach { Text(it, color = Color(0xFFFFCB72), style = MaterialTheme.typography.bodySmall) }
                                Text("فیلتر تاریخ نمایش و بک‌تست", color = TEXT, style = MaterialTheme.typography.labelMedium)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(7, 30, 90, 180, 365).forEach { days ->
                                        FilterChip(selected = false, onClick = {
                                            val end = candles.lastOrNull()?.time ?: return@FilterChip
                                            val from = end - days * 86_400_000L
                                            useDateRange(from, null)
                                            dateFromDraft = candleDateUtc(from).take(10)
                                            dateToDraft = ""
                                        }, label = { Text("$days روز") })
                                    }
                                    FilterChip(selected = activeFrom == null && activeTo == null,
                                        onClick = { useDateRange(null, null); dateFromDraft = ""; dateToDraft = "" },
                                        label = { Text("همه") })
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(dateFromDraft, { dateFromDraft = it.take(10) },
                                        label = { Text("از YYYY-MM-DD") }, singleLine = true,
                                        modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodySmall)
                                    OutlinedTextField(dateToDraft, { dateToDraft = it.take(10) },
                                        label = { Text("تا YYYY-MM-DD") }, singleLine = true,
                                        modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodySmall)
                                }
                                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                    val start = if (dateFromDraft.isBlank()) null else parseUtcBoundary(dateFromDraft.trim())
                                    val end = if (dateToDraft.isBlank()) null else parseUtcBoundary(dateToDraft.trim(), true)
                                    if ((!dateFromDraft.isBlank() && start == null) ||
                                        (!dateToDraft.isBlank() && end == null) || (start != null && end != null && start > end)) {
                                        message = "تاریخ نامعتبر است؛ فرمت YYYY-MM-DD و ترتیب شروع/پایان را بررسی کنید."
                                    } else if (candlesInDateRange(candles, start, end).isEmpty()) {
                                        message = "در این بازه کندلی وجود ندارد. یک تاریخ دیگر انتخاب کنید."
                                    } else {
                                        useDateRange(start, end)
                                        message = "بازهٔ تاریخی روی نمودار و بک‌تست اعمال شد."
                                    }
                                }) { Text("اعمال تاریخ به نمودار و بک‌تست") }
                                Text("نمادهای آماده (پوشش دانلود تابع سرویس‌دهنده است)", color = DIM, style = MaterialTheme.typography.labelSmall)
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MARKET_PRESETS.keys.forEach { group ->
                                        FilterChip(selected = marketGroup == group, onClick = { marketGroup = group }, label = { Text(group) })
                                    }
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MARKET_PRESETS[marketGroup].orEmpty().forEach { preset ->
                                        FilterChip(selected = symbol == preset, onClick = { symbol = preset }, label = { Text(preset) })
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(symbol, { symbol = it.uppercase() }, label = { Text("نماد") }, modifier = Modifier.weight(1.2f), singleLine = true)
                                    OutlinedTextField(interval, { interval = it }, label = { Text("بازه کندل") }, modifier = Modifier.weight(0.8f), singleLine = true)
                                }
                                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf("1m", "5m", "15m", "1h", "4h", "1d").forEach { duration ->
                                        FilterChip(interval == duration, onClick = { interval = duration }, label = { Text(duration) })
                                    }
                                }
                                Text("دوره دریافت", color = DIM, style = MaterialTheme.typography.labelMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    listOf(1, 3, 6, 12).forEach { months ->
                                        FilterChip(selected = periodMonths == months, onClick = { periodMonths = months },
                                            label = { Text("$months ماه") }, modifier = Modifier.weight(1f))
                                    }
                                }
                                Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                                    val requestedSymbol = symbol
                                    val requestedInterval = interval
                                    busy = true; message = ""; scope.launch {
                                        try {
                                            val end = nowMillis()
                                            val data = Network.binanceSpot(requestedSymbol, requestedInterval, end - periodMonths * 30L * 86_400_000L, end)
                                            require(data.size > 10) { "داده کافی برنگشت؛ فایل CSV یا ارائه‌دهنده دیگر را امتحان کنید" }
                                            updateData(data, "Binance Spot API · $requestedSymbol · $requestedInterval", requestedSymbol)
                                        } catch (e: Exception) { message = "دریافت داده ناموفق: ${e.message}" }
                                        finally { busy = false }
                                    }
                                }) { Text("دریافت داده رمزارز") }
                                OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
                                    pickCsv { raw -> scope.launch {
                                        try { updateData(withContext(Dispatchers.Default) { CsvMarketData.parse(raw) }, "فایل CSV واردشده", "CSV") }
                                        catch (e: Exception) { message = "خطا در فایل: ${e.message}" }
                                    } }
                                }) { Text("ورود فایل CSV") }
                                OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy && chartCandles.isNotEmpty(), onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val output = withContext(Dispatchers.Default) { CsvMarketData.encodeWithUtcDates(chartCandles) }
                                            exportCsv(output)
                                            message = "انتخاب محل ذخیرهٔ CSV با تاریخ UTC باز شد."
                                        } catch (e: Exception) { message = "آماده‌سازی خروجی ناموفق: ${e.message}" }
                                        finally { busy = false }
                                    }
                                }) { Text("خروجی CSV با تاریخ UTC از بازهٔ انتخابی") }
                                HorizontalDivider(color = BORDER)
                                OutlinedTextField(twelveKey, { twelveKey = it }, label = { Text("کلید Twelve Data") },
                                    singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                                OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                                    val requestedSymbol = symbol
                                    val requestedInterval = interval
                                    busy = true; scope.launch {
                                        try {
                                            val data = Network.twelveData(requestedSymbol, requestedInterval, twelveKey, nowMillis() - periodMonths * 30L * 86_400_000L)
                                            updateData(data, "Twelve Data · $requestedSymbol · $requestedInterval · پوشش به پلن شما وابسته است", requestedSymbol)
                                        } catch (e: Exception) { message = "خطای Twelve Data: ${e.message}" }
                                        finally { busy = false }
                                    }
                                }) { Text("دریافت سهام / فارکس") }
                                Text("پوشش زمانی و مجوز استفاده تابع شرایط ارائه‌دهنده است.", color = DIM, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        BoxWithConstraints(Modifier.fillMaxWidth()) {
                            if (maxWidth >= 780.dp) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                                    Box(Modifier.weight(1.7f)) { chartPane() }
                                    Box(Modifier.weight(1f)) { dataPane() }
                                }
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
                                    chartPane()
                                    FilledTonalButton(onClick = { showMobileData = !showMobileData }, modifier = Modifier.fillMaxWidth()) {
                                        Text(if (showMobileData) "▴ بستن تنظیمات بازار و تاریخ" else "▾ بازار، تاریخ و دریافت داده")
                                    }
                                    if (showMobileData) dataPane() else Text(source, color = DIM, style = MaterialTheme.typography.labelSmall)
                                    Button(onClick = { screen = Screen.STRATEGY }, modifier = Modifier.fillMaxWidth()) { Text("ساخت استراتژی / بک‌تست") }
                                }
                            }
                        }
                    }
                    Screen.REPLAY -> ReplayScreen(chartCandles, source, loadedSymbol, strategy, onExit = { screen = Screen.MARKETS }, exportCsv = exportCsv)
                    Screen.STRATEGY -> {
                        Section("قوانین ورود و خروج") {
                            Text("یکی از روش‌های قابل آزمایش را انتخاب کنید. قوانین پس از بسته‌شدن کندل بررسی می‌شوند.", color = DIM)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(selected = strategy.kind == StrategyKind.SMA_CROSS, onClick = { strategy = strategy.copy(kind = StrategyKind.SMA_CROSS) }, label = { Text("تقاطع SMA") })
                                FilterChip(selected = strategy.kind == StrategyKind.RSI_REVERSAL, onClick = { strategy = strategy.copy(kind = StrategyKind.RSI_REVERSAL) }, label = { Text("بازگشت RSI") })
                                FilterChip(selected = strategy.kind == StrategyKind.LEVEL_BREAKOUT, onClick = { strategy = strategy.copy(kind = StrategyKind.LEVEL_BREAKOUT) }, label = { Text("شکست سطح") })
                                FilterChip(selected = strategy.kind == StrategyKind.TREND_BREAKOUT, onClick = { strategy = strategy.copy(kind = StrategyKind.TREND_BREAKOUT) }, label = { Text("شکست روند") })
                                FilterChip(selected = strategy.kind == StrategyKind.ZONE_BREAKOUT, onClick = { strategy = strategy.copy(kind = StrategyKind.ZONE_BREAKOUT) }, label = { Text("شکست ناحیه") })
                            }
                            if (strategy.kind == StrategyKind.SMA_CROSS) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NumberField("SMA سریع", strategy.fast.toString(), Modifier.weight(1f)) { it.toIntOrNull()?.let { v -> strategy = strategy.copy(fast = v) } }
                                    NumberField("SMA کند", strategy.slow.toString(), Modifier.weight(1f)) { it.toIntOrNull()?.let { v -> strategy = strategy.copy(slow = v) } }
                                }
                                Text("خرید: عبور میانگین سریع از کند به بالا | خروج: عبور از بالا به پایین", color = DIM)
                            } else if (strategy.kind == StrategyKind.RSI_REVERSAL) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NumberField("دوره RSI", strategy.rsiPeriod.toString(), Modifier.weight(1f)) { it.toIntOrNull()?.let { v -> strategy = strategy.copy(rsiPeriod = v) } }
                                    NumberField("ورود RSI", strategy.rsiEntry.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(rsiEntry = v) } }
                                    NumberField("خروج RSI", strategy.rsiExit.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(rsiExit = v) } }
                                }
                            } else if (strategy.kind == StrategyKind.LEVEL_BREAKOUT) {
                                Text("این قانون را می‌توانید با رسم خط افقی روی نمودار و انتخاب «قانون شکست این سطح» بسازید.", color = DIM)
                                NumberField("سطح قیمت برای شکست", strategy.breakoutLevel.toString()) {
                                    it.toDoubleOrNull()?.let { price -> strategy = strategy.copy(breakoutLevel = price) }
                                }
                                Text("آغاز اعتبار قانون: ${strategy.breakoutAvailableAfter.takeIf { it > 0 }?.let(::candleDateUtc) ?: "کل بازه (قانون دستی)"} UTC",
                                    color = DIM, style = MaterialTheme.typography.bodySmall)
                                Text("ورود: عبور قیمت پایانی از پایین به بالای سطح؛ خروج: عبور از بالا به پایین. ورود و خروج روی باز شدن کندل بعدی انجام می‌شود.", color = DIM)
                            } else if (strategy.kind == StrategyKind.TREND_BREAKOUT) {
                                Text("قانون از خط روند دو نقطه‌ای روی نمودار ساخته می‌شود.", color = DIM)
                                Text("نقطه اول: ${strategy.trendStartTime.takeIf { it > 0 }?.let(::candleDateUtc) ?: "—"} UTC · ${format(strategy.trendStartPrice)}",
                                    color = TEXT)
                                Text("نقطه دوم: ${strategy.trendEndTime.takeIf { it > 0 }?.let(::candleDateUtc) ?: "—"} UTC · ${format(strategy.trendEndPrice)}",
                                    color = TEXT)
                                Text("سیگنال‌ها پس از ثبت هر دو نقطه، بر اساس عبور قیمت پایانی از خطِ امتداد‌یافته تعیین می‌شوند؛ اجرای معامله روی باز شدن کندل بعدی است.", color = DIM)
                                TextButton(onClick = { screen = Screen.MARKETS }) { Text("رفتن به ابزار خط روند") }
                            } else if (strategy.kind == StrategyKind.ZONE_BREAKOUT) {
                                Text("قانون از ناحیهٔ رسم‌شده روی نمودار ساخته می‌شود.", color = DIM)
                                Text("پایین ناحیه: ${format(strategy.zoneLow)} · بالای ناحیه: ${format(strategy.zoneHigh)}", color = TEXT)
                                Text("آغاز اعتبار: ${strategy.zoneAvailableAfter.takeIf { it > 0 }?.let(::candleDateUtc) ?: "کل بازه"} UTC",
                                    color = DIM, style = MaterialTheme.typography.bodySmall)
                                Text("ورود: بسته‌شدن قیمت بالای سقف ناحیه؛ خروج: بسته‌شدن زیر کف ناحیه. سفارش‌ها روی کندل بعدی‌اند.", color = DIM)
                                TextButton(onClick = { screen = Screen.MARKETS }) { Text("رفتن به ابزار ناحیه") }
                            }
                        }
                        Section("مدیریت سرمایه و شبیه‌سازی") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("سرمایه فرضی", strategy.startingCapital.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(startingCapital = v) } }
                                NumberField("تخصیص ٪", strategy.allocationPercent.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(allocationPercent = v) } }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("حد ضرر ٪", strategy.stopLossPercent.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(stopLossPercent = v) } }
                                NumberField("حد سود ٪", strategy.takeProfitPercent.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(takeProfitPercent = v) } }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                NumberField("کارمزد (bps)", strategy.feeBps.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(feeBps = v) } }
                                NumberField("لغزش (bps)", strategy.slippageBps.toString(), Modifier.weight(1f)) { it.toDoubleOrNull()?.let { v -> strategy = strategy.copy(slippageBps = v) } }
                            }
                            Text("نسخه نخست: فقط معاملات خرید اسپات، بدون اهرم. اگر حد ضرر و سود در یک کندل فعال شوند، فرض محافظه‌کارانه اعمال می‌شود.", color = DIM)
                            Text("بازهٔ فعال برای بک‌تست: ${chartCandles.size} کندل (${chartCandles.firstOrNull()?.let { candleDateUtc(it.time) } ?: "—"} تا ${chartCandles.lastOrNull()?.let { candleDateUtc(it.time) } ?: "—"} UTC)",
                                color = DIM, style = MaterialTheme.typography.bodySmall)
                            strategy.validate()?.let { Text("⚠ $it", color = RED, style = MaterialTheme.typography.bodySmall) }
                            Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && chartCandles.size >= 5 && strategy.validate() == null, onClick = {
                                busy = true; message = ""; scope.launch {
                                    try {
                                        result = withContext(Dispatchers.Default) { BacktestEngine.run(chartCandles, strategy) }
                                        screen = Screen.RESULTS
                                    } catch (e: Exception) { message = "اجرای بک‌تست ممکن نبود: ${e.message}" }
                                    finally { busy = false }
                                }
                            }) { Text("اجرای بک‌تست") }
                        }
                    }
                    Screen.RESULTS -> {
                        val run = result
                        if (run == null) Section("نتایج") { Text("ابتدا در بخش ساخت استراتژی، یک بک‌تست اجرا کنید.", color = DIM) }
                        else {
                            val tradeStats = remember(run) { BacktestAnalytics.summarize(run.trades) }
                            Section("گزارش بک‌تست") {
                                Text("منبع: $source", color = DIM)
                                Text("دادهٔ استفاده‌شده: ${run.equity.size} کندل · ${run.equity.firstOrNull()?.let { candleDateUtc(it.time) } ?: "—"} تا ${run.equity.lastOrNull()?.let { candleDateUtc(it.time) } ?: "—"} UTC", color = DIM,
                                    style = MaterialTheme.typography.bodySmall)
                                if (source.contains("ساختگی")) Text("این نتیجه فقط از داده ساختگی است و ارزش پیش‌بینی مالی ندارد.", color = Color(0xFFFFC877))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("بازده خالص", "${format(run.totalReturnPercent)}٪", if (run.totalReturnPercent >= 0) GREEN else RED, Modifier.weight(1f))
                                    Metric("معاملات بسته", "${run.trades.size}", TEXT, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("درصد برد", "${format(run.winRatePercent)}٪", TEXT, Modifier.weight(1f))
                                    Metric("بیشترین افت", "${format(run.maximumDrawdownPercent)}٪", RED, Modifier.weight(1f))
                                }
                                Text("ارزش نهایی فرضی: ${format(run.finalEquity)}", color = TEXT)
                                if (run.openPositionUnits > 0) Text("یک موقعیت باز در پایان داده‌ها وجود دارد؛ سود/زیان آن هنوز محقق نشده است.", color = DIM)
                            }
                            Section("آمار جزئیات معاملات") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("سود ناخالص", format(tradeStats.grossProfit), GREEN, Modifier.weight(1f))
                                    Metric("زیان ناخالص", format(tradeStats.grossLoss), RED, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("ضریب سود", tradeStats.profitFactor?.let(::format) ?: "—", TEXT, Modifier.weight(1f))
                                    Metric("امید ریاضی هر معامله", format(tradeStats.averageTradePnl), TEXT, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("میانگین بازده معامله", "${format(tradeStats.averageTradeReturnPercent)}٪", Palette.blue, Modifier.weight(1f))
                                    Metric("میانگین مدت بازبودن", "${format(tradeStats.averageDurationHours)} ساعت", TEXT, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Metric("بهترین معامله", format(tradeStats.bestTradePnl), GREEN, Modifier.weight(1f))
                                    Metric("بدترین معامله", format(tradeStats.worstTradePnl), RED, Modifier.weight(1f))
                                }
                                Text("برد ${tradeStats.winners} · باخت ${tradeStats.losers} · بدون سود/زیان ${tradeStats.breakEven} · بیشترین برد پیاپی ${tradeStats.maximumWinStreak} · باخت پیاپی ${tradeStats.maximumLossStreak}",
                                    color = DIM, style = MaterialTheme.typography.bodySmall)
                                Text("ضریب سود زمانی که معاملهٔ زیان‌ده وجود ندارد تعریف نشده است؛ عملکرد گذشته تضمین آینده نیست.",
                                    color = DIM, style = MaterialTheme.typography.labelSmall)
                            }
                            Section("منحنی ارزش دارایی") { EquityChart(run.equity) }
                            Section("آخرین معاملات") {
                                if (run.trades.isEmpty()) Text("در این دوره معامله بسته‌ای رخ نداد.", color = DIM)
                                run.trades.takeLast(20).reversed().forEachIndexed { i, trade ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Column(Modifier.weight(1f)) {
                                            Text("#${run.trades.size - i} · ${trade.reason}", color = DIM, style = MaterialTheme.typography.bodySmall)
                                            Text("${candleDateUtc(trade.entryTime)} → ${candleDateUtc(trade.exitTime)} UTC",
                                                color = DIM, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text(format(trade.netPnl), color = if (trade.netPnl >= 0) GREEN else RED)
                                    }
                                    HorizontalDivider(color = BORDER)
                                }
                            }
                        }
                    }
                    Screen.ANALYTICS -> MarketStatisticsScreen(chartCandles, source, chartQuality, chartStats)
                    Screen.AI -> {
                        Section("دستیار استراتژی فارسی") {
                            Text("دستیار فقط توضیح و پیشنهاد می‌دهد؛ هیچ معامله واقعی و هیچ تغییر خودکاری در استراتژی انجام نمی‌شود.", color = DIM)
                            SecretField("کلید OpenRouter", routerKey) { routerKey = it }
                            SecretField("کلید Groq", groqKey) { groqKey = it }
                            SecretField("کلید NVIDIA", nvidiaKey) { nvidiaKey = it }
                            OutlinedTextField(rsiModel, { rsiModel = it }, label = { Text("مدل Groq") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                            OutlinedTextField(aiPrompt, { aiPrompt = it }, label = { Text("استراتژی خود را فارسی بنویسید") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                            Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
                                busy = true; aiResponse = ""; scope.launch {
                                    try {
                                        // Pass only non-secret strategy settings and aggregated results.
                                        // This grounds advice without uploading the full user's candle history.
                                        val context = buildString {
                                            appendLine("User question: $aiPrompt")
                                            appendLine("Data source: $source; researched candle count: ${chartCandles.size}; date range UTC: ${chartCandles.firstOrNull()?.let { candleDateUtc(it.time) }} to ${chartCandles.lastOrNull()?.let { candleDateUtc(it.time) }}")
                                            appendLine("Strategy: ${strategy.kind}; fast SMA: ${strategy.fast}; slow SMA: ${strategy.slow}; RSI period: ${strategy.rsiPeriod}; RSI entry: ${strategy.rsiEntry}; RSI exit: ${strategy.rsiExit}")
                                            appendLine("Drawn price rules: horizontal ${strategy.breakoutLevel}; trend timestamps ${strategy.trendStartTime}/${strategy.trendEndTime}, prices ${strategy.trendStartPrice}/${strategy.trendEndPrice}; price zone ${strategy.zoneLow} to ${strategy.zoneHigh}")
                                            appendLine("Allocation percent: ${strategy.allocationPercent}; stop percent: ${strategy.stopLossPercent}; target percent: ${strategy.takeProfitPercent}; fee bps: ${strategy.feeBps}; slippage bps: ${strategy.slippageBps}")
                                            result?.let { appendLine("Backtest: total return percent: ${it.totalReturnPercent}; win rate percent: ${it.winRatePercent}; max drawdown percent: ${it.maximumDrawdownPercent}; trades: ${it.trades.size}") }
                                            appendLine("Never treat synthetic data as real or give guaranteed-return claims.")
                                        }.take(3900)
                                        aiResponse = Network.aiExplain(context, listOf(
                                            AiProvider(AiKind.GROQ, groqKey, rsiModel),
                                            AiProvider(AiKind.OPENROUTER, routerKey, "openrouter/free"),
                                            AiProvider(AiKind.NVIDIA, nvidiaKey, "meta/llama-3.1-8b-instruct"),
                                        ))
                                    } catch (e: Exception) { aiResponse = "درخواست ناموفق بود: ${e.message}" }
                                    finally { busy = false }
                                }
                            }) { Text("تحلیل و توضیح با AI") }
                            if (aiResponse.isNotBlank()) Text(aiResponse, color = TEXT)
                            Text("کلیدها فقط در حافظه همین نشست نگهداری می‌شوند و داخل گزارش/فایل ذخیره نمی‌شوند.", color = DIM, style = MaterialTheme.typography.bodySmall)
                            Text("سؤال، پارامترهای استراتژی و خلاصه نتایج برای سرویس AI انتخاب‌شده ارسال می‌شود؛ تاریخچه کامل کندل‌ها ارسال نمی‌شود.", color = DIM, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Screen.NETWORK -> {
                        Section("اتصال بازار و هوش مصنوعی") {
                            Text("این تنظیمات روی دریافت تاریخچه بازار و تمام درخواست‌های AI اعمال می‌شود.", color = DIM)
                            Text("نوع اتصال", color = DIM, style = MaterialTheme.typography.labelMedium)
                            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                                ProxyMode.entries.forEach { mode ->
                                    FilterChip(selected = networkDraft.proxyMode == mode,
                                        onClick = { networkDraft = networkDraft.copy(proxyMode = mode) },
                                        label = { Text(mode.label) })
                                }
                            }
                            if (networkDraft.proxyMode == ProxyMode.HTTP || networkDraft.proxyMode == ProxyMode.SOCKS5) {
                                OutlinedTextField(networkDraft.host,
                                    { networkDraft = networkDraft.copy(host = it.trim()) },
                                    label = { Text("میزبان پروکسی / IP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    NumberField("پورت", networkDraft.port.toString(), Modifier.weight(1f)) {
                                        it.toIntOrNull()?.let { n -> networkDraft = networkDraft.copy(port = n) }
                                    }
                                    NumberField("مهلت (ثانیه)", networkDraft.timeoutSeconds.toString(), Modifier.weight(1f)) {
                                        it.toIntOrNull()?.let { n -> networkDraft = networkDraft.copy(timeoutSeconds = n) }
                                    }
                                }
                                Text("مثال v2rayN: SOCKS5 / 127.0.0.1 / 10808. در اندروید 127.0.0.1 به خود گوشی اشاره دارد، نه رایانه.",
                                    color = DIM, style = MaterialTheme.typography.bodySmall)
                            } else {
                                NumberField("مهلت درخواست (ثانیه)", networkDraft.timeoutSeconds.toString()) {
                                    it.toIntOrNull()?.let { n -> networkDraft = networkDraft.copy(timeoutSeconds = n) }
                                }
                            }
                            networkDraft.validate()?.let { Text(it, color = RED, style = MaterialTheme.typography.bodySmall) }
                            Button(modifier = Modifier.fillMaxWidth(), enabled = !busy && networkDraft.validate() == null, onClick = {
                                busy = true; connectionResult = ""
                                scope.launch {
                                    try {
                                        Network.configure(networkDraft)
                                        networkSettings = networkDraft
                                        withContext(Dispatchers.IO) { saveNetwork(NetworkSettingsCodec.encode(networkDraft)) }
                                        connectionResult = "تنظیمات اتصال ذخیره و اعمال شد."
                                    } catch (e: Exception) { connectionResult = "خطا: ${e.message}" }
                                    finally { busy = false }
                                }
                            }) { Text("ذخیره و اعمال تنظیمات") }
                            OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !busy, onClick = {
                                busy = true; connectionResult = "در حال بررسی اتصال..."
                                scope.launch {
                                    try { connectionResult = "اتصال برقرار شد: ${Network.testConnection()} میلی‌ثانیه" }
                                    catch (e: Exception) { connectionResult = "اتصال برقرار نشد: ${e.message}" }
                                    finally { busy = false }
                                }
                            }) { Text("آزمایش اتصال به API") }
                            if (connectionResult.isNotBlank()) Text(connectionResult, color = if (connectionResult.startsWith("اتصال برقرار شد") || connectionResult.startsWith("تنظیمات")) GREEN else DIM)
                            Text("پروکسی فاقد نام کاربری/رمز پشتیبانی می‌شود؛ تنظیمات کلیدهای AI در این صفحه ذخیره نمی‌شوند.",
                                color = DIM, style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = { screen = Screen.ABOUT }) { Text("راهنما و دربارهٔ برنامه") }
                        }
                    }
                    Screen.ABOUT -> {
                        Section("درباره PatternForge") {
                            Text("این برنامه برای پژوهش و آموزش بک‌تست طراحی شده است؛ پیشنهاد خرید یا فروش دارایی نیست.")
                            Text("فرمت CSV: timestamp,open,high,low,close,volume", color = GREEN)
                            Text("ستون زمان می‌تواند یونیکس (ثانیه/میلی‌ثانیه) یا ISO-8601 UTC باشد.", color = DIM)
                            Text("بازارهای فارکس، فلزات و سهام در این نسخه با فایل CSV یا دسترسی Twelve Data قابل آزمایش هستند. مدل محاسباتی فعلی اسپاتِ خرید است و هنوز مدل واقعی اهرم، سواپ، وجه تضمین، قرارداد آتی یا اختیار معامله را اجرا نمی‌کند.", color = DIM)
                            Text("اطلاعات قیمت از سرویس‌دهندگان متعلق به آن‌هاست؛ قوانین دسترسی و بازنشر را رعایت کنید.", color = DIM)
                            Text("نسخه ۰.۸ · آزمایشگاه الگو، مدیریت ریسک و دفتر معاملات · Kotlin Multiplatform")
                            TextButton(onClick = { screen = Screen.NETWORK }) { Text("بازگشت به تنظیمات") }
                        }
                    }
                }
    }
}

@Composable private fun StatusPill(label: String, tint: Color) {
    Surface(color = tint.copy(alpha = 0.10f), shape = RoundedCornerShape(50.dp)) {
        Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = tint, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(PANEL, RoundedCornerShape(18.dp))
        .border(1.dp, BORDER.copy(alpha = 0.8f), RoundedCornerShape(18.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = TEXT)
        content()
    }
}

@Composable private fun NumberField(label: String, value: String, modifier: Modifier = Modifier, onValue: (String) -> Unit) {
    var draft by remember(label) { mutableStateOf(value) }
    LaunchedEffect(value) { if (value != draft && value.toDoubleOrNull() != draft.toDoubleOrNull()) draft = value }
    OutlinedTextField(draft, { draft = it; onValue(it) }, modifier = modifier, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), textStyle = MaterialTheme.typography.bodyMedium)
}

@Composable private fun SecretField(label: String, value: String, onValue: (String) -> Unit) {
    OutlinedTextField(value, onValue, modifier = Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
}

@Composable private fun Metric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(Palette.panelRaised, RoundedCornerShape(14.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(label, color = DIM, style = MaterialTheme.typography.labelMedium)
        Text(value, color = color, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    }
}

private fun format(value: Double): String = if (!value.isFinite()) "—" else {
    val rounded = kotlin.math.round(value * 100.0) / 100.0
    rounded.toString()
}

@Composable internal fun EquityChart(points: List<EquityPoint>) {
    if (points.size < 2) return
    val rendered = remember(points) { ChartSampling.equity(points) }
    val minValue = rendered.minOf { it.equity }
    val maxValue = rendered.maxOf { it.equity }
    val range = max(0.01, maxValue - minValue)
    Canvas(Modifier.fillMaxWidth().height(160.dp).background(BG, RoundedCornerShape(12.dp))) {
        val path = Path()
        rendered.forEachIndexed { i, p ->
            val x = i.toFloat() / max(1, rendered.lastIndex) * size.width
            val y = ((maxValue - p.equity) / range).toFloat() * (size.height - 20f) + 10f
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, GREEN, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
    }
}

@Composable private fun IndicatorToggle(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f)); Switch(checked, change)
    }
}
