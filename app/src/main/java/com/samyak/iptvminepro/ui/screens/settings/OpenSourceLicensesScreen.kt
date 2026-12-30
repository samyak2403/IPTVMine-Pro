package com.samyak.iptvminepro.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.samyak.iptvminepro.R
import com.samyak.iptvminepro.ui.theme.LocalIsBlackTheme
import com.samyak.iptvminepro.ui.theme.LocalIsDarkTheme

private data class OpenSourceLicense(
    val name: String,
    val author: String,
    val licenseType: String,
    val licenseUrl: String
)

private const val AOSP = "The Android Open Source Project"
private const val APACHE_2_URL = "https://www.apache.org/licenses/LICENSE-2.0.txt"
private const val GPL_3_URL = "https://www.gnu.org/licenses/gpl-3.0.txt"
private const val MPL_2_URL = "https://www.mozilla.org/MPL/2.0/index.txt"
private const val MIT_JSOUP_URL = "https://raw.githubusercontent.com/jhy/jsoup/master/LICENSE"
private const val BSD_3_PROTOBUF_URL = "https://raw.githubusercontent.com/protocolbuffers/protobuf/main/LICENSE"

private val projectLicenses = listOf(
    OpenSourceLicense("Accompanist Drawable Painter", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Activity", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Annotation", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX AppCompat", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Arch Core", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Autofill", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX CardView", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Collection", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose Animation", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose Foundation", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose Material", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose Material 3", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose Runtime", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Compose UI", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Concurrent Futures", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX ConstraintLayout", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX CoordinatorLayout", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Core", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX CursorAdapter", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX CustomView", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX DataBinding (ViewBinding)", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX DocumentFile", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX DrawerLayout", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX DynamicAnimation", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Emoji2", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX ExifInterface", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Fragment", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Graphics", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Interpolator", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Leanback", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Legacy Support", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Lifecycle", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Loader", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX LocalBroadcastManager", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Media", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Media3 (ExoPlayer)", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX MediaRouter", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Navigation Compose", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX NavigationEvent", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Palette", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Print", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX ProfileInstaller", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX RecyclerView", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX ResourceInspection", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Room", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX SavedState", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Security Crypto", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX SQLite", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Startup Runtime", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Tracing", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Transition", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX VectorDrawable", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX VersionedParcelable", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX ViewPager", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX Window", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("AndroidX WorkManager", AOSP, "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Coil & Coil Compose", "Coil Contributors", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense(
        "desugar_jdk_libs_nio",
        "Google",
        "GPL-2.0 CE",
        "https://raw.githubusercontent.com/google/desugar_jdk_libs/master/LICENSE"
    ),
    OpenSourceLicense("Error Prone Annotations", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("FindBugs JSR-305", "FindBugs Contributors", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Gson", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Guava & FailureAccess", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("JetBrains Java Annotations", "JetBrains", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("jsoup", "Jonathan Hedley", "MIT", MIT_JSOUP_URL),
    OpenSourceLicense("JSpecify Annotations", "JSpecify Contributors", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Kotlin Standard Library", "JetBrains", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("kotlinx.coroutines", "JetBrains", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("kotlinx.serialization", "JetBrains", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Lottie & Lottie Compose", "Airbnb", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Material Components for Android", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Mozilla Rhino", "Mozilla Foundation", "MPL-2.0", MPL_2_URL),
    OpenSourceLicense(
        "nanojson",
        "Matthew Mastracci / TeamNewPipe",
        "Apache-2.0",
        "https://raw.githubusercontent.com/mmastrac/nanojson/master/LICENSE"
    ),
    OpenSourceLicense("NewPipe Extractor", "TeamNewPipe", "GPL-3.0+", GPL_3_URL),
    OpenSourceLicense("NextLib Media3 Extensions", "Anil Beesetti", "GPL-3.0", GPL_3_URL),
    OpenSourceLicense("OkHttp", "Square", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Okio", "Square", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Protocol Buffers Lite", "Google", "BSD-3-Clause", BSD_3_PROTOBUF_URL),
    OpenSourceLicense("RTMP Client for Android", "Ant Media", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense(
        "Shizuku API & Provider",
        "RikkaApps",
        "MIT",
        "https://raw.githubusercontent.com/RikkaApps/Shizuku-API/master/LICENSE"
    ),
    OpenSourceLicense("SlidingButton", "Samyak Kamble", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense(
        "TapTargetCompose",
        "Pierfrancesco Soffritti",
        "MIT",
        "https://raw.githubusercontent.com/PierfrancescoSoffritti/tap-target-compose/main/LICENSE"
    ),
    OpenSourceLicense("Tink Cryptography API", "Google", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense(
        "XZ for Java",
        "Tukaani Project",
        "0BSD",
        "https://raw.githubusercontent.com/tukaani-project/xz-java/master/COPYING"
    ),
    OpenSourceLicense(
        "ZXing Android Embedded",
        "JourneyApps",
        "Apache-2.0",
        "https://raw.githubusercontent.com/journeyapps/zxing-android-embedded/master/COPYING"
    ),
    OpenSourceLicense("ZXing Core", "ZXing Authors", "Apache-2.0", APACHE_2_URL)
)

@Composable
fun OpenSourceLicensesScreen(
    onLicenseClick: (title: String, author: String, licenseType: String, url: String) -> Unit
) {
    val isBlackTheme = LocalIsBlackTheme.current
    val isDarkTheme = LocalIsDarkTheme.current
    val isDarkSurface = isBlackTheme || isDarkTheme

    val screenBackground = when {
        isBlackTheme -> Color(0xFF000000)
        isDarkTheme -> Color(0xFF0F0F12)
        else -> Color(0xFFF2F2F7)
    }
    val cardBackground = when {
        isBlackTheme -> Color(0xFF141416)
        isDarkTheme -> Color(0xFF1C1C1E)
        else -> Color(0xFFFFFFFF)
    }
    val cardBorderColor = when {
        isBlackTheme -> Color(0xFF262629)
        isDarkTheme -> Color(0xFF2C2C2E)
        else -> Color(0xFFE5E5EA)
    }
    val badgeBg = if (isDarkSurface) Color(0xFF222225) else Color(0xFFF2F2F7)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(screenBackground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                text = "${stringResource(id = R.string.open_source_licenses_header).uppercase()} (${projectLicenses.size})",
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.6.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                modifier = Modifier
                    .padding(start = 6.dp, bottom = 4.dp)
                    .semantics { heading() }
            )
        }

        items(projectLicenses, key = { it.name }) { item ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBackground,
                border = BorderStroke(1.dp, cardBorderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) {
                        onLicenseClick(item.name, item.author, item.licenseType, item.licenseUrl)
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.name,
                            fontSize = 15.5.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.author,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Box(
                        modifier = Modifier
                            .background(badgeBg, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = item.licenseType,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
