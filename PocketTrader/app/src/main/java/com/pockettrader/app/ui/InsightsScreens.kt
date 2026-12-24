package com.pockettrader.app.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockettrader.app.protocol.ConnState
import com.pockettrader.app.trading.AccountType
import com.pockettrader.app.trading.BacktestResult
import com.pockettrader.app.trading.TradeStatus
import com.pockettrader.app.trading.TradingEngine
import com.pockettrader.app.trading.MarketScanRow
import com.pockettrader.app.protocol.Candle
import com.pockettrader.app.protocol.Direction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PanelCream = Color(0xFF151A23)
private val PanelInk = Color(0xFFF1F4F8)
private val PanelGreen = Color(0xFF22C55E)
private val PanelRed = Color(0xFFE05252)
private val PanelMuted = Color(0xFF8993A3)
private val PanelShadow = Color(0xFF10151D)
private val PanelGold = Color(0xFFF2C94C)
private val PanelBorder = Color(0xFF293241)
private val journalTime = SimpleDateFormat("dd MMM HH:mm:ss", Locale.getDefault())

@Composable
private fun InsightPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(bottom = 12.dp).background(PanelCream, MaterialTheme.shapes.large)
            .border(1.dp, PanelBorder, MaterialTheme.shapes.large).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PanelGold, letterSpacing = 1.sp)
        content()
    }
}

@Composable
private fun MetricTile(label: String, value: String, valueColor: Color = PanelInk, modifier: Modifier = Modifier) {
    Column(modifier.background(Color(0xFF1B222D), MaterialTheme.shapes.medium).border(1.dp, PanelBorder, MaterialTheme.shapes.medium).padding(10.dp)) {
        Text(label, color = PanelMuted, fontSize = 11.sp)
        Text(value, color = valueColor, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
    }
}


private val DeskBg = Color(0xFF080A0E)
private val DeskPanelColor = Color(0xFF11151C)
private val DeskGold = Color(0xFFFFC928)
private val DeskGreen = Color(0xFF31D58A)
private val DeskRed = Color(0xFFFF626B)
private val DeskMuted = Color(0xFF8993A3)

private fun strengthTint(score: Int): Color = when {
    score >= 75 -> DeskGreen
    score >= 50 -> DeskGold
    else -> DeskRed
}

@Composable
private fun DeskPanel(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().background(DeskPanelColor, MaterialTheme.shapes.medium)
        .border(1.dp, Color(0xFF29313D), MaterialTheme.shapes.medium).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), color = DeskGold, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp)
        content()
    }
}

@Composable
fun TradingDeskScreen(engine: TradingEngine, onOpenChart: () -> Unit) {
    val rows by engine.marketRows.collectAsStateWithLifecycle()
    val asset by engine.selectedAsset.collectAsStateWithLifecycle()
    val balance by engine.balance.collectAsStateWithLifecycle()
    val account by engine.account.collectAsStateWithLifecycle()
    val conn by engine.connState.collectAsStateWithLifecycle()
    val auto by engine.autoEnabled.collectAsStateWithLifecycle()
    val candles by engine.chartCandles.collectAsStateWithLifecycle()
    val trades by engine.trades.collectAsStateWithLifecycle()
    val signals by engine.signals.collectAsStateWithLifecycle()
    val closed = trades.filter { it.isDemo == (account == AccountType.DEMO) && it.status in setOf(TradeStatus.WIN, TradeStatus.LOSS, TradeStatus.DRAW) }
    val pnl = closed.sumOf { it.netProfit ?: 0.0 }
    val best = rows.firstOrNull { it.asset.isActive && it.strength != null }
    val active = rows.count { it.asset.isActive }
    val selected = rows.firstOrNull { it.asset.symbol == asset }
    Column(Modifier.fillMaxSize().background(DeskBg).verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("POCKETTRADER", color = DeskGold, fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.5.sp)
                Text("MARKET INTELLIGENCE  /  EXECUTION DESK", color = DeskMuted, fontSize = 9.sp, letterSpacing = 1.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (conn == ConnState.CONNECTED) "● CONNECTED" else "● ${conn.name.replace("_", " ")}",
                    color = if (conn == ConnState.CONNECTED) DeskGreen else DeskRed, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Text(account.name + "  ·  " + (if (auto) "AUTO ON" else "AUTO OFF"), color = DeskGold, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
        }
        DeskPanel("Account performance  ·  ${account.name}") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("BALANCE", color = DeskMuted, fontSize = 9.sp)
                    Text(balance?.let { "%.2f".format(it) } ?: "—", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("NET P&L", color = DeskMuted, fontSize = 9.sp)
                    Text("%+.2f".format(pnl), color = if (pnl >= 0) DeskGreen else DeskRed, fontSize = 21.sp, fontWeight = FontWeight.Black)
                }
                Column(Modifier.weight(1f)) {
                    Text("MARKETS", color = DeskMuted, fontSize = 9.sp)
                    Text("$active", color = DeskGold, fontSize = 21.sp, fontWeight = FontWeight.Black)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DeskMetric("SCANNED", rows.count { it.strength != null }.toString(), Modifier.weight(1f))
                DeskMetric("SIGNALS", signals.size.toString(), Modifier.weight(1f))
                DeskMetric("CLOSED", closed.size.toString(), Modifier.weight(1f))
                DeskMetric("WIN RATE", if (closed.isEmpty()) "—" else "${closed.count { it.status == TradeStatus.WIN } * 100 / closed.size}%", Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1.05f).height(212.dp).background(DeskPanelColor, MaterialTheme.shapes.medium)
                .border(1.dp, Color(0xFF29313D), MaterialTheme.shapes.medium), contentAlignment = Alignment.Center) {
                MarketWheel(rows)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("MARKET", color = DeskMuted, fontSize = 9.sp, letterSpacing = 1.5.sp)
                    Text("RADAR", color = DeskGold, fontSize = 18.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Text("$active PAIRS", color = DeskMuted, fontSize = 8.sp)
                }
            }
            Column(Modifier.weight(0.95f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DeskPanel("Strongest market bias") {
                    Text(best?.asset?.symbol ?: "SCANNING", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                    Text(best?.strength?.let { "${if (it.direction == Direction.CALL) "BUY" else "SELL"} BIAS  ·  ${it.label}" } ?: "Waiting for candles",
                        color = best?.strength?.let { strengthTint(it.score) } ?: DeskMuted, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(best?.strength?.let { "${it.score}/100 strength" } ?: "—", color = DeskGold, fontSize = 12.sp)
                    LinearProgressIndicator(progress = (best?.strength?.score ?: 0) / 100f, modifier = Modifier.fillMaxWidth().height(6.dp),
                        color = best?.strength?.let { strengthTint(it.score) } ?: DeskGold, trackColor = Color(0xFF303743))
                }
                Button(onClick = { engine.setAuto(!auto) }, modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = if (auto) DeskRed else DeskGreen, contentColor = Color(0xFF080A0E))) {
                    Text(if (auto) "STOP AUTO" else "START AUTO", fontWeight = FontWeight.Black, fontSize = 11.sp)
                }
                OutlinedButton(onClick = onOpenChart, modifier = Modifier.fillMaxWidth()) {
                    Text("OPEN TRADE", color = DeskGold, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        DeskPanel("Live market rankings  ·  strongest to weakest") {
            if (rows.none { it.strength != null }) {
                Text("Waiting for active-market candle history and live ticks. Keep the app connected to Pocket Option.", color = DeskMuted, fontSize = 11.sp)
            }
            rows.filter { it.asset.isActive }.take(12).forEachIndexed { index, row ->
                MarketRankRow(index + 1, row, selected = row.asset.symbol == asset) { engine.selectAsset(row.asset.symbol) }
            }
        }
        DeskPanel("Live price action  ·  $asset") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Selected market chart", color = DeskMuted, fontSize = 10.sp)
                Text(selected?.price?.let { "%.5f".format(it) } ?: "—", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            DeskCandleChart(candles)
        }
        DeskPanel("Execution tape  ·  latest trades") {
            val recent = trades.filter { it.isDemo == (account == AccountType.DEMO) }.take(7)
            if (recent.isEmpty()) Text("No trades yet. Auto execution will log each order and result here.", color = DeskMuted, fontSize = 11.sp)
            recent.forEach { trade ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (trade.direction == Direction.CALL) "BUY" else "SELL",
                        color = if (trade.direction == Direction.CALL) DeskGreen else DeskRed, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp)
                    Text("  ${trade.asset}", color = Color.White, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text(trade.status.name, color = when (trade.status) { TradeStatus.WIN -> DeskGreen; TradeStatus.LOSS, TradeStatus.FAILED -> DeskRed; else -> DeskGold }, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    trade.netProfit?.let { Text("  %+.2f".format(it), color = if (it >= 0) DeskGreen else DeskRed, fontSize = 10.sp) }
                }
            }
        }
        Text("Scores rank technical agreement, not win probability. Auto entries require a fresh strategy signal, strength of at least 65/100, payout and risk checks.",
            color = DeskMuted, fontSize = 9.sp)
    }
}

@Composable
private fun DeskMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.background(Color(0xFF1B222B), MaterialTheme.shapes.small).padding(7.dp)) {
        Text(label, color = DeskMuted, fontSize = 8.sp)
        Text(value, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
    }
}

@Composable
private fun MarketWheel(rows: List<MarketScanRow>) {
    val radar = rememberInfiniteTransition(label = "radar-scan")
    val sweep by radar.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing)),
        label = "radar-angle"
    )
    val pulse by radar.animateFloat(
        initialValue = 0.84f, targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(1350, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
        label = "radar-pulse"
    )
    Canvas(Modifier.size(198.dp)) {
        val cx = size.width / 2f; val cy = size.height / 2f
        val radius = size.minDimension * 0.46f
        drawCircle(Color(0xFF17140C), radius = radius)
        listOf(0.62f, 0.80f, 0.98f).forEach { r ->
            drawCircle(DeskGold.copy(alpha = if (r == 0.98f) 0.65f else 0.22f), radius * r, style = Stroke(width = if (r == 0.98f) 2.2f else 1f))
        }
        for (i in 0 until 48) {
            val angle = Math.PI * 2.0 * i / 48.0
            val inner = radius * if (i % 4 == 0) 0.78f else 0.88f
            val outer = radius * 0.96f
            drawLine(DeskGold.copy(alpha = if (i % 4 == 0) 0.75f else 0.22f),
                Offset(cx + kotlin.math.cos(angle).toFloat() * inner, cy + kotlin.math.sin(angle).toFloat() * inner),
                Offset(cx + kotlin.math.cos(angle).toFloat() * outer, cy + kotlin.math.sin(angle).toFloat() * outer),
                strokeWidth = if (i % 4 == 0) 2f else 1f)
        }
        // Rotating radar sector and sweep line, matching the animated circular scanner in the reference.
        rotate(sweep, pivot = Offset(cx, cy)) {
            drawArc(DeskGreen.copy(alpha = 0.13f), -24f, 24f, true,
                topLeft = Offset(cx - radius * 0.94f, cy - radius * 0.94f),
                size = Size(radius * 1.88f, radius * 1.88f))
            drawLine(DeskGreen.copy(alpha = 0.9f), Offset(cx, cy), Offset(cx, cy - radius * 0.94f), strokeWidth = 2.2f)
            drawCircle(DeskGreen.copy(alpha = 0.20f), radius = 7f, center = Offset(cx, cy - radius * 0.84f))
        }
        rows.filter { it.asset.isActive }.take(12).forEachIndexed { i, row ->
            val angle = Math.PI * 2.0 * i / 12.0 - Math.PI / 2.0
            val r = radius * 0.72f
            val score = row.strength?.score ?: 0
            drawCircle(if (row.strength == null) DeskMuted else strengthTint(score),
                radius = 3.5f + score / 35f,
                center = Offset(cx + kotlin.math.cos(angle).toFloat() * r, cy + kotlin.math.sin(angle).toFloat() * r))
        }
        drawCircle(DeskGold.copy(alpha = 0.18f), radius * 0.40f * pulse)
        drawCircle(DeskGold.copy(alpha = 0.95f), radius * 0.38f, style = Stroke(width = 2f))
        drawCircle(DeskGreen.copy(alpha = 0.7f), radius = 3f, center = Offset(cx, cy))
    }
}

@Composable
private fun MarketRankRow(rank: Int, row: MarketScanRow, selected: Boolean, onClick: () -> Unit) {
    val score = row.strength?.score
    val color = score?.let { strengthTint(it) } ?: DeskMuted
    val animatedScore by animateFloatAsState(targetValue = (score ?: 0) / 100f, animationSpec = tween(650), label = "rank-score")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(rank.toString().padStart(2, '0'), color = DeskMuted, fontSize = 9.sp, modifier = Modifier.width(24.dp))
        Column(Modifier.weight(1f)) {
            Text(row.asset.symbol + if (row.asset.isOtc) "  OTC" else "", color = if (selected) DeskGold else Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(row.lastSignal?.let { "SIGNAL: ${if (it.direction == Direction.CALL) "BUY" else "SELL"}" }
                ?: row.strength?.let { "${if (it.direction == Direction.CALL) "BUY" else "SELL"} BIAS  ·  ${it.label}" }
                ?: "Collecting candle data", color = color, fontSize = 9.sp)
        }
        Text(score?.let { "$it/100" } ?: "—", color = color, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.width(54.dp).height(5.dp).background(Color(0xFF303743), MaterialTheme.shapes.small)) {
            Box(Modifier.fillMaxWidth(animatedScore.coerceIn(0f, 1f)).fillMaxHeight().background(color, MaterialTheme.shapes.small))
        }
    }
}

@Composable
private fun DeskCandleChart(candles: List<Candle>) {
    Canvas(Modifier.fillMaxWidth().height(190.dp)) {
        val data = candles.takeLast(55)
        if (data.size < 2) return@Canvas
        val high = data.maxOf { it.high }; val low = data.minOf { it.low }
        val span = (high - low).takeIf { it > 0.0 } ?: 1.0
        fun y(v: Double) = size.height - (((v - low) / span).toFloat() * (size.height - 12f)) - 6f
        for (i in 1..4) {
            val yy = size.height * i / 5f
            drawLine(Color(0xFF29313D), Offset(0f, yy), Offset(size.width, yy), 1f)
        }
        val step = size.width / data.size
        data.forEachIndexed { i, c ->
            val x = step * (i + 0.5f)
            val color = if (c.close >= c.open) DeskGreen else DeskRed
            drawLine(color, Offset(x, y(c.high)), Offset(x, y(c.low)), 1.5f)
            val top = minOf(y(c.open), y(c.close))
            val bottom = maxOf(y(c.open), y(c.close))
            drawRect(color, Offset(x - step * 0.28f, top), Size(step * 0.56f, maxOf(2f, bottom - top)))
        }
    }
}


@Composable
fun HomeDashboard(
    engine: TradingEngine,
    onTrade: () -> Unit,
    onAnalyze: () -> Unit,
    onAuto: () -> Unit,
    onJournal: () -> Unit
) {
    val account by engine.account.collectAsStateWithLifecycle()
    val balance by engine.balance.collectAsStateWithLifecycle()
    val conn by engine.connState.collectAsStateWithLifecycle()
    val auto by engine.autoEnabled.collectAsStateWithLifecycle()
    val trades by engine.trades.collectAsStateWithLifecycle()
    val signals by engine.signals.collectAsStateWithLifecycle()
    val closed = trades.filter { it.isDemo == (account == AccountType.DEMO) && it.status in setOf(TradeStatus.WIN, TradeStatus.LOSS, TradeStatus.DRAW) }
    val wins = closed.count { it.status == TradeStatus.WIN }
    val pnl = closed.sumOf { it.netProfit ?: 0.0 }
    Column(Modifier.fillMaxSize().background(Color(0xFF090B10)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("POCKETTRADER", color = PanelGold, fontWeight = FontWeight.Black, fontSize = 17.sp, letterSpacing = 1.5.sp)
                Text("TRADING DESK  /  OVERVIEW", color = PanelMuted, fontSize = 10.sp, letterSpacing = 1.2.sp)
            }
            Surface(color = if (conn == ConnState.CONNECTED) Color(0xFF123326) else Color(0xFF30251A), shape = MaterialTheme.shapes.small) {
                Text(if (conn == ConnState.CONNECTED) "● LIVE" else "● OFFLINE", color = if (conn == ConnState.CONNECTED) PanelGreen else PanelGold, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        InsightPanel("Account equity  ·  " + account.name) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("AVAILABLE BALANCE", color = PanelMuted, fontSize = 10.sp, letterSpacing = 1.sp)
                    Text(balance?.let { "%.2f".format(it) } ?: "—", fontSize = 32.sp, fontWeight = FontWeight.Black, color = PanelInk)
                }
                Text(if (account == AccountType.REAL) "REAL ACCOUNT" else "DEMO ACCOUNT", color = if (account == AccountType.REAL) PanelRed else PanelGreen, fontWeight = FontWeight.Bold, fontSize = 10.sp)
            }
            HorizontalDivider(color = PanelBorder)
            Text(if (conn == ConnState.CONNECTED) "Connection active · Pocket Option feed connected" else "Connection · " + conn.name.replace("_", " ").lowercase(), color = if (conn == ConnState.CONNECTED) PanelGreen else PanelMuted, fontSize = 11.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile("CLOSED TRADES", closed.size.toString(), modifier = Modifier.weight(1f))
            MetricTile("WIN RATE", if (closed.isEmpty()) "—" else (wins * 100 / closed.size).toString() + "%", modifier = Modifier.weight(1f))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile("NET P/L", "%+.2f".format(pnl), if (pnl >= 0) PanelGreen else PanelRed, Modifier.weight(1f))
            MetricTile("LATEST SIGNALS", signals.size.toString(), modifier = Modifier.weight(1f))
        }
        InsightPanel("Execution engine") {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (auto) "AUTOTRADER ACTIVE" else "AUTOTRADER STANDBY", color = if (auto) PanelGreen else PanelMuted, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text("Strategy execution status", color = PanelMuted, fontSize = 11.sp)
                }
                Surface(color = if (auto) Color(0xFF123326) else Color(0xFF252B35), shape = MaterialTheme.shapes.small) {
                    Text(if (auto) "RUNNING" else "STOPPED", color = if (auto) PanelGreen else PanelMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
                }
            }
            Text("Signals are strategy-based and are not guaranteed. Review your risk limits before enabling real-money trading.", fontSize = 12.sp, color = PanelMuted)
            Button(onClick = onAuto, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = if (auto) PanelRed else PanelGreen)) {
                Text(if (auto) "OPEN AUTOTRADER / STOP" else "OPEN AUTOTRADER")
            }
        }
        InsightPanel("Workspace") {
            Button(onClick = onTrade, modifier = Modifier.fillMaxWidth().height(48.dp), colors = ButtonDefaults.buttonColors(containerColor = PanelGold, contentColor = Color(0xFF111318))) { Text("OPEN TRADING TERMINAL", fontWeight = FontWeight.Bold) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onAnalyze, modifier = Modifier.weight(1f).heightIn(min = 46.dp)) { Text("ANALYTICS", fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = onJournal, modifier = Modifier.weight(1f).heightIn(min = 46.dp)) { Text("JOURNAL", fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
fun AnalyzeScreen(engine: TradingEngine, onTrade: () -> Unit) {
    var section by rememberSaveable { mutableStateOf("Signals") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(PanelShadow).padding(horizontal = 8.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Signals", "Scanner", "Lab").forEach { item ->
                FilterChip(selected = section == item, onClick = { section = item }, label = { Text(item) })
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (section) {
                "Signals" -> SignalsScreen(engine)
                "Scanner" -> MarketScannerScreen(engine, onTrade)
                else -> StrategyLabScreen(engine)
            }
        }
    }
}

@Composable
fun MarketScannerScreen(engine: TradingEngine, onTrade: () -> Unit) {
    val rows by engine.marketRows.collectAsStateWithLifecycle()
    val selected by engine.selectedAsset.collectAsStateWithLifecycle()
    val active = rows.filter { it.asset.isActive }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0E13)).padding(14.dp)) {
        InsightPanel("Market scanner") {
            Text("All active Pocket Option markets are subscribed and ranked by live technical strength. Select a row to open its chart.", color = PanelMuted, fontSize = 12.sp)
            Text(active.size.toString() + " active markets · " + active.count { it.strength != null } + " with enough candle data",
                fontWeight = FontWeight.Bold)
        }
        LazyColumn {
            items(active, key = { it.asset.symbol }) { row ->
                MarketRankRow(active.indexOf(row) + 1, row, selected = row.asset.symbol == selected) {
                    engine.selectAsset(row.asset.symbol)
                    onTrade()
                }
            }
        }
    }
}

@Composable
fun StrategyLabScreen(engine: TradingEngine) {
    var result by remember { mutableStateOf<BacktestResult?>(null) }
    val asset by engine.selectedAsset.collectAsStateWithLifecycle()
    val cfg by engine.strategy.collectAsStateWithLifecycle()
    val counts by engine.candleCount.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
        InsightPanel("Strategy laboratory") {
            Text("Historical test for " + asset, fontWeight = FontWeight.Bold)
            Text(cfg.type.label + " · " + counts.first + " lower-timeframe candles loaded", color = PanelMuted, fontSize = 12.sp)
            Text("Configure the strategy below, then run a directional candle backtest using the locally loaded history.", fontSize = 12.sp, color = PanelMuted)
            Button(onClick = { result = engine.runBacktest() }, modifier = Modifier.fillMaxWidth()) { Text("RUN BACKTEST") }
        }
        result?.let { r ->
            InsightPanel("Backtest results") {
                Text(r.note, color = PanelMuted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("TRADES", r.trades.toString(), modifier = Modifier.weight(1f))
                    MetricTile("WIN RATE", if (r.trades == 0) "—" else "%.1f%%".format(r.winRate), modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("WINS", r.wins.toString(), PanelGreen, Modifier.weight(1f))
                    MetricTile("LOSSES", r.losses.toString(), PanelRed, Modifier.weight(1f))
                    MetricTile("DRAWS", r.draws.toString(), modifier = Modifier.weight(1f))
                }
                Text("This is a candle-based simulation, not a broker execution replay. It excludes payout, spread, latency and slippage.", fontSize = 11.sp, color = PanelMuted)
            }
        }
        InsightPanel("Strategy settings") { StrategyEditor(engine) }
    }
}

@Composable
fun JournalScreen(engine: TradingEngine) {
    val clipboard = LocalClipboardManager.current
    val trades by engine.trades.collectAsStateWithLifecycle()
    val account by engine.account.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("All") }
    val scoped = trades.filter { it.isDemo == (account == AccountType.DEMO) }
    val shown = scoped.filter {
        when (filter) {
            "Open" -> it.status == TradeStatus.OPEN || it.status == TradeStatus.PENDING
            "Closed" -> it.status in setOf(TradeStatus.WIN, TradeStatus.LOSS, TradeStatus.DRAW)
            else -> true
        }
    }
    val closed = scoped.filter { it.status in setOf(TradeStatus.WIN, TradeStatus.LOSS, TradeStatus.DRAW) }
    val net = closed.sumOf { it.netProfit ?: 0.0 }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        InsightPanel("Trade journal · " + account.name) {
            Text(scoped.size.toString() + " trades · " + closed.size + " closed", fontWeight = FontWeight.Bold)
            Text("Net result: " + "%+.2f".format(net), color = if (net >= 0) PanelGreen else PanelRed, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("All", "Open", "Closed").forEach { f -> FilterChip(filter == f, { filter = f }, { Text(f) }) }
            }
            OutlinedButton(onClick = {
                val csv = buildString {
                    appendLine("timestamp,account,asset,direction,amount,expiry_seconds,source,status,net_profit,note")
                    scoped.forEach { t ->
                        val values = listOf(
                            journalTime.format(Date(t.placedAtMs)),
                            if (t.isDemo) "DEMO" else "REAL",
                            t.asset,
                            t.direction.label,
                            t.amount.toString(),
                            t.expirySec.toString(),
                            t.source.name,
                            t.status.name,
                            t.netProfit?.toString() ?: "",
                            t.note ?: ""
                        )
                        appendLine(values.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" })
                    }
                }
                clipboard.setText(AnnotatedString(csv))
            }, modifier = Modifier.fillMaxWidth()) { Text("COPY JOURNAL AS CSV") }
        }
        if (shown.isEmpty()) {
            Text("No trades in this filter yet.", color = PanelMuted)
        } else {
            LazyColumn {
                items(shown, key = { it.requestId }) { trade ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).background(PanelCream, MaterialTheme.shapes.medium)
                        .border(1.dp, PanelBorder, MaterialTheme.shapes.medium).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(trade.asset + " · " + trade.direction.label.uppercase(), fontWeight = FontWeight.Bold)
                            Text("%.2f".format(trade.amount) + " · " + (if (trade.isDemo) "DEMO" else "REAL") + " · " + trade.source.name + " · " + trade.expirySec + "s", fontSize = 11.sp, color = PanelMuted)
                            Text(journalTime.format(Date(trade.placedAtMs)) + (trade.note?.let { " · " + it } ?: ""), fontSize = 10.sp, color = PanelMuted)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(trade.status.name, fontWeight = FontWeight.Bold, color = when (trade.status) {
                                TradeStatus.WIN -> PanelGreen
                                TradeStatus.LOSS, TradeStatus.FAILED -> PanelRed
                                else -> PanelInk
                            })
                            trade.netProfit?.let { Text("%+.2f".format(it), color = if (it >= 0) PanelGreen else PanelRed, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}
