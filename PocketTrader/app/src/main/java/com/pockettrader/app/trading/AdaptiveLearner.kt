package com.pockettrader.app.trading

import android.content.Context
import android.content.SharedPreferences
import com.pockettrader.app.protocol.TradeOutcome
import kotlin.math.roundToInt

/**
 * Lightweight on-device contextual bandit / Q-value learner.
 * It learns outcome reward for strategy + direction + market-strength bucket,
 * with DEMO and REAL observations stored separately.
 */
class AdaptiveLearner(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("adaptive_learning", Context.MODE_PRIVATE)

    data class Estimate(val samples: Int, val expectedWinRate: Int, val qValue: Double)

    fun stateKey(strategy: String, direction: String, strength: Int, isDemo: Boolean): String {
        val bucket = (strength.coerceIn(0, 100) / 10) * 10
        return "${if (isDemo) "DEMO" else "REAL"}|${strategy}|${direction}|${bucket}"
    }

    @Synchronized
    fun estimate(key: String): Estimate {
        val q = prefs.getFloat("$key.q", 0f).toDouble().takeIf { prefs.contains("$key.q") } ?: 0.0
        val n = prefs.getInt("$key.n", 0)
        // Neutral prior until there is evidence; q is a running reward in [-1,+1].
        val rate = if (n == 0) 50 else (((q + 1.0) / 2.0) * 100.0).roundToInt().coerceIn(0, 100)
        return Estimate(n, rate, q)
    }

    fun points(isDemo: Boolean): Int = prefs.getInt("points.${if (isDemo) "DEMO" else "REAL"}", 0)

    @Synchronized
    fun learn(key: String, outcome: TradeOutcome, isDemo: Boolean) {
        val old = estimate(key)
        val reward = when (outcome) {
            TradeOutcome.WIN -> 1.0
            TradeOutcome.LOSS -> -1.0
            TradeOutcome.DRAW -> 0.0
        }
        val alpha = 0.15
        val nextQ = old.qValue + alpha * (reward - old.qValue)
        val edit = prefs.edit().putFloat("$key.q", nextQ.toFloat()).putInt("$key.n", old.samples + 1)
        if (outcome == TradeOutcome.WIN) {
            val pointsKey = "points.${if (isDemo) "DEMO" else "REAL"}"
            edit.putInt(pointsKey, points(isDemo) + 1)
        }
        edit.apply()
    }

    /** Conservative guard: do not act on a context repeatedly shown to be poor. */
    fun shouldBlock(key: String): Boolean {
        val e = estimate(key)
        return e.samples >= 12 && e.expectedWinRate < 42
    }

    fun summary(): String {
        val entries = prefs.all.keys.filter { it.endsWith(".n") }
        val samples = entries.sumOf { (prefs.getInt(it, 0)) }
        return "RL LEARNER · $samples outcomes · ${points(true)} DEMO points · ${points(false)} REAL points"
    }
}
