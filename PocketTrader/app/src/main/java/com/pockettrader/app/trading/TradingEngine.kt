package com.pockettrader.app.trading

import android.content.Context
import com.pockettrader.app.Notifier
import com.pockettrader.app.TradingService
import com.pockettrader.app.data.SecureStore
import com.pockettrader.app.protocol.Asset
import com.pockettrader.app.protocol.ConnState
import com.pockettrader.app.protocol.Candle
import com.pockettrader.app.protocol.Deal
import com.pockettrader.app.protocol.Direction
import com.pockettrader.app.protocol.PocketClient
import com.pockettrader.app.protocol.PocketEvent
import com.pockettrader.app.protocol.SessionInfo
import com.pockettrader.app.protocol.TradeOutcome
import com.pockettrader.app.protocol.settle
import com.pockettrader.app.signals.Signal
import com.pockettrader.app.signals.MarketStrength
import com.pockettrader.app.signals.SignalEngine
import com.pockettrader.app.signals.Strategies
import com.pockettrader.app.signals.StrategyConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.random.Random

enum class AccountType { DEMO, REAL }
enum class TradeSource { MANUAL, AUTO }
enum class TradeStatus { PENDING, OPEN, WIN, LOSS, DRAW, FAILED, UNKNOWN }

data class TradeRecord(
    val requestId: String,
    val dealId: String? = null,
    val asset: String,
    val direction: Direction,
    val amount: Double,
    val expirySec: Int,
    val isDemo: Boolean,
    val source: TradeSource,
    val signalId: Long? = null,
    val placedAtMs: Long,
    val status: TradeStatus = TradeStatus.PENDING,
    val netProfit: Double? = null,
    val note: String? = null,
    val learningKey: String? = null,
)

data class LogLine(val timeMs: Long, val text: String)

data class MarketScanRow(val asset: Asset, val strength: MarketStrength?, val price: Double?, val lastSignal: Signal?, val updatedAtMs: Long)

data class BacktestResult(
    val candles: Int,
    val trades: Int,
    val wins: Int,
    val losses: Int,
    val draws: Int,
    val winRate: Double,
    val note: String,
)

/**
 * App-wide trading core: one live session (demo or real), the selected asset's price feed,
 * signal generation, the autotrader with its risk limits, and the trade log.
 */
class TradingEngine(context: Context) {
    private data class MarketContext(val engine: SignalEngine, var price: Double? = null, var updatedAtMs: Long = 0L, var strength: MarketStrength? = null)
    private val app = context.applicationContext
    val store = SecureStore(app)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val client = PocketClient(scope)
    private val lock = Any()
    private val autoStateLock = Any()

    val connState: StateFlow<ConnState> = client.state
    private val _account = MutableStateFlow(AccountType.DEMO)   // always start on demo
    val account: StateFlow<AccountType> = _account
    private val _balance = MutableStateFlow<Double?>(null); val balance: StateFlow<Double?> = _balance
    private val _assets = MutableStateFlow<List<Asset>>(emptyList()); val assets: StateFlow<List<Asset>> = _assets
    private val _asset = MutableStateFlow(store.lastAsset); val selectedAsset: StateFlow<String> = _asset
    private val _price = MutableStateFlow<Double?>(null); val price: StateFlow<Double?> = _price
    private val _signals = MutableStateFlow<List<Signal>>(emptyList()); val signals: StateFlow<List<Signal>> = _signals
    private val _marketStrength = MutableStateFlow<MarketStrength?>(null); val marketStrength: StateFlow<MarketStrength?> = _marketStrength
    private val _trades = MutableStateFlow<List<TradeRecord>>(emptyList()); val trades: StateFlow<List<TradeRecord>> = _trades
    private val _logs = MutableStateFlow<List<LogLine>>(emptyList()); val logs: StateFlow<List<LogLine>> = _logs
    private val _strategy = MutableStateFlow(store.loadStrategy()); val strategy: StateFlow<StrategyConfig> = _strategy
    private val _risk = MutableStateFlow(store.loadRisk()); val risk: StateFlow<RiskConfig> = _risk
    private val riskManager = RiskManager(_risk.value)
    private val learner = AdaptiveLearner(app)
    private val _learningStatus = MutableStateFlow(learner.summary()); val learningStatus: StateFlow<String> = _learningStatus
    private val _learningPoints = MutableStateFlow(learner.points(true)); val learningPoints: StateFlow<Int> = _learningPoints
    private var lastRandomTradeAtMs = 0L
    private val _riskState = MutableStateFlow(riskManager.state); val riskState: StateFlow<RiskState> = _riskState
    private val _auto = MutableStateFlow(false); val autoEnabled: StateFlow<Boolean> = _auto
    private val _autoStatus = MutableStateFlow("Off"); val autoStatus: StateFlow<String> = _autoStatus
    private val _sessions = MutableStateFlow(sessionFlags()); val sessions: StateFlow<Pair<Boolean, Boolean>> = _sessions
    private val signalEngine = SignalEngine(_strategy.value)
    private val scannerEngines = LinkedHashMap<String, MarketContext>()
    private val _marketRows = MutableStateFlow<List<MarketScanRow>>(emptyList()); val marketRows: StateFlow<List<MarketScanRow>> = _marketRows
    private val _chartCandles = MutableStateFlow<List<Candle>>(emptyList()); val chartCandles: StateFlow<List<Candle>> = _chartCandles
    private val _candleCount = MutableStateFlow(0 to 0); val candleCount: StateFlow<Pair<Int, Int>> = _candleCount

    init {
        scope.launch { client.events.collect { onEvent(it) } }
        scope.launch {
            while (isActive) {
                delay(250)
                tickClock()
            }
        }
    }

    private fun sessionFlags() = (store.loadSession(true) != null) to (store.loadSession(false) != null)

    fun log(text: String) {
        _logs.update { (listOf(LogLine(System.currentTimeMillis(), text)) + it).take(300) }
    }

    private fun dayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    // ---------------- sessions / connection ----------------

    fun saveSession(s: SessionInfo) {
        store.saveSession(s)
        _sessions.value = sessionFlags()
        log("Saved ${s.describe()}")
    }

    fun clearSessions() {
        disconnect()
        store.clearSession(true); store.clearSession(false)
        _sessions.value = sessionFlags()
        log("Cleared saved sessions")
    }

    fun connect(): String? {
        val demo = _account.value == AccountType.DEMO
        val s = store.loadSession(demo) ?: return "No ${if (demo) "demo" else "real"} session saved. Sign in on the Account tab first."
        if (s.isDemo != demo) return "Saved session type does not match the selected account"
        signalEngine.reset(); _price.value = null; _balance.value = null; _chartCandles.value = emptyList()
        synchronized(lock) { scannerEngines.clear() }
        client.watch(_asset.value, _strategy.value.timeframeSec)
        client.connect(s)
        return null
    }

    fun disconnect() {
        setAuto(false, "Disconnected")
        client.disconnect()
    }

    /** Caller (UI) must already have confirmed a switch to REAL. */
    fun switchAccount(type: AccountType): String? {
        if (type == _account.value) return null
        setAuto(false, "Account switched")
        client.disconnect()
        _account.value = type
        log("Account switched to $type")
        return connect()
    }

    // ---------------- market data ----------------

    fun selectAsset(symbol: String) {
        if (symbol == _asset.value) return
        _asset.value = symbol; store.lastAsset = symbol
        _price.value = null
        _marketStrength.value = null
        _chartCandles.value = emptyList()
        signalEngine.reset()
        synchronized(lock) { scannerEngines.clear() }
        client.watch(symbol, _strategy.value.timeframeSec)
        requestHistory()
        if (_assets.value.isNotEmpty()) startMarketScanner(_assets.value)
    }

    private fun requestHistory() {
        val c = _strategy.value
        // Request a larger lower-timeframe sample so the 500-candle strategy has
        // room to warm up AND produce trades with future candles for expiry.
        client.requestHistory(_asset.value, c.timeframeSec, 3000)
        scope.launch { delay(400); client.requestHistory(_asset.value, c.higherTimeframeSec, maxOf(c.htfEmaPeriod + 100, 500)) }
    }

    fun updateStrategy(c: StrategyConfig) {
        val old = _strategy.value
        _strategy.value = c; store.saveStrategy(c)
        synchronized(lock) { signalEngine.reconfigure(c); _marketStrength.value = Strategies.marketStrength(c, signalEngine.ltf.candles + listOfNotNull(signalEngine.ltf.forming), signalEngine.htf.candles + listOfNotNull(signalEngine.htf.forming)) }
        if (old.timeframeSec != c.timeframeSec || old.higherTimeframeSec != c.higherTimeframeSec || old.type != c.type) {
            client.watch(_asset.value, c.timeframeSec); requestHistory()
            if (_assets.value.isNotEmpty()) startMarketScanner(_assets.value)
        } else refreshMarketRows()
    }

    fun updateRisk(r: RiskConfig) {
        _risk.value = r; store.saveRisk(r)
        riskManager.config = r; _riskState.value = riskManager.state
    }

    fun resetSession() {
        riskManager.resetSession()
        _riskState.value = riskManager.state
        _autoStatus.value = "Session counters reset; loss stops are disabled"
        log("Autotrader session counters reset; daily loss and consecutive-loss stops are disabled")
    }

    private fun onEvent(e: PocketEvent) {
        when (e) {
            is PocketEvent.Log -> log(e.message)
            is PocketEvent.Balance -> {
                val demoNow = _account.value == AccountType.DEMO
                if (e.isDemo == null || e.isDemo == demoNow) _balance.value = e.amount
            }
            is PocketEvent.Assets -> {
                _assets.value = e.assets.sortedWith(compareByDescending<Asset> { it.isActive }.thenByDescending { it.payout }.thenBy { it.name })
                if (connState.value == ConnState.CONNECTED) {
                    if (signalEngine.ltf.candles.isEmpty()) requestHistory()
                    startMarketScanner(_assets.value)
                }
            }
            is PocketEvent.History -> onHistory(e)
            is PocketEvent.Ticks -> {
                val selected = _asset.value
                val now = System.currentTimeMillis()
                for (t in e.ticks) {
                    if (t.symbol == selected) {
                        _price.value = t.price
                        val sig = synchronized(lock) {
                            val result = signalEngine.onTick(selected, t.timeSec, t.price, now)
                            _marketStrength.value = Strategies.marketStrength(_strategy.value, signalEngine.ltf.candles + listOfNotNull(signalEngine.ltf.forming), signalEngine.htf.candles + listOfNotNull(signalEngine.htf.forming))
                            _chartCandles.value = (signalEngine.ltf.candles + listOfNotNull(signalEngine.ltf.forming)).takeLast(90)
                            result
                        }
                        sig?.let { onSignal(it) }
                    } else {
                        val sig = synchronized(lock) {
                            val context = scannerEngines[t.symbol] ?: return@synchronized null
                            context.price = t.price
                            context.updatedAtMs = now
                            val signal = context.engine.onTick(t.symbol, t.timeSec, t.price, now)
                            context.strength = Strategies.marketStrength(_strategy.value,
                                context.engine.ltf.candles + listOfNotNull(context.engine.ltf.forming),
                                context.engine.htf.candles + listOfNotNull(context.engine.htf.forming))
                            signal
                        }
                        sig?.let { onSignal(it) }
                    }
                }
                _candleCount.value = signalEngine.ltf.candles.size to signalEngine.htf.candles.size
                refreshMarketRows()
            }
            is PocketEvent.Opened -> onOpened(e.deal)
            is PocketEvent.OpenFailed -> onOpenFailed(e.failure.error, e.failure.asset)
            is PocketEvent.Closed -> e.deals.forEach { onClosed(it) }
        }
    }

    private fun onHistory(e: PocketEvent.History) {
        val snap = e.snapshot
        if (snap.asset.isEmpty()) return
        val selected = snap.asset == _asset.value
        synchronized(lock) {
            val c = _strategy.value
            val target = if (selected) signalEngine else scannerEngines[snap.asset]?.engine ?: return
            listOf(target.ltf, target.htf).forEach { agg ->
                val candles = snap.candles.takeIf { snap.period == agg.periodSec } ?: emptyList()
                if (candles.size > agg.candles.size) agg.seed(candles, snap.ticks.filter { it.first > (candles.lastOrNull()?.startSec ?: 0L).toDouble() })
                else if (candles.isEmpty() && agg.candles.isEmpty() && snap.ticks.isNotEmpty()) agg.seed(emptyList(), snap.ticks)
            }
            if (selected) {
                _candleCount.value = signalEngine.ltf.candles.size to signalEngine.htf.candles.size
                _marketStrength.value = Strategies.marketStrength(c, signalEngine.ltf.candles + listOfNotNull(signalEngine.ltf.forming), signalEngine.htf.candles + listOfNotNull(signalEngine.htf.forming))
                _chartCandles.value = (signalEngine.ltf.candles + listOfNotNull(signalEngine.ltf.forming)).takeLast(90)
            } else {
                scannerEngines[snap.asset]?.let { ctx ->
                    ctx.strength = Strategies.marketStrength(c,
                        ctx.engine.ltf.candles + listOfNotNull(ctx.engine.ltf.forming),
                        ctx.engine.htf.candles + listOfNotNull(ctx.engine.htf.forming))
                }
            }
            if (c.timeframeSec == snap.period || c.higherTimeframeSec == snap.period)
                log("History " + snap.asset + " " + snap.period + "s: " + snap.candles.size + " candles, " + snap.ticks.size + " ticks")
        }
        if (selected) snap.ticks.lastOrNull()?.let { if (_price.value == null) _price.value = it.second }
        else synchronized(lock) { scannerEngines[snap.asset]?.let { ctx -> snap.ticks.lastOrNull()?.let { ctx.price = it.second; ctx.updatedAtMs = System.currentTimeMillis() } } }
        refreshMarketRows()
    }

    /** Subscribe to all active markets and load independent history for each symbol. */
    private fun startMarketScanner(allAssets: List<Asset>) {
        val active = allAssets.filter { it.isActive }
        val selected = _asset.value
        synchronized(lock) {
            scannerEngines.clear()
            active.filterNot { it.symbol == selected }.forEach { scannerEngines[it.symbol] = MarketContext(SignalEngine(_strategy.value)) }
        }
        client.subscribeMarkets(active.map { it.symbol })
        refreshMarketRows()
        scope.launch {
            val cfg = _strategy.value
            val warmup = if (cfg.type == com.pockettrader.app.signals.StrategyType.CANDLE_500_CONFLUENCE) 620 else 320
            for (market in active.filterNot { it.symbol == selected }) {
                if (connState.value != ConnState.CONNECTED) break
                client.requestHistory(market.symbol, cfg.timeframeSec, warmup)
                delay(220)
                if (cfg.higherTimeframeSec != cfg.timeframeSec) {
                    client.requestHistory(market.symbol, cfg.higherTimeframeSec, maxOf(cfg.htfEmaPeriod + 30, 240))
                    delay(220)
                }
            }
            log("Scanner subscribed to " + active.size + " active markets; loading candle history")
        }
    }

    private fun refreshMarketRows() {
        val cfg = _strategy.value
        val rows = _assets.value.map { market ->
            val context = synchronized(lock) { scannerEngines[market.symbol] }
            val strength = if (market.symbol == _asset.value) _marketStrength.value else context?.strength
            MarketScanRow(market, strength, if (market.symbol == _asset.value) _price.value else context?.price,
                _signals.value.firstOrNull { it.asset == market.symbol }, context?.updatedAtMs ?: 0L)
        }.sortedWith(compareByDescending<MarketScanRow> { it.strength?.score ?: -1 }.thenByDescending { it.asset.payout })
        _marketRows.value = rows
    }

    private fun tickClock() {
        if (connState.value != ConnState.CONNECTED) return
        val sym = _asset.value
        val now = System.currentTimeMillis()
        val due = synchronized(lock) {
            buildList {
                signalEngine.onClock(sym, client.serverNowSec(), now)?.let { add(it) }
                scannerEngines.forEach { (market, context) ->
                    context.engine.onClock(market, client.serverNowSec(), now)?.let { add(it) }
                }
            }
        }
        due.forEach { onSignal(it) }
        expireStaleTrades()
        if (_auto.value) randomExploreIfReady()
    }

    data class RaceDecision(val callQ: Double, val putQ: Double, val callSamples: Int, val putSamples: Int, val direction: Direction, val strength: Int)
    fun raceDecision(): RaceDecision {
        val strength = _marketStrength.value?.score ?: 50
        val call = learner.estimate(learner.stateKey("RANDOM_EXPLORATION", Direction.CALL.name, strength, true))
        val put = learner.estimate(learner.stateKey("RANDOM_EXPLORATION", Direction.PUT.name, strength, true))
        val direction = if (call.qValue >= put.qValue) Direction.CALL else Direction.PUT
        return RaceDecision(call.qValue, put.qValue, call.samples, put.samples, direction, strength)
    }

    // ---------------- signals & autotrader ----------------

    private fun onSignal(sig: Signal) {
        _signals.update { (listOf(sig) + it).take(100) }
        Notifier.signal(app, sig)
        refreshMarketRows()
        log("Signal ${sig.direction.label} ${sig.asset} (${sig.strategy.label}): ${sig.reason}")
        if (_auto.value) log("Race AI received market signal context for ${sig.asset}; entry timing is controlled by the race learner")
    }

    fun setAuto(on: Boolean, reason: String? = null) {
        if (on && _account.value != AccountType.DEMO) {
            _autoStatus.value = "Random learning mode requires a DEMO account"
            log("Autotrader start blocked: random exploration is DEMO-only")
            return
        }
        // Check the risk gates before changing state or starting the foreground service.
        // Otherwise the next 250 ms clock tick immediately stops the trader again,
        // which looks like the Start button is broken.
        if (on) {
            val block = riskManager.blockReason(dayKey())
            if (block != null) {
                _autoStatus.value = "Cannot start: $block"
                log("Autotrader start blocked by risk protection: $block")
                _riskState.value = riskManager.state
                return
            }
        }
        synchronized(autoStateLock) {
            if (_auto.value == on) return
            _auto.value = on
            _autoStatus.value = if (on) "Running · DEMO" else "Stopped" + (reason?.let { ": $it" } ?: "")
            log("Autotrader ${if (on) "STARTED on ${_account.value}" else "STOPPED"}${reason?.let { " ($it)" } ?: ""}")
            if (on) TradingService.start(app, _account.value) else TradingService.stop(app)
        }
    }


    fun emergencyStop() = setAuto(false, "STOP pressed")

    // Demo-only contextual-bandit exploration. Randomly samples markets and initially
    // random directions, then favours the direction with the better learned Q value.
    private data class RaceCandidate(
        val asset: Asset,
        val direction: Direction,
        val strength: Int,
        val bendBucket: Int,
        val momentumBucket: Int,
        val setupScore: Double,
        val callKey: String,
        val putKey: String,
    )

    /**
     * Race AI is the AutoTrader's entry brain. It reads each active market's closed candles:
     * momentum is the straight, a counter-move/wick is a bend, and the learner chooses
     * which way to steer. Only completed broker outcomes update the Q values.
     */
    private fun randomExploreIfReady() {
        if (!_auto.value || _account.value != AccountType.DEMO || connState.value != ConnState.CONNECTED) return
        val cfg = _strategy.value
        val now = System.currentTimeMillis()
        if (now - lastRandomTradeAtMs < 5_000L) return
        if (_trades.value.any { it.source == TradeSource.AUTO && it.status in setOf(TradeStatus.PENDING, TradeStatus.OPEN) }) return

        val riskBlock = riskManager.blockReason(dayKey())
        if (riskBlock != null) {
            _autoStatus.value = "Paused: $riskBlock"
            if (riskLimitHit(riskBlock)) setAuto(false, riskBlock)
            return
        }

        val markets = _assets.value.filter { it.isActive && it.payout >= cfg.minPayout }
        if (markets.isEmpty()) {
            _autoStatus.value = "Race AI waiting for active markets"
            return
        }

        val candidates = markets.mapNotNull { market ->
            val candles = synchronized(lock) {
                if (market.symbol == _asset.value) signalEngine.ltf.candles
                else scannerEngines[market.symbol]?.engine?.ltf?.candles ?: emptyList()
            }.takeLast(5)
            if (candles.size < 4) return@mapNotNull null

            val prior = candles.dropLast(1)
            val last = candles.last()
            val priorMove = prior.sumOf { it.close - it.open }
            val priorRange = prior.sumOf { (it.high - it.low).coerceAtLeast(1e-9) } / prior.size
            val lastRange = (last.high - last.low).coerceAtLeast(1e-9)
            val lastBody = last.close - last.open
            val upperWick = last.high - maxOf(last.open, last.close)
            val lowerWick = minOf(last.open, last.close) - last.low
            val trend = if (priorMove >= 0.0) 1 else -1
            val counterBody = if (trend > 0) lastBody < 0 else lastBody > 0
            val rejectionWick = if (trend > 0) lowerWick else upperWick
            val bend = (rejectionWick / lastRange).coerceIn(0.0, 1.0)
            val momentum = (priorMove / (priorRange * prior.size).coerceAtLeast(1e-9)).coerceIn(-2.0, 2.0)
            val turning = counterBody && bend >= 0.30
            val intended = when {
                turning -> if (trend > 0) Direction.PUT else Direction.CALL
                momentum > 0.08 -> Direction.CALL
                momentum < -0.08 -> Direction.PUT
                else -> return@mapNotNull null
            }
            val strength = ((kotlin.math.abs(momentum) * 35.0 + bend * 45.0).toInt()).coerceIn(0, 100)
            val bendBucket = (bend * 10).toInt().coerceIn(0, 9)
            val momentumBucket = (kotlin.math.abs(momentum) * 4).toInt().coerceIn(0, 7)
            val state = "RACE_BEND_${bendBucket}_MOM_${momentumBucket}"
            val callKey = learner.stateKey(state, Direction.CALL.name, strength, true)
            val putKey = learner.stateKey(state, Direction.PUT.name, strength, true)
            val rowStrength = _marketRows.value.firstOrNull { it.asset.symbol == market.symbol }?.strength?.score ?: 50
            val setupScore = kotlin.math.abs(momentum) + bend * 1.5 + rowStrength / 200.0
            RaceCandidate(market, intended, strength, bendBucket, momentumBucket, setupScore, callKey, putKey)
        }

        val candidate = candidates.maxByOrNull { it.setupScore }
        if (candidate == null) {
            _autoStatus.value = "Race AI scanning for a clear straight or bend"
            return
        }

        val call = learner.estimate(candidate.callKey)
        val put = learner.estimate(candidate.putKey)
        // Explore early while data is sparse; increasingly follow the better learned steering
        // choice as outcomes accumulate. The market structure remains the entry filter.
        val totalSamples = call.samples + put.samples
        val exploreChance = if (totalSamples < 10) 0.30f else 0.12f
        val direction = if (Random.nextFloat() < exploreChance || call.qValue == put.qValue) {
            if (Random.nextBoolean()) Direction.CALL else Direction.PUT
        } else if (call.qValue > put.qValue) Direction.CALL else Direction.PUT
        val key = if (direction == Direction.CALL) candidate.callKey else candidate.putKey

        lastRandomTradeAtMs = now
        _autoStatus.value = "Race AI steering ${direction.label} · ${candidate.asset.symbol} · bend ${candidate.bendBucket}/9"
        val error = place(candidate.asset.symbol, _risk.value.stake, direction, cfg.expirySec, TradeSource.AUTO, null, key)
        if (error != null) {
            _autoStatus.value = "Race AI order failed: $error"
            log("Race AI order failed ${candidate.asset.symbol}: $error")
        } else {
            log("Race AI entered ${direction.label} ${candidate.asset.symbol}; bend ${candidate.bendBucket}/9, momentum ${candidate.momentumBucket}/7, Q CALL ${"%.2f".format(call.qValue)} / PUT ${"%.2f".format(put.qValue)}")
        }
    }
    /**
     * Candle-only directional backtest over the currently loaded selected-asset history.
     * Entry is the next candle open; expiry is approximated by the close after the configured
     * number of bars. This is deliberately not presented as a broker execution replay.
     */
    fun runBacktest(): BacktestResult = synchronized(lock) {
        val cfg = _strategy.value
        val candles = signalEngine.ltf.candles.toList()
        val higher = signalEngine.htf.candles.toList()
        val barsToExpiry = ceil(cfg.expirySec.toDouble() / cfg.timeframeSec.coerceAtLeast(1)).toInt().coerceAtLeast(1)
        var trades = 0
        var wins = 0
        var losses = 0
        var draws = 0
        var i = 0
        while (i + barsToExpiry < candles.size) {
            val current = candles[i]
            // Only use higher-timeframe bars that were fully closed by this
            // signal candle's close; never leak a future/incomplete HTF candle.
            val signalCloseSec = current.startSec + cfg.timeframeSec
            val htfPrefix = higher.filter { it.startSec + cfg.higherTimeframeSec <= signalCloseSec }
            val decision = Strategies.evaluate(cfg, candles.subList(0, i + 1), htfPrefix)
            if (decision == null) {
                i++
                continue
            }
            val entry = candles[i + 1].open
            val exit = candles[i + barsToExpiry].close
            trades++
            when {
                kotlin.math.abs(exit - entry) <= 1e-12 -> draws++
                (exit > entry) == (decision.direction == Direction.CALL) -> wins++
                else -> losses++
            }
            i += barsToExpiry
        }
        val rate = if (trades == 0) 0.0 else wins.toDouble() * 100.0 / trades
        BacktestResult(
            candles = candles.size,
            trades = trades,
            wins = wins,
            losses = losses,
            draws = draws,
            winRate = rate,
            note = if (candles.isEmpty()) "No historical candles loaded. Connect to Pocket Option and select this market to request history."
                else if (cfg.type == com.pockettrader.app.signals.StrategyType.CANDLE_500_CONFLUENCE && candles.size <= 500 + barsToExpiry)
                    "Only ${candles.size} candles are available. The 500-candle strategy needs more than 500 warm-up candles plus future expiry bars. Reconnect or reload history."
                else if (trades == 0) "Tested ${candles.size} candles but found no qualifying setups. Try another strategy/timeframe or load a longer sample."
                else "Tested ${candles.size} loaded candles on ${_asset.value}; entries use the next candle open and exits use the expiry candle close.",
        )
    }


    private fun autoExecute(sig: Signal) {
        val cfg = _strategy.value
        val payout = _assets.value.firstOrNull { it.symbol == sig.asset }?.payout
        // A Signal is already the selected strategy's confirmed entry decision.
        // Do not veto it using the separate display-only market-strength score:
        // that score can lag, be neutral, or disagree even when the strategy fires.
        val strength = _marketRows.value.firstOrNull { it.asset.symbol == sig.asset }?.strength?.score ?: 50
        val learningKey = learner.stateKey(sig.strategy.name, sig.direction.name, strength, _account.value == AccountType.DEMO)
        val estimate = learner.estimate(learningKey)
        val block = when {
            connState.value != ConnState.CONNECTED -> "not connected"
            riskManager.isLate(sig.entryAtSec, client.serverNowSec()) -> "signal late (> ${_risk.value.maxSignalDelaySec}s)"
            payout != null && payout < cfg.minPayout -> "payout $payout% < ${cfg.minPayout}%"
            learner.shouldBlock(learningKey) -> "RL learner: weak context (" + estimate.expectedWinRate + "% from " + estimate.samples + " outcomes)"
            else -> riskManager.blockReason(dayKey())
        }
        if (block != null) {
            _autoStatus.value = "Skipped ${sig.asset}: $block"
            log("Autotrader skipped signal #${sig.id} ${sig.asset}: $block")
            if (riskLimitHit(block)) setAuto(false, block)
            return
        }
        _autoStatus.value = "Sending ${sig.direction.label} ${sig.asset}"
        val err = place(sig.asset, _risk.value.stake, sig.direction, sig.expirySec, TradeSource.AUTO, sig.id, learningKey)
        if (err != null) {
            _autoStatus.value = "Order failed ${sig.asset}: $err"
            log("Autotrader order error: $err")
        } else {
            _autoStatus.value = "Order request sent ${sig.direction.label} ${sig.asset}; waiting for broker confirmation"
        }
    }

    private fun riskLimitHit(reason: String) =
        reason.startsWith("Max trades") || reason.startsWith("Daily") || reason.startsWith("Max consecutive") || reason.startsWith("Next stake")

    // ---------------- orders ----------------

    fun placeManual(direction: Direction, amount: Double, expirySec: Int): String? =
        place(_asset.value, amount, direction, expirySec, TradeSource.MANUAL, null)

    private fun place(asset: String, amount: Double, direction: Direction, expirySec: Int, source: TradeSource, signalId: Long?, learningKey: String? = null): String? {
        if (amount <= 0) return "Amount must be above 0"
        if (connState.value != ConnState.CONNECTED) return "Not connected"
        val demo = client.isDemo
        if (demo != (_account.value == AccountType.DEMO)) return "Session/account mismatch, reconnect"
        // All manual and automatic Pocket Option orders use a fixed five-second expiry.
        val actualExpirySec = 5
        val id = client.openOrder(asset, amount, direction, actualExpirySec) ?: return "Could not send order"
        val rec = TradeRecord(id, null, asset, direction, amount, actualExpirySec, demo, source, signalId, System.currentTimeMillis(), learningKey = learningKey)
        _trades.update { (listOf(rec) + it).take(500) }
        if (source == TradeSource.AUTO) { riskManager.onOpened(); _riskState.value = riskManager.state }
        log("Order sent: ${direction.label} $asset ${"%.2f".format(amount)} ${actualExpirySec}s ${if (demo) "DEMO" else "REAL"} [$source]")
        return null
    }

    private fun updateTrade(match: (TradeRecord) -> Boolean, change: (TradeRecord) -> TradeRecord): TradeRecord? {
        var changed: TradeRecord? = null
        _trades.update { list ->
            val i = list.indexOfFirst(match)
            if (i < 0) list else list.toMutableList().also { changed = change(it[i]); it[i] = changed!! }
        }
        return changed
    }

    private fun onOpened(d: Deal) {
        val r = updateTrade({ it.status == TradeStatus.PENDING && (it.requestId == d.requestId || (d.requestId == null && it.asset == d.asset)) }) {
            it.copy(dealId = d.id, status = TradeStatus.OPEN)
        } ?: updateTrade({ it.status == TradeStatus.PENDING && it.asset == d.asset && Math.abs(it.amount - d.amount) < 1e-6 }) {
            it.copy(dealId = d.id, status = TradeStatus.OPEN)
        }
        if (r != null) {
            log("Trade opened ${r.asset} (deal ${d.id.take(8)})")
            Notifier.opened(app, r)
        }
    }

    private fun onOpenFailed(error: String, asset: String) {
        val r = updateTrade({ it.status == TradeStatus.PENDING && (asset.isEmpty() || it.asset == asset) }) {
            it.copy(status = TradeStatus.FAILED, note = error)
        }
        log("Order rejected: $error")
        Notifier.failed(app, asset.ifEmpty { "Unknown market" }, error)
        if (r?.source == TradeSource.AUTO) { riskManager.onRejected(); _riskState.value = riskManager.state }
    }

    private fun onClosed(d: Deal) {
        val (outcome, net) = settle(d)
        val status = when (outcome) { TradeOutcome.WIN -> TradeStatus.WIN; TradeOutcome.LOSS -> TradeStatus.LOSS; TradeOutcome.DRAW -> TradeStatus.DRAW }
        // Broker close events can omit requestId or use a different id from successopenOrder.
        // Correlate in priority order, then safely fall back to market/stake/direction/time.
        val unresolved = setOf(TradeStatus.OPEN, TradeStatus.PENDING)
        val r = updateTrade({
            val candidate = it.status in unresolved && it.isDemo == d.isDemo
            candidate && (
                (d.requestId != null && it.requestId == d.requestId) ||
                it.dealId == d.id ||
                (it.asset == d.asset && kotlin.math.abs(it.amount - d.amount) < 1e-6 &&
                    (d.direction == null || it.direction == d.direction) &&
                    (d.openTimestamp == null || kotlin.math.abs(it.placedAtMs / 1000L - d.openTimestamp) <= 120L))
            )
        }) {
            it.copy(dealId = d.id, status = status, netProfit = net)
        }
        if (r == null) {
            log("Unmatched broker close event ${d.id.take(8)} ${d.asset}; retained for review")
            return
        }
        log("Result ${r.asset}: $status ${"%+.2f".format(net)}")
        Notifier.result(app, r)
        client.refreshBalance()
        r.learningKey?.let { key ->
            learner.learn(key, outcome, r.isDemo)
            _learningStatus.value = learner.summary()
            if (r.isDemo) _learningPoints.value = learner.points(true)
            log(if (outcome == TradeOutcome.WIN) "RL reward +1 point · DEMO total ${learner.points(true)}"
                else "RL feedback recorded (${outcome.name}); no point awarded")
        }
        if (r.source == TradeSource.AUTO) {
            riskManager.onClosed(net, dayKey()); _riskState.value = riskManager.state
            if (_auto.value) riskManager.blockReason(dayKey())?.takeIf { riskLimitHit(it) }?.let { setAuto(false, it) }
        }
    }

    /** No result after expiry + 90s: mark UNKNOWN and count it as a full loss for the risk limits. */
    private fun expireStaleTrades() {
        val now = System.currentTimeMillis()
        val stale = _trades.value.filter { (it.status == TradeStatus.OPEN || it.status == TradeStatus.PENDING) && now > it.placedAtMs + (it.expirySec + 90) * 1000L }
        for (t in stale) {
            updateTrade({ it.requestId == t.requestId }) { it.copy(status = TradeStatus.UNKNOWN, note = "No result received; check Pocket Option history") }
            log("No result for ${t.asset} trade; marked UNKNOWN")
            if (t.source == TradeSource.AUTO) {
                riskManager.onClosed(-t.amount, dayKey()); _riskState.value = riskManager.state
            }
        }
    }
}
