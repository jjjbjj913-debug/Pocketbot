package com.pockettrader.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import android.app.PictureInPictureParams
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
    @Volatile var mt5TerminalVisible: Boolean = false
}

class MainActivity : ComponentActivity() {
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && PipController.mt5TerminalVisible) {
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(16, 9))
                .build()
            enterPictureInPictureMode(params)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
}
