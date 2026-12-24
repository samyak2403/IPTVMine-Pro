package com.samyak.iptvminepro

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import com.samyak.iptvminepro.ui.screens.tv.SearchScreen
import com.samyak.iptvminepro.ui.theme.IPTVMineProTheme

class SearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = androidx.compose.ui.platform.LocalContext.current
            val themeMode by com.samyak.iptvminepro.ui.theme.ThemePreferenceManager.observeThemeMode(context)
            val isBlackTheme by com.samyak.iptvminepro.ui.theme.ThemePreferenceManager.observeBlackTheme(context)
            IPTVMineProTheme(themeMode = themeMode, blackTheme = isBlackTheme) {
                SearchScreen(
                    onChannelClick = { channel ->
                        com.samyak.iptvminepro.provider.RecentChannelsRepository.launchChannelPlayer(
                            context,
                            channel
                        )
                    },
                    onBack = { finish() }
                )
            }
        }
    }
}
