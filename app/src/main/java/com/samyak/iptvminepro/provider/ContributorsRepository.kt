package com.samyak.iptvminepro.provider

import com.google.gson.JsonParser
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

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

/**
 * Fetches IPTVMine Pro contributors and individual developer profile details from GitHub,
 * with deterministic parsers and offline fallback defaults.
 */
object ContributorsRepository {

    const val REPO_OWNER = "samyak2403"
    const val REPO_NAME = "IPTVMine-Pro"
    const val REPO_URL = "https://github.com/$REPO_OWNER/$REPO_NAME"
    const val CONTRIBUTORS_GRAPH_URL = "$REPO_URL/graphs/contributors"
    private const val CONTRIBUTORS_GRAPH_DATA_URL = "$REPO_URL/graphs/contributors-data"
    private const val CONTRIBUTORS_API_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/contributors?per_page=30"

    @Volatile
    private var cachedContributors: ContributorsLoadResult? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    suspend fun fetchContributors(forceRefresh: Boolean = false): ContributorsLoadResult = withContext(Dispatchers.IO) {
        if (!forceRefresh) {
            cachedContributors?.let { if (!it.isFromFallback) return@withContext it }
        }

        // Primary: REST API; Backup: GitHub's web contributors-data JSON (avoids api.github.com 60/hr rate limit).
        val rawContributors = runCatching {
            val body = getUrl(CONTRIBUTORS_API_URL, accept = "application/vnd.github+json")
            parseContributorsJson(body)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                val body = getUrl(
                    CONTRIBUTORS_GRAPH_DATA_URL,
                    accept = "application/json",
                    extraHeaders = mapOf("X-Requested-With" to "XMLHttpRequest")
                )
                parseContributorsGraphDataJson(body)
            }.getOrNull()?.takeIf { it.isNotEmpty() }

        if (rawContributors.isNullOrEmpty()) {
            return@withContext ContributorsLoadResult(
                contributors = fallbackContributors(),
                isFromFallback = true
            )
        }

        val knownNames = fallbackContributors().associate { it.login.lowercase() to it.displayName }

        // Enrich top contributors with display names in parallel; keep base entry on per-item failure.
        val enriched = coroutineScope {
            rawContributors.mapIndexed { index, contributor ->
                async {
                    val knownName = knownNames[contributor.login.lowercase()]
                    if (!knownName.isNullOrBlank()) {
                        return@async contributor.copy(displayName = knownName)
                    }
                    if (index >= 10) return@async contributor
                    val userName = runCatching {
                        val userBody = getUrl(
                            "https://api.github.com/users/${contributor.login}",
                            accept = "application/vnd.github+json"
                        )
                        JsonParser.parseString(userBody).asJsonObject
                            .get("name")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
                    }.getOrNull().orEmpty()

                    if (userName.isNotBlank()) {
                        contributor.copy(displayName = userName)
                    } else {
                        contributor
                    }
                }
            }.awaitAll()
        }

        ContributorsLoadResult(
            contributors = enriched,
            isFromFallback = false
        ).also { cachedContributors = it }
    }

    suspend fun fetchDeveloperProfile(
        login: String,
        initialName: String = "",
        initialAvatarUrl: String = "",
        initialContributions: Int = 0
    ): DeveloperProfileLoadResult = withContext(Dispatchers.IO) {
        val cleanLogin = login.trim().ifBlank { REPO_OWNER }

        val userProfileDeferred = async {
            runCatching {
                val body = getUrl(
                    "https://api.github.com/users/$cleanLogin",
                    accept = "application/vnd.github+json"
                )
                parseUserProfileJson(body, cleanLogin, initialContributions)
            }.getOrNull()
        }

        val socialAccountsDeferred = async {
            runCatching {
                val body = getUrl(
                    "https://api.github.com/users/$cleanLogin/social_accounts",
                    accept = "application/vnd.github+json"
                )
                parseSocialAccountsJson(body)
            }.getOrNull()
        }

        val achievementsDeferred = async {
            runCatching {
                val html = getUrl(
                    "https://github.com/$cleanLogin?tab=achievements",
                    accept = "text/html,application/xhtml+xml"
                )
                parseAchievementsHtml(html)
            }.getOrNull()
        }

        val resolvedContributionsDeferred = async {
            if (initialContributions > 0) {
                initialContributions
            } else {
                runCatching {
                    val body = getUrl(CONTRIBUTORS_API_URL, accept = "application/vnd.github+json")
                    parseContributorsJson(body)
                        .firstOrNull { it.login.equals(cleanLogin, ignoreCase = true) }
                        ?.contributions ?: 0
                }.getOrDefault(0)
            }
        }

        val userProfile = userProfileDeferred.await()
        val fetchedSocials = socialAccountsDeferred.await()
        val fetchedAchievements = achievementsDeferred.await()
        val contributions = resolvedContributionsDeferred.await()

        val fallback = fallbackProfile(
            login = cleanLogin,
            initialName = initialName,
            initialAvatarUrl = initialAvatarUrl,
            initialContributions = contributions
        )

        if (userProfile == null) {
            return@withContext DeveloperProfileLoadResult(
                profile = fallback.copy(
                    achievements = fetchedAchievements?.takeIf { it.isNotEmpty() } ?: fallback.achievements,
                    socialAccounts = fetchedSocials?.takeIf { it.isNotEmpty() }?.let {
                        buildMergedSocialAccounts(fallback, it)
                    } ?: fallback.socialAccounts
                ),
                isFromFallback = true
            )
        }

        val baseProfile = userProfile.copy(
            contributions = if (contributions > 0) contributions else userProfile.contributions,
            avatarUrl = userProfile.avatarUrl.ifBlank { initialAvatarUrl }
        )

        val mergedSocials = buildMergedSocialAccounts(
            profile = baseProfile,
            apiSocials = fetchedSocials.orEmpty()
        )

        val achievements = fetchedAchievements?.takeIf { it.isNotEmpty() }
            ?: if (cleanLogin.equals(REPO_OWNER, ignoreCase = true)) fallback.achievements else emptyList()

        DeveloperProfileLoadResult(
            profile = baseProfile.copy(
                socialAccounts = mergedSocials,
                achievements = achievements
            ),
            isFromFallback = false
        )
    }

    private fun getUrl(
        url: String,
        accept: String,
        extraHeaders: Map<String, String> = emptyMap()
    ): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", accept)
            .header("User-Agent", "IPTVMine-Pro-App")
            .apply { extraHeaders.forEach { (k, v) -> header(k, v) } }
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code} for $url")
            }
            return response.body.string()
        }
    }

    internal fun parseContributorsGraphDataJson(json: String): List<ContributorSummary> {
        val root = JsonParser.parseString(json)
        if (!root.isJsonArray) return emptyList()

        return root.asJsonArray.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val obj = element.asJsonObject
            val author = obj.get("author")?.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
            val login = author.stringOrEmpty("login")
            if (login.isBlank()) return@mapNotNull null

            val id = author.get("id")?.takeUnless { it.isJsonNull }?.asLong
            val rawAvatar = author.stringOrEmpty("avatar")
            val avatarUrl = if (id != null && id > 0) {
                "https://avatars.githubusercontent.com/u/$id?v=4"
            } else {
                rawAvatar
            }
            val contributions = obj.get("total")?.takeUnless { it.isJsonNull }?.asInt ?: 0

            ContributorSummary(
                login = login,
                displayName = login,
                avatarUrl = avatarUrl,
                profileUrl = "https://github.com/$login",
                contributions = contributions,
                roleLabel = roleLabelFor(login, contributions)
            )
        }.sortedByDescending { it.contributions }
    }

    internal fun parseContributorsJson(json: String): List<ContributorSummary> {
        val root = JsonParser.parseString(json)
        if (!root.isJsonArray) return emptyList()

        return root.asJsonArray.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val obj = element.asJsonObject
            val login = obj.get("login")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
            val type = obj.get("type")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
            if (login.isBlank() || type.equals("Bot", ignoreCase = true)) return@mapNotNull null

            val avatarUrl = obj.get("avatar_url")?.takeUnless { it.isJsonNull }?.asString?.trim().orEmpty()
            val profileUrl = obj.get("html_url")?.takeUnless { it.isJsonNull }?.asString?.trim()
                ?.ifBlank { "https://github.com/$login" }
                ?: "https://github.com/$login"
            val contributions = obj.get("contributions")?.takeUnless { it.isJsonNull }?.asInt ?: 0

            ContributorSummary(
                login = login,
                displayName = login,
                avatarUrl = avatarUrl,
                profileUrl = profileUrl,
                contributions = contributions,
                roleLabel = roleLabelFor(login, contributions)
            )
        }
    }

    fun contributorTierFor(contributions: Int, isOwner: Boolean = false): ContributorTier = when {
        isOwner || contributions >= 50 -> ContributorTier.ELITE
        contributions >= 20 -> ContributorTier.CORE
        contributions >= 5 -> ContributorTier.ACTIVE
        else -> ContributorTier.STARTER
    }

    internal fun roleLabelFor(login: String, contributions: Int = 0): String = when (login.trim().lowercase()) {
        REPO_OWNER.lowercase() -> "Creator & Lead Developer"
        "parth-ladage" -> "Bug Hunter"
        else -> contributorTierFor(contributions).label
    }

    internal fun parseUserProfileJson(
        json: String,
        fallbackLogin: String,
        contributions: Int = 0
    ): DeveloperProfile {
        val obj = JsonParser.parseString(json).asJsonObject
        val login = obj.stringOrEmpty("login").ifBlank { fallbackLogin }
        val name = obj.stringOrEmpty("name").ifBlank { login }
        val avatarUrl = obj.stringOrEmpty("avatar_url")
        val rawBio = obj.stringOrEmpty("bio")
            .replace("\r\n", "\n")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
        val location = obj.stringOrEmpty("location")
        val website = normalizeWebsiteUrl(obj.stringOrEmpty("blog"))
        val company = obj.stringOrEmpty("company")
        val followers = obj.get("followers")?.takeUnless { it.isJsonNull }?.asInt ?: 0
        val publicRepos = obj.get("public_repos")?.takeUnless { it.isJsonNull }?.asInt ?: 0
        val githubUrl = obj.stringOrEmpty("html_url").ifBlank { "https://github.com/$login" }
        val twitterUsername = obj.stringOrEmpty("twitter_username")

        val extraSocials = buildList {
            if (twitterUsername.isNotBlank()) {
                val handle = twitterUsername.removePrefix("@")
                add(
                    DevSocialAccount(
                        platformName = "X / Twitter",
                        handle = "@$handle",
                        url = "https://x.com/$handle",
                        kind = DevSocialKind.TWITTER
                    )
                )
            }
        }

        return DeveloperProfile(
            login = login,
            name = name,
            avatarUrl = avatarUrl,
            bio = rawBio,
            country = location,
            website = website,
            company = company,
            followers = followers,
            publicRepos = publicRepos,
            contributions = contributions,
            roleLabel = roleLabelFor(login, contributions),
            githubUrl = githubUrl,
            socialAccounts = extraSocials,
            achievements = emptyList(),
            achievementsUrl = "https://github.com/$login?tab=achievements",
            commitsUrl = "$REPO_URL/commits?author=$login"
        )
    }

    internal fun parseSocialAccountsJson(json: String): List<DevSocialAccount> {
        val root = JsonParser.parseString(json)
        if (!root.isJsonArray) return emptyList()

        return root.asJsonArray.mapNotNull { element ->
            if (!element.isJsonObject) return@mapNotNull null
            val obj = element.asJsonObject
            val provider = obj.stringOrEmpty("provider")
            val rawUrl = obj.stringOrEmpty("url")
            val url = normalizeWebsiteUrl(rawUrl)
            if (url.isBlank()) return@mapNotNull null
            classifySocialAccount(provider = provider, url = url)
        }
    }

    internal fun parseAchievementsHtml(html: String): List<GitHubAchievement> {
        if (html.isBlank()) return emptyList()

        val cardRegex = Regex(
            """data-achievement-slug="([^"]+)"[\s\S]*?<img[^>]+src="([^"]+)"[^>]*>[\s\S]*?<h3[^>]*>([\s\S]*?)</h3>([\s\S]*?)</summary>""",
            setOf(RegexOption.IGNORE_CASE)
        )
        val tierRegex = Regex(
            """achievement-tier-label[^>]*>([^<]+)<""",
            setOf(RegexOption.IGNORE_CASE)
        )

        val seen = HashSet<String>()
        val results = mutableListOf<GitHubAchievement>()

        for (match in cardRegex.findAll(html)) {
            val slug = match.groupValues[1].trim()
            if (slug.isBlank() || !seen.add(slug)) continue

            val badgeUrl = match.groupValues[2].trim()
            val title = match.groupValues[3]
                .replace(Regex("<[^>]+>"), "")
                .trim()
                .ifBlank { slug.replace("-", " ").replaceFirstChar { it.uppercase() } }
            val trailingHtml = match.groupValues[4]
            val tier = tierRegex.find(trailingHtml)?.groupValues?.get(1)?.trim().orEmpty()

            results += GitHubAchievement(
                slug = slug,
                title = title,
                badgeUrl = badgeUrl,
                tier = tier
            )
        }
        return results
    }

    internal fun buildMergedSocialAccounts(
        profile: DeveloperProfile,
        apiSocials: List<DevSocialAccount>
    ): List<DevSocialAccount> {
        val combined = mutableListOf<DevSocialAccount>()
        val seenUrls = HashSet<String>()

        fun addUnique(account: DevSocialAccount) {
            val normalizedKey = account.url.trimEnd('/').lowercase()
            if (normalizedKey.isNotBlank() && seenUrls.add(normalizedKey)) {
                combined += account
            }
        }

        addUnique(
            DevSocialAccount(
                platformName = "GitHub",
                handle = "@${profile.login}",
                url = profile.githubUrl,
                kind = DevSocialKind.GITHUB
            )
        )

        if (profile.website.isNotBlank()) {
            addUnique(
                DevSocialAccount(
                    platformName = "Website",
                    handle = profile.website.removePrefix("https://").removePrefix("http://").trimEnd('/'),
                    url = profile.website,
                    kind = DevSocialKind.WEBSITE
                )
            )
        }

        profile.socialAccounts.forEach(::addUnique)
        apiSocials.forEach(::addUnique)

        return combined
    }

    internal fun classifySocialAccount(provider: String, url: String): DevSocialAccount {
        val lowerUrl = url.lowercase()
        val lowerProvider = provider.lowercase()

        val kind = when {
            lowerProvider == "linkedin" || "linkedin.com" in lowerUrl -> DevSocialKind.LINKEDIN
            lowerProvider == "twitter" || "twitter.com" in lowerUrl || "x.com" in lowerUrl -> DevSocialKind.TWITTER
            lowerProvider == "instagram" || "instagram.com" in lowerUrl -> DevSocialKind.INSTAGRAM
            lowerProvider == "youtube" || "youtube.com" in lowerUrl || "youtu.be" in lowerUrl -> DevSocialKind.YOUTUBE
            "huggingface.co" in lowerUrl -> DevSocialKind.HUGGINGFACE
            "github.com" in lowerUrl -> DevSocialKind.GITHUB
            else -> DevSocialKind.OTHER
        }

        val platformName = when (kind) {
            DevSocialKind.GITHUB -> "GitHub"
            DevSocialKind.LINKEDIN -> "LinkedIn"
            DevSocialKind.TWITTER -> "X / Twitter"
            DevSocialKind.HUGGINGFACE -> "Hugging Face"
            DevSocialKind.INSTAGRAM -> "Instagram"
            DevSocialKind.YOUTUBE -> "YouTube"
            DevSocialKind.WEBSITE -> "Website"
            DevSocialKind.OTHER -> url
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore("/")
                .removePrefix("www.")
                .replaceFirstChar { it.uppercase() }
                .ifBlank { "Social Link" }
        }

        val handle = extractHandleFromUrl(url)
        return DevSocialAccount(
            platformName = platformName,
            handle = handle,
            url = url,
            kind = kind
        )
    }

    internal fun normalizeWebsiteUrl(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
    }

    private fun extractHandleFromUrl(url: String): String {
        val cleaned = url.removePrefix("https://").removePrefix("http://").trimEnd('/')
        val path = cleaned.substringAfter('/', missingDelimiterValue = "")
        return if (path.isBlank()) cleaned else path
    }

    private fun com.google.gson.JsonObject.stringOrEmpty(memberName: String): String {
        val el = get(memberName) ?: return ""
        if (el.isJsonNull) return ""
        return runCatching { el.asString.trim() }.getOrDefault("")
    }

    fun fallbackContributors(): List<ContributorSummary> = listOf(
        ContributorSummary(
            login = REPO_OWNER,
            displayName = "Samyak Kamble",
            avatarUrl = "https://avatars.githubusercontent.com/u/126759819?v=4",
            profileUrl = "https://github.com/samyak2403",
            contributions = 152,
            roleLabel = "Creator & Lead Developer"
        ),
        ContributorSummary(
            login = "vertex2029",
            displayName = "Vertex",
            avatarUrl = "https://avatars.githubusercontent.com/u/361413173?v=4",
            profileUrl = "https://github.com/vertex2029",
            contributions = 31,
            roleLabel = roleLabelFor("vertex2029", 31)
        ),
        ContributorSummary(
            login = "parth-ladage",
            displayName = "Parth Ladage",
            avatarUrl = "https://avatars.githubusercontent.com/u/220171212?v=4",
            profileUrl = "https://github.com/parth-ladage",
            contributions = 1,
            roleLabel = roleLabelFor("parth-ladage", 1)
        )
    )

    fun fallbackProfile(
        login: String,
        initialName: String = "",
        initialAvatarUrl: String = "",
        initialContributions: Int = 0
    ): DeveloperProfile {
        val cleanLogin = login.trim().ifBlank { REPO_OWNER }
        if (cleanLogin.equals(REPO_OWNER, ignoreCase = true)) {
            val base = DeveloperProfile(
                login = REPO_OWNER,
                name = "Samyak Kamble",
                avatarUrl = initialAvatarUrl.ifBlank {
                    "https://avatars.githubusercontent.com/u/126759819?v=4"
                },
                bio = "I love to develop Android apps with attractive UI and high performance.\nKotlin + Jetpack Compose.",
                country = "India",
                website = "https://repostore.in/",
                company = "",
                followers = 329,
                publicRepos = 222,
                contributions = if (initialContributions > 0) initialContributions else 152,
                roleLabel = "Creator & Lead Developer",
                githubUrl = "https://github.com/samyak2403",
                socialAccounts = emptyList(),
                achievements = listOf(
                    GitHubAchievement(
                        slug = "starstruck",
                        title = "Starstruck",
                        badgeUrl = "https://github.githubassets.com/assets/starstruck-silver-275c101223c0.png",
                        tier = "x3"
                    ),
                    GitHubAchievement(
                        slug = "pull-shark",
                        title = "Pull Shark",
                        badgeUrl = "https://github.githubassets.com/assets/pull-shark-bronze-a37accb528d1.png",
                        tier = "x2"
                    ),
                    GitHubAchievement(
                        slug = "quickdraw",
                        title = "Quickdraw",
                        badgeUrl = "https://github.githubassets.com/assets/quickdraw-default-39c6aec8ff89.png",
                        tier = ""
                    ),
                    GitHubAchievement(
                        slug = "yolo",
                        title = "YOLO",
                        badgeUrl = "https://github.githubassets.com/assets/yolo-default-be0bbff04951.png",
                        tier = ""
                    )
                ),
                achievementsUrl = "https://github.com/samyak2403?tab=achievements",
                commitsUrl = "$REPO_URL/commits?author=samyak2403"
            )
            val fallbackSocials = listOf(
                DevSocialAccount(
                    platformName = "LinkedIn",
                    handle = "in/samyak-kamble6659",
                    url = "https://www.linkedin.com/in/samyak-kamble6659",
                    kind = DevSocialKind.LINKEDIN
                ),
                DevSocialAccount(
                    platformName = "Hugging Face",
                    handle = "samyak2403",
                    url = "https://huggingface.co/samyak2403/",
                    kind = DevSocialKind.HUGGINGFACE
                )
            )
            return base.copy(
                socialAccounts = buildMergedSocialAccounts(base, fallbackSocials)
            )
        }

        val resolvedName = initialName.ifBlank { cleanLogin }
        val knownCountry = if (cleanLogin.equals("parth-ladage", ignoreCase = true)) "Kolhapur" else ""
        val base = DeveloperProfile(
            login = cleanLogin,
            name = resolvedName,
            avatarUrl = initialAvatarUrl,
            bio = "",
            country = knownCountry,
            website = "",
            company = "",
            followers = 0,
            publicRepos = 0,
            contributions = initialContributions,
            roleLabel = roleLabelFor(cleanLogin, initialContributions),
            githubUrl = "https://github.com/$cleanLogin",
            socialAccounts = emptyList(),
            achievements = emptyList(),
            achievementsUrl = "https://github.com/$cleanLogin?tab=achievements",
            commitsUrl = "$REPO_URL/commits?author=$cleanLogin"
        )
        return base.copy(socialAccounts = buildMergedSocialAccounts(base, emptyList()))
    }
}
