package com.samyak.iptvminepro.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.ContributorSummary
import com.samyak.iptvminepro.model.ContributorTier
import com.samyak.iptvminepro.provider.ContributorsRepository
import com.samyak.iptvminepro.utils.ContributorUtils
import com.samyak.iptvminepro.ui.theme.ColorPrimary
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ContributorsScreen(
    onDeveloperClick: (ContributorSummary) -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scrollState = rememberScrollState()

    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val reducedMotion = rememberContributorsReducedMotion()

    val screenBg = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF0F0F12)
        else -> Color(0xFFF2F2F7)
    }
    val cardBg = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorder = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    var contributors by remember { mutableStateOf(ContributorUtils.fallbackContributors()) }
    var isLoading by remember { mutableStateOf(true) }
    var isFromFallback by remember { mutableStateOf(false) }
    var reloadNonce by remember { mutableIntStateOf(0) }

    LaunchedEffect(reloadNonce) {
        isLoading = true
        val result = ContributorsRepository.fetchContributors(forceRefresh = reloadNonce > 0)
        contributors = result.contributors
        isFromFallback = result.isFromFallback
        isLoading = false
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }.onFailure {
            Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Developer App Message Hero Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(ColorPrimary.copy(alpha = if (isDarkSurface) 0.18f else 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Groups,
                            contentDescription = null,
                            tint = ColorPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.contributors_hero_title),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.3).sp,
                            color = primaryText
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.contributors_hero_subtitle),
                            fontSize = 12.5.sp,
                            color = secondaryText
                        )
                    }
                    if (isLoading) {
                        CircularProgressIndicator(
                            color = ColorPrimary,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
                        IconButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                reloadNonce++
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = stringResource(R.string.contributors_refresh),
                                tint = secondaryText,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = stringResource(R.string.contributors_app_message),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = primaryText.copy(alpha = 0.85f)
                )

                Spacer(modifier = Modifier.height(12.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val totalCommits = contributors.sumOf { it.contributions }
                    ContributorStatChip(
                        label = if (contributors.size == 1) "1 Developer" else "${contributors.size} Developers",
                        dotColor = ColorPrimary,
                        isDarkSurface = isDarkSurface
                    )
                    if (totalCommits > 0) {
                        ContributorStatChip(
                            label = "$totalCommits Total Commits",
                            dotColor = Color(0xFF34C759),
                            isDarkSurface = isDarkSurface
                        )
                    }
                    if (isFromFallback && !isLoading) {
                        ContributorStatChip(
                            label = "Offline snapshot",
                            dotColor = Color(0xFFFF9500),
                            isDarkSurface = isDarkSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Developers List Section
        Text(
            text = stringResource(R.string.contributors_section_developers),
            fontSize = 12.sp,
            letterSpacing = 0.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = primaryText.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(start = 6.dp, bottom = 8.dp)
                .semantics { heading() }
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            contributors.forEach { contributor ->
                DeveloperCard(
                    contributor = contributor,
                    cardBg = cardBg,
                    cardBorder = cardBorder,
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    isDarkSurface = isDarkSurface,
                    reducedMotion = reducedMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onDeveloperClick(contributor)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Contribute to Project Section
        Text(
            text = stringResource(R.string.contributors_section_project),
            fontSize = 12.sp,
            letterSpacing = 0.6.sp,
            fontWeight = FontWeight.SemiBold,
            color = primaryText.copy(alpha = 0.55f),
            modifier = Modifier
                .padding(start = 6.dp, bottom = 8.dp)
                .semantics { heading() }
        )

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                ContributorActionRow(
                    iconPainter = R.drawable.ic_github,
                    iconTint = primaryText,
                    iconBg = if (isDarkSurface) Color(0xFF262629) else Color(0xFFF2F2F7),
                    title = stringResource(R.string.contributors_contribute_title),
                    subtitle = stringResource(R.string.contributors_contribute_desc),
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    reducedMotion = reducedMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openUrl(ContributorUtils.REPO_URL)
                    }
                )
                HorizontalDivider(
                    color = cardBorder.copy(alpha = 0.8f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(start = 58.dp)
                )
                ContributorVectorActionRow(
                    icon = Icons.Rounded.Code,
                    iconTint = Color(0xFF0A84FF),
                    title = stringResource(R.string.contributors_view_graph),
                    subtitle = "github.com/${ContributorUtils.REPO_OWNER}/${ContributorUtils.REPO_NAME}/graphs/contributors",
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    reducedMotion = reducedMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openUrl(ContributorUtils.CONTRIBUTORS_GRAPH_URL)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DeveloperCard(
    contributor: ContributorSummary,
    cardBg: Color,
    cardBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "DevCardPressScale"
    )
    val isOwner = contributor.login.equals(ContributorUtils.REPO_OWNER, ignoreCase = true)
    val tier = ContributorUtils.contributorTierFor(contributor.contributions, isOwner)
    val badgeStyle = roleBadgeStyle(contributor.roleLabel, tier, isDarkSurface)

    val cardShape = RoundedCornerShape(16.dp)
    Surface(
        shape = cardShape,
        color = cardBg,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (isDarkSurface) Color(0xFF262629) else Color(0xFFE5E5EA))
                    .border(0.5.dp, cardBorder, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = contributor.displayName.firstOrNull()?.uppercase() ?: "D",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    color = secondaryText
                )
                if (contributor.avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(contributor.avatarUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = contributor.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = contributor.displayName,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-0.2).sp,
                        color = primaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (tier.isVerified) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified Contributor",
                            tint = badgeStyle.accentColor,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = "@${contributor.login}",
                    fontSize = 13.sp,
                    color = secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    ContributorRoleBadge(
                        roleLabel = contributor.roleLabel,
                        style = badgeStyle
                    )

                    if (contributor.contributions > 0) {
                        Surface(
                            shape = ContributorBadgeShape,
                            color = if (isDarkSurface) Color(0xFF262629) else Color(0xFFF2F2F7),
                            border = BorderStroke(0.75.dp, cardBorder),
                            modifier = Modifier.height(ContributorBadgeHeight)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Commit,
                                    contentDescription = null,
                                    tint = secondaryText,
                                    modifier = Modifier.size(12.5.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "${contributor.contributions}",
                                    fontSize = 11.5.sp,
                                    letterSpacing = 0.1.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = secondaryText,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = stringResource(R.string.desc_navigate),
                tint = primaryText.copy(alpha = 0.35f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun ContributorStatChip(
    label: String,
    dotColor: Color,
    isDarkSurface: Boolean
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(if (isDarkSurface) Color(0xFF1F1F24) else Color(0xFFF2F2F7))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ContributorActionRow(
    iconPainter: Int,
    iconTint: Color,
    iconBg: Color,
    title: String,
    subtitle: String,
    primaryText: Color,
    secondaryText: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.99f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "ActionRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconPainter),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = primaryText
            )
            Text(
                text = subtitle,
                fontSize = 12.5.sp,
                color = secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = primaryText.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun ContributorVectorActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    primaryText: Color,
    secondaryText: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.99f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "VectorRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = primaryText
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = null,
            tint = primaryText.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
internal fun rememberContributorsReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            AndroidSettings.Global.getFloat(
                context.contentResolver,
                AndroidSettings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        } catch (_: Exception) {
            false
        }
    }
}

private val ContributorBadgeShape = RoundedCornerShape(100.dp)
private val ContributorBadgeHeight = 26.dp

internal data class RoleBadgeStyle(
    val accentColor: Color,
    val backgroundColor: Color,
    val textColor: Color,
    val borderColor: Color,
    val isShiny: Boolean
)

internal fun roleBadgeStyle(
    roleLabel: String,
    tier: ContributorTier,
    isDarkSurface: Boolean
): RoleBadgeStyle {
    if (roleLabel.equals("Bug Hunter", ignoreCase = true)) {
        val accent = Color(0xFFF59E0B)
        return RoleBadgeStyle(
            accentColor = accent,
            backgroundColor = if (isDarkSurface) accent.copy(alpha = 0.20f) else Color(0xFFFFF1D6),
            textColor = if (isDarkSurface) Color(0xFFFBBF24) else Color(0xFF995500),
            borderColor = accent.copy(alpha = if (isDarkSurface) 0.50f else 0.45f),
            isShiny = true
        )
    }
    val roleColor = tier.accentColor()
    return RoleBadgeStyle(
        accentColor = roleColor,
        backgroundColor = roleColor.copy(alpha = if (isDarkSurface) 0.18f else 0.12f),
        textColor = roleColor,
        borderColor = roleColor.copy(alpha = if (isDarkSurface) 0.38f else 0.32f),
        isShiny = false
    )
}

@Composable
internal fun ContributorRoleBadge(
    roleLabel: String,
    style: RoleBadgeStyle
) {
    val reducedMotion = rememberContributorsReducedMotion()
    val shimmerProgress = if (style.isShiny && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "RoleBadgeShine")
        transition.animateFloat(
            initialValue = -0.55f,
            targetValue = 1.65f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 1900,
                    delayMillis = 1100,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Restart
            ),
            label = "RoleBadgeShineSweep"
        ).value
    } else {
        null
    }

    Surface(
        shape = ContributorBadgeShape,
        color = style.backgroundColor,
        border = BorderStroke(0.75.dp, style.borderColor),
        modifier = Modifier.height(ContributorBadgeHeight)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clip(ContributorBadgeShape)
                .then(
                    if (shimmerProgress != null) {
                        Modifier.drawWithContent {
                            drawContent()
                            val bandWidth = size.width * 0.45f
                            val startX = shimmerProgress * (size.width + bandWidth) - bandWidth
                            drawRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        Color.White.copy(alpha = 0.52f),
                                        Color.Transparent
                                    ),
                                    start = Offset(startX, 0f),
                                    end = Offset(startX + bandWidth, size.height)
                                )
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Text(
                text = roleLabel,
                fontSize = 11.5.sp,
                letterSpacing = 0.1.sp,
                fontWeight = FontWeight.SemiBold,
                color = style.textColor,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    }
}

internal fun ContributorTier.accentColor(): Color = when (this) {
    ContributorTier.STARTER -> Color(0xFF8E8E93) // Gray (1-4 commits)
    ContributorTier.ACTIVE -> Color(0xFFEAB308)  // Yellow (5-19 commits)
    ContributorTier.CORE -> Color(0xFFAF52DE)    // Purple (20-49 commits)
    ContributorTier.ELITE -> Color(0xFF0A84FF)   // Blue (50+ commits / Creator)
}
