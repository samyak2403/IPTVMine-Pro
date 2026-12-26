package com.samyak.iptvminepro.utils

import com.samyak.iptvminepro.model.CategoryBanner
import com.samyak.iptvminepro.model.CategoryBannerCandidate
import com.samyak.iptvminepro.model.VegaCatalog
import com.samyak.iptvminepro.model.VegaPost
import java.net.URI

/**
 * Pure JVM helper that automatically picks the highest-quality, most attractive
 * unique banner image for each movie category card.
 */
object CategoryBannerUtils {

    private val PLACEHOLDER_TOKENS = listOf(
        "placeholder",
        "no-image",
        "no_image",
        "noimage",
        "default-poster",
        "default_poster",
        "missing",
        "not-found",
        "not_found",
        "blank.gif",
        "spacer",
        "1x1"
    )

    private val REJECTED_EXTENSIONS = listOf(".svg", ".ico")

    private val LANDSCAPE_HINTS = listOf(
        "backdrop",
        "banner",
        "landscape",
        "fanart",
        "widescreen",
        "cover",
        "hero",
        "/bg/",
        "_bg",
        "-bg"
    )

    private val HIGH_RES_HINTS = listOf(
        "original",
        "w1280",
        "w780",
        "w720",
        "1920",
        "1280",
        "1080",
        "large",
        "full",
        "hd"
    )

    private val LOW_RES_HINTS = listOf(
        "thumb",
        "small",
        "tiny",
        "icon",
        "avatar",
        "w92",
        "w154",
        "w185",
        "150x",
        "100x",
        "50x"
    )

    private val CLEAN_IMAGE_EXTENSIONS = listOf(".jpg", ".jpeg", ".webp", ".png", ".avif")

    fun categoryKey(catalog: VegaCatalog): String = catalog.filter.ifEmpty { catalog.title }

    fun normalizeImageUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        return when {
            trimmed.startsWith("//") -> "https:$trimmed"
            trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true) -> trimmed
            else -> null
        }
    }

    fun isValidBannerUrl(normalizedUrl: String): Boolean {
        val lower = normalizedUrl.lowercase()
        if (!lower.startsWith("http://") && !lower.startsWith("https://")) return false
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        if (REJECTED_EXTENSIONS.any { pathOnly.endsWith(it) }) return false
        if (PLACEHOLDER_TOKENS.any { lower.contains(it) }) return false
        return try {
            val host = URI(normalizedUrl).host
            !host.isNullOrBlank()
        } catch (_: Exception) {
            false
        }
    }

    fun extractReferer(normalizedUrl: String): String? {
        return try {
            val host = URI(normalizedUrl).host ?: return null
            val parts = host.split('.').filter { it.isNotBlank() }
            if (parts.isEmpty()) return null
            val domain = if (parts.size >= 2) {
                parts.takeLast(2).joinToString(".")
            } else {
                parts.first()
            }
            "https://$domain/"
        } catch (_: Exception) {
            null
        }
    }

    fun scoreCandidate(candidate: CategoryBannerCandidate): Int {
        val normalized = normalizeImageUrl(candidate.imageUrl) ?: return Int.MIN_VALUE
        if (!isValidBannerUrl(normalized)) return Int.MIN_VALUE

        val lower = normalized.lowercase()
        val pathOnly = lower.substringBefore('?').substringBefore('#')
        var score = 0

        val ratio = candidate.aspectRatio
        if (ratio != null && ratio.isFinite() && ratio > 0f) {
            score += when {
                ratio >= 1.25f -> 40
                ratio >= 0.90f -> 15
                else -> 0
            }
        }

        if (LANDSCAPE_HINTS.any { lower.contains(it) }) {
            score += 20
        }

        if (HIGH_RES_HINTS.any { lower.contains(it) }) {
            score += 12
        }

        if (LOW_RES_HINTS.any { lower.contains(it) }) {
            score -= 25
        }

        if (CLEAN_IMAGE_EXTENSIONS.any { pathOnly.endsWith(it) }) {
            score += 5
        }

        score += (18 - candidate.positionIndex.coerceAtLeast(0) * 2).coerceAtLeast(0)

        if (candidate.title.isNotBlank()) {
            score += 4
        }

        return score
    }

    fun selectBestBanner(
        categoryKey: String,
        candidates: List<CategoryBannerCandidate>,
        usedImageUrls: Set<String> = emptySet(),
        maxFallbacks: Int = 2
    ): CategoryBanner? {
        if (candidates.isEmpty()) return null

        val ranked = candidates
            .mapNotNull { candidate ->
                val normalized = normalizeImageUrl(candidate.imageUrl) ?: return@mapNotNull null
                if (!isValidBannerUrl(normalized)) return@mapNotNull null
                val score = scoreCandidate(candidate.copy(imageUrl = normalized))
                if (score == Int.MIN_VALUE) return@mapNotNull null
                Triple(normalized, candidate, score)
            }
            .sortedWith(
                compareByDescending<Triple<String, CategoryBannerCandidate, Int>> { it.third }
                    .thenBy { it.second.positionIndex }
            )
            .distinctBy { it.first }

        if (ranked.isEmpty()) return null

        val selected = ranked.firstOrNull { it.first !in usedImageUrls } ?: ranked.first()
        val fallbacks = if (maxFallbacks <= 0) {
            emptyList()
        } else {
            ranked
                .asSequence()
                .filter { it.first != selected.first }
                .map { it.first }
                .take(maxFallbacks)
                .toList()
        }

        return CategoryBanner(
            categoryKey = categoryKey,
            imageUrl = selected.first,
            title = selected.second.title.trim(),
            score = selected.third,
            refererUrl = extractReferer(selected.first),
            fallbackUrls = fallbacks
        )
    }

    fun selectBestBannerForPosts(
        categoryKey: String,
        posts: List<VegaPost>,
        usedImageUrls: Set<String> = emptySet(),
        knownAspectRatios: (String) -> Float? = { null }
    ): CategoryBanner? {
        if (posts.isEmpty()) return null
        val candidates = posts.mapIndexed { index, post ->
            val normalized = normalizeImageUrl(post.image)
            val resolvedRatio = post.aspectRatio
                ?.takeIf { it.isFinite() && it > 0f }
                ?: normalized?.let { knownAspectRatios(it) }
            CategoryBannerCandidate(
                imageUrl = post.image,
                title = post.title,
                aspectRatio = resolvedRatio,
                positionIndex = index
            )
        }
        return selectBestBanner(
            categoryKey = categoryKey,
            candidates = candidates,
            usedImageUrls = usedImageUrls
        )
    }

    fun selectBannersForCatalogs(
        catalogs: List<VegaCatalog>,
        postsByCategoryKey: Map<String, List<VegaPost>>,
        knownAspectRatios: (String) -> Float? = { null }
    ): Map<String, CategoryBanner> {
        val result = linkedMapOf<String, CategoryBanner>()
        val usedUrls = mutableSetOf<String>()
        for (catalog in catalogs) {
            val key = categoryKey(catalog)
            val posts = postsByCategoryKey[key].orEmpty()
            val banner = selectBestBannerForPosts(
                categoryKey = key,
                posts = posts,
                usedImageUrls = usedUrls,
                knownAspectRatios = knownAspectRatios
            )
            if (banner != null) {
                result[key] = banner
                usedUrls.add(banner.imageUrl)
            }
        }
        return result
    }
}
