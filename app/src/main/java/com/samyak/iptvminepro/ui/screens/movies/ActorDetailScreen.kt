package com.samyak.iptvminepro.ui.screens.movies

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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Cake
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.screens.settings.TmdbApiKeyPreferenceManager
import com.samyak.iptvminepro.ui.theme.ColorPrimary
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme
import com.samyak.iptvminepro.utils.PersonCreditWork
import com.samyak.iptvminepro.utils.PersonDetailResolver
import com.samyak.iptvminepro.utils.PersonDetails
import com.samyak.iptvminepro.utils.SocialAccount
import com.samyak.iptvminepro.utils.SocialPlatform

@Composable
fun ActorDetailScreen(
    name: String,
    role: String,
    imageUrl: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme
    val scrollState = rememberScrollState()

    val tmdbApiKey = remember(context) { TmdbApiKeyPreferenceManager.getApiKey(context) }

    var details by remember(name, imageUrl, role) {
        mutableStateOf(
            PersonDetails(
                name = name,
                subtitle = role,
                imageUrl = imageUrl
            )
        )
    }
    var isLoading by remember(name) { mutableStateOf(true) }
    var bioExpanded by remember(name) { mutableStateOf(false) }

    LaunchedEffect(name, tmdbApiKey) {
        isLoading = true
        try {
            details = PersonDetailResolver.fetchPersonDetails(
                name = name,
                initialImageUrl = imageUrl,
                initialRole = role,
                tmdbApiKey = tmdbApiKey
            )
        } finally {
            isLoading = false
        }
    }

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
    val topBarBg = when {
        isBlackTheme -> Color.Black
        isDarkTheme -> Color(0xFF141416)
        else -> ColorPrimary
    }
    val primaryText = MaterialTheme.colorScheme.onBackground
    val secondaryText = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBg)
    ) {
        // IPTVMine Pro matching TopAppBar
        Surface(
            color = topBarBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(60.dp)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = onBack,
                    modifier = Modifier.size(40.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.White.copy(alpha = 0.2f),
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = details.name,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Portrait + Identity Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .width(114.dp)
                        .aspectRatio(0.74f)
                        .shadow(
                            elevation = if (isDarkSurface) 0.dp else 4.dp,
                            shape = RoundedCornerShape(14.dp)
                        )
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isDarkSurface) Color(0xFF1C1C1E) else Color(0xFFE5E5EA))
                        .border(0.5.dp, cardBorder, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = details.name.firstOrNull()?.uppercase() ?: "?",
                        color = secondaryText,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Bold
                    )
                    if (details.imageUrl.isNotBlank()) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(details.imageUrl)
                                .addHeader(
                                    "User-Agent",
                                    "IPTVMinePro/1.0 (https://github.com/samyak2403/IPTVMine-Pro)"
                                )
                                .crossfade(true)
                                .build(),
                            contentDescription = details.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = details.name,
                        color = primaryText,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.3).sp,
                        lineHeight = 26.sp
                    )
                    if (role.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = ColorPrimary.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "As $role",
                                color = ColorPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (details.subtitle.isNotBlank() && !details.subtitle.equals(role, ignoreCase = true)) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = details.subtitle,
                            color = secondaryText,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                }
            }

            // Personal Info Card (Apple inset-grouped rows with hairline dividers)
            val factRows = buildList {
                if (details.birthday.isNotBlank()) add(Triple(Icons.Filled.Cake, "Born", details.birthday))
                if (details.placeOfBirth.isNotBlank()) add(Triple(Icons.Filled.LocationOn, "Birthplace", details.placeOfBirth))
                if (details.nationality.isNotBlank()) add(Triple(Icons.Filled.Public, "Country", details.nationality))
            }

            if (factRows.isNotEmpty()) {
                Spacer(modifier = Modifier.height(18.dp))
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.5.dp, cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column {
                        factRows.forEachIndexed { index, (icon, label, value) ->
                            PersonInfoRow(
                                icon = icon,
                                label = label,
                                value = value,
                                primaryText = primaryText,
                                secondaryText = secondaryText
                            )
                            if (index < factRows.lastIndex) {
                                HorizontalDivider(
                                    color = cardBorder.copy(alpha = 0.8f),
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(start = 46.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Official Social Media Accounts
            if (details.socialAccounts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "OFFICIAL ACCOUNTS",
                    color = primaryText.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    details.socialAccounts.forEach { account ->
                        SocialAccountRow(
                            account = account,
                            isDarkSurface = isDarkSurface,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                            primaryText = primaryText,
                            secondaryText = secondaryText,
                            onClick = {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(account.url))
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to open ${account.platform.displayName}", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                }
            }

            // Biography
            if (details.biography.isNotBlank()) {
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "BIOGRAPHY",
                    color = primaryText.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                )
                Surface(
                    color = cardBg,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(0.5.dp, cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMediumLow
                            )
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = details.biography,
                            color = primaryText.copy(alpha = 0.88f),
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            maxLines = if (bioExpanded) Int.MAX_VALUE else 5,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (details.biography.length > 220) {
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

            // Known For / Filmography (when TMDB key returns credits)
            if (details.knownWorks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(22.dp))
                Text(
                    text = "KNOWN FOR",
                    color = primaryText.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.6.sp,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp)
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(details.knownWorks) { work ->
                        KnownWorkCard(
                            work = work,
                            isDarkSurface = isDarkSurface,
                            primaryText = primaryText,
                            secondaryText = secondaryText
                        )
                    }
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ColorPrimary,
                        modifier = Modifier.size(26.dp),
                        strokeWidth = 2.5.dp
                    )
                }
            }

            Spacer(
                modifier = Modifier
                    .navigationBarsPadding()
                    .height(32.dp)
            )
        }
    }
}

@Composable
private fun PersonInfoRow(
    icon: ImageVector,
    label: String,
    value: String,
    primaryText: Color,
    secondaryText: Color
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ColorPrimary,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = secondaryText,
            fontSize = 13.sp,
            modifier = Modifier.width(78.dp)
        )
        Text(
            text = value,
            color = primaryText,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SocialAccountRow(
    account: SocialAccount,
    isDarkSurface: Boolean,
    cardBg: Color,
    cardBorder: Color,
    primaryText: Color,
    secondaryText: Color,
    onClick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.985f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessHigh
        ),
        label = "socialRowPressScale"
    )

    val drawableRes = when (account.platform) {
        SocialPlatform.INSTAGRAM -> R.drawable.ic_instagram
        SocialPlatform.TWITTER -> R.drawable.ic_twitter
        SocialPlatform.FACEBOOK -> R.drawable.ic_facebook
        SocialPlatform.YOUTUBE -> R.drawable.ic_youtube
        SocialPlatform.TIKTOK -> R.drawable.ic_tiktok
        SocialPlatform.WEBSITE -> R.drawable.ic_web
        SocialPlatform.IMDB -> R.drawable.ic_imdb
        SocialPlatform.WIKIPEDIA -> R.drawable.ic_wikipedia
    }

    val isMonochromeDrawable = account.platform == SocialPlatform.WEBSITE ||
        account.platform == SocialPlatform.WIKIPEDIA

    val isSocialVerified = account.platform in setOf(
        SocialPlatform.INSTAGRAM,
        SocialPlatform.TWITTER,
        SocialPlatform.FACEBOOK,
        SocialPlatform.YOUTUBE,
        SocialPlatform.TIKTOK,
        SocialPlatform.WEBSITE
    )

    val cardShape = RoundedCornerShape(14.dp)
    Surface(
        color = cardBg,
        shape = cardShape,
        border = BorderStroke(0.5.dp, cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .scale(pressScale)
            .clip(cardShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button
            ) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMonochromeDrawable) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (isDarkSurface) Color(0xFF2C2C2E) else Color(0xFFF2F2F7)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(id = drawableRes),
                        contentDescription = null,
                        tint = if (account.platform == SocialPlatform.WEBSITE) ColorPrimary else primaryText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            } else {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = account.platform.displayName,
                        color = primaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (isSocialVerified) {
                        Spacer(modifier = Modifier.width(5.dp))
                        Icon(
                            imageVector = Icons.Filled.Verified,
                            contentDescription = "Official",
                            tint = Color(0xFF0A84FF),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                Text(
                    text = account.handle,
                    color = secondaryText,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = "Open",
                tint = primaryText.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun KnownWorkCard(
    work: PersonCreditWork,
    isDarkSurface: Boolean,
    primaryText: Color,
    secondaryText: Color
) {
    Column(modifier = Modifier.width(112.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isDarkSurface) Color(0xFF1C1C1E) else Color(0xFFE5E5EA)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Movie,
                contentDescription = null,
                tint = secondaryText.copy(alpha = 0.5f),
                modifier = Modifier.size(28.dp)
            )
            if (work.posterUrl.isNotBlank()) {
                AsyncImage(
                    model = work.posterUrl,
                    contentDescription = work.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = work.title,
            color = primaryText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        val metaText = listOf(work.role, work.year).filter { it.isNotBlank() }.joinToString(" • ")
        if (metaText.isNotBlank()) {
            Text(
                text = metaText,
                color = secondaryText,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
