package com.samyak.iptvminepro.ui.screens.settings

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun TmdbApiKeySettingsScreen() {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val scrollState = rememberScrollState()

    val savedKey by TmdbApiKeyPreferenceManager.observeApiKey(context)
    var inputKey by remember(savedKey) { mutableStateOf(savedKey) }
    var showKey by remember { mutableStateOf(false) }

    val screenBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> MaterialTheme.colorScheme.background
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }
    val fieldBackground = if (isBlackTheme || isDarkTheme) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    val accentCyan = Color(0xFF32ADE6)
    val activeGreen = Color(0xFF34C759)

    val normalizedInput = inputKey.trim()
    val hasChanges = normalizedInput != savedKey
    val canSave = hasChanges && normalizedInput.isNotEmpty()
    val canClear = savedKey.isNotEmpty() || inputKey.isNotEmpty()

    fun handleSave() {
        focusManager.clearFocus()
        if (normalizedInput.isEmpty()) {
            TmdbApiKeyPreferenceManager.clearApiKey(context)
            inputKey = ""
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            Toast.makeText(context, "Using bundled environment key", Toast.LENGTH_SHORT).show()
        } else {
            TmdbApiKeyPreferenceManager.setApiKey(context, normalizedInput)
            inputKey = normalizedInput
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            Toast.makeText(context, "Custom TMDB API key saved", Toast.LENGTH_SHORT).show()
        }
    }

    fun handleClear() {
        focusManager.clearFocus()
        TmdbApiKeyPreferenceManager.clearApiKey(context)
        inputKey = ""
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        Toast.makeText(context, "Using bundled environment key", Toast.LENGTH_SHORT).show()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        // Overview Card
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Key,
                        contentDescription = null,
                        tint = accentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TMDB API Key",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Optional custom key for story metadata. If set, it overrides the bundled environment key.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        color = if (savedKey.isNotEmpty()) activeGreen.copy(alpha = 0.14f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.10f),
                        shape = RoundedCornerShape(50)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (savedKey.isNotEmpty()) activeGreen else MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (savedKey.isNotEmpty()) "Using custom key" else "Using default sources",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (savedKey.isNotEmpty()) activeGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "CUSTOM KEY",
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )

        // Input Card
        Surface(
            color = cardBackground,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                width = 1.dp,
                color = if (savedKey.isNotEmpty()) accentCyan.copy(alpha = 0.55f) else cardBorderColor
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                TextField(
                    value = inputKey,
                    onValueChange = { inputKey = it },
                    placeholder = {
                        Text(
                            text = "Enter TMDB API v3 key",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { handleSave() }
                    ),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (inputKey.isNotEmpty()) {
                                IconButton(onClick = { inputKey = "" }) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear input",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { showKey = !showKey }) {
                                Icon(
                                    imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key",
                                    tint = accentCyan,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    },
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = fieldBackground,
                        unfocusedContainerColor = fieldBackground,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        cursorColor = accentCyan
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AppleActionButton(
                        label = "Clear",
                        enabled = canClear,
                        containerColor = fieldBackground,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        onClick = { handleClear() },
                        modifier = Modifier.weight(1f)
                    )
                    AppleActionButton(
                        label = "Save",
                        enabled = canSave,
                        containerColor = Color(0xFF26A69A),
                        contentColor = Color.White,
                        onClick = { handleSave() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun AppleActionButton(
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh),
        label = "tmdbButtonScale"
    )

    Box(
        modifier = modifier
            .height(44.dp)
            .scale(pressScale)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) containerColor else containerColor.copy(alpha = 0.4f))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) contentColor else contentColor.copy(alpha = 0.45f)
        )
    }
}
