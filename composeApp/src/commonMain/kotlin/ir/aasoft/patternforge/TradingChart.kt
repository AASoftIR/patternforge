package ir.aasoft.patternforge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private val chartGreen = Palette.green
private val chartRed = Palette.red
private val chartBlue = Palette.blue
private val chartGold = Color(0xFFFFC579)
private val fibonacciRatios = floatArrayOf(0f, 0.236f, 0.382f, 0.5f, 0.618f, 0.786f, 1f)
private val lastPriceDash = PathEffect.dashPathEffect(floatArrayOf(7f, 6f))

private data class ChartGeometry(
    val candles: List<Candle>, val viewport: ChartViewport, val width: Float, val height: Float,
) {
    val bounded = viewport.normalized(candles.size)
    val first = bounded.start(candles.size)
    val last = bounded.endExclusive
    val barWidth = width / max(1, last - first)
    private val extrema = visiblePriceExtrema(candles, first, last)
    private val low = extrema.first
    private val high = extrema.second
    private val paddingPrice = max(high * 0.000001, (high - low) * 0.075)
    val minimum = max(low * 0.000001, low - paddingPrice)
    val maximum = high + paddingPrice
    val spread = max(high * 0.000001, maximum - minimum)
    private val top = 16f
    private val drawableHeight = max(1f, height - 32f)

    fun y(price: Double) = top + ((maximum - price) / spread).toFloat() * drawableHeight
    fun x(time: Long) = (candleIndexAtOrNearest(candles, time) - first + 0.5f) * barWidth
    fun index(x: Float) = viewportIndexAtX(bounded,candles.size,x,width)
    fun anchor(point: Offset): ChartAnchor {
        val i = index(point.x)
        val price = (maximum - ((point.y - top) / drawableHeight).coerceIn(0f, 1f) * spread)
        return ChartAnchor(candles[i].time, max(minimum, price))
    }

    fun at(anchor: ChartAnchor) = Offset(x(anchor.time), y(anchor.price))
}

private enum class Grab { A, B, BODY }
private data class Hit(val drawing: ChartDrawing, val grab: Grab)

private fun distanceSegment(point: Offset, a: Offset, b: Offset): Float {
    val vx = b.x - a.x
    val vy = b.y - a.y
    val denominator = vx * vx + vy * vy
    if (denominator <= 0.00001f) return hypot(point.x - a.x, point.y - a.y)
    val fraction = (((point.x - a.x) * vx + (point.y - a.y) * vy) / denominator).coerceIn(0f, 1f)
    return hypot(point.x - a.x - fraction * vx, point.y - a.y - fraction * vy)
}

private fun extendedPoint(a: Offset, b: Offset, width: Float, rightOnly: Boolean): Offset {
    if (abs(b.x - a.x) < 1f) return b
    val endX = if (rightOnly || b.x >= a.x) width else 0f
    val endY = (a.y + (endX - a.x) * (b.y - a.y) / (b.x - a.x))
        .coerceIn(-100_000f, 100_000f)
    return Offset(endX, endY)
}

private fun hitDrawing(point: Offset, drawings: List<ChartDrawing>, chart: ChartGeometry, radius: Float): Hit? {
    drawings.asReversed().forEach { d ->
        if (!d.visible || d.locked) return@forEach
        val a = chart.at(d.first)
        val b = chart.at(d.second)
        if (hypot(point.x - a.x, point.y - a.y) < radius) return Hit(d, Grab.A)
        if (d.tool != DrawingTool.HORIZONTAL && d.tool != DrawingTool.VERTICAL &&
            hypot(point.x - b.x, point.y - b.y) < radius) return Hit(d, Grab.B)
        val distance = when (d.tool) {
            DrawingTool.HORIZONTAL -> abs(point.y - a.y)
            DrawingTool.VERTICAL -> abs(point.x - a.x)
            DrawingTool.TREND -> min(distanceSegment(point, a, b),
                distanceSegment(point, if (a.x >= b.x) a else b,
                    extendedPoint(a, b, chart.width, rightOnly = true)))
            DrawingTool.RAY -> min(distanceSegment(point, a, b),
                distanceSegment(point, b, extendedPoint(a, b, chart.width, rightOnly = false)))
            DrawingTool.ARROW, DrawingTool.CHANNEL, DrawingTool.MEASURE,
            DrawingTool.PRICE_RANGE -> distanceSegment(point, a, b)
            DrawingTool.ZONE, DrawingTool.FIBONACCI, DrawingTool.RISK_REWARD -> {
                val left = min(a.x, b.x)
                val right = max(a.x, b.x)
                val top = min(a.y, b.y)
                val bottom = max(a.y, b.y)
                if (point.x in left..right && point.y in top..bottom) 0f else minOf(
                    distanceSegment(point, Offset(left, top), Offset(right, top)),
                    distanceSegment(point, Offset(left, bottom), Offset(right, bottom)),
                    distanceSegment(point, Offset(left, top), Offset(left, bottom)),
                    distanceSegment(point, Offset(right, top), Offset(right, bottom)),
                )
            }
            else -> Float.MAX_VALUE
        }
        if (distance < radius * 0.6f) return Hit(d, Grab.BODY)
    }
    return null
}

private fun movedDrawing(original: ChartDrawing, grab: Grab, origin: ChartAnchor,
                         current: ChartAnchor, values: List<Candle>): ChartDrawing {
    if (grab == Grab.A) return original.copy(first = current,
        second = if (original.tool == DrawingTool.HORIZONTAL || original.tool == DrawingTool.VERTICAL) current else original.second)
    if (grab == Grab.B) return original.copy(second = current)
    val firstIndex = candleIndexAtOrNearest(values, original.first.time)
    val secondIndex = candleIndexAtOrNearest(values, original.second.time)
    val indexDelta = constrainedDrawingShift(firstIndex, secondIndex, candleIndexAtOrNearest(values, current.time) - candleIndexAtOrNearest(values, origin.time), values.size)
    val priceDelta = (current.price - origin.price).coerceAtLeast(-min(original.first.price, original.second.price)*.999999)
    fun shift(point: ChartAnchor, index: Int) = ChartAnchor(
        values[(index + indexDelta).coerceIn(0, values.lastIndex)].time,
        max(point.price * 0.000001, point.price + priceDelta),
    )
    return original.copy(first = shift(original.first, firstIndex), second = shift(original.second, secondIndex))
}

/** Lightweight Canvas: candles, indicators and all drawings share one rendering layer. */
internal class ChartUiState {
    val tool = mutableStateOf(DrawingTool.PAN)
    val style = mutableStateOf(ChartStyle.CANDLES)
    val snapMode = mutableStateOf(SnapMode.OFF)
    val stayDrawing = mutableStateOf(false)
    val lockAll = mutableStateOf(false)
    val hideDrawings = mutableStateOf(false)
    val showObjects = mutableStateOf(false)
    val viewport = mutableStateOf(ChartViewport(80, Int.MAX_VALUE))
    val crosshair = mutableStateOf<ChartAnchor?>(null)
    val selectedId = mutableStateOf<Long?>(null)
    val undo = mutableStateOf<List<List<ChartDrawing>>>(emptyList())
    val redo = mutableStateOf<List<List<ChartDrawing>>>(emptyList())
    var undoCandles: List<Candle>? = null
    var boundCandles: List<Candle>? = null
    var restoreViewport = false
}

/** Shares chart preferences across normal and fullscreen presentations. */
@Composable
internal fun TradingChart(
    candles: List<Candle>, fast: Int, slow: Int, showFast: Boolean, showSlow: Boolean,
    drawings: List<ChartDrawing>, onDrawingsChanged: (List<ChartDrawing>) -> Unit,
    onCreateRule: (ChartDrawing) -> Unit,
    onConfigureRisk: (Double) -> Unit,
    showVolume: Boolean = false,
    showRsi: Boolean = false,
    showEma: Boolean = false,
    showBollinger: Boolean = false,
    fullscreen: Boolean = false,
    chartHeight: Dp = 350.dp,
    onCreateTrendRule: (ChartDrawing) -> Unit = {},
    onCreateZoneRule: (ChartDrawing) -> Unit = {},
    onSetRangeStart: (Long) -> Unit = {},
    onSetRangeEnd: (Long) -> Unit = {},
    uiState: ChartUiState,
    researchActions: Boolean = true,
    forceCompact: Boolean = false,
    followLatest: Boolean = false,
    replayFills: List<ReplayFill> = emptyList(),
    researchMarkMode: Boolean = false,
    onResearchCandle: ((Long) -> Unit)? = null,
    onResearchRange: ((Long, Long) -> Unit)? = null,
    researchMarks: Map<Long, Color> = emptyMap(),
    researchHighlights: Map<Long, Color> = emptyMap(),
    researchRangeMode: Boolean = researchMarkMode,
    researchLevels: List<Pair<Double,Color>> = emptyList(),
    onToolChosen: () -> Unit = {},
    onQuickSample: ((Long)->Unit)? = null,
    onSampleDrawing: ((Long,Long)->Unit)? = null,
    onStartSample: (() -> Unit)? = null,
    minimalChrome:Boolean = false,
    modifier:Modifier = Modifier,
    stretchCanvas:Boolean = false,
) {
    if (candles.isEmpty()) {
        Text("در بازه زمانی انتخاب‌شده کندلی موجود نیست.", color = Palette.dim)
        return
    }
    var tool by uiState.tool
    var style by uiState.style
    var styleMenuOpen by remember { mutableStateOf(false) }
    var toolsOpen by remember { mutableStateOf(false) }
    var optionsOpen by remember { mutableStateOf(false) }
    var snapMode by uiState.snapMode
    var stayDrawing by uiState.stayDrawing
    var lockAll by uiState.lockAll
    var hideDrawings by uiState.hideDrawings
    var showObjects by uiState.showObjects
    var viewport by uiState.viewport
    LaunchedEffect(candles) {
        if (uiState.boundCandles !== candles) {
            uiState.boundCandles = candles
            viewport = if (uiState.restoreViewport) viewport.normalized(candles.size) else if (followLatest) viewport.normalized(candles.size).copy(endExclusive = candles.size) else ChartViewport(80, candles.size)
            uiState.restoreViewport = false
        }
    }
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var selectedId by uiState.selectedId
    var preview by remember { mutableStateOf<ChartDrawing?>(null) }
    var pending by remember { mutableStateOf<ChartAnchor?>(null) }
    var crosshair by uiState.crosshair
    var origin by remember { mutableStateOf<ChartAnchor?>(null) }
    var researchSpan by remember { mutableStateOf<Pair<Long,Long>?>(null) }
    var grabbed by remember { mutableStateOf<Hit?>(null) }
    var panRemainder by remember { mutableFloatStateOf(0f) }
    val zoomAccumulator = remember(candles, tool) { ZoomAccumulator() }
    var undo by uiState.undo
    var redo by uiState.redo
    val focusRequester = remember { FocusRequester() }
    val axisWidth = if (forceCompact) 68.dp else 76.dp
    val axisWidthPx = with(LocalDensity.current) { axisWidth.toPx() }
    val geometry = remember(candles, viewport, chartSize, axisWidthPx) {
        ChartGeometry(candles, viewport, (chartSize.width - axisWidthPx).coerceAtLeast(1f), chartSize.height.toFloat())
    }
    val radius = with(LocalDensity.current) { 18.dp.toPx() }
    val researchPick = rememberUpdatedState(onResearchCandle)
    val researchRange = rememberUpdatedState(onResearchRange)
    val updatedGeometry = rememberUpdatedState(geometry)
    val updatedDrawings = rememberUpdatedState(drawings)
    val updatedViewport = rememberUpdatedState(viewport)
    val updatedHideDrawings = rememberUpdatedState(hideDrawings)
    LaunchedEffect(viewport,candles) {
        val at=crosshair
        val v=viewport.normalized(candles.size)
        if(at!=null && (at.time<candles[v.endExclusive-v.bars].time || at.time>candles[v.endExclusive-1].time))crosshair=null
    }
    val visibleFills = remember(candles, replayFills) {
        if (replayFills.isEmpty()) emptyList() else replayFills.takeLastWhile { it.time >= candles.first().time }.filter { it.time <= candles.last().time }
    }
    LaunchedEffect(researchMarkMode, researchRangeMode, candles) { researchSpan = null }
    LaunchedEffect(candles) {
        if (!followLatest && uiState.undoCandles !== candles) { selectedId = null; preview = null; pending = null; crosshair = null; grabbed = null; origin = null; undo = emptyList(); redo = emptyList();uiState.undoCandles=candles }
    }

    fun commit(next: List<ChartDrawing>) {
        if (next == drawings) return
        undo = (undo + listOf(drawings)).takeLast(20)
        redo = emptyList()
        onDrawingsChanged(next.take(DrawingCodec.MAX_DRAWINGS))
    }
    val updatedCommit = rememberUpdatedState<(List<ChartDrawing>) -> Unit>({ commit(it) })
    fun undoDrawing() {
        val previous = undo.lastOrNull() ?: return
        redo = (redo + listOf(drawings)).takeLast(20)
        undo = undo.dropLast(1)
        onDrawingsChanged(previous)
    }
    fun redoDrawing() {
        val next = redo.lastOrNull() ?: return
        undo = (undo + listOf(drawings)).takeLast(20)
        redo = redo.dropLast(1)
        onDrawingsChanged(next)
    }
    fun finishDrawing() {
        if (!stayDrawing && tool !in listOf(DrawingTool.PAN, DrawingTool.SELECT, DrawingTool.CROSSHAIR))
            tool = DrawingTool.SELECT
    }

    // Full-history SMA is calculated once per dataset/period, off the Android UI thread.
    val pendingAverages by produceState<ChartSmaSnapshot?>(null, candles, fast, slow, showFast, showSlow, showEma, showBollinger, showRsi) {
        // An old produceState result survives recomposition until its new job runs.
        // Never expose it to the canvas for a changed symbol/history/period.
        value = null
        if (!showFast && !showSlow && !showEma && !showBollinger && !showRsi) return@produceState
        value = withContext(Dispatchers.Default) {
            val fastValues = Indicators.smaSeries(candles, fast)
            val slowValues = if (fast == slow) fastValues else Indicators.smaSeries(candles, slow)
            val bands = if (showBollinger) Indicators.bollingerBands(candles) else (DoubleArray(0) to DoubleArray(0))
            ChartSmaSnapshot(candles, fast, slow, fastValues, slowValues,
                if (showEma) Indicators.emaSeries(candles, 20) else DoubleArray(0), bands.first, bands.second,
                if (showRsi) Indicators.rsiSeries(candles, 14) else DoubleArray(0))
        }
    }
    val movingAverages = pendingAverages?.takeIf { it.belongsTo(candles, fast, slow) }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
      BoxWithConstraints(modifier.fillMaxWidth()) {
        val compact = forceCompact || maxWidth < 590.dp
        Column(modifier=if(stretchCanvas)Modifier.fillMaxHeight() else Modifier,verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 9.dp)) {
            if (compact) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf(DrawingTool.PAN, DrawingTool.SELECT, DrawingTool.CROSSHAIR).forEach { item ->
                        FilledTonalButton(onClick = { onToolChosen(); tool = item; preview = null; pending = null },
                            modifier = Modifier.size(48.dp), contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(containerColor = if (tool == item) Palette.green.copy(alpha = 0.22f) else Palette.panelRaised)) { Text(item.glyph, color = if (tool == item) Palette.green else Palette.text) }
                    }
                    OutlinedButton(onClick = { toolsOpen = true }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(if (tool in listOf(DrawingTool.PAN, DrawingTool.SELECT, DrawingTool.CROSSHAIR)) "ابزارها ▾" else "${tool.glyph} ${tool.label}", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                    }
                    Box {
                        TextButton(onClick = { optionsOpen = true }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("⋯") }
                        DropdownMenu(expanded = optionsOpen, onDismissRequest = { optionsOpen = false }) {
                            DropdownMenuItem(text = { Text("نوع نمودار: ${style.label}") }, onClick = { optionsOpen = false; styleMenuOpen = true })
                            DropdownMenuItem(text = { Text("آهنربا: ${snapMode.label}") }, onClick = { snapMode = if (snapMode == SnapMode.OFF) SnapMode.OHLC else SnapMode.OFF; optionsOpen = false })
                            DropdownMenuItem(text = { Text(if (stayDrawing) "✓ رسم پیاپی" else "رسم پیاپی") }, onClick = { stayDrawing = !stayDrawing; optionsOpen = false })
                            DropdownMenuItem(text = { Text(if (lockAll) "بازکردن قفل همه" else "قفل همه") }, onClick = { lockAll = !lockAll; optionsOpen = false })
                            DropdownMenuItem(text = { Text(if (hideDrawings) "نمایش همه رسم‌ها" else "پنهان‌کردن رسم‌ها") }, onClick = { hideDrawings = !hideDrawings; optionsOpen = false })
                            DropdownMenuItem(text = { Text("بازگردانی رسم") }, enabled=undo.isNotEmpty(), onClick={undoDrawing();optionsOpen=false})
                            DropdownMenuItem(text = { Text("انجام دوباره") }, enabled=redo.isNotEmpty(), onClick={redoDrawing();optionsOpen=false})
                            DropdownMenuItem(text = { Text("بزرگ‌نمایی +") }, onClick={viewport=viewport.zoom(1.25f,candles.size);optionsOpen=false})
                            DropdownMenuItem(text = { Text("کوچک‌نمایی −") }, onClick={viewport=viewport.zoom(0.8f,candles.size);optionsOpen=false})
                            DropdownMenuItem(text = { Text("آخرین کندل") }, onClick={viewport=viewport.normalized(candles.size).copy(endExclusive=candles.size);optionsOpen=false})
                            DropdownMenuItem(text = { Text("لایه‌ها (${drawings.size})") }, onClick = { showObjects = !showObjects; optionsOpen = false })
                        }
                    }
                }
                if (toolsOpen) AlertDialog(onDismissRequest = { toolsOpen = false }, title = { Text("ابزارهای نمودار") },
                    text = { Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DrawingTool.entries.chunked(2).forEach { group -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            group.forEach { item -> FilledTonalButton(onClick = { onToolChosen(); tool = item; preview = null; pending = null; toolsOpen = false },
                                modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 4.dp)) { Text("${item.glyph} ${item.label}", style = MaterialTheme.typography.labelSmall) } }
                        } }
                    } }, confirmButton = { TextButton(onClick = { toolsOpen = false }) { Text("بستن") } })
                if (styleMenuOpen) AlertDialog(onDismissRequest = { styleMenuOpen = false }, title = { Text("نوع نمودار") },
                    text = { Column { ChartStyle.entries.forEach { choice -> TextButton(onClick = { style = choice; styleMenuOpen = false }) { Text(if (style == choice) "✓ ${choice.label}" else choice.label) } } } },
                    confirmButton = { TextButton(onClick = { styleMenuOpen = false }) { Text("بستن") } })
            } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DrawingTool.entries.forEach { item ->
                    FilterChip(
                        selected = tool == item,
                        onClick = { onToolChosen(); tool = item; preview = null; pending = null },
                        modifier = Modifier.heightIn(min = 42.dp),
                        label = { Text("${item.glyph} ${item.label}", maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box {
                    OutlinedButton(onClick = { styleMenuOpen = true },
                        contentPadding = PaddingValues(horizontal = 10.dp)) { Text("${style.label} ▾") }
                    DropdownMenu(expanded = styleMenuOpen, onDismissRequest = { styleMenuOpen = false }) {
                        ChartStyle.entries.forEach { choice ->
                            DropdownMenuItem(text = { Text(choice.label) }, onClick = {
                                style = choice; styleMenuOpen = false
                            })
                        }
                    }
                }
                FilterChip(selected = snapMode == SnapMode.OHLC, onClick = {
                    snapMode = if (snapMode == SnapMode.OFF) SnapMode.OHLC else SnapMode.OFF
                }, label = { Text("◉ آهنربا") })
                FilterChip(selected = stayDrawing, onClick = { stayDrawing = !stayDrawing },
                    label = { Text("↻ رسم پیاپی") })
                FilterChip(selected = lockAll, onClick = { lockAll = !lockAll },
                    label = { Text(if (lockAll) "🔒 قفل همه" else "قفل همه") })
                FilterChip(selected = hideDrawings, onClick = { hideDrawings = !hideDrawings },
                    label = { Text(if (hideDrawings) "نمایش رسم‌ها" else "مخفی‌کردن رسم‌ها") })
                FilterChip(selected = showObjects, onClick = { showObjects = !showObjects },
                    label = { Text("☷ لایه‌ها (${drawings.size})") })
            }
            }
            if (compact && tool !in listOf(DrawingTool.PAN, DrawingTool.SELECT, DrawingTool.CROSSHAIR)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (pending != null) "نقطهٔ دوم را لمس کنید" else "${tool.label} · لمس یا کشیدن روی نمودار",
                        modifier = Modifier.weight(1f), color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                    if (pending != null) TextButton(onClick = { pending = null; preview = null }) { Text("لغو") }
                }
            }
            val sampleDrawing=drawings.firstOrNull{it.id==selectedId && it.first.time!=it.second.time && it.visible}
            if(onSampleDrawing!=null && sampleDrawing!=null)TextButton(onClick={onSampleDrawing.invoke(sampleDrawing.first.time,sampleDrawing.second.time)}){Text("از این رسم نمونه بساز",style=MaterialTheme.typography.labelSmall)}
            val hoveredBar = crosshair?.let { candles[candleIndexAtOrNearest(candles, it.time)] }
                ?: candles[geometry.last - 1]
            if(onQuickSample!=null) TextButton(enabled=crosshair!=null,onClick={crosshair?.let{onQuickSample.invoke(it.time)}}){Text("از این حرکت نمونه بساز · ۵ کندل قبل از تأیید",style=MaterialTheme.typography.labelSmall)}
            val changePercent = if (hoveredBar.open > 0) (hoveredBar.close / hoveredBar.open - 1.0) * 100 else 0.0
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(candleDateUtc(hoveredBar.time), color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                Text("O ${gPrice(hoveredBar.open)}", color = Palette.text, style = MaterialTheme.typography.labelSmall)
                Text("H ${gPrice(hoveredBar.high)}", color = chartGreen, style = MaterialTheme.typography.labelSmall)
                Text("L ${gPrice(hoveredBar.low)}", color = chartRed, style = MaterialTheme.typography.labelSmall)
                Text("C ${gPrice(hoveredBar.close)}", color = Palette.text, style = MaterialTheme.typography.labelSmall)
                Text("${if (changePercent >= 0) "+" else ""}${gPrice(changePercent)}%",
                    color = if (changePercent >= 0) chartGreen else chartRed,
                    style = MaterialTheme.typography.labelSmall)
                Text("Vol ${gPrice(hoveredBar.volume)}", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            }
            Box(Modifier.fillMaxWidth().then(if(stretchCanvas)Modifier.weight(1f) else Modifier.height(chartHeight))) {
            val selectedForChart = drawings.firstOrNull { it.id == selectedId }
            Canvas(
                Modifier.fillMaxSize()
                    .background(Palette.bg, RoundedCornerShape(12.dp))
                    .onSizeChanged { chartSize = it }
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) false else when {
                            event.key == Key.Escape -> { preview=null; pending=null; grabbed=null; origin=null; selectedId=null; crosshair=null; onToolChosen(); tool=DrawingTool.PAN; true }
                            event.isCtrlPressed && event.key == Key.Z -> { undoDrawing(); true }
                            event.isCtrlPressed && event.key == Key.Y -> { redoDrawing(); true }
                            event.key == Key.Delete || event.key == Key.Backspace -> {
                                val id = selectedId
                                if (id != null && !lockAll && drawings.any { it.id == id && !it.locked }) { commit(drawings.filterNot { it.id == id }); selectedId = null }
                                true
                            }
                            event.key == Key.N && onStartSample!=null -> { onStartSample.invoke(); true }
                            event.key == Key.P -> { onToolChosen(); tool = DrawingTool.PAN; true }
                            event.key == Key.S -> { onToolChosen(); tool = DrawingTool.SELECT; true }
                            event.key == Key.H -> { onToolChosen(); tool = DrawingTool.HORIZONTAL; true }
                            event.key == Key.V -> { onToolChosen(); tool = DrawingTool.VERTICAL; true }
                            event.key == Key.T -> { onToolChosen(); tool = DrawingTool.TREND; true }
                            event.key == Key.M -> { onToolChosen(); tool = DrawingTool.MEASURE; true }
                            event.key == Key.DirectionLeft || event.key == Key.DirectionRight -> {
                                val current = viewport.normalized(candles.size)
                                val amount = if (event.key == Key.DirectionRight) max(1, current.bars / 8)
                                    else -max(1, current.bars / 8)
                                viewport = current.copy(endExclusive =
                                    (current.endExclusive + amount).coerceIn(current.bars, candles.size))
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable()
                    .pointerInput(tool, candles, lockAll, snapMode, stayDrawing, researchMarkMode, researchRangeMode) {
                        if (researchRangeMode) {
                            var startTime: Long? = null
                            var endTime: Long? = null
                            detectDragGestures(onDragStart = { pos ->
                                val g = updatedGeometry.value
                                startTime = if (pos.x in 0f..g.width) g.anchor(pos).time else null
                                endTime = startTime
                                researchSpan = startTime?.let { it to it }
                            }, onDrag = { change, _ ->
                                change.consume()
                                endTime = updatedGeometry.value.anchor(change.position).time
                                researchSpan = startTime?.let { it to (endTime ?: it) }
                                crosshair = updatedGeometry.value.anchor(change.position)
                            }, onDragEnd = {
                                val a = startTime; val b = endTime
                                if (a != null && b != null && a != b) researchRange.value?.invoke(a,b)
                                startTime = null; endTime = null; researchSpan = null
                            }, onDragCancel = { startTime = null; endTime = null; researchSpan = null })
                            return@pointerInput
                        }
                        if (tool == DrawingTool.PAN) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                val width = updatedGeometry.value.width.coerceAtLeast(1f)
                                var next = viewport.normalized(candles.size)
                                if (zoom != 1f) next = zoomAccumulator.consume(zoom, next, candles.size,centroid.x / width)
                                panRemainder += pan.x
                                val step = (panRemainder * next.bars / width).toInt()
                                if (step != 0) {
                                    next = next.copy(endExclusive=(next.endExclusive-step).coerceIn(next.bars,candles.size))
                                    panRemainder -= step * width / next.bars
                                    if(next.endExclusive==next.bars || next.endExclusive==candles.size)panRemainder=0f
                                }
                                viewport=next
                                if(crosshair!=null)crosshair=ChartGeometry(candles,next,width,updatedGeometry.value.height).anchor(centroid)
                            }
                        } else {
                            detectDragGestures(
                                onDragStart = { start ->
                                    focusRequester.requestFocus()
                                    val g = updatedGeometry.value
                                    val raw = g.anchor(start)
                                    val first = snapToCandle(raw, candles, snapMode)
                                    origin = raw
                                    if (tool == DrawingTool.SELECT) {
                                        val hit = if (lockAll || updatedHideDrawings.value) null else
                                            hitDrawing(start, updatedDrawings.value, g, radius)
                                        grabbed = hit
                                        selectedId = hit?.drawing?.id
                                        preview = hit?.drawing
                                    } else if (tool == DrawingTool.CROSSHAIR) {
                                        crosshair = raw
                                    } else {
                                        preview = ChartDrawing((updatedDrawings.value.maxOfOrNull { it.id } ?: 0L) + 1,
                                            tool, first, first)
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val currentRaw = updatedGeometry.value.anchor(change.position)
                                    val current = snapToCandle(currentRaw, candles, snapMode)
                                    when (tool) {
                                        DrawingTool.CROSSHAIR -> crosshair = currentRaw
                                        DrawingTool.SELECT -> {
                                            val hit = grabbed
                                            val start = origin
                                            if (hit != null && start != null) preview =
                                                movedDrawing(hit.drawing, hit.grab, start,
                                                    if (hit.grab == Grab.BODY) currentRaw else current, candles)
                                        }
                                        else -> preview = preview?.let { if(tool==DrawingTool.HORIZONTAL || tool==DrawingTool.VERTICAL)it.copy(first=current,second=current) else it.copy(second=current) }
                                    }
                                },
                                onDragEnd = {
                                    preview?.takeIf { it.isValid() }?.let { draft ->
                                        val latest = updatedDrawings.value
                                        val next = if (tool == DrawingTool.SELECT) latest.map { if (it.id == draft.id) draft else it }
                                            else latest + draft
                                        updatedCommit.value(next)
                                        selectedId = draft.id
                                        if (tool != DrawingTool.SELECT) finishDrawing()
                                    }
                                    preview = null; grabbed = null; origin = null; pending = null
                                },
                                onDragCancel = { preview = null; grabbed = null; origin = null },
                            )
                        }
                    }
                    .pointerInput(tool, candles, lockAll, snapMode, stayDrawing, researchMarkMode) {
                        detectTapGestures(
                            onDoubleTap = { viewport = ChartViewport(80, candles.size); pending = null },
                            onLongPress = { point ->
                                val g=updatedGeometry.value
                                if(!researchMarkMode && tool==DrawingTool.PAN && point.x in 0f..g.width) {
                                    crosshair=g.anchor(point)
                                }
                            },
                            onTap = { point ->
                                focusRequester.requestFocus()
                                val g = updatedGeometry.value
                                if (point.x !in 0f..g.width) return@detectTapGestures
                                val anchor = snapToCandle(g.anchor(point), candles, snapMode)
                                if (researchMarkMode) {
                                    crosshair = anchor
                                    researchPick.value?.invoke(anchor.time)
                                    return@detectTapGestures
                                }
                                when (tool) {
                                    DrawingTool.PAN, DrawingTool.CROSSHAIR -> crosshair = anchor
                                    DrawingTool.SELECT -> selectedId = if (lockAll || updatedHideDrawings.value) null else
                                        hitDrawing(point, updatedDrawings.value, g, radius)?.drawing?.id
                                    DrawingTool.HORIZONTAL, DrawingTool.VERTICAL -> {
                                        val next = ChartDrawing((updatedDrawings.value.maxOfOrNull { it.id } ?: 0L) + 1,
                                            tool, anchor, anchor)
                                        updatedCommit.value(updatedDrawings.value + next); selectedId = next.id
                                        finishDrawing()
                                    }
                                    else -> {
                                        val initial = pending
                                        if (initial == null) pending = anchor else {
                                            val next = ChartDrawing((updatedDrawings.value.maxOfOrNull { it.id } ?: 0L) + 1,
                                                tool, initial, anchor)
                                            updatedCommit.value(updatedDrawings.value + next)
                                            selectedId = next.id; pending = null
                                            finishDrawing()
                                        }
                                    }
                                }
                            },
                        )
                    }
                    .pointerInput(candles) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val pointer = event.changes.firstOrNull() ?: continue
                                if (event.type == PointerEventType.Scroll) {
                                    val delta = pointer.scrollDelta.y
                                    if (delta != 0f) {
                                        viewport = updatedViewport.value.zoomAt(
                                            if (delta > 0f) 0.8f else 1.25f, candles.size,
                                            pointer.position.x / updatedGeometry.value.width)
                                        crosshair=ChartGeometry(candles,viewport,updatedGeometry.value.width,updatedGeometry.value.height).anchor(pointer.position)
                                        event.changes.forEach { it.consume() }
                                    }
                                } else if (event.type == PointerEventType.Move && !pointer.pressed &&
                                    pointer.position.x in 0f..updatedGeometry.value.width &&
                                    pointer.position.y in 0f..updatedGeometry.value.height) {
                                    crosshair = updatedGeometry.value.anchor(pointer.position)
                                }
                            }
                        }
                    },
            ) {
                val g = geometry
                val barWidth = g.barWidth
                for (line in 1..5) {
                    val y = size.height * line / 6f
                    drawLine(Palette.border.copy(alpha = 0.65f), Offset(0f, y), Offset(g.width, y), 1f)
                }
                for (mark in 1..5) {
                    val x = g.width * mark / 6f
                    drawLine(Palette.border.copy(alpha = 0.27f), Offset(x, 0f), Offset(x, size.height), 1f)
                }
                // Research overlay uses only the visible indices, even if thousands of events exist.
                for (i in g.first until g.last) {
                    val span = researchSpan
                    val time = candles[i].time
                    val tint = if (span != null && time in min(span.first,span.second)..max(span.first,span.second)) chartGold else researchHighlights[time] ?: researchMarks[time] ?: continue
                    val x = (i-g.first)*barWidth
                    drawRect(tint.copy(alpha = .15f), Offset(x,0f), Size(barWidth,size.height))
                    drawCircle(tint, radius = 4f, center = Offset(x+barWidth*.5f, g.y(candles[i].high).coerceIn(8f, (size.height-8f).coerceAtLeast(8f))))
                }
                // Pixel-bounded; no Compose nodes per candle, even for a large history.
                if (style == ChartStyle.LINE || style == ChartStyle.AREA) {
                    val path = Path()
                    for (i in g.first until g.last) {
                        val pos = Offset((i - g.first + 0.5f) * barWidth, g.y(candles[i].close))
                        if (i == g.first) path.moveTo(pos.x, pos.y) else path.lineTo(pos.x, pos.y)
                    }
                    if (style == ChartStyle.AREA) {
                        val filled = Path().apply {
                            addPath(path)
                            lineTo((g.last - g.first - 0.5f) * barWidth, size.height)
                            lineTo(0.5f * barWidth, size.height)
                            close()
                        }
                        drawPath(filled, chartBlue.copy(alpha = 0.13f))
                    }
                    drawPath(path, chartBlue, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
                } else for (i in g.first until g.last) {
                    val c = candles[i]
                    val center = (i - g.first + 0.5f) * barWidth
                    val color = if (c.close >= c.open) chartGreen else chartRed
                    drawLine(color, Offset(center, g.y(c.high)), Offset(center, g.y(c.low)), max(1f, barWidth * 0.12f))
                    if (style == ChartStyle.OHLC) {
                        val tick = max(2f, barWidth * 0.28f)
                        drawLine(color, Offset(center - tick, g.y(c.open)), Offset(center, g.y(c.open)), 2f)
                        drawLine(color, Offset(center, g.y(c.close)), Offset(center + tick, g.y(c.close)), 2f)
                    } else {
                        val upper = min(g.y(c.open), g.y(c.close))
                        val body = max(1.3f, abs(g.y(c.open) - g.y(c.close)))
                        drawRect(color, Offset(center - barWidth * 0.31f, upper), Size(max(1.2f, barWidth * 0.62f), body))
                    }
                }
                fun line(points: DoubleArray, color: Color) {
                    // Also protect the final indexing boundary if a provider or
                    // future indicator implementation returns an incomplete series.
                    if (points.size != candles.size || points.isEmpty()) return
                    val path = Path()
                    var active = false
                    for (i in g.first until g.last) {
                        val value = points[i]
                        if (!value.isFinite()) { active = false; continue }
                        val x = (i - g.first + 0.5f) * barWidth
                        if (active) path.lineTo(x, g.y(value)) else path.moveTo(x, g.y(value))
                        active = true
                    }
                    drawPath(path, color, style = Stroke(width = 2.2f, cap = StrokeCap.Round))
                }
                movingAverages?.let { series ->
                    if (showFast) line(series.fastValues, chartBlue)
                    if (showSlow) line(series.slowValues, chartGold)
                    if (showEma) line(series.emaValues, Color(0xFFB29DFF))
                    if (showBollinger) {
                        line(series.bollUpper, chartGold.copy(alpha = 0.62f))
                        line(series.bollLower, chartGold.copy(alpha = 0.62f))
                    }
                }
                if (!hideDrawings) {
                    drawings.forEach { if (it.visible && preview?.id != it.id) drawAnnotation(it, g, it.id == selectedId) }
                    preview?.takeIf { it.visible }?.let { drawAnnotation(it, g, true) }
                }
                // Evidence levels are read-only overlays; not saved as editable drawings.
                researchLevels.forEach { (price,tint) ->
                    val y=g.y(price)
                    if(y in 0f..size.height) drawLine(tint,Offset(0f,y),Offset(g.width,y),1.5f,pathEffect=lastPriceDash)
                }
                val firstTime = candles[g.first].time
                val lastTime = candles[g.last - 1].time
                visibleFills.forEach { fill ->
                    if (fill.time in firstTime..lastTime) {
                        val x = g.x(fill.time); val y = g.y(fill.price).coerceIn(8f, (size.height - 8f).coerceAtLeast(8f))
                        val tint = if (fill.side == ReplayOrder.BUY) chartGreen else chartRed
                        drawCircle(Palette.bg, radius = 7f, center = Offset(x, y))
                        drawCircle(tint, radius = 5f, center = Offset(x, y))
                        val direction = if (fill.side == ReplayOrder.BUY) -1f else 1f
                        drawLine(tint, Offset(x, y), Offset(x, y + direction * 12f), 2f)
                    }
                }
                val latest = candles[g.last - 1]
                drawLine(if (latest.close >= latest.open) chartGreen.copy(alpha = 0.65f)
                    else chartRed.copy(alpha = 0.65f), Offset(0f, g.y(latest.close)),
                    Offset(g.width, g.y(latest.close)), 1f,
                    pathEffect = lastPriceDash)
                pending?.let { pendingPoint ->
                    drawCircle(chartGold, radius = 5f, center = g.at(pendingPoint))
                }
                crosshair?.let { at ->
                    val pos = g.at(at)
                    drawLine(Palette.dim.copy(alpha = 0.55f), Offset(pos.x, 0f), Offset(pos.x, size.height), 1.3f)
                    drawLine(Palette.dim.copy(alpha = 0.55f), Offset(0f, pos.y), Offset(g.width, pos.y), 1.3f)
                    drawCircle(chartGold, radius = 4.5f, center = pos)
                }
            }
            Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(axisWidth)
                .background(Palette.bg.copy(alpha = 0.96f)).padding(vertical = 8.dp, horizontal = 5.dp),
                verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.End) {
                for (tick in 0..5) {
                    Text(gPrice(geometry.maximum - geometry.spread * tick / 5.0), color = Palette.dim,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            val lastPrice = candles[geometry.last - 1].close
            val markerY = with(LocalDensity.current) { (geometry.y(lastPrice) - 11f).toDp() }
            Box(Modifier.align(Alignment.TopEnd).offset(y = markerY)
                .background(if (candles[geometry.last - 1].close >= candles[geometry.last - 1].open)
                    chartGreen else chartRed, RoundedCornerShape(4.dp))
                .padding(horizontal = 4.dp, vertical = 3.dp)) {
                Text(gPrice(lastPrice), color = Palette.bg, style = MaterialTheme.typography.labelSmall)
            }
            crosshair?.let { hover ->
                val hoverY = with(LocalDensity.current) {
                    (geometry.y(hover.price) - 11f).coerceIn(0f, max(0f, chartSize.height.toFloat() - 22f)).toDp()
                }
                Box(Modifier.align(Alignment.TopEnd).offset(y = hoverY)
                    .background(chartGold, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 3.dp)) {
                    Text(gPrice(hover.price), color = Palette.bg, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (selectedForChart != null && !hideDrawings) {
                Row(Modifier.align(Alignment.TopStart).padding(7.dp)
                    .background(Palette.bg.copy(alpha = 0.94f), RoundedCornerShape(9.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                    Text("${selectedForChart.tool.glyph} #${selectedForChart.id}",
                        color = chartGold, modifier = Modifier.padding(start = 8.dp),
                        style = MaterialTheme.typography.labelSmall)
                    TextButton(onClick = {
                        commit(drawings.map { if (it.id == selectedForChart.id) it.copy(locked = !it.locked) else it })
                    }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(if (selectedForChart.locked) "🔒" else "🔓")
                    }
                    TextButton(onClick = {
                        commit(drawings.filterNot { it.id == selectedForChart.id }); selectedId = null
                    }, contentPadding = PaddingValues(horizontal = 8.dp)) { Text("✕") }
                }
            }
            Row(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(end = axisWidth)
                .background(Palette.bg.copy(alpha = 0.88f)).padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween) {
                val begin = geometry.first
                val middle = (geometry.first + geometry.last - 1) / 2
                val end = geometry.last - 1
                for (index in listOf(begin, middle, end)) {
                    Text(candleDateUtc(candles[index].time).take(10), color = Palette.dim,
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            }
            if (showVolume) {
                Text("حجم معاملات", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                Canvas(Modifier.fillMaxWidth().padding(end = axisWidth).height(if (fullscreen) 52.dp else 66.dp)
                    .background(Palette.bg, RoundedCornerShape(9.dp))) {
                    val g = geometry
                    val highVolume = candles.subList(g.first, g.last).maxOfOrNull { it.volume }?.coerceAtLeast(1.0) ?: 1.0
                    for (i in g.first until g.last) {
                        val bar = candles[i]
                        val height = ((bar.volume / highVolume).toFloat() * (size.height - 5f)).coerceAtLeast(0f)
                        drawRect(if (bar.close >= bar.open) chartGreen.copy(alpha = 0.55f) else chartRed.copy(alpha = 0.55f),
                            Offset((i - g.first + 0.14f) * g.barWidth, size.height - height),
                            Size(max(1f, g.barWidth * 0.72f), height))
                    }
                }
            }
            if (showRsi) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("RSI 14", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                    Text("۷۰  /  ۳۰", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                }
                Canvas(Modifier.fillMaxWidth().padding(end = axisWidth).height(if (fullscreen) 70.dp else 90.dp)
                    .background(Palette.bg, RoundedCornerShape(9.dp))) {
                    val g = geometry
                    drawLine(chartRed.copy(alpha = 0.40f), Offset(0f, size.height * 0.30f),
                        Offset(size.width, size.height * 0.30f), 1f)
                    drawLine(chartGreen.copy(alpha = 0.40f), Offset(0f, size.height * 0.70f),
                        Offset(size.width, size.height * 0.70f), 1f)
                    val values = movingAverages?.rsiValues
                    if (values != null && values.size == candles.size) {
                        val path = Path()
                        var active = false
                        for (i in g.first until g.last) {
                            val value = values[i]
                            if (!value.isFinite()) { active = false; continue }
                            val x = (i - g.first + 0.5f) * g.barWidth
                            val y = (1.0 - value / 100.0).toFloat() * size.height
                            if (active) path.lineTo(x, y) else path.moveTo(x, y)
                            active = true
                        }
                        drawPath(path, chartBlue, style = Stroke(width = 2.0f, cap = StrokeCap.Round))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${gPrice(geometry.maximum)}  ↑", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                Text("${viewport.normalized(candles.size).bars} کندل", color = Palette.text, style = MaterialTheme.typography.labelSmall)
                Text("↓  ${gPrice(geometry.minimum)}", color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            }
            if(!minimalChrome) Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { viewport = viewport.zoom(1.25f, candles.size) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("＋") }
                OutlinedButton(onClick = { viewport = viewport.zoom(0.8f, candles.size) }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("−") }
                OutlinedButton(onClick = {
                    val current = viewport.normalized(candles.size)
                    viewport = current.copy(endExclusive = (current.endExclusive - max(1, current.bars / 4))
                        .coerceIn(current.bars, candles.size))
                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("◀ قدیمی‌تر") }
                OutlinedButton(onClick = {
                    val current = viewport.normalized(candles.size)
                    viewport = current.copy(endExclusive = (current.endExclusive + max(1, current.bars / 4))
                        .coerceIn(current.bars, candles.size))
                }, contentPadding = PaddingValues(horizontal = 10.dp)) { Text("جدیدتر ▶") }
                OutlinedButton(onClick = {
                    viewport = viewport.normalized(candles.size).copy(endExclusive = candles.size)
                }, contentPadding = PaddingValues(horizontal = 9.dp)) { Text("آخرین کندل") }
                OutlinedButton(onClick = { viewport = ChartViewport(80, candles.size) },
                    contentPadding = PaddingValues(horizontal = 9.dp)) { Text("بازنشانی") }
                TextButton(enabled = undo.isNotEmpty(), onClick = { undoDrawing() }) { Text("↶") }
                TextButton(enabled = redo.isNotEmpty(), onClick = { redoDrawing() }) { Text("↷") }
                TextButton(enabled = selectedId != null, onClick = {
                    val next = drawings.filterNot { it.id == selectedId }
                    commit(next); selectedId = null
                }) { Text("حذف") }
            }
            val selected = drawings.firstOrNull { it.id == selectedId }
            if (selected != null) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("${selected.tool.glyph} ${selected.tool.label} #${selected.id}",
                        color = chartGold, style = MaterialTheme.typography.labelSmall)
                    OutlinedButton(onClick = {
                        commit(drawings.map { if (it.id == selected.id) it.copy(locked = !it.locked) else it })
                    }) { Text(if (selected.locked) "🔓 بازکردن قفل" else "🔒 قفل") }
                    OutlinedButton(onClick = {
                        commit(drawings.map { if (it.id == selected.id) it.copy(visible = !it.visible) else it })
                    }) { Text(if (selected.visible) "پنهان" else "نمایش") }
                    OutlinedButton(enabled = drawings.size < DrawingCodec.MAX_DRAWINGS, onClick = {
                        val nextId = (drawings.maxOfOrNull { it.id } ?: 0L) + 1
                        val duplicate = selected.copy(id = nextId,
                            first = selected.first.copy(price = selected.first.price * 1.004),
                            second = selected.second.copy(price = selected.second.price * 1.004),
                            locked = false, visible = true)
                        commit(drawings + duplicate)
                        selectedId = nextId
                    }) { Text("⧉ تکثیر") }
                }
            }
            if (showObjects) {
                Text("مدیریت لایه‌ها · انتخاب، مخفی‌سازی و قفل هر رسم",
                    color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                LazyColumn(Modifier.fillMaxWidth().height(195.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(drawings.asReversed(), key = { it.id }) { drawing ->
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("${drawing.tool.glyph} ${drawing.tool.label} #${drawing.id}",
                                color = if (drawing.visible) Palette.text else Palette.dim,
                                style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = {
                                selectedId = drawing.id; tool = DrawingTool.SELECT
                                val current = viewport.normalized(candles.size)
                                val index = candleIndexAtOrNearest(candles, drawing.first.time)
                                viewport = current.copy(endExclusive =
                                    (index + current.bars / 2).coerceIn(current.bars, candles.size))
                            }) {
                                Text(if (selectedId == drawing.id) "✓ انتخاب‌شده" else "انتخاب")
                            }
                            TextButton(onClick = {
                                commit(drawings.map { if (it.id == drawing.id) it.copy(visible = !it.visible) else it })
                            }) { Text(if (drawing.visible) "◉" else "◌") }
                            TextButton(onClick = {
                                commit(drawings.map { if (it.id == drawing.id) it.copy(locked = !it.locked) else it })
                            }) { Text(if (drawing.locked) "🔒" else "🔓") }
                            TextButton(onClick = {
                                commit(drawings.filterNot { it.id == drawing.id })
                                if (selectedId == drawing.id) selectedId = null
                            }) { Text("✕") }
                        }
                    }
                }
            }
            if (researchActions && selected?.tool == DrawingTool.HORIZONTAL) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("سطح انتخابی: ${gPrice(selected.first.price)}", color = chartGold, style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(onClick = { onCreateRule(selected) }) { Text("قانون شکست این سطح") }
                }
            }
            if (researchActions && selected?.tool == DrawingTool.TREND && selected.first.time != selected.second.time) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("خط روند · ${gPrice(selected.first.price)} → ${gPrice(selected.second.price)}",
                        color = chartBlue, style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(onClick = { onCreateTrendRule(selected) }) { Text("قانون شکست خط") }
                }
            }
            if (researchActions && selected?.tool == DrawingTool.ZONE && selected.first.price != selected.second.price) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("ناحیه ${gPrice(min(selected.first.price, selected.second.price))}–${gPrice(max(selected.first.price, selected.second.price))}",
                        color = chartGold, style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(onClick = { onCreateZoneRule(selected) }) { Text("قانون شکست ناحیه") }
                }
            }
            if (researchActions && selected?.tool == DrawingTool.VERTICAL) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("تاریخ: ${candleDateUtc(selected.first.time)} UTC", color = chartGold,
                        style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(onClick = { onSetRangeStart(selected.first.time) }) { Text("شروع بازه") }
                    FilledTonalButton(onClick = { onSetRangeEnd(selected.first.time) }) { Text("پایان بازه") }
                }
            }
            if (selected?.tool == DrawingTool.MEASURE || selected?.tool == DrawingTool.PRICE_RANGE) {
                val measurement = remember(candles, selected) {
                    measureChartRange(candles, selected.first, selected.second)
                }
                if (measurement != null) {
                    Text("بازه: ${gPrice(measurement.changePercent)}٪ · تغییر ${gPrice(measurement.change)} · ${measurement.bars} کندل · حجم ${gPrice(measurement.totalVolume)}",
                        color = chartGold, style = MaterialTheme.typography.labelSmall)
                    Text("بیشینه ${gPrice(measurement.highest)} · کمینه ${gPrice(measurement.lowest)} · ${candleDateUtc(selected.first.time)} تا ${candleDateUtc(selected.second.time)} UTC",
                        color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (researchActions) selected?.equalRiskPercent()?.let { percent ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("ریسک/سود ۱:۱ · ${gPrice(percent)}٪", color = chartGold, style = MaterialTheme.typography.labelSmall)
                    FilledTonalButton(onClick = { onConfigureRisk(percent) }) { Text("اعمال روی استراتژی") }
                }
            }
            crosshair?.let { at ->
                val candle = candles[candleIndexAtOrNearest(candles, at.time)]
                Text("${candleDateUtc(candle.time)} UTC · نشانگر ${gPrice(at.price)}  ·  O ${gPrice(candle.open)}  H ${gPrice(candle.high)}  L ${gPrice(candle.low)}  C ${gPrice(candle.close)}  V ${gPrice(candle.volume)}",
                    color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            }
            if (!fullscreen && !compact) {
                Text(if (tool == DrawingTool.PAN) "جابجایی: کشیدن نمودار · بزرگ‌نمایی: دو انگشت یا دکمه‌های + و −" else
                    "ابزار ${tool.label}: بکشید تا رسم شود؛ برای دو نقطه می‌توانید دو بار لمس کنید. برای جابه‌جایی خطوط «انتخاب» را بزنید.",
                    color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                Text("ماوس: حرکت=نشانه‌گر · چرخ=بزرگ‌نمایی در مکان ماوس | صفحه‌کلید: P/S/H/V/T/M · Ctrl+Z/Y · Delete · ←/→",
                    color = Palette.dim, style = MaterialTheme.typography.labelSmall)
                Text("قانون‌ها فقط با زدن دکمهٔ تبدیل رسم ساخته می‌شوند؛ سایر ترسیم‌ها یادداشت تحلیلی‌اند.",
                    color = Palette.dim, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    }
}

private fun gPrice(value: Double): String = formatMarketPrice(value)

private fun DrawScope.drawAnnotation(drawing: ChartDrawing, g: ChartGeometry, active: Boolean) {
    val earliest = g.candles[g.first].time
    val latest = g.candles[g.last - 1].time
    if (drawing.tool == DrawingTool.VERTICAL && drawing.first.time !in earliest..latest) return
    if (drawing.tool != DrawingTool.HORIZONTAL && drawing.tool != DrawingTool.VERTICAL &&
        (max(drawing.first.time, drawing.second.time) < earliest ||
            min(drawing.first.time, drawing.second.time) > latest)) return
    val a = g.at(drawing.first)
    val b = g.at(drawing.second)
    if (drawing.tool != DrawingTool.HORIZONTAL &&
        ((a.x < -24f && b.x < -24f) || (a.x > size.width + 24f && b.x > size.width + 24f))) return
    val tint = when (drawing.tool) {
        DrawingTool.HORIZONTAL, DrawingTool.VERTICAL -> chartGold
        DrawingTool.TREND, DrawingTool.CHANNEL, DrawingTool.ARROW, DrawingTool.RAY -> chartBlue
        DrawingTool.ZONE, DrawingTool.MEASURE, DrawingTool.PRICE_RANGE -> chartGold
        DrawingTool.FIBONACCI -> Color(0xFFB8A2FF)
        DrawingTool.RISK_REWARD -> chartGreen
        else -> chartGold
    }
    val weight = if (active) 3.1f else 2f
    when (drawing.tool) {
        DrawingTool.HORIZONTAL -> drawLine(tint, Offset(0f, a.y), Offset(g.width, a.y), weight)
        DrawingTool.VERTICAL -> drawLine(tint, Offset(a.x, 0f), Offset(a.x, size.height), weight)
        DrawingTool.TREND -> {
            drawLine(tint, a, b, weight, cap = StrokeCap.Round)
            // The backtest extrapolates a two-point trend beyond its second anchor.
            // Show that same continuation instead of misleading users with a short segment.
            if (abs(b.x - a.x) > 1f) {
                val lastAnchor = if (a.x > b.x) a else b
                if (lastAnchor.x < g.width) {
                    val slope = (b.y - a.y) / (b.x - a.x)
                    val projected = (a.y + (g.width - a.x) * slope)
                        .coerceIn(-size.height * 4f, size.height * 5f)
                    drawLine(tint.copy(alpha = 0.56f), lastAnchor,
                        Offset(g.width, projected), max(1f, weight - 0.6f), cap = StrokeCap.Round)
                }
            }
        }
        DrawingTool.ARROW -> {
            drawLine(tint, a, b, weight, cap = StrokeCap.Round)
            val angle = atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
            val wing = 13f
            for (side in -1..1 step 2) {
                val direction = angle + kotlin.math.PI + side * 0.5
                drawLine(tint, b, Offset(b.x + (cos(direction) * wing).toFloat(),
                    b.y + (sin(direction) * wing).toFloat()), weight, cap = StrokeCap.Round)
            }
        }
        DrawingTool.CHANNEL -> {
            val shift = max(18f, abs(b.y - a.y) * 0.4f)
            drawLine(tint, a, b, weight, cap = StrokeCap.Round)
            drawLine(tint.copy(alpha = 0.65f), Offset(a.x, a.y - shift), Offset(b.x, b.y - shift), weight)
            drawLine(tint.copy(alpha = 0.65f), Offset(a.x, a.y + shift), Offset(b.x, b.y + shift), weight)
        }
        DrawingTool.RAY -> {
            drawLine(tint, a, b, weight, cap = StrokeCap.Round)
            if (abs(b.x - a.x) > 1f) {
                val toward = if (b.x >= a.x) g.width else 0f
                val projectedY = (a.y + (toward - a.x) * (b.y - a.y) / (b.x - a.x))
                    .coerceIn(-size.height * 4f, size.height * 5f)
                drawLine(tint.copy(alpha = 0.7f), b, Offset(toward, projectedY), weight)
            }
        }
        DrawingTool.PRICE_RANGE -> {
            val left = min(a.x, b.x)
            val right = max(a.x, b.x)
            val upper = min(a.y, b.y)
            val lower = max(a.y, b.y)
            drawRect(tint.copy(alpha = 0.08f), Offset(left, upper), Size(right - left, lower - upper))
            drawLine(tint, Offset(left, a.y), Offset(right, a.y), weight)
            drawLine(tint, Offset(left, b.y), Offset(right, b.y), weight)
            drawLine(tint, Offset(right, a.y), Offset(right, b.y), weight, cap = StrokeCap.Round)
        }
        DrawingTool.MEASURE -> {
            drawLine(tint, a, b, weight, cap = StrokeCap.Round)
            drawLine(tint, Offset(a.x - 8f, a.y), Offset(a.x + 8f, a.y), weight)
            drawLine(tint, Offset(b.x - 8f, b.y), Offset(b.x + 8f, b.y), weight)
        }
        DrawingTool.ZONE -> {
            val origin = Offset(min(a.x, b.x), min(a.y, b.y))
            val box = Size(max(1f, abs(b.x - a.x)), max(1f, abs(b.y - a.y)))
            drawRect(tint.copy(alpha = 0.13f), origin, box)
            drawRect(tint, origin, box, style = Stroke(weight))
        }
        DrawingTool.FIBONACCI -> {
            for (ratio in fibonacciRatios) {
                val y = a.y + (b.y - a.y) * ratio
                drawLine(tint.copy(alpha = if (ratio == 0f || ratio == 1f) 0.95f else 0.6f),
                    Offset(min(a.x, b.x), y), Offset(max(a.x, b.x), y), weight)
            }
        }
        DrawingTool.RISK_REWARD -> {
            val left = min(a.x, b.x)
            val w = max(1f, abs(a.x - b.x))
            val h = abs(b.y - a.y)
            val targetY = a.y - h
            val stopY = a.y + h
            drawRect(chartGreen.copy(alpha = 0.14f), Offset(left, targetY), Size(w, h))
            drawRect(chartRed.copy(alpha = 0.12f), Offset(left, a.y), Size(w, h))
            drawLine(tint, Offset(left, a.y), Offset(left + w, a.y), weight)
            drawLine(chartGreen, Offset(left, targetY), Offset(left + w, targetY), weight)
            drawLine(chartRed, Offset(left, stopY), Offset(left + w, stopY), weight)
        }
        else -> Unit
    }
    if (active) {
        drawCircle(Palette.bg, radius = 7f, center = a)
        drawCircle(tint, radius = 5f, center = a)
        if (drawing.tool != DrawingTool.HORIZONTAL && drawing.tool != DrawingTool.VERTICAL) {
            drawCircle(Palette.bg, radius = 7f, center = b)
            drawCircle(tint, radius = 5f, center = b)
        }
    }
}
