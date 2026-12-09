package ir.aasoft.patternforge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.math.abs

class CoreTest {
    @Test fun chartViewportPansAndZoomsWithinHistory() {
        val current = ChartViewport(80, 300)
        assertEquals(220, current.start(300))
        val older = current.pan(100f, 1000f, 300)
        assertEquals(292, older.endExclusive)
        assertEquals(40, older.zoom(2f, 300).bars)
        assertEquals(12, older.zoom(100f, 300).bars)
        assertEquals(100, ChartViewport(500, 900).normalized(100).bars)
        assertEquals(0, ChartViewport().normalized(0).bars)
    }

    @Test fun cursorCentredZoomKeepsPointStableAndRespectsEdges() {
        val before = ChartViewport(80, 300)
        val zoomed = before.zoomAt(2f, 300, 0.5f)
        assertEquals(40, zoomed.bars)
        val firstCenter = before.start(300) + (before.bars - 1) / 2.0
        val secondCenter = zoomed.start(300) + (zoomed.bars - 1) / 2.0
        assertTrue(abs(firstCenter - secondCenter) <= 1.0)
        assertEquals(300, before.zoomAt(2f, 300, 1f).endExclusive)
        assertEquals(0, ChartViewport(80, 80).zoomAt(0.8f, 300, 0f).start(300))
        assertEquals(80, ChartViewport(80, 80).zoomAt(Float.NaN, 300, 0.5f).bars)
    }

    @Test fun drawingStoreRoundTripsAndDiscardsUnsafeRows() {
        val annotation = ChartDrawing(1, DrawingTool.TREND,
            ChartAnchor(1_700_000_000_000L, 93.25), ChartAnchor(1_700_003_600_000L, 110.7))
        val horizontal = ChartDrawing(2, DrawingTool.HORIZONTAL,
            ChartAnchor(1_700_000_000_000L, 101.5), ChartAnchor(1_700_000_000_000L, 101.5))
        val saved = DrawingCodec.encode(listOf(annotation, horizontal))
        assertEquals(listOf(annotation, horizontal), DrawingCodec.decode(saved))
        assertTrue(DrawingCodec.decode(saved + "0|PAN|1|10|2|20\n").size == 2)
        assertTrue(DrawingCodec.decode("invalid").isEmpty())
        assertEquals(1, candleIndexAtOrNearest(DemoCandles.create(3), 1_700_003_600_000L))
    }

    @Test fun drawingV2PersistsVisibilityAndLocksWithoutBreakingV1() {
        val point = ChartAnchor(1_700_000_000_000L, 100.0)
        val other = ChartAnchor(1_700_003_600_000L, 107.0)
        val lines = listOf(
            ChartDrawing(1, DrawingTool.RAY, point, other, visible = false, locked = true),
            ChartDrawing(2, DrawingTool.PRICE_RANGE, point, other, locked = true),
        )
        assertEquals(lines, DrawingCodec.decode(DrawingCodec.encode(lines)))
        val v1 = "PATTERNFORGE_DRAWINGS_1\n7|TREND|${point.time}|${point.price}|${other.time}|${other.price}\n"
        assertEquals(ChartDrawing(7, DrawingTool.TREND, point, other), DrawingCodec.decode(v1).single())
        assertTrue(DrawingCodec.decode(DrawingCodec.encode(lines) + "3|RAY|1|3|2|4|maybe|false\n").size == 2)
    }

    @Test fun magnetSnapsPriceToNearestOhlcAndRangeMeasuresVolume() {
        val data = listOf(
            Candle(1_700_000_000_000L, 100.0, 107.0, 95.0, 102.0, 40.0),
            Candle(1_700_003_600_000L, 102.0, 111.0, 99.0, 109.0, 80.0),
        )
        val initial = ChartAnchor(data.first().time, 106.1)
        assertEquals(initial, snapToCandle(initial, data, SnapMode.OFF))
        assertEquals(107.0, snapToCandle(initial, data, SnapMode.OHLC).price)
        assertEquals(99.0, snapToCandle(ChartAnchor(data.last().time, 98.9), data, SnapMode.OHLC).price)
        val measure = measureChartRange(data, initial, ChartAnchor(data.last().time, 109.0))!!
        assertEquals(2, measure.bars)
        assertEquals(120.0, measure.totalVolume)
        assertEquals(111.0, measure.highest)
        assertEquals(95.0, measure.lowest)
        assertTrue(abs(measure.changePercent - (109.0 / 106.1 - 1) * 100) < 1e-9)
    }

    @Test fun priceScaleRetainsForexPipsAndTinyCryptoPrices() {
        assertEquals("1.12345", formatMarketPrice(1.12345))
        assertEquals("150.123", formatMarketPrice(150.123))
        assertEquals("0.00001234", formatMarketPrice(0.00001234))
        assertEquals("50000.12", formatMarketPrice(50_000.123))
        assertEquals("—", formatMarketPrice(Double.NaN))
    }

    @Test fun riskRewardDrawingCanSetSpotRiskControls() {
        val drawing = ChartDrawing(5, DrawingTool.RISK_REWARD,
            ChartAnchor(1_700_000_000_000L, 100.0), ChartAnchor(1_700_003_600_000L, 96.0))
        assertEquals(4.0, drawing.equalRiskPercent())
        assertEquals(null, drawing.copy(tool = DrawingTool.ZONE).equalRiskPercent())
    }

    @Test fun proxySettingsValidationAndRoundTrip() {
        val config = NetworkSettings(ProxyMode.SOCKS5, "127.0.0.1", 10808, 19)
        assertEquals(config, NetworkSettingsCodec.decode(NetworkSettingsCodec.encode(config)))
        assertTrue(NetworkSettings(proxyMode = ProxyMode.HTTP, port = -1).validate() != null)
        assertEquals(null, NetworkSettingsCodec.decode("HTTP|bad host|9000|25"))
    }

    @Test fun chartDrawnLevelCreatesNextBarBacktestSignal() {
        val prices = listOf(9.0, 9.5, 9.8, 10.5, 10.7, 11.0, 11.4, 11.0, 9.8, 9.2, 9.6, 10.6)
        val candles = prices.mapIndexed { i, close ->
            Candle(1_700_000_000_000L + i * 3_600_000L, close, close + 0.3, close - 0.3, close, 12.0)
        }
        val result = BacktestEngine.run(candles, StrategyConfig(kind = StrategyKind.LEVEL_BREAKOUT,
            breakoutLevel = 10.0, feeBps = 0.0, slippageBps = 0.0, stopLossPercent = 50.0,
            takeProfitPercent = 100.0))
        assertTrue(result.trades.isNotEmpty())
        assertEquals(candles[4].time, result.trades.first().entryTime)
        assertEquals(candles[9].time, result.trades.first().exitTime)
    }

    @Test fun csvParsingSortsAndRejectsDuplicates() {
        val csv = """timestamp,open,high,low,close,volume
            1700003600000,10,12,9,11,100
            1700000000000,9,11,8,10,100
            1700007200000,11,13,10,12,100
        """.trimIndent()
        val loaded = CsvMarketData.parse(csv)
        assertEquals(3, loaded.size)
        assertEquals(10.0, loaded.first().close)
        assertEquals(loaded, CsvMarketData.parse(CsvMarketData.encode(loaded)))
        assertFailsWith<IllegalArgumentException> {
            CsvMarketData.parse(csv + "\n1700007200000,11,13,10,12,100")
        }
    }

    @Test fun malformedCandlesFailClosed() {
        assertFailsWith<IllegalArgumentException> {
            CsvMarketData.parse("timestamp,open,high,low,close,volume\n1700000000000,10,5,6,9,1\n1700003600000,10,12,9,11,1\n1700007200000,10,12,9,11,1")
        }
    }

    @Test fun indicatorValuesArePredictable() {
        val candles = (0..50).map { i -> Candle(1_700_000_000_000L + i * 3_600_000L, (i + 10).toDouble(), (i + 11).toDouble(), (i + 9).toDouble(), (i + 10).toDouble(), 1.0) }
        assertEquals(0.0, Indicators.rsi(candles, 13, 14) ?: 0.0) // warmup unavailable
        assertEquals(100.0, Indicators.rsi(candles, 14, 14) ?: -1.0)
        assertEquals(12.0, Indicators.sma(candles, 4, 5))
    }

    @Test fun rollingIndicatorSeriesAgreeWithReferenceCalculations() {
        val data = DemoCandles.create(320)
        for (period in listOf(5, 12, 26, 70)) {
            val averages = Indicators.smaSeries(data, period)
            val momentum = Indicators.rsiSeries(data, period)
            data.indices.forEach { i ->
                val sma = Indicators.sma(data, i, period)
                val rsi = Indicators.rsi(data, i, period)
                if (sma == null) assertTrue(averages[i].isNaN())
                else assertTrue(abs(averages[i] - sma) < 1e-8, "SMA mismatch at $i/$period")
                if (rsi == null) assertTrue(momentum[i].isNaN())
                else assertTrue(abs(momentum[i] - rsi) < 1e-8, "RSI mismatch at $i/$period")
            }
        }
    }

    @Test fun chartRejectsPreviousIndicatorSnapshotWhenMarketHistoryChanges() {
        val shortHistory = DemoCandles.create(240)
        val longHistory = DemoCandles.create(4_500)
        val cached = ChartSmaSnapshot(shortHistory, 12, 26,
            Indicators.smaSeries(shortHistory, 12), Indicators.smaSeries(shortHistory, 26))
        assertTrue(cached.belongsTo(shortHistory, 12, 26))
        // Regression: before the fix, rendering index 4240 read into a 240-bar SMA.
        assertTrue(!cached.belongsTo(longHistory, 12, 26))
        assertTrue(!cached.belongsTo(shortHistory, 14, 26))
        assertTrue(!cached.belongsTo(shortHistory.toMutableList(), 12, 26)) // same values, new input
        val sameLengthOtherMarket = shortHistory.map { it.copy(close = it.close + 1) }
        assertTrue(!cached.belongsTo(sameLengthOtherMarket, 12, 26))
        val incomplete = ChartSmaSnapshot(longHistory, 12, 26, DoubleArray(240), DoubleArray(240))
        assertTrue(!incomplete.belongsTo(longHistory, 12, 26))
        val fresh = ChartSmaSnapshot(longHistory, 12, 26,
            Indicators.smaSeries(longHistory, 12), Indicators.smaSeries(longHistory, 26))
        assertTrue(fresh.belongsTo(longHistory, 12, 26))
    }

    @Test fun utcDateFiltersAreInclusiveAndUseBinarySearch() {
        val data = DemoCandles.create(240)
        val date = candleDateUtc(data[18].time).take(10)
        val from = parseUtcBoundary(date)
        val until = parseUtcBoundary(date, endOfDay = true)
        assertTrue(from != null && until != null && from < until)
        val selected = candlesInDateRange(data, from, until)
        assertTrue(selected.isNotEmpty())
        assertTrue(selected.all { candleDateUtc(it.time).startsWith(date) })
        assertTrue(candlesInDateRange(data, until, from).isEmpty())
        assertEquals(null, parseUtcBoundary("2026-13-40"))
        assertEquals(null, parseUtcBoundary("not a date"))
        val exported = CsvMarketData.encodeWithUtcDates(selected)
        assertTrue(exported.startsWith("timestamp,date_utc,open,high,low,close,volume"))
        assertEquals(selected, CsvMarketData.parse(exported))
    }

    @Test fun marketStatisticsCountAllBarsAndReturnBuckets() {
        val data = DemoCandles.create(240)
        val stats = MarketAnalytics.calculate(data)!!
        assertEquals(240, stats.count)
        assertEquals(239, stats.returnHistogram.sum())
        assertEquals(240, stats.upBars + stats.downBars + stats.flatBars)
        assertTrue(stats.high >= stats.low)
        assertTrue(stats.maxDrawdownPercent >= 0.0)
        assertTrue(stats.returnVolatilityPercent >= 0.0)
        assertEquals(null, MarketAnalytics.calculate(emptyList()))
    }

    @Test fun emaAndBollingerBandsAreCorrectOnFlatHistory() {
        val constant = (0 until 80).map { i -> Candle(1_700_000_000_000L + i * 3_600_000L,
            100.0, 101.0, 99.0, 100.0, 10.0) }
        val ema = Indicators.emaSeries(constant, 20)
        val (upper, lower) = Indicators.bollingerBands(constant, 20)
        assertTrue(ema[18].isNaN())
        assertTrue(abs(ema.last() - 100.0) < 1e-9)
        assertTrue(abs(upper.last() - 100.0) < 1e-9)
        assertTrue(abs(lower.last() - 100.0) < 1e-9)
    }

    @Test fun drawingRulesNeverTradeBeforeTrendAnchorsExist() {
        val closes = listOf(9.0, 9.5, 11.0, 11.4, 10.0, 9.8, 11.5, 11.9, 10.2, 9.1, 8.8, 9.5)
        val data = closes.mapIndexed { i, close -> Candle(1_700_000_000_000L + i * 3_600_000L,
            close, close + 0.3, close - 0.3, close, 100.0) }
        val trend = StrategyConfig(kind = StrategyKind.TREND_BREAKOUT,
            trendStartTime = data[2].time, trendStartPrice = 10.0,
            trendEndTime = data[4].time, trendEndPrice = 10.4,
            feeBps = 0.0, slippageBps = 0.0, stopLossPercent = 99.0,
            takeProfitPercent = 900.0)
        val run = BacktestEngine.run(data, trend)
        assertTrue(run.trades.isNotEmpty())
        assertTrue(run.trades.all { it.entryTime > data[4].time })
        val zone = trend.copy(kind = StrategyKind.ZONE_BREAKOUT, zoneLow = 10.0, zoneHigh = 11.0,
            zoneAvailableAfter = data[1].time)
        assertTrue(BacktestEngine.run(data, zone).trades.isNotEmpty())
        val delayed = BacktestEngine.run(data, zone.copy(zoneAvailableAfter = data[8].time))
        assertTrue(delayed.trades.all { it.entryTime > data[8].time })
        assertTrue(trend.copy(trendEndTime = trend.trendStartTime).validate() != null)
        assertTrue(zone.copy(zoneLow = 12.0).validate() != null)
    }

    @Test fun tradeStatisticsIncludeFeesAndConsecutiveOutcomes() {
        val trades = listOf(
            Trade(0, 3_600_000, 100.0, 110.0, 1.0, 9.0, "test"),
            Trade(3_600_000, 7_200_000, 100.0, 90.0, 1.0, -11.0, "test"),
            Trade(7_200_000, 10_800_000, 100.0, 110.0, 1.0, 9.0, "test"),
            Trade(10_800_000, 14_400_000, 100.0, 112.0, 1.0, 11.0, "test"),
        )
        val stats = BacktestAnalytics.summarize(trades)
        assertEquals(3, stats.winners)
        assertEquals(1, stats.losers)
        assertEquals(2, stats.maximumWinStreak)
        assertEquals(29.0, stats.grossProfit)
        assertEquals(11.0, stats.grossLoss)
        assertTrue(abs(stats.profitFactor!! - 29.0 / 11.0) < 1e-9)
        assertEquals(1.0, stats.averageDurationHours)
        assertEquals(null, BacktestAnalytics.summarize(emptyList()).profitFactor)
    }

    @Test fun chartSamplingPreservesExtremaAndBounds() {
        val points = (0 until 50_000).map { EquityPoint(it.toLong(), 100.0) }.toMutableList()
        points[1005] = EquityPoint(1005L, 250.0)
        points[31_999] = EquityPoint(31_999L, 5.0)
        val sampled = ChartSampling.equity(points, 480)
        assertTrue(sampled.size <= 480)
        assertEquals(points.first(), sampled.first())
        assertEquals(points.last(), sampled.last())
        assertTrue(points[1005] in sampled)
        assertTrue(points[31_999] in sampled)
    }

    @Test fun largeBacktestCompletesWithFiniteMetrics() {
        val large = DemoCandles.create(50_000)
        val result = BacktestEngine.run(large, StrategyConfig())
        assertEquals(large.size, result.equity.size)
        assertTrue(result.finalEquity.isFinite())
    }

    @Test fun backtestsAreDeterministicAndUseOnlyPastBars() {
        val data = DemoCandles.create(220)
        val config = StrategyConfig()
        val a = BacktestEngine.run(data, config)
        val b = BacktestEngine.run(data, config)
        assertEquals(a, b)
        val before = BacktestEngine.run(data.take(190), config)
        val after = BacktestEngine.run(data, config)
        assertEquals(before.equity, after.equity.take(before.equity.size))
        assertTrue(a.finalEquity.isFinite())
        assertTrue(a.maximumDrawdownPercent >= 0)
    }

    @Test fun higherFeesCannotIncreaseTheCashOfAClosedRoundTrip() {
        val data = DemoCandles.create(300)
        val free = BacktestEngine.run(data, StrategyConfig(feeBps = 0.0, slippageBps = 0.0))
        val costly = BacktestEngine.run(data, StrategyConfig(feeBps = 20.0, slippageBps = 10.0))
        assertTrue(free.trades.isNotEmpty())
        assertTrue(costly.finalEquity <= free.finalEquity + 1e-6)
    }

    @Test fun simultaneousStopAndTargetChoosesConservativeStop() {
        val data = (0 until 32).map { i ->
            val close = 100.0 - i
            val open = close + 0.3
            Candle(1_700_000_000_000L + i * 3_600_000L, open,
                if (i == 3) 120.0 else open + 1.0,
                if (i == 3) 80.0 else close - 1.0, close, 50.0)
        }
        val result = BacktestEngine.run(data, StrategyConfig(
            kind = StrategyKind.RSI_REVERSAL, fast = 2, slow = 3,
            rsiPeriod = 2, feeBps = 0.0, slippageBps = 0.0,
        ))
        assertTrue(result.trades.isNotEmpty())
        assertTrue(result.trades.first().reason.startsWith("حد ضرر"))
        assertTrue(result.trades.first().exitPrice < result.trades.first().entryPrice)
    }

    @Test fun configRejectsUnsafeInputs() {
        assertTrue(StrategyConfig(fast = 30, slow = 20).validate() != null)
        assertTrue(StrategyConfig(startingCapital = -10.0).validate() != null)
    }
}
