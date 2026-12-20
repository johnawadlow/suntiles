package com.wadlow.fidgetgames

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.ui.graphics.toArgb
import com.wadlow.fidgetgames.ui.FidgetBoardScreen
import com.wadlow.fidgetgames.ui.SuntilePreferences

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialSettings = SuntilePreferences(applicationContext).load()
        val systemIsDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val isNight = initialSettings.isNightMode(systemIsDark)
        val initialSky = initialSettings.activeSkyTheme(isNight)

        window.decorView.setBackgroundColor(initialSky.mid.toArgb())

        val barStyle = if (isNight) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
            statusBarStyle = barStyle,
            navigationBarStyle = barStyle,
        )

        setContent {
            FidgetBoardScreen()
        }
    }
}
