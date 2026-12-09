package ir.aasoft.patternforge

import kotlin.math.max
import kotlin.math.sqrt
import kotlin.time.Instant

/** UTC is explicit so desktop and Android show the same historical candle dates. */
@OptIn(kotlin.time.ExperimentalTime::class)
fun candleDateUtc(time: Long): String = Instant.fromEpochMilliseconds(time).toString().take(16).replace('T', ' ')

/** Accepts an ISO calendar date (YYYY-MM-DD), inclusive of its UTC day. */
@OptIn(kotlin.time.ExperimentalTime::class)
fun parseUtcBoundary(date: String, endOfDay: Boolean = false): Long? {
    if (date.length != 10 || date[4] != '-' || date[7] != '-' ||
        date.indices.any { i -> i != 4 && i != 7 && date[i] !in '0'..'9' }) return null
    val suffix = if (endOfDay) "T23:59:59.999Z" else "T00:00:00Z"
    return runCatching { Instant.parse(date + suffix).toEpochMilliseconds() }.getOrNull()
}

/** Zero-copy sublist: useful for limiting multi-year data without copying thousands of OHLC objects. */
fun candlesInDateRange(candles: List<Candle>, fromInclusive: Long?, toInclusive: Long?): List<Candle> {
    if (candles.isEmpty()) return candles
    if (fromInclusive != null && toInclusive != null && fromInclusive > toInclusive) return emptyList()
    fun lowerBound(time: Long, includeEqual: Boolean): Int {
        var from = 0
        var to = candles.size
        while (from < to) {
            val middle = (from + to) ushr 1
            val smaller = if (includeEqual) candles[middle].time < time else candles[middle].time <= time
            if (smaller) from = middle + 1 else to = middle
        }
        return from
    }
    val start = fromInclusive?.let { lowerBound(it, true) } ?: 0
    val end = toInclusive?.let { lowerBound(it, false) } ?: candles.size
    return if (start >= end) emptyList() else candles.subList(start, end)
}

data class MarketStats(
    val count: Int,
    val startTime: Long,
    val endTime: Long,
    val firstOpen: Double,
    val lastClose: Double,
    val high: Double,
    val low: Double,
    val changePercent: Double,
    val maxDrawdownPercent: Double,
    val avgRangePercent: Double,
    val avgVolume: Double,
    val upBars: Int,
    val downBars: Int,
    val flatBars: Int,
    val returnVolatilityPercent: Double,
    val biggestGainPercent: Double,
    val biggestLossPercent: Double,
    /** Eight percentage-return buckets split around -5,-2,-1,0,+1,+2,+5. */
    val returnHistogram: IntArray,
)

object MarketAnalytics {
    val returnBucketLabels = listOf("<-۵", "۵- تا ۲-", "۲- تا ۱-", "۱- تا ۰", "۰ تا ۱", "۱ تا ۲", "۲ تا ۵", ">۵")
    private val thresholds = doubleArrayOf(-5.0, -2.0, -1.0, 0.0, 1.0, 2.0, 5.0)

    /** One pass, constant auxiliary memory regardless of input history size. */
    fun calculate(data: List<Candle>): MarketStats? {
        if (data.isEmpty()) return null
        val first = data.first()
        var high = first.high
        var low = first.low
        var peak = first.open
        var maxDrawdown = 0.0
        var rangeSum = 0.0
        var volumeSum = 0.0
        var up = 0
        var down = 0
        var flat = 0
        var sampleCount = 0
        var mean = 0.0
        var squares = 0.0
        var largestGain = Double.NEGATIVE_INFINITY
        var largestLoss = Double.POSITIVE_INFINITY
        val bins = IntArray(8)
        data.forEachIndexed { index, bar ->
            high = max(high, bar.high)
            low = kotlin.math.min(low, bar.low)
            peak = max(peak, bar.close)
            if (peak > 0) maxDrawdown = max(maxDrawdown, (peak - bar.close) / peak * 100.0)
            rangeSum += (bar.high - bar.low) / bar.open * 100.0
            volumeSum += bar.volume
            when {
                bar.close > bar.open -> up++
                bar.close < bar.open -> down++
                else -> flat++
            }
            if (index > 0) {
                val change = (bar.close / data[index - 1].close - 1.0) * 100.0
                sampleCount++
                val delta = change - mean
                mean += delta / sampleCount
                squares += delta * (change - mean)
                largestGain = max(largestGain, change)
                largestLoss = kotlin.math.min(largestLoss, change)
                var bin = 0
                while (bin < thresholds.size && change >= thresholds[bin]) bin++
                bins[bin]++
            }
        }
        return MarketStats(data.size, first.time, data.last().time, first.open,
            data.last().close, high, low, (data.last().close / first.open - 1.0) * 100.0,
            maxDrawdown, rangeSum / data.size, volumeSum / data.size, up, down, flat,
            if (sampleCount > 0) sqrt(squares / sampleCount) else 0.0,
            if (sampleCount > 0) largestGain else 0.0,
            if (sampleCount > 0) largestLoss else 0.0, bins)
    }
}
