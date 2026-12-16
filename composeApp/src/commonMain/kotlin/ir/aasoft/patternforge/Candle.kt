package ir.aasoft.patternforge

import kotlin.math.max
import kotlin.math.min

data class Candle(
    val time: Long,
    val open: Double,
    val high: Double,
    val low: Double,
    val close: Double,
    val volume: Double = 0.0,
) {
    fun valid(): Boolean = time > 0 && open.isFinite() && high.isFinite() && low.isFinite() &&
        close.isFinite() && volume.isFinite() && low > 0 &&
        high >= max(open, close) && low <= min(open, close) && volume >= 0
}

