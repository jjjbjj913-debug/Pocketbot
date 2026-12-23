package com.pockettrader.app.ui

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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
    val assets by engine.assets.collectAsStateWithLifecycle()
    val signals by engine.signals.collectAsStateWithLifecycle()
    val selected by engine.selectedAsset.collectAsStateWithLifecycle()
    val ordered = assets.sortedWith(compareByDescending<com.pockettrader.app.protocol.Asset> { it.isActive }.thenByDescending { it.payout }.thenBy { it.name })
    Column(Modifier.fillMaxSize().background(Color(0xFF0B0E13)).padding(14.dp)) {
        InsightPanel("Market scanner") {
            Text("Markets are ranked by availability and payout. Live strategy signals currently run on the selected chart market only.", color = PanelMuted, fontSize = 12.sp)
            Text(ordered.size.toString() + " markets discovered · " + ordered.count { it.isActive } + " active", fontWeight = FontWeight.Bold)
        }
        LazyColumn {
            items(ordered, key = { it.symbol }) { asset ->
                val signal = if (asset.symbol == selected) signals.firstOrNull { it.asset == asset.symbol } else null
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp).background(PanelCream, MaterialTheme.shapes.medium)
                        .border(1.dp, if (asset.symbol == selected) PanelGold else PanelBorder, MaterialTheme.shapes.medium)
                        .clickable { engine.selectAsset(asset.symbol); onTrade() }.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(asset.name, fontWeight = FontWeight.Bold, color = PanelInk)
                        Text(asset.symbol + if (asset.isOtc) " · OTC" else "", color = PanelMuted, fontSize = 11.sp)
                        Text(if (signal != null) signal.direction.label.uppercase() + " · " + signal.strategy.label else if (asset.symbol == selected) "Selected · waiting for setup" else "Select to load live candles", color = if (signal?.direction?.name == "CALL") PanelGreen else if (signal != null) PanelRed else PanelMuted, fontSize = 11.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (asset.isActive) asset.payout.toString() + "%" else "CLOSED", fontWeight = FontWeight.ExtraBold, color = if (asset.isActive) PanelGreen else PanelMuted)
                        Text(if (asset.symbol == selected) "SELECTED" else "OPEN", fontSize = 10.sp, color = PanelMuted)
                    }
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
