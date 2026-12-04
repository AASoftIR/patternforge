package ir.aasoft.patternforge

import kotlin.test.*

class ReplayTest {
    private val sample = listOf(
        Candle(1000, 100.0, 110.0, 90.0, 100.0),
        Candle(2000, 120.0, 130.0, 115.0, 125.0),
        Candle(3000, 150.0, 160.0, 145.0, 155.0),
        Candle(4000, 160.0, 170.0, 150.0, 165.0),
    )
    @Test fun onlyRevealedCandlesAreAccessible() {
        val e = ReplayEngine(sample)
        val s = e.start(1)
        assertEquals(listOf(sample[0]), e.visible(s))
        val next = e.advance(s)
        assertEquals(sample.take(2), e.visible(next))
        assertEquals(sample[1], e.current(next))
        assertEquals(listOf(sample[1]), e.visible(next, 1))
    }
    @Test fun ordersFillAtNextOpenAndFeesAreIncluded() {
        val e = ReplayEngine(sample, 1000.0, 100.0, 100.0)
        val queued = e.queue(e.start(1), ReplayOrder.BUY, 100.0)
        assertNull(queued.position)
        assertEquals(1000.0, queued.cash)
        val bought = e.advance(queued)
        val units = 1000.0 / (120.0 * 1.01 * 1.01)
        assertEquals(120.0 * 1.01, bought.position!!.price, 1e-9)
        assertEquals(units, bought.position!!.units, 1e-9)
        assertEquals(0.0, bought.cash, 1e-9)
        assertEquals(2000L, bought.fills.single().time)
        val sold = e.advance(e.queue(bought, ReplayOrder.SELL))
        val expected = 150.0 * 0.99 * units * 0.99
        assertEquals(expected, sold.cash, 1e-9)
        assertEquals(expected - 1000.0, e.realized(sold), 1e-9)
        assertNull(sold.position)
        assertEquals(expected, e.equity(sold), 1e-9)
        assertTrue(e.csv(sold).contains("3000,SELL,"))
    }
    @Test fun cancelAndRejectInvalidOrders() {
        val e = ReplayEngine(sample)
        val s = e.start(1)
        assertEquals(s, e.queue(s, ReplayOrder.SELL))
        assertEquals(s, e.queue(s, ReplayOrder.BUY, Double.NaN))
        val pending = e.queue(s, ReplayOrder.BUY)
        assertEquals(pending, e.queue(pending, ReplayOrder.BUY))
        assertTrue(e.advance(e.cancel(pending)).fills.isEmpty())
    }
    @Test fun finalOpenPositionIsMarkedNotForceClosed() {
        val e = ReplayEngine(sample, 1000.0, 0.0, 0.0)
        val bought = e.advance(e.queue(e.start(3), ReplayOrder.BUY, 50.0))
        assertTrue(e.finished(bought))
        assertNotNull(bought.position)
        assertEquals(500.0 + 500.0 / 160.0 * 165.0, e.equity(bought), 1e-9)
        assertEquals(bought, e.advance(bought))
        assertEquals(bought, e.queue(bought, ReplayOrder.SELL))
    }
    @Test fun invalidHistoryRejectedAndStartIsBounded() {
        assertFailsWith<IllegalArgumentException> { ReplayEngine(sample.reversed()) }
        assertFailsWith<IllegalArgumentException> { ReplayEngine(sample.take(1)) }
        val e = ReplayEngine(sample)
        assertEquals(1, e.start(-100).revealed)
        assertEquals(3, e.start(100).revealed)
    }
    @Test fun replayWindowIsBoundedForLargeHistory() {
        val history = (1..50_000).map { i -> Candle(i.toLong(), 100.0, 101.0, 99.0, 100.0) }
        val e = ReplayEngine(history)
        val s = e.start(49_000)
        assertEquals(240, e.visible(s).size)
        assertEquals(49_000L, e.visible(s).last().time)
        assertEquals(320, e.visible(s, 5000).size)
    }
    @Test fun fractionalPinchGesturesAccumulate() {
        val zoom = ZoomAccumulator()
        var viewport = ChartViewport(12, 300)
        repeat(12) { viewport = zoom.consume(0.99f, viewport, 300, 0.5f) }
        assertTrue(viewport.bars > 12)
        repeat(30) { viewport = zoom.consume(1.02f, viewport, 300, 0.5f) }
        assertEquals(12, viewport.bars)
        assertEquals(viewport, zoom.consume(Float.NaN, viewport, 300, 0.5f))
    }
}
