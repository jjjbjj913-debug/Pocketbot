package com.pockettrader.app

import android.Manifest
import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import com.pockettrader.app.ui.AppRoot
import com.pockettrader.app.ui.UpdateChecker

object PipController {
    @Volatile private var activity: MainActivity? = null

    @Volatile var mt5TerminalVisible: Boolean = false
        set(value) {
            field = value
            activity?.updatePipParams(value)
        }

    fun attach(host: MainActivity) {
        activity = host
        host.updatePipParams(mt5TerminalVisible)
    }

    fun detach(host: MainActivity) {
        if (activity === host) activity = null
    }
}

class MainActivity : ComponentActivity() {
    fun updatePipParams(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return

        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))

        // Android 12+ must be told ahead of time that the activity may
        // automatically enter PiP when the user switches away from it.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(enabled)
        }

        setPictureInPictureParams(builder.build())
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // Compatibility fallback for Android 8–11. Android 12+ uses the
        // auto-enter flag set while the MT5 terminal is visible.
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            PipController.mt5TerminalVisible
        ) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PipController.attach(this)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val engine = (application as App).engine
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFFF2C94C),
                    onPrimary = Color(0xFF111318),
                    secondary = Color(0xFF22C55E),
                    onSecondary = Color(0xFF07140D),
                    background = Color(0xFF090B10),
                    onBackground = Color(0xFFF4F6FA),
                    surface = Color(0xFF121720),
                    onSurface = Color(0xFFF4F6FA),
                    surfaceVariant = Color(0xFF1B2330),
                    onSurfaceVariant = Color(0xFFB4BDCA),
                    outline = Color(0xFF344052),
                    error = Color(0xFFFF5B64),
                    onError = Color(0xFF1A080A)
                )
            ) {
                CompositionLocalProvider(LocalContentColor provides Color(0xFFF4F6FA)) {
                    AppRoot(engine)
                    UpdateChecker(engine)
                }
            }
        }
    }

    override fun onDestroy() {
        PipController.detach(this)
        super.onDestroy()
    }
}
