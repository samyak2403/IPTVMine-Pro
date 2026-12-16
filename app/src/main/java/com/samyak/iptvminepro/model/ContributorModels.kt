package com.samyak.iptvminepro.model

enum class ContributorTier(
    val label: String,
    val isVerified: Boolean = true
) {
    STARTER("Starter"),
    ACTIVE("Active Contributor"),
    CORE("Core Contributor"),
    ELITE("Top Contributor")
}

data class ContributorSummary(
    val login: String,
    val displayName: String,
    val avatarUrl: String,
    val profileUrl: String,
    val contributions: Int,
    val roleLabel: String
)

enum class DevSocialKind {
    GITHUB,
    LINKEDIN,
    TWITTER,
    WEBSITE,
    HUGGINGFACE,
    INSTAGRAM,
    YOUTUBE,
    OTHER
}

data class DevSocialAccount(
    val platformName: String,
    val handle: String,
    val url: String,
    val kind: DevSocialKind
)

data class GitHubAchievement(
    val slug: String,
    val title: String,
    val badgeUrl: String,
    val tier: String = ""
)

data class DeveloperProfile(
    val login: String,
    val name: String,
    val avatarUrl: String,
    val bio: String,
    val country: String,
    val website: String,
    val company: String,
    val followers: Int,
    val publicRepos: Int,
    val contributions: Int,
    val roleLabel: String,
    val githubUrl: String,
    val socialAccounts: List<DevSocialAccount>,
    val achievements: List<GitHubAchievement>,
    val achievementsUrl: String,
    val commitsUrl: String
)

data class ContributorsLoadResult(
    val contributors: List<ContributorSummary>,
    val isFromFallback: Boolean
)

data class DeveloperProfileLoadResult(
    val profile: DeveloperProfile,
    val isFromFallback: Boolean
)
