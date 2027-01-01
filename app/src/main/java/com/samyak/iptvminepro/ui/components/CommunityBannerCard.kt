package com.samyak.iptvminepro.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R

data class CommunityBannerItem(
    val id: String,
    val title: String,
    val url: String,
    @DrawableRes val iconRes: Int,
    val tintIcon: Boolean = false
)

object CommunityBannerStore {
    private const val PREFS_NAME = "app_settings"
    private const val KEY_DISMISSED_BANNERS = "dismissed_community_banners"

    val defaultBanners: List<CommunityBannerItem> = listOf(
        CommunityBannerItem(
            id = "telegram",
            title = "Join Our Official Telegram Group!",
            url = "https://t.me/iptvmine_support",
            iconRes = R.drawable.ic_telegram
        ),
//        CommunityBannerItem(
//            id = "discord",
//            title = "Join Our Official Discord Server!",
//            url = "https://discord.gg/atKgyZCTb",
//            iconRes = R.drawable.ic_discord
//        ),
        CommunityBannerItem(
            id = "github",
            title = "Star IPTV Mine Pro on GitHub!",
            url = "https://github.com/samyak2403/IPTVMine-Pro",
            iconRes = R.drawable.ic_github,
            tintIcon = true
        )
    )

    internal fun visibleBanners(
        banners: List<CommunityBannerItem>,
        dismissedIds: Set<String>
    ): List<CommunityBannerItem> = banners.filterNot { it.id in dismissedIds }

    fun getDismissedIds(context: Context): Set<String> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(KEY_DISMISSED_BANNERS, emptySet())?.toSet() ?: emptySet()
    }

    fun dismissBanner(context: Context, id: String): Set<String> {
        val updated = getDismissedIds(context) + id
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_DISMISSED_BANNERS, updated)
            .apply()
        return updated
    }

    fun openBannerUrl(context: Context, url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "Could not open link. Please ensure a browser or app is installed.",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}

@Composable
fun CommunityBannerHost(
    banners: List<CommunityBannerItem> = CommunityBannerStore.defaultBanners,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var dismissedIds by remember(context) {
        mutableStateOf(CommunityBannerStore.getDismissedIds(context))
    }
    val activeBanner = remember(banners, dismissedIds) {
        CommunityBannerStore.visibleBanners(banners, dismissedIds).firstOrNull()
    }

    AnimatedVisibility(
        visible = activeBanner != null,
        enter = expandVertically() + fadeIn(),
        exit = shrinkVertically() + fadeOut(),
        modifier = modifier
    ) {
        activeBanner?.let { banner ->
            CommunityBannerCard(
                item = banner,
                onClick = { CommunityBannerStore.openBannerUrl(context, banner.url) },
                onDismiss = { dismissedIds = CommunityBannerStore.dismissBanner(context, banner.id) }
            )
        }
    }
}

@Composable
fun CommunityBannerCard(
    item: CommunityBannerItem,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClick)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = item.iconRes),
                    contentDescription = item.title,
                    colorFilter = if (item.tintIcon) {
                        ColorFilter.tint(MaterialTheme.colorScheme.onSurface)
                    } else {
                        null
                    },
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(
                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface),
                            CircleShape
                        )
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Dismiss",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant
            )
        }
    }
}
