package com.samyak.iptvminepro.provider

import com.google.gson.JsonParser
import com.samyak.iptvminepro.model.ContributorsLoadResult
import com.samyak.iptvminepro.model.DeveloperProfileLoadResult
import com.samyak.iptvminepro.utils.ContributorUtils
import com.samyak.iptvminepro.utils.ContributorUtils.stringOrEmpty
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Fetches IPTVMine Pro contributors and individual developer profile details from GitHub,
 * delegating model definitions to model/ and parsing/tier logic to ContributorUtils.
 */
object ContributorsRepository {

    private const val CONTRIBUTORS_GRAPH_DATA_URL = "${ContributorUtils.REPO_URL}/graphs/contributors-data"
    private const val CONTRIBUTORS_API_URL =
        "https://api.github.com/repos/${ContributorUtils.REPO_OWNER}/${ContributorUtils.REPO_NAME}/contributors?per_page=30"

    @Volatile
    private var cachedContributors: ContributorsLoadResult? = null

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .dns(com.samyak.player.dns.DnsPreferenceManager.appDns)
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
            ContributorUtils.parseContributorsJson(body)
        }.getOrNull()?.takeIf { it.isNotEmpty() }
            ?: runCatching {
                val body = getUrl(
                    CONTRIBUTORS_GRAPH_DATA_URL,
                    accept = "application/json",
                    extraHeaders = mapOf("X-Requested-With" to "XMLHttpRequest")
                )
                ContributorUtils.parseContributorsGraphDataJson(body)
            }.getOrNull()?.takeIf { it.isNotEmpty() }

        if (rawContributors.isNullOrEmpty()) {
            return@withContext ContributorsLoadResult(
                contributors = ContributorUtils.fallbackContributors(),
                isFromFallback = true
            )
        }

        val knownNames = ContributorUtils.fallbackContributors()
            .associate { it.login.lowercase() to it.displayName }

        // Enrich unknown contributors with display names in parallel; keep base entry on failure.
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
                        JsonParser.parseString(userBody).asJsonObject.stringOrEmpty("name")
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
        val cleanLogin = login.trim().ifBlank { ContributorUtils.REPO_OWNER }

        val userProfileDeferred = async {
            runCatching {
                val body = getUrl(
                    "https://api.github.com/users/$cleanLogin",
                    accept = "application/vnd.github+json"
                )
                ContributorUtils.parseUserProfileJson(body, cleanLogin, initialContributions)
            }.getOrNull()
        }

        val socialAccountsDeferred = async {
            runCatching {
                val body = getUrl(
                    "https://api.github.com/users/$cleanLogin/social_accounts",
                    accept = "application/vnd.github+json"
                )
                ContributorUtils.parseSocialAccountsJson(body)
            }.getOrNull()
        }

        val achievementsDeferred = async {
            runCatching {
                val html = getUrl(
                    "https://github.com/$cleanLogin?tab=achievements",
                    accept = "text/html,application/xhtml+xml"
                )
                ContributorUtils.parseAchievementsHtml(html)
            }.getOrNull()
        }

        val resolvedContributionsDeferred = async {
            if (initialContributions > 0) {
                initialContributions
            } else {
                runCatching {
                    val body = getUrl(CONTRIBUTORS_API_URL, accept = "application/vnd.github+json")
                    ContributorUtils.parseContributorsJson(body)
                        .firstOrNull { it.login.equals(cleanLogin, ignoreCase = true) }
                        ?.contributions ?: 0
                }.getOrDefault(0)
            }
        }

        val userProfile = userProfileDeferred.await()
        val fetchedSocials = socialAccountsDeferred.await()
        val fetchedAchievements = achievementsDeferred.await()
        val contributions = resolvedContributionsDeferred.await()

        val fallback = ContributorUtils.fallbackProfile(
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
                        ContributorUtils.buildMergedSocialAccounts(fallback, it)
                    } ?: fallback.socialAccounts
                ),
                isFromFallback = true
            )
        }

        val baseProfile = userProfile.copy(
            contributions = if (contributions > 0) contributions else userProfile.contributions,
            avatarUrl = userProfile.avatarUrl.ifBlank { initialAvatarUrl }
        )

        val mergedSocials = ContributorUtils.buildMergedSocialAccounts(
            profile = baseProfile,
            apiSocials = fetchedSocials.orEmpty()
        )

        val achievements = fetchedAchievements?.takeIf { it.isNotEmpty() }
            ?: if (cleanLogin.equals(ContributorUtils.REPO_OWNER, ignoreCase = true)) {
                fallback.achievements
            } else {
                emptyList()
            }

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
}
