package com.samyak.iptvminepro.ui.screens.provider

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.screens.settings.ExtensionsScaffold

/**
 * Post-Add-Provider onboarding screen for installing extensions from a newly added VEGA source.
 * Shows "Skip" in the top bar while 0 extensions are installed, and switches to a bottom
 * "Continue" button once at least one extension from the selected source is installed.
 */
@Composable
fun SetupExtensionsScreen(
    onNavigateBack: () -> Unit,
    onContinue: () -> Unit,
    onSkip: () -> Unit
) {
    ExtensionsScaffold(
        onNavigateBack = onNavigateBack,
        topBarActions = { installedCount ->
            if (installedCount == 0) {
                TextButton(
                    onClick = onSkip,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = LocalContentColor.current
                    )
                ) {
                    Text(
                        text = stringResource(id = R.string.btn_skip),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        },
        bottomBar = { installedCount ->
            if (installedCount > 0) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 8.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Button(
                        onClick = onContinue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .height(52.dp)
                    ) {
                        Text(
                            text = stringResource(id = R.string.btn_continue),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    )
}
