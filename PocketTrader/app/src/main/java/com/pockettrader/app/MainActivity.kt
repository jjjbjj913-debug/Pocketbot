package com.pockettrader.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.lightColorScheme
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
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF233022), secondary = Color(0xFF22B573), background = Color(0xFFF6F1E3), surface = Color(0xFFFFFDF7), onPrimary = Color.White, onSecondary = Color(0xFF233022), onBackground = Color(0xFF233022), onSurface = Color(0xFF233022))) {
                AppRoot(engine)
                UpdateChecker()
            }
        }
    }
}
