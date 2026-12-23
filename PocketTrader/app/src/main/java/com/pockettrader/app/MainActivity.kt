package com.pockettrader.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.darkColorScheme
import com.pockettrader.app.ui.AppRoot
import com.pockettrader.app.ui.UpdateChecker

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val engine = (application as App).engine
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFF2C94C), secondary = Color(0xFF22C55E), background = Color(0xFF0B0E13), surface = Color(0xFF151A23), onPrimary = Color(0xFF0B0E13), onSecondary = Color.White, onBackground = Color(0xFFF1F4F8), onSurface = Color(0xFFF1F4F8), error = Color(0xFFE05252))) {
                AppRoot(engine)
                UpdateChecker()
            }
        }
    }
}
