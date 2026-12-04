package ir.aasoft.patternforge

/** Local, long-only practice. Market orders requested after a close execute at the next open. */
enum class ReplayOrder { BUY, SELL }

data class ReplayPosition(val time: Long, val price: Double, val units: Double, val cost: Double)
data class ReplayFill(val time: Long, val side: ReplayOrder, val price: Double, val units: Double,
                      val fee: Double, val realized: Double?)

data class ReplayState internal constructor(
    val revealed: Int, val cash: Double, val position: ReplayPosition? = null,
    val pending: ReplayOrder? = null, val allocation: Double = 25.0,
    val fills: List<ReplayFill> = emptyList(), val closedPnl: Double = 0.0,
)

class ReplayEngine(private val history: List<Candle>, val capital: Double = 10_000.0,
                   private val feeBps: Double = 10.0, private val slippageBps: Double = 5.0) {
    init {
        require(history.size >= 2 && history.all { it.valid() })
        require((1 until history.size).all { history[it - 1].time < history[it].time })
        require(capital.isFinite() && capital > 0 && feeBps in 0.0..1000.0 && slippageBps in 0.0..1000.0)
    }
    val total: Int get() = history.size
    fun start(revealed: Int = minOf(80, maxOf(1, total / 3))): ReplayState =
        ReplayState(revealed.coerceIn(1, total - 1), capital)
    fun visible(state: ReplayState, limit: Int = 240): List<Candle> =
        history.subList((state.revealed - limit.coerceIn(1, 320)).coerceAtLeast(0), state.revealed)
    fun current(state: ReplayState): Candle = history[state.revealed - 1]
    fun finished(state: ReplayState): Boolean = state.revealed >= total
    fun equity(state: ReplayState): Double = state.cash + (state.position?.units ?: 0.0) * current(state).close
    fun realized(state: ReplayState): Double = state.closedPnl
    fun queue(state: ReplayState, order: ReplayOrder, allocation: Double = state.allocation): ReplayState {
        if (finished(state) || state.pending != null || !allocation.isFinite() || allocation !in 1.0..100.0) return state
        if (order == ReplayOrder.BUY && (state.position != null || state.cash <= 0.0)) return state
        if (order == ReplayOrder.SELL && state.position == null) return state
        return state.copy(pending = order, allocation = allocation)
    }
    fun cancel(state: ReplayState) = state.copy(pending = null)
    fun advance(state: ReplayState): ReplayState {
        if (finished(state)) return state
        val bar = history[state.revealed]
        val feeRate = feeBps / 10_000.0
        val slip = slippageBps / 10_000.0
        val next = state.copy(revealed = state.revealed + 1, pending = null)
        return when (state.pending) {
            ReplayOrder.BUY -> {
                val budget = state.cash * state.allocation / 100.0
                val price = bar.open * (1.0 + slip)
                val units = budget / (price * (1.0 + feeRate))
                val fee = units * price * feeRate
                next.copy(cash = (state.cash - budget).coerceAtLeast(0.0),
                    position = ReplayPosition(bar.time, price, units, budget),
                    fills = state.fills + ReplayFill(bar.time, ReplayOrder.BUY, price, units, fee, null))
            }
            ReplayOrder.SELL -> {
                val position = state.position ?: return next
                val price = bar.open * (1.0 - slip)
                val gross = price * position.units
                val fee = gross * feeRate
                val proceeds = gross - fee
                next.copy(cash = state.cash + proceeds, position = null, closedPnl = state.closedPnl + proceeds - position.cost,
                    fills = state.fills + ReplayFill(bar.time, ReplayOrder.SELL, price, position.units, fee, proceeds - position.cost))
            }
            null -> next
        }
    }
    fun csv(state: ReplayState): String = buildString {
        appendLine("timestamp,side,price,units,fee,realized_pnl")
        state.fills.forEach { appendLine("${it.time},${it.side},${it.price},${it.units},${it.fee},${it.realized ?: ""}") }
    }
}

/** Fractional gestures accumulate until a whole candle can move. */
class ZoomAccumulator {
    private var factor = 1f
    fun reset() { factor = 1f }
    fun consume(scale: Float, viewport: ChartViewport, size: Int, fraction: Float): ChartViewport {
        if (!scale.isFinite() || scale <= 0f || size <= 0) return viewport.normalized(size)
        val current = viewport.normalized(size)
        factor = (factor * scale).coerceIn(0.01f, 100f)
        val next = current.zoomAt(factor, size, fraction)
        if (next.bars != current.bars || (factor > 1 && current.bars <= minOf(12, size)) ||
            (factor < 1 && current.bars >= minOf(320, size))) reset()
        return next
    }
}
