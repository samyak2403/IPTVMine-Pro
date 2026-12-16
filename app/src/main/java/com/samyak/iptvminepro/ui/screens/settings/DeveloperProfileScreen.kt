package com.samyak.iptvminepro.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Commit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.model.DevSocialAccount
import com.samyak.iptvminepro.model.DevSocialKind
import com.samyak.iptvminepro.model.GitHubAchievement
import com.samyak.iptvminepro.provider.ContributorsRepository
import com.samyak.iptvminepro.utils.ContributorUtils
import com.samyak.iptvminepro.ui.theme.ColorPrimary
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

@Composable
fun DeveloperProfileScreen(
    login: String,
    initialName: String,
    initialAvatarUrl: String,
    initialContributions: Int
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

    var profile by remember(login) {
        mutableStateOf(
            ContributorUtils.fallbackProfile(
                login = login,
                initialName = initialName,
                initialAvatarUrl = initialAvatarUrl,
                initialContributions = initialContributions
            )
        )
    }
    var isLoading by remember(login) { mutableStateOf(true) }
    var bioExpanded by remember(login) { mutableStateOf(false) }

    LaunchedEffect(login) {
        isLoading = true
        val result = ContributorsRepository.fetchDeveloperProfile(
            login = login,
            initialName = initialName,
            initialAvatarUrl = initialAvatarUrl,
            initialContributions = initialContributions
        )
        profile = result.profile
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
            .animateContentSize(
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
    ) {
        Spacer(modifier = Modifier.height(14.dp))

        // Profile Hero Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.5.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(88.dp)
                        .shadow(
                            elevation = if (isDarkSurface) 0.dp else 6.dp,
                            shape = RoundedCornerShape(24.dp)
                        )
                        .clip(RoundedCornerShape(24.dp))
                        .background(if (isDarkSurface) Color(0xFF262629) else Color(0xFFE5E5EA))
                        .border(1.dp, cardBorder, RoundedCornerShape(24.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = profile.name.firstOrNull()?.uppercase() ?: "D",
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryText
                    )
                    if (profile.avatarUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(profile.avatarUrl)
                                .crossfade(true)
                                .build(),
                            contentDescription = profile.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                val isOwner = profile.login.equals(ContributorUtils.REPO_OWNER, ignoreCase = true)
                val tier = ContributorUtils.contributorTierFor(profile.contributions, isOwner)
                val roleColor = tier.accentColor()

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = profile.name,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = primaryText,
                        textAlign = TextAlign.Center
                    )
                    if (tier.isVerified) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = "Verified Contributor",
                            tint = roleColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Text(
                    text = "@${profile.login}",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = secondaryText
                )

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = roleColor.copy(alpha = if (isDarkSurface) 0.18f else 0.12f)
                ) {
                    Text(
                        text = profile.roleLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = roleColor,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }

                if (profile.contributions > 0 || profile.publicRepos > 0 || profile.followers > 0) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (profile.contributions > 0) {
                            ProfileMetricTile(
                                value = "${profile.contributions}",
                                label = if (profile.contributions == 1) "Commit" else "Commits",
                                isDarkSurface = isDarkSurface,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (profile.publicRepos > 0) {
                            ProfileMetricTile(
                                value = "${profile.publicRepos}",
                                label = "Repos",
                                isDarkSurface = isDarkSurface,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (profile.followers > 0) {
                            ProfileMetricTile(
                                value = "${profile.followers}",
                                label = "Followers",
                                isDarkSurface = isDarkSurface,
                                primaryText = primaryText,
                                secondaryText = secondaryText,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (isLoading) {
                    Spacer(modifier = Modifier.height(12.dp))
                    CircularProgressIndicator(
                        color = ColorPrimary,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Bio Section
        if (profile.bio.isNotBlank()) {
            Spacer(modifier = Modifier.height(20.dp))
            SectionHeaderLabel(
                text = stringResource(R.string.dev_section_bio),
                primaryText = primaryText
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.5.dp, cardBorder),
                shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    Text(
                        text = profile.bio,
                        fontSize = 14.5.sp,
                        lineHeight = 21.sp,
                        color = primaryText.copy(alpha = 0.88f),
                        maxLines = if (bioExpanded) Int.MAX_VALUE else 5,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (profile.bio.length > 180) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = if (bioExpanded) "Show less" else "Read more",
                            color = ColorPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable { bioExpanded = !bioExpanded }
                        )
                    }
                }
            }
        }

        // Details (Country, Website, Company)
        val detailRows = buildList {
            if (profile.country.isNotBlank()) {
                add(DetailRowData(Icons.Rounded.LocationOn, Color(0xFFFF3B30), "Country", profile.country, null))
            }
            if (profile.website.isNotBlank()) {
                add(
                    DetailRowData(
                        icon = Icons.Rounded.Language,
                        iconTint = Color(0xFF0A84FF),
                        label = "Website",
                        value = profile.website.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                        clickUrl = profile.website
                    )
                )
            }
            if (profile.company.isNotBlank()) {
                add(DetailRowData(Icons.Rounded.Business, Color(0xFFAF52DE), "Company", profile.company, null))
            }
        }

        if (detailRows.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            SectionHeaderLabel(
                text = stringResource(R.string.dev_section_info),
                primaryText = primaryText
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.5.dp, cardBorder),
                shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column {
                    detailRows.forEachIndexed { index, row ->
                        DeveloperDetailRow(
                            row = row,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            reducedMotion = reducedMotion,
                            onClick = row.clickUrl?.let { url ->
                                {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    openUrl(url)
                                }
                            }
                        )
                        if (index < detailRows.lastIndex) {
                            HorizontalDivider(
                                color = cardBorder.copy(alpha = 0.8f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 58.dp)
                            )
                        }
                    }
                }
            }
        }

        // Social Accounts (unified Apple inset-grouped card)
        if (profile.socialAccounts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(20.dp))
            SectionHeaderLabel(
                text = stringResource(R.string.dev_section_social),
                primaryText = primaryText
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                border = BorderStroke(0.5.dp, cardBorder),
                shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column {
                    profile.socialAccounts.forEachIndexed { index, account ->
                        DevSocialAccountRow(
                            account = account,
                            isDarkSurface = isDarkSurface,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            reducedMotion = reducedMotion,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                openUrl(account.url)
                            }
                        )
                        if (index < profile.socialAccounts.lastIndex) {
                            HorizontalDivider(
                                color = cardBorder.copy(alpha = 0.8f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(start = 58.dp)
                            )
                        }
                    }
                }
            }
        }

        // Achievements Section
        Spacer(modifier = Modifier.height(20.dp))
        SectionHeaderLabel(
            text = stringResource(R.string.dev_section_achievements),
            primaryText = primaryText
        )
        if (profile.achievements.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(profile.achievements, key = { it.slug }) { achievement ->
                    AchievementCard(
                        achievement = achievement,
                        cardBg = cardBg,
                        cardBorder = cardBorder,
                        primaryText = primaryText,
                        isDarkSurface = isDarkSurface,
                        reducedMotion = reducedMotion,
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            openUrl(profile.achievementsUrl)
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            ProjectLinkRow(
                icon = Icons.Rounded.EmojiEvents,
                iconTint = Color(0xFFFF9500),
                title = if (profile.achievements.isNotEmpty()) {
                    stringResource(R.string.dev_view_achievements)
                } else {
                    stringResource(R.string.dev_check_achievements)
                },
                subtitle = "github.com/${profile.login}?tab=achievements",
                primaryText = primaryText,
                secondaryText = secondaryText,
                reducedMotion = reducedMotion,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    openUrl(profile.achievementsUrl)
                }
            )
        }

        // Contributed to Project Section
        Spacer(modifier = Modifier.height(20.dp))
        SectionHeaderLabel(
            text = stringResource(R.string.dev_section_project_contributions),
            primaryText = primaryText
        )
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = BorderStroke(0.5.dp, cardBorder),
            shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            Column {
                ProjectLinkRow(
                    icon = Icons.Rounded.Commit,
                    iconTint = Color(0xFF34C759),
                    title = if (profile.contributions > 0) {
                        pluralStringResource(R.plurals.dev_commits_in_project, profile.contributions, profile.contributions)
                    } else {
                        stringResource(R.string.dev_view_commits)
                    },
                    subtitle = stringResource(R.string.dev_commits_subtitle),
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    reducedMotion = reducedMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openUrl(profile.commitsUrl)
                    }
                )
                HorizontalDivider(
                    color = cardBorder.copy(alpha = 0.8f),
                    thickness = 0.5.dp,
                    modifier = Modifier.padding(start = 58.dp)
                )
                ProjectLinkRow(
                    icon = Icons.Rounded.Code,
                    iconTint = ColorPrimary,
                    title = stringResource(R.string.dev_contribute_to_project),
                    subtitle = "${ContributorUtils.REPO_OWNER}/${ContributorUtils.REPO_NAME}",
                    primaryText = primaryText,
                    secondaryText = secondaryText,
                    reducedMotion = reducedMotion,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        openUrl(ContributorUtils.REPO_URL)
                    }
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))
    }
}

@Composable
private fun SectionHeaderLabel(
    text: String,
    primaryText: Color
) {
    Text(
        text = text.uppercase(),
        color = primaryText.copy(alpha = 0.55f),
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.6.sp,
        modifier = Modifier
            .padding(start = 22.dp, end = 22.dp, bottom = 8.dp)
            .semantics { heading() }
    )
}

@Composable
private fun ProfileMetricTile(
    value: String,
    label: String,
    isDarkSurface: Boolean,
    primaryText: Color,
    secondaryText: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isDarkSurface) Color(0xFF1F1F24) else Color(0xFFF2F2F7),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.2).sp,
                color = primaryText,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                fontSize = 11.5.sp,
                color = secondaryText,
                maxLines = 1
            )
        }
    }
}

private data class DetailRowData(
    val icon: ImageVector,
    val iconTint: Color,
    val label: String,
    val value: String,
    val clickUrl: String?
)

@Composable
private fun DeveloperDetailRow(
    row: DetailRowData,
    primaryText: Color,
    secondaryText: Color,
    reducedMotion: Boolean,
    onClick: (() -> Unit)?
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && onClick != null && isPressed) 0.99f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "DetailRowScale"
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .scale(scale)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(row.iconTint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = row.icon,
                contentDescription = null,
                tint = row.iconTint,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = row.label,
            color = secondaryText,
            fontSize = 13.5.sp,
            modifier = Modifier.width(72.dp)
        )
        Text(
            text = row.value,
            color = if (onClick != null) Color(0xFF0A84FF) else primaryText,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (onClick != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = primaryText.copy(alpha = 0.35f),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun DevSocialAccountRow(
    account: DevSocialAccount,
    isDarkSurface: Boolean,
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
        label = "DevSocialRowScale"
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
        SocialKindBadge(
            kind = account.kind,
            isDarkSurface = isDarkSurface,
            primaryText = primaryText
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = account.platformName,
                color = primaryText,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = account.handle,
                color = secondaryText,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
            contentDescription = "Open",
            tint = primaryText.copy(alpha = 0.35f),
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun SocialKindBadge(
    kind: DevSocialKind,
    isDarkSurface: Boolean,
    primaryText: Color
) {
    val monoBg = if (isDarkSurface) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)
    when (kind) {
        DevSocialKind.GITHUB -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(monoBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_github),
                contentDescription = null,
                tint = primaryText,
                modifier = Modifier.size(18.dp)
            )
        }
        DevSocialKind.WEBSITE -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0A84FF).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_web),
                contentDescription = null,
                tint = Color(0xFF0A84FF),
                modifier = Modifier.size(18.dp)
            )
        }
        DevSocialKind.TWITTER -> Image(
            painter = painterResource(id = R.drawable.ic_twitter),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        DevSocialKind.INSTAGRAM -> Image(
            painter = painterResource(id = R.drawable.ic_instagram),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        DevSocialKind.YOUTUBE -> Image(
            painter = painterResource(id = R.drawable.ic_youtube),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        DevSocialKind.LINKEDIN -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0A66C2).copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Work,
                contentDescription = null,
                tint = Color(0xFF0A66C2),
                modifier = Modifier.size(17.dp)
            )
        }
        DevSocialKind.HUGGINGFACE -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFFFF9500).copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = Color(0xFFFF9500),
                modifier = Modifier.size(17.dp)
            )
        }
        DevSocialKind.OTHER -> Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(monoBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = primaryText,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun AchievementCard(
    achievement: GitHubAchievement,
    cardBg: Color,
    cardBorder: Color,
    primaryText: Color,
    isDarkSurface: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (!reducedMotion && isPressed) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "AchievementScale"
    )
    val cardShape = RoundedCornerShape(16.dp)
    Surface(
        shape = cardShape,
        color = cardBg,
        border = BorderStroke(0.5.dp, cardBorder),
        shadowElevation = if (isDarkSurface) 0.dp else 1.dp,
        modifier = Modifier
            .width(114.dp)
            .defaultMinSize(minHeight = 118.dp)
            .scale(scale)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(if (isDarkSurface) Color(0xFF222226) else Color(0xFFF2F2F7)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = Color(0xFFFF9500),
                    modifier = Modifier.size(24.dp)
                )
                if (achievement.badgeUrl.isNotBlank()) {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(achievement.badgeUrl)
                            .crossfade(true)
                            .build(),
                        contentDescription = achievement.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = achievement.title,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = primaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            if (achievement.tier.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(100.dp),
                    color = Color(0xFFFF9500).copy(alpha = if (isDarkSurface) 0.2f else 0.14f)
                ) {
                    Text(
                        text = achievement.tier,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF9500),
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ProjectLinkRow(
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
        label = "ProjectRowScale"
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
