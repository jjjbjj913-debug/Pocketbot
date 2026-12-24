package com.pockettrader.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockettrader.app.trading.TradingEngine
import kotlin.math.abs

private val RaceGreen = Color(0xFF25D995)
private val RaceRed = Color(0xFFFF647C)
private val RaceGold = Color(0xFFFFD166)
private val RacePanel = Color(0xFF151C27)

@Composable
fun RaceLabScreen(engine: TradingEngine) {
    val candles by engine.chartCandles.collectAsState()
    val asset by engine.selectedAsset.collectAsState()
    val price by engine.price.collectAsState()
    val strength by engine.marketStrength.collectAsState()
    val trades by engine.trades.collectAsState()
    val points by engine.learningPoints.collectAsState()
    val learning by engine.learningStatus.collectAsState()
    val decision = engine.raceDecision()
    val completed = trades.filter { it.source.name == "AUTO" && it.status.name in setOf("WIN", "LOSS", "DRAW") }
    val wins = completed.count { it.status.name == "WIN" }
    val last = candles.takeLast(24)
    val change = if (last.size >= 2) last.last().close - last.first().open else 0.0
    val bend = if (last.isNotEmpty()) {
        val ranges = last.map { it.high - it.low }
        val avg = ranges.average().coerceAtLeast(1e-12)
        ((ranges.last() / avg) * 25).toInt().coerceIn(0, 100)
    } else 0
    val steer = when {
        last.size < 3 -> "WARMING UP"
        abs(change) < 1e-10 -> "HOLD STEADY"
        change > 0 -> "RIGHT · UPWARD MOMENTUM"
        else -> "LEFT · DOWNWARD MOMENTUM"
    }
    val steerColor = if (change >= 0) RaceGreen else RaceRed

    Column(Modifier.fillMaxSize().background(Color(0xFF0A0E14)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("NEURAL RACE LAB", color = RaceGold, fontWeight = FontWeight.Black, fontSize = 18.sp, letterSpacing = 1.2.sp)
                Text("LIVE MARKET DRIVING SIMULATOR", color = Color.LightGray, fontSize = 10.sp)
            }
            Surface(color = Color(0xFF12382B), shape = RoundedCornerShape(8.dp)) {
                Text("● LEARNING", color = RaceGreen, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = RacePanel), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TRACK · $asset", color = Color.White, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(price?.let { "%.5f".format(it) } ?: "WAITING", color = RaceGold, fontWeight = FontWeight.Bold)
                }
                Canvas(Modifier.fillMaxWidth().height(190.dp).background(Color(0xFF0B121B), RoundedCornerShape(12.dp))) {
                    val w = size.width
                    val h = size.height
                    val values = last.map { it.close }
                    if (values.size >= 2) {
                        val minV = values.minOrNull() ?: 0.0
                        val maxV = values.maxOrNull() ?: 1.0
                        val span = (maxV - minV).coerceAtLeast(1e-9)
                        val path = Path()
                        values.forEachIndexed { i, v ->
                            val x = 18f + (w - 36f) * i / (values.size - 1).toFloat()
                            val y = h - 22f - ((v - minV) / span).toFloat() * (h - 44f)
                            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        }
                        drawPath(path, Color(0xFF718096), style = Stroke(width = 28f, cap = StrokeCap.Round))
                        drawPath(path, Color(0xFF182536), style = Stroke(width = 21f, cap = StrokeCap.Round))
                        drawPath(path, RaceGreen, style = Stroke(width = 3f, cap = StrokeCap.Round))
                        val endX = w - 18f
                        val endY = h - 22f - ((values.last() - minV) / span).toFloat() * (h - 44f)
                        drawCircle(RaceGold, radius = 8f, center = Offset(endX, endY))
                        drawCircle(Color.White, radius = 3f, center = Offset(endX, endY))
                    } else {
                        drawLine(Color(0xFF344054), Offset(12f, h/2), Offset(w-12f, h/2), strokeWidth = 3f)
                    }
                }
                Text(if (last.size >= 2) "Road generated from ${last.size} latest live candles" else "Waiting for live candles to build the track…", color = Color.LightGray, fontSize = 11.sp)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = RacePanel), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("AI DRIVER · CURRENT STEERING", color = Color.LightGray, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                Text(steer, color = steerColor, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RaceMetric("BEND INTENSITY", "$bend%", RaceGold, Modifier.weight(1f))
                    RaceMetric("MARKET FORCE", "${strength?.score ?: 0}/100", Color.White, Modifier.weight(1f))
                }
                Text("Learner preference · ${decision.direction.label.uppercase()}", color = RaceGold, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RaceMetric("UP / CALL Q", "%.2f · %d samples".format(decision.callQ, decision.callSamples), RaceGreen, Modifier.weight(1f))
                    RaceMetric("DOWN / PUT Q", "%.2f · %d samples".format(decision.putQ, decision.putSamples), RaceRed, Modifier.weight(1f))
                }
                Text("Q values are learned from completed DEMO exploration trades. The displayed steering cue is a market visualization, not a guaranteed entry signal.", color = Color.LightGray, fontSize = 10.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RaceMetric("AI COMPLETED", "${completed.size}", Color.White, Modifier.weight(1f))
            RaceMetric("WINS", "$wins", RaceGreen, Modifier.weight(1f))
            RaceMetric("RL POINTS", "$points", RaceGold, Modifier.weight(1f))
        }
        Text(learning, color = Color.LightGray, fontSize = 11.sp)
        Text("Training loop: observe market → choose a direction → wait for trade settlement → reward or penalize the action → update Q-values. Keep AutoTrader on DEMO while training. This is reinforcement learning, not a promise of profitable trading.", color = Color(0xFFFFD9A0), fontSize = 11.sp)
    }
}

@Composable
private fun RaceMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = Color(0xFF101722))) {
        Column(Modifier.padding(9.dp)) {
            Text(label, color = Color.LightGray, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(value, color = color, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}
