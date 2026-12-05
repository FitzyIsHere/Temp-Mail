package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.example.ui.navigation.TempMailApp
import com.example.ui.theme.TempMailTheme
import com.example.ui.theme.ThemePreference

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val appContainer = (application as TempMailApplication).container

    setContent {
      var themePreference by rememberSaveable { mutableStateOf(ThemePreference.SYSTEM) }
      val systemDark = isSystemInDarkTheme()
      val isDark =
        when (themePreference) {
          ThemePreference.SYSTEM -> systemDark
          ThemePreference.LIGHT -> false
          ThemePreference.DARK -> true
        }

      DisposableEffect(isDark) {
        enableEdgeToEdge(
          statusBarStyle =
            if (isDark) {
              SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            },
          navigationBarStyle =
            if (isDark) {
              SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
              SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            },
        )
        onDispose {}
      }

      TempMailTheme(themePreference = themePreference) {
        TempMailApp(
          container = appContainer,
          themePreference = themePreference,
          onCycleTheme = {
            themePreference =
              when (themePreference) {
                ThemePreference.SYSTEM -> ThemePreference.LIGHT
                ThemePreference.LIGHT -> ThemePreference.DARK
                ThemePreference.DARK -> ThemePreference.SYSTEM
              }
          },
        )
      }
    }
  }
}
