package com.derivmt5.mobile

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.content.Intent
import android.net.Uri
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var startButton: Button
    private var agentRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 15, 25)
        window.navigationBarColor = Color.rgb(8, 15, 25)
        buildInterface()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(8, 15, 25))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 18, 18, 12)
            setBackgroundColor(Color.rgb(14, 25, 39))
        }
        header.addView(TextView(this).apply {
            text = "DERIV MT5 AI"
            textSize = 20f
            setTextColor(Color.rgb(92, 220, 180))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        })
        header.addView(TextView(this).apply {
            text = "Standalone terminal workspace"
            textSize = 12f
            setTextColor(Color.LTGRAY)
        })
        val controls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        startButton = Button(this).apply {
            text = "START AGENT"
            isEnabled = false
            setOnClickListener {
                agentRequested = !agentRequested
                text = if (agentRequested) "STOP AGENT" else "START AGENT"
                status.text = if (agentRequested) "Agent requested — automation is not active in this build." else "Agent stopped."
            }
        }
        controls.addView(startButton, LinearParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(Button(this).apply {
            text = "RELOAD"
            setOnClickListener { web.reload() }
        })
        controls.addView(Button(this).apply {
            text = "OPEN"
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(web.url ?: HUB_URL)))
            }
        })
        header.addView(controls)
        status = TextView(this).apply {
            text = "Terminal ready. Sign in directly on Deriv."
            textSize = 12f
            setTextColor(Color.rgb(180, 195, 210))
            setPadding(2, 8, 2, 2)
        }
        header.addView(status)
        root.addView(header)
        web = WebView(this).apply {
            setBackgroundColor(Color.rgb(8, 15, 25))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            settings.javaScriptCanOpenWindowsAutomatically = true
            settings.setSupportMultipleWindows(false)
            settings.loadsImagesAutomatically = true
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView?, title: String?) {
                    status.text = title?.take(100) ?: "Deriv terminal"
                }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    status.text = "Connected page: " + (url ?: "Deriv")
                }
            }
            loadUrl(HUB_URL)
        }
        root.addView(web, LinearParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun LinearParams(w: Int, h: Int, weight: Float = 0f) =
        LinearLayout.LayoutParams(w, h, weight)

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }

    companion object {
        private const val HUB_URL = "https://home.deriv.com/"
    }
}
