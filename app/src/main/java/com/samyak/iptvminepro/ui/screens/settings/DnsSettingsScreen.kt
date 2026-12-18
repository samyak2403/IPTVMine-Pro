package com.samyak.iptvminepro.ui.screens.settings

import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.GppBad
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.network.DnsMode
import com.samyak.iptvminepro.network.DnsPreferenceManager
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.update.ShizukuAppUpdater
import com.samyak.iptvminepro.update.ShizukuStatus
import com.samyak.iptvminepro.update.ShizukuSystemTools
import com.samyak.iptvminepro.update.rememberShizukuStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DnsSettingsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val keyboardController = LocalSoftwareKeyboardController.current

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDark = isBlackTheme || isDarkTheme

    val pageBackground = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0E0E10)
        else -> Color(0xFFF5F6F8)
    }
    val cardColor = when {
        isBlackTheme -> Color(0xFF111114)
        isDarkTheme -> MaterialTheme.colorScheme.surface
        else -> Color.White
    }
    val borderColor = when {
        isBlackTheme -> Color.White.copy(alpha = 0.08f)
        isDarkTheme -> Color.White.copy(alpha = 0.09f)
        else -> Color(0xFFE2E8F0)
    }

    var currentMode by remember { mutableStateOf(DnsPreferenceManager.getMode(context)) }
    var customUrl by remember { mutableStateOf(DnsPreferenceManager.getCustomUrl(context)) }
    var isTesting by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    var testSuccess by remember { mutableStateOf<Boolean?>(null) }
    var activeTestJob by remember { mutableStateOf<Job?>(null) }
    val shizukuStatus by rememberShizukuStatus()
    var systemDnsState by remember { mutableStateOf(ShizukuSystemTools.getSystemPrivateDnsState(context)) }
    var isApplyingSystemDns by remember { mutableStateOf(false) }

    fun runTest(mode: DnsMode, url: String? = null) {
        activeTestJob?.cancel()
        activeTestJob = scope.launch {
            isTesting = true
            testResult = null
            testSuccess = null
            val (success, latency) = DnsPreferenceManager.testDns(mode, url)
            isTesting = false
            testSuccess = success
            testResult = when {
                latency == -1L -> "Enter a valid HTTPS DoH URL"
                success -> "Resolving in ${latency}ms"
                else -> "Resolver unreachable"
            }
        }
    }

    LaunchedEffect(Unit) {
        runTest(currentMode, if (currentMode == DnsMode.CUSTOM) customUrl else null)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        // Unified Live Encryption Status & Latency Card
        DnsStatusCard(
            currentMode = currentMode,
            isTesting = isTesting,
            testSuccess = testSuccess,
            testResult = testResult,
            cardColor = cardColor,
            borderColor = borderColor,
            isDark = isDark,
            onTestClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                runTest(currentMode, if (currentMode == DnsMode.CUSTOM) customUrl else null)
            }
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "DNS RESOLVER",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )

        // Inset Grouped Resolver List
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            border = BorderStroke(0.75.dp, borderColor),
            shadowElevation = if (isDark) 0.dp else 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val entries = DnsMode.entries
                entries.forEachIndexed { index, mode ->
                    val isSelected = currentMode == mode
                    DnsResolverRow(
                        mode = mode,
                        isSelected = isSelected,
                        isDark = isDark,
                        customUrl = customUrl,
                        onCustomUrlChange = { customUrl = it },
                        onSaveCustomUrl = {
                            keyboardController?.hide()
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            DnsPreferenceManager.setCustomUrl(context, customUrl)
                            Toast.makeText(context, "Custom DoH URL saved", Toast.LENGTH_SHORT).show()
                            runTest(DnsMode.CUSTOM, customUrl)
                        },
                        onSelect = {
                            if (currentMode != mode) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentMode = mode
                                DnsPreferenceManager.setMode(context, mode)
                                runTest(mode, if (mode == DnsMode.CUSTOM) customUrl else null)
                            }
                        }
                    )
                    if (index < entries.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 16.dp),
                            thickness = 0.5.dp,
                            color = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "DNS over HTTPS encrypts domain lookups via TLS so your ISP and local network cannot inspect or tamper with requests.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            lineHeight = 17.sp,
            modifier = Modifier.padding(horizontal = 12.dp)
        )

        Spacer(modifier = Modifier.height(22.dp))

        Text(
            text = "SYSTEM PRIVATE DNS (SHIZUKU)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp, bottom = 8.dp)
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardColor,
            border = BorderStroke(0.75.dp, borderColor),
            shadowElevation = if (isDark) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "System-Wide Encrypted DNS",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Current system mode: ${systemDnsState.summary}. Applies DNS over TLS across WebView and Android TV without root.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.sp
                )
                if (systemDnsState.isSupported) {
                    Spacer(modifier = Modifier.height(12.dp))
                    when (shizukuStatus) {
                        ShizukuStatus.NOT_RUNNING -> {
                            Text(
                                text = "Shizuku service is not running. Start Shizuku to configure system Private DNS.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        ShizukuStatus.PERMISSION_REQUIRED -> {
                            Button(
                                onClick = { ShizukuAppUpdater.requestPermission() },
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text("Grant Shizuku Permission")
                            }
                        }
                        ShizukuStatus.READY -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Button(
                                    onClick = {
                                        scope.launch {
                                            isApplyingSystemDns = true
                                            val result = ShizukuSystemTools.applySystemPrivateDns(currentMode, customUrl)
                                            isApplyingSystemDns = false
                                            systemDnsState = ShizukuSystemTools.getSystemPrivateDnsState(context)
                                            result.onSuccess { applied ->
                                                Toast.makeText(
                                                    context,
                                                    "System Private DNS set to $applied",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }.onFailure { err ->
                                                Toast.makeText(
                                                    context,
                                                    err.message ?: "Failed to update system DNS",
                                                    Toast.LENGTH_LONG
                                                ).show()
                                            }
                                        }
                                    },
                                    enabled = !isApplyingSystemDns,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    if (isApplyingSystemDns) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Text(
                                        text = if (currentMode == DnsMode.OFF) {
                                            "Reset to Automatic"
                                        } else {
                                            "Apply System-Wide"
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (systemDnsState.mode.equals("hostname", ignoreCase = true) && currentMode != DnsMode.OFF) {
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                isApplyingSystemDns = true
                                                val result = ShizukuSystemTools.applySystemPrivateDns(DnsMode.OFF, "")
                                                isApplyingSystemDns = false
                                                systemDnsState = ShizukuSystemTools.getSystemPrivateDnsState(context)
                                                result.onSuccess {
                                                    Toast.makeText(context, "System Private DNS reset to Automatic", Toast.LENGTH_SHORT).show()
                                                }.onFailure { err ->
                                                    Toast.makeText(context, err.message ?: "Failed to reset DNS", Toast.LENGTH_LONG).show()
                                                }
                                            }
                                        },
                                        enabled = !isApplyingSystemDns,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Reset")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun DnsStatusCard(
    currentMode: DnsMode,
    isTesting: Boolean,
    testSuccess: Boolean?,
    testResult: String?,
    cardColor: Color,
    borderColor: Color,
    isDark: Boolean,
    onTestClick: () -> Unit
) {
    val isProtected = currentMode != DnsMode.OFF
    val accentColor by animateColorAsState(
        targetValue = when {
            !isProtected -> MaterialTheme.colorScheme.error
            testSuccess == false -> Color(0xFFF59E0B)
            else -> MaterialTheme.colorScheme.primary
        },
        label = "dnsStatusAccent"
    )

    val testInteraction = remember { MutableInteractionSource() }
    val isTestPressed by testInteraction.collectIsPressedAsState()
    val testScale by animateFloatAsState(
        targetValue = if (isTestPressed) 0.94f else 1f,
        animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
        label = "dnsTestScale"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(0.75.dp, borderColor),
        shadowElevation = if (isDark) 0.dp else 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = accentColor.copy(alpha = if (isDark) 0.18f else 0.12f),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isProtected) Icons.Filled.Security else Icons.Outlined.GppBad,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isProtected) "Encrypted DNS Active" else "System Default DNS",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = currentMode.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Tactile pill Test button
                Surface(
                    onClick = onTestClick,
                    enabled = !isTesting,
                    interactionSource = testInteraction,
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.20f else 0.12f),
                    modifier = Modifier.graphicsLayer {
                        scaleX = testScale
                        scaleY = testScale
                    }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp)
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Testing",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Speed,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Test",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            HorizontalDivider(
                thickness = 0.5.dp,
                color = if (isDark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.06f)
            )

            Spacer(modifier = Modifier.height(10.dp))

            // Live latency / status strip
            AnimatedContent(
                targetState = Triple(isTesting, testSuccess, testResult),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "dnsLatencyBanner"
            ) { (testing, success, result) ->
                val dotColor = when {
                    testing -> MaterialTheme.colorScheme.primary
                    success == true -> Color(0xFF16A34A)
                    success == false -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = when {
                                testing -> "Checking resolver latency..."
                                result != null -> result
                                else -> "Tap Test to check response time"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Medium,
                            color = if (success == false) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isProtected) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "TLS",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DnsResolverRow(
    mode: DnsMode,
    isSelected: Boolean,
    isDark: Boolean,
    customUrl: String,
    onCustomUrlChange: (String) -> Unit,
    onSaveCustomUrl: () -> Unit,
    onSelect: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
        label = "resolverRowPress"
    )
    val checkScale by animateFloatAsState(
        targetValue = if (isSelected) 1f else 0.88f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
        label = "resolverCheckScale"
    )
    val rowBg by animateColorAsState(
        targetValue = when {
            isPressed -> if (isDark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f)
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.09f else 0.05f)
            else -> Color.Transparent
        },
        label = "resolverRowBg"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .selectable(
                    selected = isSelected,
                    onClick = onSelect,
                    role = Role.RadioButton,
                    interactionSource = interactionSource,
                    indication = null
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = mode.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontSize = 15.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (mode.badge.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.22f else 0.14f)
                            } else {
                                if (isDark) Color.White.copy(alpha = 0.07f) else Color(0xFFF1F5F9)
                            }
                        ) {
                            Text(
                                text = mode.badge,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = mode.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 17.5.sp
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Box(
                modifier = Modifier
                    .size(22.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                    }
                    .clip(CircleShape)
                    .then(
                        if (isSelected) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
                        } else {
                            Modifier.border(
                                width = 1.5.dp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                shape = CircleShape
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // Expandable Custom URL Input
        if (mode == DnsMode.CUSTOM) {
            AnimatedVisibility(
                visible = isSelected,
                enter = expandVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
                ) + fadeIn(),
                exit = shrinkVertically(
                    animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow)
                ) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 14.dp)
                ) {
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = onCustomUrlChange,
                        label = { Text("DoH Endpoint URL") },
                        placeholder = { Text("https://example.com/dns-query") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { onSaveCustomUrl() }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(
                            onClick = onSaveCustomUrl,
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Save & Test", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
