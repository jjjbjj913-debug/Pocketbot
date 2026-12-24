package com.derivmt5.mobile

import android.os.Bundle
import android.content.Intent
import android.provider.Settings
import androidx.compose.ui.platform.LocalContext
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient

private val Bg = Color(0xFF0B0E13)
private val Panel = Color(0xFF151A23)
private val Panel2 = Color(0xFF10151D)
private val Gold = Color(0xFFF2C94C)
private val Green = Color(0xFF16A36A)
private val Red = Color(0xFFE05252)
private val Muted = Color(0xFF8993A3)
private val White = Color(0xFFF1F4F8)

private enum class Page(val label: String) {
    DESK("Desk"), TRADE("Trade"), ANALYZE("Analyze"), AUTO("Auto"),
    HOME("Home"), RACE("Race AI"), JOURNAL("Journal"), ACCOUNT("Account")
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(11,14,19)
        window.navigationBarColor = android.graphics.Color.rgb(16,21,29)
        setContent { DerivApp() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DerivApp() {
    var page by remember { mutableStateOf(Page.DESK) }
    var more by remember { mutableStateOf(false) }
    var auto by remember { mutableStateOf(false) }
    var demo by remember { mutableStateOf(true) }
    var terminal by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("MT5 CONNECTION NOT YET ACTIVE") }

    Scaffold(
        containerColor = Bg,
        topBar = {
            Column(Modifier.fillMaxWidth().background(Panel2).padding(horizontal=16.dp, vertical=11.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("DERIV MT5 AI", color=Gold, fontWeight=FontWeight.Black, fontSize=17.sp, letterSpacing=1.3.sp)
                        Text(if (demo) "DEMO ACCOUNT  ·  $status" else "REAL ACCOUNT  ·  $status", color=Muted, fontSize=10.sp)
                    }
                    SingleChoiceSegmentedButtonRow {
                        SegmentedButton(selected=demo,onClick={demo=true},shape=SegmentedButtonDefaults.itemShape(0,2)){Text("Demo")}
                        SegmentedButton(selected=!demo,onClick={demo=false},shape=SegmentedButtonDefaults.itemShape(1,2)){Text("Real")}
                    }
                }
                if (auto) {
                    Button(onClick={auto=false}, modifier=Modifier.fillMaxWidth().padding(top=7.dp).height(48.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=Red)) {
                        Text("STOP AUTOTRADER", fontWeight=FontWeight.Black)
                    }
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor=Panel2, contentColor=White) {
                listOf(Page.DESK,Page.TRADE,Page.ANALYZE,Page.AUTO).forEach { p ->
                    NavigationBarItem(selected=page==p,onClick={page=p},
                        icon={Icon(when(p){Page.DESK->Icons.Default.Dashboard;Page.TRADE->Icons.Default.ShowChart;Page.ANALYZE->Icons.Default.QueryStats;else->Icons.Default.SmartToy},null)},
                        label={Text(p.label,fontSize=10.sp)},alwaysShowLabel=true)
                }
                NavigationBarItem(selected=page in listOf(Page.HOME,Page.RACE,Page.JOURNAL,Page.ACCOUNT),
                    onClick={more=!more},icon={Icon(Icons.Default.MoreHoriz,null)},label={Text("More",fontSize=10.sp)},alwaysShowLabel=true)
                DropdownMenu(expanded=more,onDismissRequest={more=false}) {
                    listOf(Page.HOME,Page.RACE,Page.JOURNAL,Page.ACCOUNT).forEach { p ->
                        DropdownMenuItem(text={Text(p.label)},onClick={page=p;more=false})
                    }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).background(Bg)) {
            if (terminal) {\n                BackHandler { terminal = false }\n                Mt5WebTerminal(onClose={terminal=false})\n            } else when(page) {
                Page.DESK -> DeskScreen(onTrade={page=Page.TRADE},onAuto={page=Page.AUTO},onAnalyze={page=Page.ANALYZE},connected=status.contains("CONNECTED"))
                Page.HOME -> DeskScreen(onTrade={page=Page.TRADE},onAuto={page=Page.AUTO},onAnalyze={page=Page.ANALYZE},connected=status.contains("CONNECTED") )
                Page.TRADE -> TradeScreen(onOpenTerminal={terminal=true})
                Page.ANALYZE -> AnalyzeScreen()
                Page.AUTO -> AutoScreen(auto,{auto=it},demo)
                Page.RACE -> RaceScreen()
                Page.JOURNAL -> JournalScreen()
                Page.ACCOUNT -> AccountScreen(onOpen={terminal=true},demo=demo)
            }
        }
    }
}


@Composable private fun Mt5WebTerminal(onClose:()->Unit) {
    val context = LocalContext.current
    val webView = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.loadsImagesAutomatically = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            webViewClient = WebViewClient()
            webChromeClient = WebChromeClient()
            loadUrl("https://mt5-demo-web.deriv.com/terminal/chart")
        }
    }
    Column(Modifier.fillMaxSize().background(Bg)) {
        Row(Modifier.fillMaxWidth().background(Panel2).padding(horizontal=12.dp, vertical=8.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Text("DERIV MT5 DEMO",color=Gold,fontWeight=FontWeight.Black,modifier=Modifier.weight(1f))
            TextButton(onClick={ if(webView.canGoBack()) webView.goBack() else onClose() }) { Text("BACK") }
            TextButton(onClick={webView.reload()}) { Text("RELOAD") }
            TextButton(onClick=onClose) { Text("CLOSE") }
        }
        AndroidView(factory={webView},modifier=Modifier.fillMaxSize(),update={})
    }
}

@Composable private fun PanelCard(content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(16.dp))
        .border(1.dp,Color(0xFF293241),RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement=Arrangement.spacedBy(9.dp),content=content)
}
@Composable private fun Header(title:String, subtitle:String) {
    Column(verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Text(title,color=Gold,fontWeight=FontWeight.Black,fontSize=16.sp,letterSpacing=1.sp)
        Text(subtitle,color=Muted,fontSize=10.sp,letterSpacing=.8.sp)
    }
}
@Composable private fun Metric(label:String,value:String,accent:Color=White,modifier:Modifier=Modifier) {
    Column(modifier.background(Panel2,RoundedCornerShape(12.dp)).padding(11.dp)) {
        Text(label,color=Muted,fontSize=9.sp,fontWeight=FontWeight.Bold)
        Text(value,color=accent,fontWeight=FontWeight.ExtraBold,fontSize=17.sp)
    }
}
@Composable private fun DeskScreen(onTrade:()->Unit,onAuto:()->Unit,onAnalyze:()->Unit,connected:Boolean) {
    LazyColumn(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        item { Header("TRADING DESK","DERIV MT5 · AI-ASSISTED WORKSPACE") }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Metric("CONNECTION",if(connected)"LIVE" else "OFFLINE",if(connected)Green else Red,Modifier.weight(1f))
            Metric("ACCOUNT","DEMO",Gold,Modifier.weight(1f))
        } }
        item { PanelCard {
            Text("ACCOUNT OVERVIEW",color=Muted,fontSize=10.sp,fontWeight=FontWeight.Bold)
            Text("--",color=White,fontSize=30.sp,fontWeight=FontWeight.Black)
            Text("Balance will appear when an authenticated MT5 data connection is implemented.",color=Muted,fontSize=11.sp)
        } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            Metric("OPEN POSITIONS","--",Gold,Modifier.weight(1f))
            Metric("TODAY P/L","--",Green,Modifier.weight(1f))
        } }
        item { PanelCard {
            Text("QUICK ACTIONS",color=Gold,fontWeight=FontWeight.Bold)
            ActionRow("Open trading terminal","Access Deriv",onTrade)
            ActionRow("Analyze market","Signal scanner",onAnalyze)
            ActionRow("AutoTrader","Automation controls",onAuto)
        } }
        item { PanelCard {
            Text("SYSTEM STATUS",color=Gold,fontWeight=FontWeight.Bold)
            Text("UI foundation ready. MT5 data bridge and order execution are still to be connected.",color=Muted,fontSize=12.sp)
        } }
    }
}
@Composable private fun ActionRow(title:String,sub:String,onClick:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=onClick).padding(vertical=7.dp),verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title,color=White,fontWeight=FontWeight.Bold); Text(sub,color=Muted,fontSize=10.sp) }
        Icon(Icons.Default.ChevronRight,null,tint=Gold)
    }
}
@Composable private fun TradeScreen(onOpenTerminal:()->Unit) {
    val context = LocalContext.current
    var direction by remember { mutableStateOf("BUY") }
    var showApproval by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("No order is pending.") }
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("TRADING TERMINAL","DERIV MT5 · IN-APP WEB TERMINAL")
        PanelCard {
            Text("OPEN DERIV MT5 INSIDE THIS APP",color=Gold,fontWeight=FontWeight.Bold)
            Text("Sign in directly on Deriv's official demo MT5 web terminal. Your password stays in the Deriv page and is not collected by this app.",color=Muted,fontSize=12.sp)
            Button(onClick=onOpenTerminal,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Green)){Text("OPEN MT5 TERMINAL")}
        }
        PanelCard {
            Text("CONNECT ACCESSIBILITY ASSIST",color=Gold,fontWeight=FontWeight.Bold)
            Text("Enable the service so the app can look for the approved Buy/Sell button in Chrome. Android will show a system permission screen; enable it only if you understand and accept this access.",color=Muted,fontSize=12.sp)
            Button(onClick={context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Green)){Text("OPEN ACCESSIBILITY SETTINGS")}
        }
        PanelCard {
            Text("PREPARE YOUR MT5 ORDER",color=Gold,fontWeight=FontWeight.Bold)
            Text("1. Open your logged-in Deriv MT5 tab in Chrome.\n2. Select the correct symbol and set volume, stop loss and take profit yourself.\n3. Return here and choose the direction.\n4. Approve only after checking the order details in MT5.",color=White,fontSize=12.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Button(onClick={direction="BUY"},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Green)){Text("BUY")}
                Button(onClick={direction="SELL"},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=Red)){Text("SELL")}
            }
            Button(onClick={showApproval=true},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Bg)){Text("REVIEW & APPROVE $direction",fontWeight=FontWeight.Black)}
            Text(notice,color=Muted,fontSize=10.sp)
        }
        PanelCard {
            Text("IMPORTANT LIMITS",color=Gold,fontWeight=FontWeight.Bold)
            Text("The MT5 terminal now runs inside this app. Order assistance remains experimental. It does not set symbol, volume, SL/TP, read your balance or verify the resulting fill. If the page or button cannot be identified unambiguously, it will not click. Keep MT5 visible and check every order yourself.",color=Muted,fontSize=11.sp)
        }
    }
    if (showApproval) {
        AlertDialog(
            onDismissRequest={showApproval=false},
            title={Text("Approve $direction order?")},
            text={Text("Confirm that Chrome is on your logged-in Deriv MetaTrader 5 order screen and that you have checked the symbol, volume and risk settings. The assist will make one attempt to click the matching $direction button. This may place a real-money trade if your MT5 account is live.")},
            confirmButton={
                TextButton(onClick={
                    context.getSharedPreferences("mt5_assist", android.content.Context.MODE_PRIVATE)
                        .edit().putString("pending_direction",direction)
                        .putLong("pending_since",System.currentTimeMillis())
                        .putString("last_result","WAITING_FOR_CHROME_MT5").apply()
                    notice="Approved. Switch to the MT5 tab in Chrome; one matching button will be attempted."
                    showApproval=false
                    notice="Approved once. Open the in-app MT5 terminal and verify the order screen before any interaction."
                }){Text("APPROVE ONCE",color=Red)}
            },
            dismissButton={TextButton(onClick={showApproval=false}){Text("CANCEL")}}
        )
    }
}
@Composable private fun AnalyzeScreen() {
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("MARKET ANALYZER","SIGNAL STRENGTH · GREEN TO RED")
        PanelCard { Text("LIVE SCANNER NOT CONNECTED",color=Gold,fontWeight=FontWeight.Bold); Text("The scanner interface is reserved for live MT5 candles and indicators. No placeholder BUY/SELL signals are shown.",color=Muted,fontSize=12.sp) }
        listOf("Trend / EMA alignment","RSI momentum","MACD direction","ADX trend strength","Multi-timeframe confirmation").forEach { s -> PanelCard { Text(s,color=White,fontWeight=FontWeight.SemiBold); Text("Waiting for authenticated market feed",color=Muted,fontSize=10.sp) } }
    }
}
@Composable private fun AutoScreen(enabled:Boolean,onEnabled:(Boolean)->Unit,demo:Boolean) {
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("AUTOTRADER","AUTOMATIC EXECUTION CONTROL")
        PanelCard {
            Text("AUTOMATION STATUS",color=Gold,fontWeight=FontWeight.Bold)
            Text(if(enabled)"ARMED" else "STOPPED",color=if(enabled)Green else Muted,fontSize=24.sp,fontWeight=FontWeight.Black)
            Text("Automation is a visual control only until the MT5 execution bridge is implemented and verified.",color=Muted,fontSize=11.sp)
            Button(onClick={onEnabled(!enabled)},enabled=false,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Green)){Text(if(enabled)"STOP" else "START AUTOTRADER")}
            Text(if(demo)"DEMO MODE SELECTED" else "REAL MODE SELECTED · NOT ENABLED",color=if(demo)Green else Red,fontWeight=FontWeight.Bold,fontSize=10.sp)
        }
        PanelCard { Text("RISK CONTROLS",color=Gold,fontWeight=FontWeight.Bold); Text("Position sizing, stop loss, take profit and exposure safeguards will be required before live execution.",color=Muted,fontSize=11.sp) }
    }
}
@Composable private fun RaceScreen() {
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("NEURAL RACE LAB","LIVE MARKET DRIVING SIMULATOR")
        PanelCard { Text("AI DRIVER · LEARNING TRACK",color=Gold,fontWeight=FontWeight.Bold); Text("The PocketTrader-inspired race visualization and reinforcement-learning engine will be adapted to MT5 market candles. Learning is not active until the MT5 feed and trade outcomes are connected.",color=Muted,fontSize=12.sp) }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("BEND INTENSITY","--",Gold,Modifier.weight(1f)); Metric("MARKET FORCE","--",White,Modifier.weight(1f)) }
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { Metric("UP / CALL Q","--",Green,Modifier.weight(1f)); Metric("DOWN / PUT Q","--",Red,Modifier.weight(1f)) }
    }
}
@Composable private fun JournalScreen() {
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("TRADE JOURNAL","EXECUTION HISTORY · PERFORMANCE")
        PanelCard { Text("NO MT5 TRADES LOADED",color=Gold,fontWeight=FontWeight.Bold); Text("Completed and open positions will appear here once account history access is connected.",color=Muted,fontSize=12.sp) }
    }
}
@Composable private fun AccountScreen(onOpen:()->Unit,demo:Boolean) {
    Column(Modifier.fillMaxSize().padding(14.dp),verticalArrangement=Arrangement.spacedBy(11.dp)) {
        Header("ACCOUNT","DERIV AUTHENTICATION & SETTINGS")
        PanelCard { Text(if(demo)"DEMO SELECTED" else "REAL SELECTED",color=Gold,fontWeight=FontWeight.Bold); Text("Credentials are entered only on Deriv's official sign-in page inside the app.",color=Muted,fontSize=11.sp)
            Button(onClick=onOpen,modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Green)){Text("SIGN IN TO DERIV")}
        }
    }
}
