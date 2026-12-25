package com.pockettrader.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockettrader.app.protocol.ConnState
import com.pockettrader.app.protocol.Direction
import com.pockettrader.app.protocol.SsidParser
import com.pockettrader.app.signals.StrategyType
import com.pockettrader.app.signals.TrendTrigger
import com.pockettrader.app.trading.AccountType
import com.pockettrader.app.trading.TradeStatus
import com.pockettrader.app.trading.TradingEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Green = Color(0xFF2E7D32)
private val BgCream = Color(0xFF0B0E13)
private val SurfaceWhite = Color(0xFF151A23)
private val SurfaceAlt = Color(0xFF10151D)
private val InkDark = Color(0xFFF1F4F8)
private val MutedText = Color(0xFF8993A3)
private val GreenBuy = Color(0xFF16A36A)
private val RedSell = Color(0xFFE05252)
private val GoldAccent = Color(0xFFF2C94C)
private val SkySoft = Color(0xFFDCEEFF)

@Composable
private fun TactilePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(SurfaceWhite, androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
            .border(1.dp, Color(0xFF293241), androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp), content = content
    )
}

@Composable
private fun TactileTradeButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Box(
        modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(color).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 15.sp) }
}

private val Red = Color(0xFFE05252)
private val hms = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

enum class Tab(val label: String) { DESK("Desk"), HOME("Home"), TRADE("Trade"), ANALYZE("Analyze"), RACE("Race AI"), AUTO("Auto"), LOG("Journal"), ACCOUNT("Account") }

enum class PlatformMode { POCKET_OPTION, MT5 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(engine: TradingEngine) {
    var tab by rememberSaveable { mutableStateOf(Tab.ACCOUNT.takeIf { !engine.sessions.value.first && !engine.sessions.value.second } ?: Tab.DESK) }
    var platformMode by rememberSaveable { mutableStateOf(PlatformMode.POCKET_OPTION) }
    var showWebLogin by remember { mutableStateOf(false) }
    var confirmReal by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val conn by engine.connState.collectAsStateWithLifecycle()
    val account by engine.account.collectAsStateWithLifecycle()
    val balance by engine.balance.collectAsStateWithLifecycle()
    val auto by engine.autoEnabled.collectAsStateWithLifecycle()

    LaunchedEffect(platformMode) {
        if (platformMode == PlatformMode.MT5) engine.disconnect()
    }
    LaunchedEffect(platformMode, showWebLogin) {
        com.pockettrader.app.PipController.mt5TerminalVisible =
            platformMode == PlatformMode.MT5 && showWebLogin
    }

    if (showWebLogin) {
        LoginWebViewScreen(
            onCaptured = { engine.saveSession(it) },
            onClose = { showWebLogin = false },
            isMt5 = platformMode == PlatformMode.MT5,
            onPlatformChange = { platformMode = it }
        )
        return
    }

    if (confirmReal) {
        AlertDialog(
            onDismissRequest = { confirmReal = false },
            title = { Text("Switch to REAL money?") },
            text = { Text("Trades on the Real account use your real balance and can lose it. Manual and autotrader orders will be real. Continue?") },
            confirmButton = { TextButton(onClick = { confirmReal = false; message = engine.switchAccount(AccountType.REAL) }) { Text("Yes, use Real", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmReal = false }) { Text("Stay on Demo") } },
        )
    }
    message?.let { m -> AlertDialog(onDismissRequest = { message = null }, confirmButton = { TextButton(onClick = { message = null }) { Text("OK") } }, text = { Text(m) }) }

    Scaffold(
        containerColor = BgCream,
        topBar = {
            Column(Modifier.background(Color(0xFF10151D)).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("POCKETTRADER", fontWeight = FontWeight.ExtraBold, color = GoldAccent, fontSize = 17.sp, letterSpacing = 1.4.sp)
                        if (platformMode == PlatformMode.MT5) {
                            Text("MT5  ·  terminal mode  ·  Pocket Option feed disconnected", fontSize = 12.sp, color = MutedText)
                        } else {
                            Text("${account.name}  ·  ${connLabel(conn)}  ·  Balance ${balance?.let { "%.2f".format(it) } ?: "--"}", fontSize = 12.sp, color = MutedText)
                        }
                    }
                    if (platformMode == PlatformMode.POCKET_OPTION) {
                        SingleChoiceSegmentedButtonRow {
                            SegmentedButton(selected = account == AccountType.DEMO, onClick = { message = engine.switchAccount(AccountType.DEMO) },
                                shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Demo") }
                            SegmentedButton(selected = account == AccountType.REAL, onClick = { if (account != AccountType.REAL) confirmReal = true },
                                shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Real") }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("PLATFORM", color = MutedText, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp))
                    SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                        SegmentedButton(
                            selected = platformMode == PlatformMode.POCKET_OPTION,
                            onClick = { platformMode = PlatformMode.POCKET_OPTION },
                            shape = SegmentedButtonDefaults.itemShape(0, 2)
                        ) { Text("Pocket Option") }
                        SegmentedButton(
                            selected = platformMode == PlatformMode.MT5,
                            onClick = { platformMode = PlatformMode.MT5 },
                            shape = SegmentedButtonDefaults.itemShape(1, 2)
                        ) { Text("MT5") }
                    }
                }
                if (auto) {
                    Button(onClick = { engine.emergencyStop() }, colors = ButtonDefaults.buttonColors(containerColor = Red),
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(52.dp)) {
                        Text("STOP AUTOTRADER", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        bottomBar = {
            var showMoreTabs by remember { mutableStateOf(false) }
            val moreTabs = listOf(Tab.HOME, Tab.RACE, Tab.LOG, Tab.ACCOUNT)
            NavigationBar(
                modifier = Modifier.navigationBarsPadding(),
                containerColor = Color(0xFF10151D),
                contentColor = Color(0xFFE8EDF4),
                tonalElevation = 8.dp
            ) {
                listOf(Tab.DESK, Tab.TRADE, Tab.ANALYZE, Tab.AUTO).forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t; showMoreTabs = false },
                        alwaysShowLabel = true,
                        label = { Text(t.label, maxLines = 1, fontSize = 10.sp) },
                        icon = {
                            Icon(when (t) {
                                Tab.DESK -> Icons.Default.Dashboard
                                Tab.TRADE -> Icons.Default.ShowChart
                                Tab.ANALYZE -> Icons.Default.QueryStats
                                else -> Icons.Default.SmartToy
                            }, contentDescription = t.label)
                        }
                    )
                }
                NavigationBarItem(
                    selected = tab in moreTabs,
                    onClick = { showMoreTabs = true },
                    alwaysShowLabel = true,
                    label = { Text("More", maxLines = 1, fontSize = 10.sp) },
                    icon = {
                        Box {
                            Icon(Icons.Default.MoreHoriz, contentDescription = "More tabs")
                            DropdownMenu(
                                expanded = showMoreTabs,
                                onDismissRequest = { showMoreTabs = false },
                                modifier = Modifier.background(Color(0xFF151A23))
                            ) {
                                moreTabs.forEach { t ->
                                    DropdownMenuItem(
                                        text = { Text(t.label, color = Color(0xFFE8EDF4)) },
                                        leadingIcon = {
                                            Icon(when (t) {
                                                Tab.HOME -> Icons.Default.Home
                                                Tab.RACE -> Icons.Default.SmartToy
                                                Tab.LOG -> Icons.Default.List
                                                else -> Icons.Default.AccountCircle
                                            }, contentDescription = null)
                                        },
                                        onClick = { tab = t; showMoreTabs = false }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().background(BgCream)) {
            if (platformMode == PlatformMode.MT5) {
                Mt5ModeScreen(onOpenTerminal = { showWebLogin = true })
            } else when (tab) {
                Tab.DESK -> TradingDeskScreen(engine) { tab = Tab.TRADE }
                Tab.HOME -> HomeDashboard(
                    engine,
                    onTrade = { tab = Tab.TRADE },
                    onAnalyze = { tab = Tab.ANALYZE },
                    onAuto = { tab = Tab.AUTO },
                    onJournal = { tab = Tab.LOG }
                )
                Tab.TRADE -> TradeScreen(engine) { message = it }
                Tab.ANALYZE -> AnalyzeScreen(engine) { tab = Tab.TRADE }
                Tab.RACE -> RaceLabScreen(engine)
                Tab.AUTO -> AutoScreen(engine) { message = it }
                Tab.LOG -> JournalScreen(engine)
                Tab.ACCOUNT -> AccountScreen(engine, onWebLogin = { showWebLogin = true }) { message = it }
            }
        }
    }
}

@Composable
private fun Mt5ModeScreen(onOpenTerminal: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        Modifier.fillMaxSize().background(Color(0xFF090B10)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("MT5 TRADING TERMINAL", color = GoldAccent, fontWeight = FontWeight.Black, fontSize = 17.sp)
        TactilePanel {
            Text("MT5 MODE IS ISOLATED", color = GreenBuy, fontWeight = FontWeight.Bold)
            Text("Pocket Option has been disconnected. Its balance, symbols, prices, signals and orders are not used in this mode.", color = InkDark, fontSize = 13.sp)
        }
        Button(onClick = onOpenTerminal, modifier = Modifier.fillMaxWidth().height(54.dp)) {
            Text("CONNECT TO MT5 MARKET")
        }
        OutlinedButton(
            onClick = { context.startActivity(android.content.Intent(context, com.pockettrader.app.floatbot.FloatBotSetupActivity::class.java)) },
            modifier = Modifier.fillMaxWidth().height(50.dp)
        ) { Text("OPEN FLOATING MT5 BOT") }
        TactilePanel {
            Text("TERMINAL CONNECTION", color = GoldAccent, fontWeight = FontWeight.Bold)
            Text("The Deriv MT5 web terminal opens separately inside the app. Sign in there with your MT5 login ID, password and server.", color = InkDark, fontSize = 13.sp)
            Text("The app's MT5 balance, live market feed, chart scanner and order execution are not yet connected to that terminal. No trades can be placed from the Pocket Option engine in MT5 mode.", color = MutedText, fontSize = 12.sp)
        }
    }
}

private fun connLabel(c: ConnState) = when (c) {
    ConnState.DISCONNECTED -> "offline"; ConnState.CONNECTING -> "connecting…"; ConnState.AUTHENTICATING -> "signing in…"
    ConnState.CONNECTED -> "live"; ConnState.AUTH_FAILED -> "session rejected"
}

// ---------------------------------------------------------------- Trade
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TradeScreen(engine: TradingEngine, onMessage: (String) -> Unit) {
    val assets by engine.assets.collectAsStateWithLifecycle()
    val asset by engine.selectedAsset.collectAsStateWithLifecycle()
    val price by engine.price.collectAsStateWithLifecycle()
    val conn by engine.connState.collectAsStateWithLifecycle()
    val account by engine.account.collectAsStateWithLifecycle()
    var amount by rememberSaveable { mutableStateOf("1") }
    var expiry by rememberSaveable { mutableStateOf(60) }
    var filter by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<Direction?>(null) }
    val current = assets.firstOrNull { it.symbol == asset }

    pending?.let { dir ->
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text("Confirm REAL trade") },
            text = { Text("${dir.label} $asset, amount $amount, expiry ${expiry}s on your REAL account.") },
            confirmButton = { TextButton(onClick = { pending = null; engine.placeManual(dir, amount.toDoubleOrNull() ?: 0.0, expiry)?.let(onMessage) }) { Text("Place real trade", color = Red) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } })
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF090B10)).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TRADING TERMINAL", color = GoldAccent, fontWeight = FontWeight.Black, fontSize = 15.sp, letterSpacing = 1.2.sp)
                Text("LIVE MARKET EXECUTION", color = MutedText, fontSize = 10.sp, letterSpacing = 1.sp)
            }
            Surface(color = if (conn == ConnState.CONNECTED) Color(0xFF123326) else Color(0xFF30251A), shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)) {
                Text(if (conn == ConnState.CONNECTED) "● CONNECTED" else "● OFFLINE", color = if (conn == ConnState.CONNECTED) GreenBuy else GoldAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        TactilePanel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("SELECTED MARKET", color = MutedText, fontSize = 10.sp, letterSpacing = 1.sp)
                    Text(current?.name ?: asset, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = InkDark)
                    Text(asset, fontSize = 11.sp, color = MutedText)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("LIVE PRICE", color = MutedText, fontSize = 10.sp)
                    Text(price?.let { "%.5f".format(it) } ?: "—", color = GoldAccent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Payout ${current?.payout?.let { "$it%" } ?: "—"}", color = GreenBuy, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        if (conn != ConnState.CONNECTED) {
            OutlinedButton(onClick = { engine.connect()?.let(onMessage) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("CONNECT TO MARKET") }
        }
        Spacer(Modifier.height(10.dp))
        TactilePanel {
            Text("TRADE SIZE & EXPIRY", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MutedText)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(amount, { amount = it.filter { c -> c.isDigit() || c == '.' } }, label = { Text("Amount") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true)
                ExpiryPicker(expiry) { expiry = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TactileTradeButton("▲ HIGHER", GreenBuy, Modifier.weight(1f)) {
                    if (conn == ConnState.CONNECTED) {
                        if (account == AccountType.REAL) pending = Direction.CALL
                        else engine.placeManual(Direction.CALL, amount.toDoubleOrNull() ?: 0.0, expiry)?.let(onMessage)
                    }
                }
                TactileTradeButton("▼ LOWER", RedSell, Modifier.weight(1f)) {
                    if (conn == ConnState.CONNECTED) {
                        if (account == AccountType.REAL) pending = Direction.PUT
                        else engine.placeManual(Direction.PUT, amount.toDoubleOrNull() ?: 0.0, expiry)?.let(onMessage)
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("AVAILABLE MARKETS", color = GoldAccent, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.1.sp, modifier = Modifier.padding(vertical = 8.dp))
        OutlinedTextField(filter, { filter = it }, label = { Text("Search markets") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            items(assets.filter { filter.isBlank() || it.name.contains(filter, true) || it.symbol.contains(filter, true) }, key = { it.symbol }) { a ->
                Row(Modifier.fillMaxWidth().clickable { engine.selectAsset(a.symbol) }
                    .background(if (a.symbol == asset) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                    .padding(vertical = 10.dp, horizontal = 10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name + if (a.isOtc) "  ·  OTC" else "", color = InkDark, fontWeight = FontWeight.SemiBold)
                        Text(a.symbol, color = MutedText, fontSize = 10.sp)
                    }
                    Text(if (a.isActive) "${a.payout}% PAYOUT" else "CLOSED", fontWeight = FontWeight.Bold, color = if (a.isActive) GreenBuy else MutedText, fontSize = 11.sp)
                }
            }
        }
    }
}

val EXPIRIES = listOf(5, 15, 30, 60, 120, 180, 300, 600, 900, 1800, 3600)
fun expiryLabel(s: Int) = if (s < 60) "${s}s" else if (s < 3600) "${s / 60}m" else "${s / 3600}h"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpiryPicker(value: Int, options: List<Int> = EXPIRIES, label: String = "Expiry", onChange: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(expiryLabel(value), {}, readOnly = true, label = { Text(label) },
            modifier = Modifier.menuAnchor().width(130.dp), trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
        ExposedDropdownMenu(open, { open = false }) {
            options.forEach { e -> DropdownMenuItem(text = { Text(expiryLabel(e)) }, onClick = { onChange(e); open = false }) }
        }
    }
}

// ---------------------------------------------------------------- Signals
@Composable
fun SignalsScreen(engine: TradingEngine) {
    val signals by engine.signals.collectAsStateWithLifecycle()
    val cfg by engine.strategy.collectAsStateWithLifecycle()
    val asset by engine.selectedAsset.collectAsStateWithLifecycle()
    val counts by engine.candleCount.collectAsStateWithLifecycle()
    val strength by engine.marketStrength.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        strength?.let { s ->
            val strengthColor = when { s.score >= 80 -> GreenBuy; s.score >= 60 -> GoldAccent; else -> RedSell }
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = SurfaceWhite)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("LIVE MARKET STRENGTH · $asset", color = MutedText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("${s.direction.label.uppercase()} · ${s.label}", color = strengthColor, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                        Text("${s.score}/100", color = strengthColor, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                    }
                    LinearProgressIndicator(progress = s.score / 100f, modifier = Modifier.fillMaxWidth().height(9.dp), color = strengthColor, trackColor = SurfaceAlt)
                    Text(s.reason, color = MutedText, fontSize = 12.sp)
                    Text("Green = strongest agreement · red = weakest agreement. Score is not a win probability.", color = MutedText, fontSize = 10.sp)
                }
            }
        } ?: Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = SurfaceWhite)) {
            Column(Modifier.padding(14.dp)) {
                Text("SCANNING $asset", color = GoldAccent, fontWeight = FontWeight.Bold)
                Text("Waiting for enough live candles to calculate market strength.", color = MutedText, fontSize = 12.sp)
            }
        }
        Text("Strategy-based signals. Not guaranteed. Past results do not predict future results.", color = Color(0xFFFFB300), fontSize = 13.sp)
        Text("${cfg.type.label} on $asset · ${expiryLabel(cfg.timeframeSec)} candles · HTF ${expiryLabel(cfg.higherTimeframeSec)} · trade expiry 5s", fontSize = 13.sp)
        Text("Candles loaded: ${counts.first} signal-TF, ${counts.second} higher-TF", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(8.dp))
        StrategyEditor(engine)
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        if (signals.isEmpty()) Text("No signals yet. Signals are checked at candle close across subscribed active markets.")
        LazyColumn {
            items(signals, key = { "${it.asset}-${it.id}" }) { s ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(10.dp)) {
                        Text("${s.direction.label.uppercase()} ${s.asset}", fontWeight = FontWeight.Bold, color = if (s.direction == Direction.CALL) Green else Red)
                        Text("Enter ${hms.format(Date(s.entryAtSec * 1000))} · trade expiry 5s · emitted ${hms.format(Date(s.emittedAtMs))}", fontSize = 13.sp)
                        Text("${s.strategy.label}: ${s.reason}", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StrategyEditor(engine: TradingEngine) {
    val cfg by engine.strategy.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    Column {
        ExposedDropdownMenuBox(open, { open = it }) {
            OutlinedTextField(cfg.type.label, {}, readOnly = true, label = { Text("Strategy") },
                modifier = Modifier.menuAnchor().fillMaxWidth(), trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) })
            ExposedDropdownMenu(open, { open = false }) {
                StrategyType.entries.forEach { t -> DropdownMenuItem(text = { Text(t.label) }, onClick = {
                    val next = if (t == StrategyType.SCALP_MOMENTUM) cfg.copy(type = t, timeframeSec = 5, higherTimeframeSec = 60, expirySec = 15)
                        else cfg.copy(type = t)
                    engine.updateStrategy(next); open = false
                }) }
            }
        }
        Text(cfg.type.description, fontSize = 12.sp, color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ExpiryPicker(cfg.timeframeSec, listOf(5, 15, 30, 60, 300, 900), "Candles") { engine.updateStrategy(cfg.copy(timeframeSec = it)) }
            ExpiryPicker(cfg.higherTimeframeSec, listOf(60, 300, 900, 1800, 3600, 14400), "Trend TF") { engine.updateStrategy(cfg.copy(higherTimeframeSec = it)) }
        }
        Text("TRADE EXPIRY · FIXED 5 SECONDS", color = GreenBuy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Hide parameters" else "More parameters") }
        if (expanded) {
            NumField("Trend EMA period (higher TF)", cfg.htfEmaPeriod.toDouble()) { engine.updateStrategy(cfg.copy(htfEmaPeriod = it.toInt().coerceAtLeast(2))) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Trend trigger: ")
                TrendTrigger.entries.forEach { t -> FilterChip(cfg.trendTrigger == t, { engine.updateStrategy(cfg.copy(trendTrigger = t)) }, { Text(t.name) }, Modifier.padding(end = 6.dp)) }
            }
            NumField("RSI oversold", cfg.rsiOversold) { engine.updateStrategy(cfg.copy(rsiOversold = it)) }
            NumField("RSI overbought", cfg.rsiOverbought) { engine.updateStrategy(cfg.copy(rsiOverbought = it)) }
            NumField("ADX trend level", cfg.adxTrend) { engine.updateStrategy(cfg.copy(adxTrend = it)) }
            NumField("ADX range level", cfg.adxRange) { engine.updateStrategy(cfg.copy(adxRange = it)) }
            NumField("Breakout tick-volume multiple", cfg.volumeMult) { engine.updateStrategy(cfg.copy(volumeMult = it)) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(cfg.requireVolume, { engine.updateStrategy(cfg.copy(requireVolume = it)) })
                Text("  Require tick-volume surge for breakouts (tick count is a volume proxy)", fontSize = 12.sp)
            }
            NumField("Minimum payout %", cfg.minPayout.toDouble()) { engine.updateStrategy(cfg.copy(minPayout = it.toInt())) }
        }
    }
}

@Composable
fun NumField(label: String, value: Double, onChange: (Double) -> Unit) {
    var text by remember(value) { mutableStateOf(if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()) }
    OutlinedTextField(text, { t -> text = t; t.toDoubleOrNull()?.let(onChange) }, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
}

// ---------------------------------------------------------------- Auto
@Composable
fun AutoScreen(engine: TradingEngine, onMessage: (String) -> Unit) {
    val auto by engine.autoEnabled.collectAsStateWithLifecycle()
    val status by engine.autoStatus.collectAsStateWithLifecycle()
    val risk by engine.risk.collectAsStateWithLifecycle()
    val rs by engine.riskState.collectAsStateWithLifecycle()
    val account by engine.account.collectAsStateWithLifecycle()
    val conn by engine.connState.collectAsStateWithLifecycle()
    val cfg by engine.strategy.collectAsStateWithLifecycle()
    val points by engine.learningPoints.collectAsStateWithLifecycle()
    val learningStatus by engine.learningStatus.collectAsStateWithLifecycle()
    var confirmRealAuto by remember { mutableStateOf(false) }
    if (confirmRealAuto) {
        AlertDialog(onDismissRequest = { confirmRealAuto = false },
            title = { Text("Autotrade with REAL money?") },
            text = { Text("The autotrader will place real trades of ${"%.2f".format(risk.stake)} each without asking, until a limit is hit or you press STOP. Signals are not guaranteed.") },
            confirmButton = { TextButton(onClick = { confirmRealAuto = false; engine.setAuto(true) }) { Text("Start on Real", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmRealAuto = false }) { Text("Cancel") } })
    }
    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("Autotrader executes signals from: ${cfg.type.label}", fontWeight = FontWeight.Bold)
        Text("Status: $status")
        Text("RL PROFIT POINTS: $points", fontWeight = FontWeight.Bold, color = Green)
        Text(learningStatus, fontSize = 11.sp, color = Color.Gray)
        Text("Session trades ${rs.sessionTrades} · UNLIMITED · Today P/L ${"%+.2f".format(rs.dailyPnl)} · Loss streak ${rs.consecutiveLosses} · Open ${rs.openTrades} (UNLIMITED)", fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        if (!auto) {
            Button(onClick = {
                when {
                    conn != ConnState.CONNECTED -> onMessage("Connect first (Trade tab).")
                    account == AccountType.REAL -> onMessage("Switch to the DEMO account to use random reinforcement-learning exploration. Real random trading is disabled.")
                    else -> engine.setAuto(true)
                }
            }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = ButtonDefaults.buttonColors(containerColor = Green)) {
                Text("Start autotrader on ${account.name}")
            }
        } else {
            Button(onClick = { engine.emergencyStop() }, modifier = Modifier.fillMaxWidth().height(72.dp), colors = ButtonDefaults.buttonColors(containerColor = Red)) {
                Text("STOP", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            }
        }
        OutlinedButton(onClick = { engine.resetSession() }, modifier = Modifier.padding(top = 6.dp)) { Text("Reset session counters") }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        TactilePanel {
            Text("SMART RISK PROTECTION", fontWeight = FontWeight.ExtraBold, color = InkDark)
            NumField("Fixed stake per trade", risk.stake) { engine.updateRisk(risk.copy(stake = it.coerceAtLeast(0.0))) }
            NumField("Daily take-profit (0 = off)", risk.dailyTakeProfit) { engine.updateRisk(risk.copy(dailyTakeProfit = it.coerceAtLeast(0.0))) }
            NumField("Skip signals later than (seconds)", risk.maxSignalDelaySec.toDouble()) { engine.updateRisk(risk.copy(maxSignalDelaySec = it.toInt().coerceAtLeast(0))) }
        }
        Text("RL exploration runs on DEMO only. It randomly samples eligible markets and directions, then increasingly favours contexts with better learned outcomes. Each profitable closed trade earns +1 point; losses update learning negatively but earn no point. Daily loss and consecutive-loss stops are disabled. There is no session trade cap or simultaneous open-trade cap; optional daily take-profit remains. STOP prevents new trades; open binary options cannot be closed early. Learning does not guarantee profit.", fontSize = 12.sp, color = Color.Gray)
    }
}

// ---------------------------------------------------------------- Log
@Composable
fun LogScreen(engine: TradingEngine) {
    val trades by engine.trades.collectAsStateWithLifecycle()
    val logs by engine.logs.collectAsStateWithLifecycle()
    var showEvents by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(12.dp)) {
        val closed = trades.filter { it.status in setOf(TradeStatus.WIN, TradeStatus.LOSS, TradeStatus.DRAW) }
        val wins = closed.count { it.status == TradeStatus.WIN }
        Text("Trades ${trades.size} · Closed ${closed.size} · Wins $wins · Win rate ${if (closed.isEmpty()) "-" else "${wins * 100 / closed.size}%"} · Net ${"%+.2f".format(closed.sumOf { it.netProfit ?: 0.0 })}")
        Row { FilterChip(!showEvents, { showEvents = false }, { Text("Trades") }); Spacer(Modifier.width(8.dp)); FilterChip(showEvents, { showEvents = true }, { Text("Events") }) }
        LazyColumn {
            if (!showEvents) items(trades, key = { it.requestId }) { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("${t.direction.label} ${t.asset} ${"%.2f".format(t.amount)} · ${expiryLabel(t.expirySec)} · ${if (t.isDemo) "demo" else "REAL"} · ${t.source}", fontSize = 13.sp)
                        Text(hms.format(Date(t.placedAtMs)) + (t.note?.let { " · $it" } ?: ""), fontSize = 11.sp, color = Color.Gray)
                    }
                    Text("${t.status}${t.netProfit?.let { " %+.2f".format(it) } ?: ""}", fontWeight = FontWeight.Bold,
                        color = when (t.status) { TradeStatus.WIN -> Green; TradeStatus.LOSS -> Red; else -> Color.Unspecified })
                }
            } else items(logs) { l -> Text("${hms.format(Date(l.timeMs))}  ${l.text}", fontSize = 12.sp) }
        }
    }
}

// ---------------------------------------------------------------- Account
@Composable
fun AccountScreen(engine: TradingEngine, onWebLogin: () -> Unit, onMessage: (String) -> Unit) {
    val sessions by engine.sessions.collectAsStateWithLifecycle()
    val conn by engine.connState.collectAsStateWithLifecycle()
    var paste by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState())) {
        Text("Pocket Option sessions", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("Demo session: ${if (sessions.first) "saved ✓" else "none"}    Real session: ${if (sessions.second) "saved ✓" else "none"}")
        Text("Stored encrypted on this phone only. Your password is never stored by this app.", fontSize = 12.sp, color = Color.Gray)
        Spacer(Modifier.height(8.dp))
        Button(onClick = onWebLogin, modifier = Modifier.fillMaxWidth()) { Text("Sign in with Pocket Option (recommended)") }
        Text("Signs in on pocketoption.com inside the app and captures the session the website itself uses. After signing in, tap 'Open Demo' and 'Open Real' so both sessions are captured.", fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { engine.connect()?.let(onMessage) }, enabled = conn == ConnState.DISCONNECTED || conn == ConnState.AUTH_FAILED) { Text("Connect") }
            OutlinedButton(onClick = { engine.disconnect() }) { Text("Disconnect") }
            OutlinedButton(onClick = { engine.clearSessions() }) { Text("Forget sessions") }
        }
        HorizontalDivider(Modifier.padding(vertical = 12.dp))
        Text("Or paste a session (fallback)", fontWeight = FontWeight.Bold)
        Text(PASTE_HELP, fontSize = 12.sp)
        OutlinedTextField(paste, { paste = it }, label = { Text("42[\"auth\",{\"session\":...}]") }, modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp))
        Button(onClick = {
            try {
                val s = SsidParser.parse(paste)
                engine.saveSession(s); paste = ""
                onMessage("Saved ${s.describe()}." + if (!s.isDemo) " Real sessions are tied to the browser's IP and user agent; it may be rejected if your phone's IP differs." else "")
            } catch (e: Exception) { onMessage(e.message ?: "Could not read that session") }
        }) { Text("Save pasted session") }
    }
}

private const val PASTE_HELP = """1. On a computer, open pocketoption.com and sign in. Open the Demo (or Real) trading page.
2. Press F12 > Network tab > filter "WS" and reload the page (F5).
3. Click the socket.io/?EIO=4… connection > Messages.
4. Find the sent message starting with 42["auth",{"session":… that has "isDemo" and "platform" (not the one with "sessionToken").
5. Right-click > Copy message, and paste it here. Repeat on the other account to save both.
Real sessions are bound to that browser's IP and user agent, so the in-app sign-in is more reliable."""