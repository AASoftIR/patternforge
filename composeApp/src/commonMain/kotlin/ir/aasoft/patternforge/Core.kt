package ir.aasoft.patternforge

import kotlin.time.Instant
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class StrategyKind { SMA_CROSS, RSI_REVERSAL, LEVEL_BREAKOUT, TREND_BREAKOUT, ZONE_BREAKOUT }

data class StrategyConfig(
    val kind: StrategyKind = StrategyKind.SMA_CROSS,
    val fast: Int = 12,
    val slow: Int = 26,
    val rsiPeriod: Int = 14,
    val rsiEntry: Double = 30.0,
    val rsiExit: Double = 70.0,
    val breakoutLevel: Double = 100.0,
    /** Zero means a manually specified level known for the whole test range. */
    val breakoutAvailableAfter: Long = 0L,
    val trendStartTime: Long = 0L,
    val trendStartPrice: Double = 0.0,
    val trendEndTime: Long = 0L,
    val trendEndPrice: Double = 0.0,
    val zoneLow: Double = 0.0,
    val zoneHigh: Double = 0.0,
    val zoneAvailableAfter: Long = 0L,
    val startingCapital: Double = 10_000.0,
    val allocationPercent: Double = 25.0,
    val feeBps: Double = 10.0,
    val slippageBps: Double = 5.0,
    val stopLossPercent: Double = 3.0,
    val takeProfitPercent: Double = 6.0,
) {
    fun validate(): String? = when {
        fast < 2 || slow <= fast || slow > 500 -> "دوره میانگین‌ها معتبر نیست"
        rsiPeriod < 2 || rsiPeriod > 200 -> "دوره RSI معتبر نیست"
        rsiEntry !in 1.0..49.0 || rsiExit !in 51.0..99.0 -> "سطح RSI معتبر نیست"
        !breakoutLevel.isFinite() || breakoutLevel <= 0.0 -> "قیمت شکست سطح معتبر نیست"
        kind == StrategyKind.TREND_BREAKOUT &&
            (trendStartTime <= 0L || trendEndTime <= 0L || trendStartTime == trendEndTime ||
                !trendStartPrice.isFinite() || !trendEndPrice.isFinite() ||
                trendStartPrice <= 0.0 || trendEndPrice <= 0.0) -> "خط روند معتبر را از روی نمودار انتخاب کنید"
        kind == StrategyKind.ZONE_BREAKOUT &&
            (!zoneLow.isFinite() || !zoneHigh.isFinite() || zoneLow <= 0.0 || zoneHigh <= zoneLow) ->
            "ناحیه قیمتی معتبر را از روی نمودار انتخاب کنید"
        startingCapital <= 0 || !startingCapital.isFinite() -> "سرمایه اولیه معتبر نیست"
        allocationPercent !in 0.01..100.0 -> "درصد تخصیص معتبر نیست"
        feeBps !in 0.0..1_000.0 || slippageBps !in 0.0..1_000.0 -> "هزینه معامله معتبر نیست"
        stopLossPercent !in 0.01..99.0 || takeProfitPercent !in 0.01..1000.0 -> "حد سود یا ضرر معتبر نیست"
        else -> null
    }
}

data class Trade(
    val entryTime: Long,
    val exitTime: Long,
    val entryPrice: Double,
    val exitPrice: Double,
    val units: Double,
    val netPnl: Double,
    val reason: String,
)

data class EquityPoint(val time: Long, val equity: Double)

data class BacktestResult(
    val initialCapital: Double,
    val finalEquity: Double,
    val trades: List<Trade>,
    val equity: List<EquityPoint>,
    val maximumDrawdownPercent: Double,
    val openPositionUnits: Double,
) {
    val totalReturnPercent: Double get() = (finalEquity / initialCapital - 1.0) * 100.0
    val winRatePercent: Double get() = if (trades.isEmpty()) 0.0 else trades.count { it.netPnl > 0 } * 100.0 / trades.size
    val totalNetPnl: Double get() = finalEquity - initialCapital
}

data class TradeStatistics(
    val winners: Int,
    val losers: Int,
    val breakEven: Int,
    val grossProfit: Double,
    val grossLoss: Double,
    val profitFactor: Double?,
    val averageTradePnl: Double,
    val averageTradeReturnPercent: Double,
    val averageDurationHours: Double,
    val bestTradePnl: Double,
    val worstTradePnl: Double,
    val maximumWinStreak: Int,
    val maximumLossStreak: Int,
)

object BacktestAnalytics {
    fun summarize(trades: List<Trade>): TradeStatistics {
        var winners = 0
        var losers = 0
        var flat = 0
        var profit = 0.0
        var loss = 0.0
        var totalPnl = 0.0
        var totalReturn = 0.0
        var durationHours = 0.0
        var best = Double.NEGATIVE_INFINITY
        var worst = Double.POSITIVE_INFINITY
        var winningStreak = 0
        var losingStreak = 0
        var maxWins = 0
        var maxLosses = 0
        trades.forEach { trade ->
            val pnl = trade.netPnl
            totalPnl += pnl
            totalReturn += if (trade.entryPrice > 0 && trade.units > 0)
                pnl / (trade.entryPrice * trade.units) * 100.0 else 0.0
            durationHours += max(0L, trade.exitTime - trade.entryTime) / 3_600_000.0
            best = max(best, pnl)
            worst = min(worst, pnl)
            when {
                pnl > 0 -> { winners++; profit += pnl; winningStreak++; losingStreak = 0 }
                pnl < 0 -> { losers++; loss += -pnl; losingStreak++; winningStreak = 0 }
                else -> { flat++; winningStreak = 0; losingStreak = 0 }
            }
            maxWins = max(maxWins, winningStreak)
            maxLosses = max(maxLosses, losingStreak)
        }
        val n = trades.size.coerceAtLeast(1)
        return TradeStatistics(winners, losers, flat, profit, loss,
            if (loss > 0.0) profit / loss else null,
            totalPnl / n, totalReturn / n, durationHours / n,
            if (trades.isNotEmpty()) best else 0.0,
            if (trades.isNotEmpty()) worst else 0.0, maxWins, maxLosses)
    }
}

object CsvMarketData {
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun parse(csv: String): List<Candle> = CsvMarketDataParser.parse(csv) { Instant.parse(it).toEpochMilliseconds() }
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun importResearch(csv:String, closedEnd:Long, checkpoint:()->Unit = {}) = ResearchCsvImport.read(csv,closedEnd,{ Instant.parse(it).toEpochMilliseconds() },checkpoint)
    fun encode(candles: List<Candle>): String = CsvMarketDataParser.encode(candles)

    /** Human-readable UTC dates alongside machine-readable timestamps for exports. */
    @OptIn(kotlin.time.ExperimentalTime::class)
    fun encodeWithUtcDates(candles: List<Candle>): String = buildString {
        appendLine("timestamp,date_utc,open,high,low,close,volume")
        candles.forEach { bar ->
            appendLine("${bar.time},${Instant.fromEpochMilliseconds(bar.time)},${bar.open},${bar.high},${bar.low},${bar.close},${bar.volume}")
        }
    }
}

data class DataQuality(val missingPeriods: Int, val expectedPeriodMs: Long?, val warnings: List<String>)

object MarketDataQuality {
    fun inspect(candles: List<Candle>): DataQuality {
        if (candles.size < 2) return DataQuality(0, null, listOf("تاریخچه کافی نیست"))
        // Estimate cadence from a bounded sample; no huge sort/list allocation on the UI thread.
        val sample = (1 until min(candles.size, 1025)).map { candles[it].time - candles[it - 1].time }
            .filter { it > 0 }.sorted()
        if (sample.isEmpty()) return DataQuality(0, null, listOf("ترتیب زمانی داده نامعتبر است"))
        val typical = sample[sample.size / 2]
        var missing = 0
        var invalidOrder = false
        for (i in 1 until candles.size) {
            val delta = candles[i].time - candles[i - 1].time
            if (delta <= 0) invalidOrder = true
            if (delta > typical * 2 && typical > 0) missing += (delta / typical - 1).toInt().coerceAtMost(1_000_000)
        }
        return DataQuality(missing, typical, buildList {
            if (missing > 0) add("احتمال وقفه در داده: $missing بازه ثبت‌نشده؛ تقویم بازار را بررسی کنید")
            if (invalidOrder) add("ترتیب زمانی داده نامعتبر است")
        })
    }
}

object Indicators {
    /** O(n) rolling calculation instead of recomputing a full window on every backtest bar. */
    fun smaSeries(candles: List<Candle>, period: Int): DoubleArray {
        require(period > 0)
        val values = DoubleArray(candles.size) { Double.NaN }
        var sum = 0.0
        for (i in candles.indices) {
            sum += candles[i].close
            if (i >= period) sum -= candles[i - period].close
            if (i >= period - 1) values[i] = sum / period
        }
        return values
    }

    /** Matches the simple rolling-window RSI already used in the research engine. */
    fun rsiSeries(candles: List<Candle>, period: Int): DoubleArray {
        require(period > 0)
        val values = DoubleArray(candles.size) { Double.NaN }
        var gains = 0.0
        var losses = 0.0
        for (i in 1 until candles.size) {
            val delta = candles[i].close - candles[i - 1].close
            gains += max(0.0, delta)
            losses += max(0.0, -delta)
            if (i > period) {
                val expired = candles[i - period].close - candles[i - period - 1].close
                gains -= max(0.0, expired)
                losses -= max(0.0, -expired)
            }
            if (i >= period) {
                val positiveGain = max(0.0, gains)
                val positiveLoss = max(0.0, losses)
                values[i] = if (positiveGain + positiveLoss < 1e-12) 50.0 else
                    100.0 * positiveGain / (positiveGain + positiveLoss)
            }
        }
        return values
    }

    /** One-pass exponential moving average, with the initial SMA as a warm-up. */
    fun emaSeries(candles: List<Candle>, period: Int): DoubleArray {
        require(period > 0)
        val result = DoubleArray(candles.size) { Double.NaN }
        var average = 0.0
        val alpha = 2.0 / (period + 1.0)
        for (i in candles.indices) {
            val price = candles[i].close
            if (i < period) {
                average += price / period
                if (i == period - 1) result[i] = average
            } else {
                average += alpha * (price - average)
                result[i] = average
            }
        }
        return result
    }

    /** Rolling Bollinger Bands: mean +/- deviations * population standard deviation. */
    fun bollingerBands(candles: List<Candle>, period: Int = 20, deviations: Double = 2.0): Pair<DoubleArray, DoubleArray> {
        require(period > 1 && deviations > 0)
        val upper = DoubleArray(candles.size) { Double.NaN }
        val lower = DoubleArray(candles.size) { Double.NaN }
        var sum = 0.0
        var squares = 0.0
        for (i in candles.indices) {
            val close = candles[i].close
            sum += close
            squares += close * close
            if (i >= period) {
                val gone = candles[i - period].close
                sum -= gone
                squares -= gone * gone
            }
            if (i >= period - 1) {
                val mean = sum / period
                val variance = max(0.0, squares / period - mean * mean)
                val offset = deviations * kotlin.math.sqrt(variance)
                upper[i] = mean + offset
                lower[i] = mean - offset
            }
        }
        return upper to lower
    }

    fun sma(candles: List<Candle>, index: Int, period: Int): Double? {
        if (index < period - 1) return null
        var sum = 0.0
        for (i in index - period + 1..index) sum += candles[i].close
        return sum / period
    }

    fun rsi(candles: List<Candle>, index: Int, period: Int): Double? {
        if (index < period) return null
        var gains = 0.0
        var losses = 0.0
        for (i in index - period + 1..index) {
            val delta = candles[i].close - candles[i - 1].close
            if (delta >= 0) gains += delta else losses -= delta
        }
        if (gains + losses == 0.0) return 50.0
        return 100.0 * gains / (gains + losses)
    }
}

object BacktestEngine {
    fun run(input: List<Candle>, config: StrategyConfig): BacktestResult {
        config.validate()?.let { error(it) }
        val warmUp = when (config.kind) {
            StrategyKind.SMA_CROSS -> config.slow
            StrategyKind.RSI_REVERSAL -> config.rsiPeriod
            StrategyKind.LEVEL_BREAKOUT, StrategyKind.TREND_BREAKOUT, StrategyKind.ZONE_BREAKOUT -> 2
        }
        require(input.size > warmUp + 2) { "داده کافی برای محاسبه اندیکاتورها موجود نیست" }
        require(input.first().valid()) { "داده باید معتبر و به ترتیب زمانی باشد" }
        for (i in 1 until input.size) require(input[i].valid() && input[i - 1].time < input[i].time) {
            "داده باید معتبر و به ترتیب زمانی باشد"
        }
        val fee = config.feeBps / 10_000.0
        val slip = config.slippageBps / 10_000.0
        val fastSeries = if (config.kind == StrategyKind.SMA_CROSS) Indicators.smaSeries(input, config.fast) else DoubleArray(0)
        val slowSeries = if (config.kind == StrategyKind.SMA_CROSS) Indicators.smaSeries(input, config.slow) else DoubleArray(0)
        val rsiSeries = if (config.kind == StrategyKind.RSI_REVERSAL) Indicators.rsiSeries(input, config.rsiPeriod) else DoubleArray(0)
        var cash = config.startingCapital
        var units = 0.0
        var entryPrice = 0.0
        var entryTime = 0L
        var entryTotalCost = 0.0
        var peak = cash
        var maxDrawdown = 0.0
        val trades = mutableListOf<Trade>()
        val equity = mutableListOf(EquityPoint(input.first().time, cash))

        fun buy(candle: Candle) {
            val price = candle.open * (1.0 + slip)
            val costBudget = cash * config.allocationPercent / 100.0
            val quantity = costBudget / (price * (1.0 + fee))
            if (quantity <= 0.0 || quantity * price <= 0.0) return
            entryTotalCost = quantity * price * (1 + fee)
            cash -= entryTotalCost
            units = quantity
            entryPrice = price
            entryTime = candle.time
        }

        fun sell(candle: Candle, requestedPrice: Double, reason: String) {
            if (units <= 0) return
            val price = max(0.0, requestedPrice * (1.0 - slip))
            val proceeds = units * price * (1.0 - fee)
            val pnl = proceeds - entryTotalCost
            cash += proceeds
            trades += Trade(entryTime, candle.time, entryPrice, price, units, pnl, reason)
            units = 0.0
            entryTotalCost = 0.0
        }

        for (i in 1 until input.size) {
            val bar = input[i]
            val previous = i - 1
            val beforePrevious = i - 2
            var enter = false
            var exit = false
            if (config.kind == StrategyKind.SMA_CROSS && beforePrevious >= 0) {
                val oldFast = fastSeries[beforePrevious]
                val oldSlow = slowSeries[beforePrevious]
                val newFast = fastSeries[previous]
                val newSlow = slowSeries[previous]
                if (oldFast.isFinite() && oldSlow.isFinite() && newFast.isFinite() && newSlow.isFinite()) {
                    enter = oldFast <= oldSlow && newFast > newSlow
                    exit = oldFast >= oldSlow && newFast < newSlow
                }
            } else if (config.kind == StrategyKind.RSI_REVERSAL) {
                val value = rsiSeries[previous]
                enter = value.isFinite() && value <= config.rsiEntry
                exit = value.isFinite() && value >= config.rsiExit
            } else if (config.kind == StrategyKind.LEVEL_BREAKOUT && beforePrevious >= 0) {
                val oldClose = input[beforePrevious].close
                val newClose = input[previous].close
                if (input[beforePrevious].time >= config.breakoutAvailableAfter) {
                    enter = oldClose <= config.breakoutLevel && newClose > config.breakoutLevel
                    exit = oldClose >= config.breakoutLevel && newClose < config.breakoutLevel
                }
            } else if (config.kind == StrategyKind.TREND_BREAKOUT && beforePrevious >= 0) {
                // A user can only draw a two-point line after its last anchor exists.
                // Prevent hindsight signals before both drawn anchors are in the past.
                val availableFrom = max(config.trendStartTime, config.trendEndTime)
                if (input[beforePrevious].time >= availableFrom) {
                    fun levelAt(time: Long): Double = config.trendStartPrice +
                        (time - config.trendStartTime).toDouble() /
                        (config.trendEndTime - config.trendStartTime).toDouble() *
                        (config.trendEndPrice - config.trendStartPrice)
                    val oldLevel = levelAt(input[beforePrevious].time)
                    val newLevel = levelAt(input[previous].time)
                    if (oldLevel.isFinite() && newLevel.isFinite() && oldLevel > 0 && newLevel > 0) {
                        enter = input[beforePrevious].close <= oldLevel && input[previous].close > newLevel
                        exit = input[beforePrevious].close >= oldLevel && input[previous].close < newLevel
                    }
                }
            } else if (config.kind == StrategyKind.ZONE_BREAKOUT && beforePrevious >= 0) {
                if (input[beforePrevious].time >= config.zoneAvailableAfter) {
                    enter = input[beforePrevious].close <= config.zoneHigh && input[previous].close > config.zoneHigh
                    exit = input[beforePrevious].close >= config.zoneLow && input[previous].close < config.zoneLow
                }
            }

            // Signals are known only after the PREVIOUS candle closes.
            if (units > 0 && exit) sell(bar, bar.open, "خروج بر اساس سیگنال")
            if (units == 0.0 && enter) buy(bar)

            // Intrabar OHLC cannot tell which of SL/TP was touched first.
            // Resolve conservatively in favor of the stop-loss.
            if (units > 0.0) {
                val stop = entryPrice * (1.0 - config.stopLossPercent / 100.0)
                val target = entryPrice * (1.0 + config.takeProfitPercent / 100.0)
                when {
                    bar.low <= stop -> sell(bar, min(bar.open, stop), "حد ضرر (تقدم محافظه‌کارانه)")
                    bar.high >= target -> sell(bar, target, "حد سود")
                }
            }
            val value = cash + units * bar.close
            peak = max(peak, value)
            if (peak > 0) maxDrawdown = max(maxDrawdown, (peak - value) / peak * 100.0)
            equity += EquityPoint(bar.time, value)
        }
        val finalEquity = cash + units * input.last().close
        return BacktestResult(config.startingCapital, finalEquity, trades, equity, maxDrawdown, units)
    }
}

object ChartSampling {
    /** Preserve local extrema when reducing a long equity curve to pixels on screen. */
    fun equity(points: List<EquityPoint>, maxPoints: Int = 480): List<EquityPoint> {
        require(maxPoints >= 4)
        if (points.size <= maxPoints) return points
        val buckets = (maxPoints - 2) / 2
        val sampled = ArrayList<EquityPoint>(buckets * 2 + 2)
        sampled += points.first()
        for (bucket in 0 until buckets) {
            val from = 1 + bucket * (points.size - 2) / buckets
            val to = 1 + (bucket + 1) * (points.size - 2) / buckets
            if (to <= from) continue
            var minimum = points[from]
            var maximum = minimum
            for (i in from + 1 until to) {
                val p = points[i]
                if (p.equity < minimum.equity) minimum = p
                if (p.equity > maximum.equity) maximum = p
            }
            if (minimum.time < maximum.time) { sampled += minimum; sampled += maximum }
            else if (maximum.time < minimum.time) { sampled += maximum; sampled += minimum }
            else sampled += minimum
        }
        sampled += points.last()
        return sampled
    }
}

object DemoCandles {
    /** Synthetic examples only; never label or present as a real market feed. */
    fun create(count: Int = 240): List<Candle> = (0 until count).map { i ->
        val p = 100.0 + 0.09 * i + 8.0 * sin(i / 11.0)
        val prev = 100.0 + 0.09 * (i - 1) + 8.0 * sin((i - 1) / 11.0)
        Candle(1_700_000_000_000L + i * 3_600_000L, prev, max(prev, p) + 1.2, min(prev, p) - 1.2, p, 100.0 + i % 30)
    }
}
