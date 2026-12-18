package com.samyak.iptvminepro.model

enum class ProviderLabelSource {
    REPOSITORY_OWNER,
    HOST_DOMAIN,
    PATH_SEGMENT,
    IDENTIFIER,
    TYPE_FALLBACK
}

data class ProviderLabel(
    val badgeText: String,
    val displayName: String,
    val source: ProviderLabelSource,
    val accentHex: Long
)
