package com.pockettrader.app

import com.pockettrader.app.trading.RiskConfig
import com.pockettrader.app.trading.RiskManager
import org.junit.Assert.*
import org.junit.Test

class RiskManagerTest {
    private val day = "2026-11-27"

    @Test fun sessionTradesUnlimitedButOpenTradeSlotStillApplies() {
        val r = RiskManager(RiskConfig(stake = 1.0, maxTradesPerSession = 2, dailyStopLoss = 0.0, dailyTakeProfit = 0.0))
        repeat(10) {
            assertNull(r.blockReason(day))
            r.onOpened()
            assertEquals("A trade is still open", r.blockReason(day))
            r.onClosed(0.9, day)
            assertNull(r.blockReason(day))
        }
        // Session trade count must not stop further trades.
        assertEquals(10, r.state.sessionTrades)
        r.resetSession()
        assertNull(r.blockReason(day))
    }

    @Test fun lossLimitsDisabledButTakeProfitStillWorks() {
        val losses = RiskManager(RiskConfig(
            stake = 5.0, maxTradesPerSession = 2,
            dailyStopLoss = 1.0, dailyTakeProfit = 0.0, maxConsecutiveLosses = 1
        ))
        repeat(5) {
            assertNull(losses.blockReason(day))
            losses.onOpened()
            losses.onClosed(-5.0, day)
        }
        // Loss thresholds and session trade caps are ignored, while outcomes remain recorded.
        assertEquals(-25.0, losses.state.dailyPnl, 0.0001)
        assertEquals(5, losses.state.consecutiveLosses)
        assertEquals(5, losses.state.sessionTrades)
        assertNull(losses.blockReason(day))

        val tp = RiskManager(RiskConfig(stake = 1.0, dailyTakeProfit = 1.5, dailyStopLoss = 0.0))
        tp.onOpened(); tp.onClosed(0.9, day); tp.onOpened(); tp.onClosed(0.9, day)
        assertTrue(tp.blockReason(day)!!.startsWith("Daily take-profit"))
    }

    @Test fun rejectedOrderFreesSlotAndLateSignal() {
        val r = RiskManager(RiskConfig(maxTradesPerSession = 1, maxSignalDelaySec = 3))
        r.onOpened(); r.onRejected(); assertNull(r.blockReason(day))
        assertFalse(r.isLate(100, 102.5)); assertTrue(r.isLate(100, 103.5))
    }
}
