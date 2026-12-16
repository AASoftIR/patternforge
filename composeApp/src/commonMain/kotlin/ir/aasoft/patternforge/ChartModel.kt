package ir.aasoft.patternforge

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Chart annotations are research notes, not executable trade signals. */
enum class DrawingTool(val label: String, val glyph: String) {
    PAN("جابجایی", "✥"),
    SELECT("انتخاب", "⌖"),
    CROSSHAIR("نشانه‌گر", "+"),
    HORIZONTAL("خط افقی", "━"),
    VERTICAL("خط تاریخ", "┃"),
    TREND("خط روند", "╱"),
    ARROW("فلش", "↗"),
    CHANNEL("کانال", "▥"),
    ZONE("ناحیه", "▱"),
    MEASURE("اندازه‌گیری", "↔"),
    FIBONACCI("فیبوناچی", "≡"),
    RISK_REWARD("ریسک/سود", "▥"),
    RAY("نیم‌خط", "⤴"),
    PRICE_RANGE("بازه قیمت", "⇳"),
}

enum class ChartStyle(val label: String) {
    CANDLES("شمعی"), OHLC("میله‌ای OHLC"), LINE("خطی"), AREA("ناحیه‌ای")
}

enum class SnapMode(val label: String) { OFF("آزاد"), OHLC("آهنربا OHLC") }

/** Symbol-scale precision: preserve Forex pips and small crypto prices in the chart UI. */
fun formatMarketPrice(value: Double): String {
    if (!value.isFinite()) return "—"
    val magnitude = kotlin.math.abs(value)
    if (magnitude > 100_000_000_000.0) return value.toString()
    val digits = when {
        magnitude >= 1_000.0 -> 2
        magnitude >= 100.0 -> 3
        magnitude >= 10.0 -> 4
        magnitude >= 1.0 -> 5
        magnitude >= 0.01 -> 6
        else -> 8
    }
    val multiplier = when (digits) {
        2 -> 100L
        3 -> 1_000L
        4 -> 10_000L
        5 -> 100_000L
        6 -> 1_000_000L
        else -> 100_000_000L
    }
    val scaled = kotlin.math.round(magnitude * multiplier).toLong()
    val whole = scaled / multiplier
    val fraction = (scaled % multiplier).toString().padStart(digits, '0')
    return "${if (value < 0.0) "-" else ""}$whole.$fraction"
}

data class ChartAnchor(val time: Long, val price: Double) {
    fun isValid() = time > 0 && price.isFinite() && price > 0
}

data class ChartDrawing(
    val id: Long, val tool: DrawingTool, val first: ChartAnchor, val second: ChartAnchor,
    val visible: Boolean = true, val locked: Boolean = false,
) {
    fun isValid() = tool in setOf(DrawingTool.HORIZONTAL, DrawingTool.VERTICAL, DrawingTool.TREND,
        DrawingTool.ARROW, DrawingTool.CHANNEL, DrawingTool.ZONE, DrawingTool.MEASURE,
        DrawingTool.RAY, DrawingTool.PRICE_RANGE,
        DrawingTool.FIBONACCI, DrawingTool.RISK_REWARD) && first.isValid() && second.isValid()

    /** Risk/reward tool intentionally uses a symmetric 1:1 range in this early implementation. */
    fun equalRiskPercent(): Double? {
        if (tool != DrawingTool.RISK_REWARD || !isValid()) return null
        val percent = kotlin.math.abs(second.price - first.price) / first.price * 100.0
        return percent.takeIf { it in 0.01..99.0 }
    }
}

/**
 * Asynchronous indicators may finish after the user switches symbols or imports a CSV.
 * Keep the input identity alongside the result, so the canvas can never mix a new
 * candle history with an older (possibly shorter) SMA array.
 */
class ChartSmaSnapshot(
    private val sourceCandles: List<Candle>,
    private val fastPeriod: Int,
    private val slowPeriod: Int,
    val fastValues: DoubleArray,
    val slowValues: DoubleArray,
    val emaValues: DoubleArray = DoubleArray(0),
    val bollUpper: DoubleArray = DoubleArray(0),
    val bollLower: DoubleArray = DoubleArray(0),
    val rsiValues: DoubleArray = DoubleArray(0),
) {
    fun belongsTo(candles: List<Candle>, fast: Int, slow: Int): Boolean =
        sourceCandles === candles && fastPeriod == fast && slowPeriod == slow &&
            fastValues.size == candles.size && slowValues.size == candles.size &&
            (emaValues.isEmpty() || emaValues.size == candles.size) &&
            (bollUpper.isEmpty() || bollUpper.size == candles.size) &&
            (bollLower.isEmpty() || bollLower.size == candles.size) &&
            (rsiValues.isEmpty() || rsiValues.size == candles.size)
}

/** Tested viewport math; data indices, not pixel positions, are the source of truth. */
data class ChartViewport(val bars: Int = 80, val endExclusive: Int = Int.MAX_VALUE) {
    fun normalized(size: Int): ChartViewport {
        if (size <= 0) return ChartViewport(0, 0)
        val count = bars.coerceIn(min(12, size), min(320, size))
        return ChartViewport(count, endExclusive.coerceIn(count, size))
    }

    fun start(size: Int): Int = normalized(size).let { it.endExclusive - it.bars }

    fun pan(deltaPixels: Float, width: Float, size: Int): ChartViewport {
        val current = normalized(size)
        if (width <= 0f || size == 0) return current
        val shift = (deltaPixels * current.bars / width).roundToInt()
        return current.copy(endExclusive = (current.endExclusive - shift).coerceIn(current.bars, size))
    }

    fun zoom(scale: Float, size: Int): ChartViewport {
        return zoomAt(scale, size, 1f)
    }

    /** Keeps the candle beneath the cursor near the same screen fraction while zooming. */
    fun zoomAt(scale: Float, size: Int, fraction: Float): ChartViewport {
        val current = normalized(size)
        if (size == 0 || !scale.isFinite() || scale <= 0f) return current
        val count = (current.bars / scale).roundToInt().coerceIn(min(12, size), min(320, size))
        val at = fraction.coerceIn(0f, 1f)
        val oldStart = current.endExclusive - current.bars
        val indexAtCursor = oldStart + (current.bars - 1) * at
        val newStart = (indexAtCursor - (count - 1) * at).roundToInt().coerceIn(0, size - count)
        return ChartViewport(count, newStart + count)
    }
}

/** Strong OHLC magnet: snap only the edited anchor; never distort an entire translated object. */
fun snapToCandle(anchor: ChartAnchor, candles: List<Candle>, mode: SnapMode): ChartAnchor {
    if (mode == SnapMode.OFF || candles.isEmpty()) return anchor
    val bar = candles[candleIndexAtOrNearest(candles, anchor.time)]
    val prices = doubleArrayOf(bar.open, bar.high, bar.low, bar.close)
    return anchor.copy(time = bar.time, price = prices.minBy { kotlin.math.abs(it - anchor.price) })
}

data class ChartRangeMeasurement(
    val bars: Int, val change: Double, val changePercent: Double,
    val totalVolume: Double, val highest: Double, val lowest: Double,
)

/** Candle aggregate between two chart anchors, including both endpoint bars. */
fun measureChartRange(candles: List<Candle>, first: ChartAnchor, second: ChartAnchor): ChartRangeMeasurement? {
    if (candles.isEmpty() || !first.isValid() || !second.isValid()) return null
    val a = candleIndexAtOrNearest(candles, first.time)
    val b = candleIndexAtOrNearest(candles, second.time)
    var volume = 0.0
    var high = Double.NEGATIVE_INFINITY
    var low = Double.POSITIVE_INFINITY
    for (i in min(a, b)..max(a, b)) {
        val candle = candles[i]
        volume += candle.volume
        high = max(high, candle.high)
        low = min(low, candle.low)
    }
    val difference = second.price - first.price
    return ChartRangeMeasurement(kotlin.math.abs(b - a) + 1, difference,
        difference / first.price * 100.0, volume, high, low)
}

object DrawingCodec {
    const val MAX_DRAWINGS = 300

    fun encode(drawings: List<ChartDrawing>): String = buildString {
        appendLine("PATTERNFORGE_DRAWINGS_2")
        drawings.asSequence().filter { it.isValid() }.take(MAX_DRAWINGS).forEach { d ->
            appendLine("${d.id}|${d.tool.name}|${d.first.time}|${d.first.price}|${d.second.time}|${d.second.price}|${d.visible}|${d.locked}")
        }
    }

    /** Invalid/corrupted annotations are discarded; no code or arbitrary paths are evaluated. */
    fun decode(raw: String): List<ChartDrawing> {
        val lines = raw.lineSequence().take(MAX_DRAWINGS + 2).toList()
        val version = when (lines.firstOrNull()) {
            "PATTERNFORGE_DRAWINGS_1" -> 1
            "PATTERNFORGE_DRAWINGS_2" -> 2
            else -> return emptyList()
        }
        return lines.drop(1).mapNotNull { line ->
            val cells = line.split('|')
            if (cells.size != if (version == 1) 6 else 8) return@mapNotNull null
            if (version == 2 && (cells[6] !in listOf("true", "false") || cells[7] !in listOf("true", "false")))
                return@mapNotNull null
            val drawing = ChartDrawing(
                id = cells[0].toLongOrNull() ?: return@mapNotNull null,
                tool = DrawingTool.entries.firstOrNull { it.name == cells[1] } ?: return@mapNotNull null,
                first = ChartAnchor(cells[2].toLongOrNull() ?: return@mapNotNull null,
                    cells[3].toDoubleOrNull() ?: return@mapNotNull null),
                second = ChartAnchor(cells[4].toLongOrNull() ?: return@mapNotNull null,
                    cells[5].toDoubleOrNull() ?: return@mapNotNull null),
                visible = if (version == 2) cells[6] == "true" else true,
                locked = if (version == 2) cells[7] == "true" else false,
            )
            drawing.takeIf { it.isValid() }
        }.distinctBy { it.id }.take(MAX_DRAWINGS)
    }
}

/** Binary search prevents scanning an entire history for every drawing handle. */
fun candleIndexAtOrNearest(candles: List<Candle>, time: Long): Int {
    if (candles.isEmpty()) return 0
    var lo = 0
    var hi = candles.lastIndex
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        when {
            candles[mid].time < time -> lo = mid + 1
            candles[mid].time > time -> hi = mid - 1
            else -> return mid
        }
    }
    if (lo <= 0) return 0
    if (lo >= candles.size) return candles.lastIndex
    return if (time - candles[lo-1].time <= candles[lo].time - time) lo-1 else lo
}


/** One traversal of visible bars instead of two sublist reductions on every pan/zoom. */
fun visiblePriceExtrema(candles:List<Candle>,first:Int,last:Int):Pair<Double,Double> {
    if(first>=last)return 0.0 to 1.0
    var low=Double.POSITIVE_INFINITY;var high=Double.NEGATIVE_INFINITY
    for(i in first until last){val c=candles[i];if(c.low<low)low=c.low;if(c.high>high)high=c.high}
    return low to high
}
/** Translate both anchors by the same amount; never squash a line at dataset edges. */
fun constrainedDrawingShift(a:Int,b:Int,requested:Int,size:Int):Int = requested.coerceIn(-min(a,b),size-1-max(a,b))

/** LTR financial time axis, independent of RTL chrome. Clamp cursor to visible bars. */
fun viewportIndexAtX(viewport:ChartViewport,size:Int,x:Float,width:Float):Int {
    require(size>0)
    val v=viewport.normalized(size)
    val fraction=if(width.isFinite() && width>0f && x.isFinite())(x/width).coerceIn(0f,1f) else 0f
    return v.endExclusive-v.bars+(fraction*v.bars).toInt().coerceIn(0,v.bars-1)
}
