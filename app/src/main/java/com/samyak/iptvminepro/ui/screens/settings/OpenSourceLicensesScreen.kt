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
    val version: String,
    val purpose: String,
    val author: String,
    val licenseType: String,
    val licenseUrl: String
)

private const val AOSP = "The Android Open Source Project"
private const val ANDROIDX_LICENSE_URL = "https://raw.githubusercontent.com/androidx/androidx/androidx-main/LICENSE.txt"
private const val APACHE_2_URL = "https://www.apache.org/licenses/LICENSE-2.0.txt"

private val projectLicenses = listOf(
    OpenSourceLicense("Accompanist Drawable Painter", "v0.32.0", "Render Drawables in Compose", "Google", "Apache-2.0", "https://raw.githubusercontent.com/google/accompanist/main/LICENSE"),
    OpenSourceLicense("AndroidX Activity", "v1.13.0", "Activity & Compose integration", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Annotation", "v1.11.0", "Nullability & API annotations", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX AppCompat", "v1.8.0", "Backward-compatible UI support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Arch Core", "v2.2.0", "Architecture components core", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Autofill", "v1.0.0", "Autofill framework support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX CardView", "v1.0.0", "Rounded card containers", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Collection", "v1.6.0", "Memory-efficient collections", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose Animation", "v1.12.1", "UI animations & transitions", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose Foundation", "v1.12.1", "Core layouts, gestures & scrolling", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose Material", "v1.7.8", "Material icons & ripple effects", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose Material 3", "v1.4.0", "Material Design 3 UI components", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose Runtime", "v1.12.1", "State management & composition", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Compose UI", "v1.12.1", "Drawing, input & layout engine", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Concurrent Futures", "v1.2.0", "Async ListenableFuture utilities", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX ConstraintLayout", "v2.2.1", "Flexible flat view layouts", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX CoordinatorLayout", "v1.1.0", "Coordinated scrolling layouts", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Core", "v1.19.1", "Android platform compatibility", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX CursorAdapter", "v1.0.0", "Cursor-backed list adapters", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX CustomView", "v1.2.0", "Custom view accessibility helpers", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX DataBinding (ViewBinding)", "v9.4.1", "Type-safe XML view binding", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX DocumentFile", "v1.0.0", "Storage Access Framework helper", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX DrawerLayout", "v1.1.1", "Navigation drawer layout", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX DynamicAnimation", "v1.1.0", "Spring & fling animations", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Emoji2", "v1.4.0", "Modern emoji rendering support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX ExifInterface", "v1.3.7", "Image metadata reading & writing", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Fragment", "v1.9.1", "Fragment API & lifecycle support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Graphics", "v1.0.1", "Vector paths & shape morphing", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Interpolator", "v1.0.0", "Animation easing interpolators", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Leanback", "v1.2.0", "Android TV UI support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Legacy Support", "v1.0.0", "Legacy compatibility utilities", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Lifecycle", "v2.11.0", "Lifecycle & ViewModel state", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Loader", "v1.0.0", "Asynchronous data loaders", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX LocalBroadcastManager", "v1.0.0", "In-process broadcast dispatch", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Media", "v1.7.0", "Media session compatibility", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Media3 (ExoPlayer)", "v1.12.0-rc02", "Video, HLS, DASH & RTSP playback", AOSP, "Apache-2.0", "https://raw.githubusercontent.com/androidx/media/release/LICENSE"),
    OpenSourceLicense("AndroidX MediaRouter", "v1.9.1", "Cast & external media routing", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Navigation Compose", "v2.10.2", "Screen navigation & routing", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX NavigationEvent", "v1.1.2", "Predictive back event handling", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Palette", "v1.0.0", "Extract colors from images", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Print", "v1.0.0", "System printing support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX ProfileInstaller", "v1.4.0", "Startup baseline profiles", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX RecyclerView", "v1.3.2", "Scrollable recycled view lists", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX ResourceInspection", "v1.0.1", "Layout inspector annotations", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Room", "v2.7.0", "Local SQLite database layer", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX SavedState", "v1.5.0", "Save & restore UI state", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Security Crypto", "v1.1.0-alpha06", "Encrypted shared preferences", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX SQLite", "v2.5.0", "SQLite database abstraction", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Startup Runtime", "v1.2.0", "Component initialization", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Tracing", "v2.0.0", "Performance trace markers", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Transition", "v1.5.0", "Animated view transitions", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX VectorDrawable", "v1.1.0", "Scalable vector drawables", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX VersionedParcelable", "v1.1.1", "IPC-safe parcelable support", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX ViewPager", "v1.0.0", "Swipeable page container", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX Window", "v1.5.0", "Window metrics & foldable APIs", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("AndroidX WorkManager", "v2.12.0", "Deferrable background tasks", AOSP, "Apache-2.0", ANDROIDX_LICENSE_URL),
    OpenSourceLicense("Coil & Coil Compose", "v2.7.0", "Async image loading & caching", "Coil Contributors", "Apache-2.0", "https://raw.githubusercontent.com/coil-kt/coil/main/LICENSE.txt"),
    OpenSourceLicense("desugar_jdk_libs_nio", "v2.1.5", "Java NIO API backport", "Google", "GPL-2.0 CE", "https://raw.githubusercontent.com/google/desugar_jdk_libs/master/LICENSE"),
    OpenSourceLicense("Error Prone Annotations", "v2.54.0", "Static analysis annotations", "Google", "Apache-2.0", "https://raw.githubusercontent.com/google/error-prone/master/COPYING"),
    OpenSourceLicense("FindBugs JSR-305", "v3.0.2", "Java nullability annotations", "FindBugs Contributors", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("Gson", "v2.14.0", "JSON serialization & parsing", "Google", "Apache-2.0", "https://raw.githubusercontent.com/google/gson/main/LICENSE"),
    OpenSourceLicense("Guava & FailureAccess", "v33.3.1", "Core Java utilities (Media3)", "Google", "Apache-2.0", "https://raw.githubusercontent.com/google/guava/master/LICENSE"),
    OpenSourceLicense("JetBrains Java Annotations", "v23.0.0", "Kotlin/Java interop annotations", "JetBrains", "Apache-2.0", "https://raw.githubusercontent.com/JetBrains/java-annotations/master/LICENSE.txt"),
    OpenSourceLicense("jsoup", "v1.24.1", "HTML parsing & DOM traversal", "Jonathan Hedley", "MIT", "https://raw.githubusercontent.com/jhy/jsoup/master/LICENSE"),
    OpenSourceLicense("JSpecify Annotations", "v1.0.0", "Standard nullness annotations", "JSpecify Contributors", "Apache-2.0", "https://raw.githubusercontent.com/jspecify/jspecify/main/LICENSE"),
    OpenSourceLicense("Kotlin Standard Library", "v2.4.21", "Core Kotlin runtime library", "JetBrains", "Apache-2.0", "https://raw.githubusercontent.com/JetBrains/kotlin/master/license/LICENSE.txt"),
    OpenSourceLicense("kotlinx.coroutines", "v1.9.0", "Asynchronous coroutines runtime", "JetBrains", "Apache-2.0", "https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/master/LICENSE.txt"),
    OpenSourceLicense("kotlinx.serialization", "v1.7.3", "Kotlin multiplatform serialization", "JetBrains", "Apache-2.0", "https://raw.githubusercontent.com/Kotlin/kotlinx.serialization/master/LICENSE.txt"),
    OpenSourceLicense("Lottie & Lottie Compose", "v6.7.1", "Vector & dotLottie animations", "Airbnb", "Apache-2.0", "https://raw.githubusercontent.com/airbnb/lottie-android/master/LICENSE"),
    OpenSourceLicense("Material Components for Android", "v1.14.0", "Material Design XML views", "Google", "Apache-2.0", "https://raw.githubusercontent.com/material-components/material-components-android/master/LICENSE"),
    OpenSourceLicense("Mozilla Rhino", "v1.8.1", "JavaScript engine (NewPipe)", "Mozilla Foundation", "MPL-2.0", "https://raw.githubusercontent.com/mozilla/rhino/master/LICENSE.txt"),
    OpenSourceLicense("nanojson", "e9d656d", "Lightweight JSON parser (NewPipe)", "The nanojson Authors", "Apache-2.0", APACHE_2_URL),
    OpenSourceLicense("NewPipe Extractor", "v0.27.1", "Trailer & media extraction", "TeamNewPipe", "GPL-3.0+", "https://raw.githubusercontent.com/TeamNewPipe/NewPipeExtractor/dev/LICENSE"),
    OpenSourceLicense("NextLib Media3 Extensions", "v1.12.0-rc02-0.21.0", "FFmpeg software codecs for Media3", "Anil Beesetti", "GPL-3.0", "https://raw.githubusercontent.com/anilbeesetti/nextlib/main/LICENSE"),
    OpenSourceLicense("OkHttp", "v5.5.1", "HTTP, DoH & WebSocket client", "Square", "Apache-2.0", "https://raw.githubusercontent.com/square/okhttp/master/LICENSE.txt"),
    OpenSourceLicense("Okio", "v3.18.1", "Modern I/O buffers for OkHttp", "Square", "Apache-2.0", "https://raw.githubusercontent.com/square/okio/master/LICENSE.txt"),
    OpenSourceLicense("Protocol Buffers Lite", "v4.36.2", "Binary message serialization", "Google", "BSD-3-Clause", "https://raw.githubusercontent.com/protocolbuffers/protobuf/main/LICENSE"),
    OpenSourceLicense("RTMP Client for Android", "v3.2.0", "RTMP live stream protocol", "Ant Media", "Apache-2.0", "https://raw.githubusercontent.com/ant-media/Librtmp-Client-for-Android/master/LICENSE"),
    OpenSourceLicense("Shizuku API & Provider", "v13.1.5", "Silent APK update installation", "RikkaApps", "MIT", "https://raw.githubusercontent.com/RikkaApps/Shizuku-API/master/LICENSE"),
    OpenSourceLicense("SlidingButton", "v1.0.0", "Slide-to-confirm UI button", "Samyak Kamble", "MIT", "https://raw.githubusercontent.com/samyak2403/SlidingButton/main/LICENSE"),
    OpenSourceLicense("TapTargetCompose", "v1.2.1", "Onboarding feature spotlights", "Pierfrancesco Soffritti", "MIT", "https://raw.githubusercontent.com/PierfrancescoSoffritti/tap-target-compose/main/LICENSE"),
    OpenSourceLicense("Tink Cryptography API", "v1.8.0", "Encryption for Security Crypto", "Google", "Apache-2.0", "https://raw.githubusercontent.com/tink-crypto/tink-java/main/LICENSE"),
    OpenSourceLicense("XZ for Java", "v1.10", "XZ/LZMA decompression", "Tukaani Project", "0BSD", "https://raw.githubusercontent.com/tukaani-project/xz-java/master/COPYING"),
    OpenSourceLicense("ZXing Android Embedded", "v4.3.0", "QR code scanning UI", "JourneyApps", "Apache-2.0", "https://raw.githubusercontent.com/journeyapps/zxing-android-embedded/master/COPYING"),
    OpenSourceLicense("ZXing Core", "v3.4.1", "QR & barcode decoding engine", "ZXing Authors", "Apache-2.0", "https://raw.githubusercontent.com/zxing/zxing/master/LICENSE")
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
                            text = "${item.version} · ${item.purpose}",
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
