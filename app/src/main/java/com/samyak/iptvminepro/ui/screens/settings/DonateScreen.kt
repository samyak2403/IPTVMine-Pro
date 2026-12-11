package com.samyak.iptvminepro.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Favorite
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.delay

private const val BUY_ME_A_COFFEE_URL = "https://buymeacoffee.com/mr_samyakkamble"
private const val UPI_ID = "samyakkamble01430-4@oksbi"

@Composable
fun DonateScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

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

    var justCopiedUpi by remember { mutableStateOf(false) }
    LaunchedEffect(justCopiedUpi) {
        if (justCopiedUpi) {
            delay(2000L)
            justCopiedUpi = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBackground)
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Calm Hero Appreciation Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardColor,
            border = BorderStroke(0.75.dp, borderColor),
            shadowElevation = if (isDark) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = Color(0xFFF43F5E).copy(alpha = if (isDark) 0.18f else 0.12f),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = Color(0xFFF43F5E),
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(id = R.string.donate_header_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.25).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = stringResource(id = R.string.donate_header_desc),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        lineHeight = 19.sp
                    )
                }
            }
        }

        Text(
            text = "CONTRIBUTION METHODS",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.6.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp)
        )

        // Buy Me a Coffee Card
        DonateOptionCard(
            title = stringResource(id = R.string.donate_bmc_title),
            subtitle = "buymeacoffee.com/mr_samyakkamble",
            subtitleColor = if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309),
            description = stringResource(id = R.string.donate_bmc_desc),
            cardColor = cardColor,
            borderColor = borderColor,
            isDark = isDark,
            leadingBadge = {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = if (isDark) Color(0xFF2B2412) else Color(0xFFFFF8DB),
                    border = BorderStroke(
                        0.75.dp,
                        if (isDark) Color(0xFFFFDD00).copy(alpha = 0.25f) else Color(0xFFF59E0B).copy(alpha = 0.25f)
                    ),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.Coffee,
                            contentDescription = stringResource(id = R.string.donate_bmc_title),
                            tint = if (isDark) Color(0xFFFFDD00) else Color(0xFF78350F),
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }
        ) {
            TactileActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openBuyMeACoffee(context)
                },
                containerColor = Color(0xFFFFDD00),
                contentColor = Color(0xFF111111)
            ) {
                Icon(
                    imageVector = Icons.Filled.Coffee,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.btn_open_bmc),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.1).sp
                )
            }
        }

        // UPI (India) Card
        val copiedMessage = stringResource(id = R.string.donate_upi_copied)
        DonateOptionCard(
            title = stringResource(id = R.string.donate_upi_title),
            subtitle = UPI_ID,
            subtitleColor = if (isDark) Color(0xFF4ADE80) else Color(0xFF15803D),
            description = stringResource(id = R.string.donate_upi_desc),
            cardColor = cardColor,
            borderColor = borderColor,
            isDark = isDark,
            leadingBadge = {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = Color.White,
                    border = BorderStroke(0.75.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.size(46.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(6.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_upi),
                            contentDescription = stringResource(id = R.string.donate_upi_title),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        ) {
            TactileActionButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    payViaUpi(context)
                },
                containerColor = Color(0xFF16A34A),
                contentColor = Color.White
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.White,
                    modifier = Modifier.size(22.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(3.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.ic_upi),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(id = R.string.btn_pay_upi),
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.1).sp
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Secondary copy action with instant inline copied state confirmation
            val copyInteraction = remember { MutableInteractionSource() }
            val copyPressed by copyInteraction.collectIsPressedAsState()
            val copyScale by animateFloatAsState(
                targetValue = if (copyPressed) 0.97f else 1f,
                animationSpec = spring(Spring.DampingRatioNoBouncy, Spring.StiffnessHigh),
                label = "copyUpiScale"
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (justCopiedUpi) {
                    Color(0xFF16A34A).copy(alpha = if (isDark) 0.20f else 0.12f)
                } else {
                    if (isDark) Color(0xFF1A1A20) else Color(0xFFF3F5F8)
                },
                border = BorderStroke(
                    0.75.dp,
                    if (justCopiedUpi) {
                        Color(0xFF16A34A).copy(alpha = 0.45f)
                    } else {
                        borderColor
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .graphicsLayer {
                        scaleX = copyScale
                        scaleY = copyScale
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(
                        interactionSource = copyInteraction,
                        indication = null,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (copyUpiId(context, copiedMessage)) {
                                justCopiedUpi = true
                            }
                        }
                    )
            ) {
                AnimatedContent(
                    targetState = justCopiedUpi,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "copyUpiContent",
                    modifier = Modifier.fillMaxSize()
                ) { copied ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = null,
                            tint = if (copied || !isDark) Color(0xFF15803D) else Color(0xFF4ADE80),
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (copied) copiedMessage else stringResource(id = R.string.btn_copy_upi),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (copied || !isDark) Color(0xFF15803D) else Color(0xFF4ADE80)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DonateOptionCard(
    title: String,
    subtitle: String,
    subtitleColor: Color,
    description: String,
    cardColor: Color,
    borderColor: Color,
    isDark: Boolean,
    leadingBadge: @Composable () -> Unit,
    actions: @Composable ColumnScope.() -> Unit
) {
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
                leadingBadge()
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                fontSize = 13.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 19.sp
            )
            Spacer(modifier = Modifier.height(14.dp))
            actions()
        }
    }
}

@Composable
private fun TactileActionButton(
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "tactileButtonScale"
    )

    Button(
        onClick = onClick,
        interactionSource = interactionSource,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 0.dp,
            pressedElevation = 0.dp
        ),
        content = content
    )
}

private fun openBuyMeACoffee(context: Context) {
    try {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(BUY_ME_A_COFFEE_URL))
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Could not open the link. Please ensure a browser is installed.", Toast.LENGTH_LONG).show()
    }
}

private fun payViaUpi(context: Context) {
    val upiUri = Uri.parse(
        "upi://pay?pa=$UPI_ID&pn=Samyak%20Kamble&cu=INR"
    )
    val intent = Intent(Intent.ACTION_VIEW, upiUri)
    // resolveActivity works because <queries> declares the upi scheme
    if (intent.resolveActivity(context.packageManager) != null) {
        try {
            context.startActivity(Intent.createChooser(intent, "Pay via"))
        } catch (e: Exception) {
            Toast.makeText(context, "No UPI app found. Copy the UPI ID instead.", Toast.LENGTH_LONG).show()
        }
    } else {
        Toast.makeText(context, "No UPI app found. Copy the UPI ID instead.", Toast.LENGTH_LONG).show()
    }
}

private fun copyUpiId(context: Context, message: String): Boolean {
    return try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("UPI ID", UPI_ID))
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        true
    } catch (e: Exception) {
        Toast.makeText(context, "Could not copy UPI ID.", Toast.LENGTH_SHORT).show()
        false
    }
}
