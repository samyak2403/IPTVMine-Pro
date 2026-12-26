package com.samyak.iptvminepro.model

/**
 * Candidate image evaluated by the automatic category banner selector.
 */
data class CategoryBannerCandidate(
    val imageUrl: String,
    val title: String = "",
    val aspectRatio: Float? = null,
    val positionIndex: Int = 0
)

/**
 * Selected banner artwork for a category card, with ranked fallback URLs
 * in case the primary image fails to load.
 */
data class CategoryBanner(
    val categoryKey: String,
    val imageUrl: String,
    val title: String = "",
    val score: Int = 0,
    val refererUrl: String? = null,
    val fallbackUrls: List<String> = emptyList()
) {
    /**
     * Returns the primary image URL for index 0, or the corresponding fallback URL.
     * Returns null when all candidates are exhausted or index is negative.
     */
    fun urlAt(index: Int): String? = when {
        index < 0 -> null
        index == 0 -> imageUrl
        else -> fallbackUrls.getOrNull(index - 1)
    }
}
