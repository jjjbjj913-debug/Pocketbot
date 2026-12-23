package com.oryveka.olymptrade

import android.annotation.SuppressLint
import android.os.Bundle
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CompanionScreen() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CompanionScreen() {
    var showPlatform by remember { mutableStateOf(false) }
    var selectedAccount by remember { mutableStateOf("Demo") }
    MaterialTheme {
        Scaffold(
            topBar = {
                TopAppBar(title = { Text("Olymp Trade Companion") })
            }
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Connect to the official Olymp Trade platform", style = MaterialTheme.typography.titleMedium)
                Text("Choose the account you intend to use on the platform. This app does not collect or store your Olymp Trade password.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedAccount == "Demo", onClick = { selectedAccount = "Demo" }, label = { Text("Demo") })
                    FilterChip(selected = selectedAccount == "Real", onClick = { selectedAccount = "Real" }, label = { Text("Real") })
                }
                Card(shape = RoundedCornerShape(12.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Account selected: $selectedAccount", style = MaterialTheme.typography.titleSmall)
                        Text("Sign in directly on Olymp Trade. Your account mode and balance are shown by the broker, not simulated here.")
                        Button(onClick = { showPlatform = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (showPlatform) "Reload platform" else "Open Olymp Trade")
                        }
                    }
                }
                if (!showPlatform) {
                    Text("Trading automation is not enabled in this build. No orders are sent and no broker balance is fabricated.", style = MaterialTheme.typography.bodyMedium)
                    Text("Use Demo first. Real-money trading is not controlled by this companion app.", style = MaterialTheme.typography.bodySmall)
                } else {
                    OlympWebView(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun OlympWebView(modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.javaScriptCanOpenWindowsAutomatically = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = WebViewClient()
                webChromeClient = WebChromeClient()
                loadUrl("https://olymptrade.com/")
            }
        },
        update = { }
    )
}
