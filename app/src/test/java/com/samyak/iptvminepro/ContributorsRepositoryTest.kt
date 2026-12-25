package com.samyak.iptvminepro

import androidx.compose.ui.graphics.Color
import com.samyak.iptvminepro.model.ContributorTier
import com.samyak.iptvminepro.model.DevSocialKind
import com.samyak.iptvminepro.ui.screens.settings.roleBadgeStyle
import com.samyak.iptvminepro.utils.ContributorUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContributorsRepositoryTest {

    @Test
    fun `parseContributorsJson filters bots and assigns owner role`() {
        val json = """
            [
              {
                "login": "samyak2403",
                "avatar_url": "https://avatars.githubusercontent.com/u/126759819?v=4",
                "html_url": "https://github.com/samyak2403",
                "type": "User",
                "contributions": 152
              },
              {
                "login": "vertex2029",
                "avatar_url": "https://avatars.githubusercontent.com/u/361413173?v=4",
                "html_url": "https://github.com/vertex2029",
                "type": "User",
                "contributions": 31
              },
              {
                "login": "dependabot[bot]",
                "type": "Bot",
                "contributions": 5
              }
            ]
        """.trimIndent()

        val result = ContributorUtils.parseContributorsJson(json)
        assertEquals(2, result.size)
        assertEquals("samyak2403", result[0].login)
        assertEquals(152, result[0].contributions)
        assertEquals("Creator & Lead Developer", result[0].roleLabel)
        assertEquals("vertex2029", result[1].login)
        assertEquals("Core Contributor", result[1].roleLabel)
    }

    @Test
    fun `parseUserProfileJson extracts bio, country, website, and twitter`() {
        val json = """
            {
              "login": "samyak2403",
              "name": "Samyak Kamble",
              "avatar_url": "https://avatars.githubusercontent.com/u/126759819?v=4",
              "html_url": "https://github.com/samyak2403",
              "bio": "Android Developer\r\nKotlin + Jetpack Compose",
              "location": "India",
              "blog": "repostore.in/",
              "company": null,
              "twitter_username": "samyak_dev",
              "followers": 329,
              "public_repos": 222
            }
        """.trimIndent()

        val profile = ContributorUtils.parseUserProfileJson(json, "samyak2403", contributions = 152)
        assertEquals("Samyak Kamble", profile.name)
        assertEquals("India", profile.country)
        assertEquals("https://repostore.in/", profile.website)
        assertEquals("Android Developer\nKotlin + Jetpack Compose", profile.bio)
        assertEquals(152, profile.contributions)
        assertEquals(329, profile.followers)
        assertEquals(222, profile.publicRepos)
        assertTrue(profile.socialAccounts.any { it.kind == DevSocialKind.TWITTER && it.url == "https://x.com/samyak_dev" })
    }

    @Test
    fun `parseSocialAccountsJson classifies LinkedIn and Hugging Face and deduplicates`() {
        val socialJson = """
            [
              { "provider": "generic", "url": "https://huggingface.co/samyak2403/" },
              { "provider": "linkedin", "url": "https://www.linkedin.com/in/samyak-kamble6659" }
            ]
        """.trimIndent()

        val apiSocials = ContributorUtils.parseSocialAccountsJson(socialJson)
        assertEquals(2, apiSocials.size)
        assertEquals(DevSocialKind.HUGGINGFACE, apiSocials[0].kind)
        assertEquals(DevSocialKind.LINKEDIN, apiSocials[1].kind)

        val base = ContributorUtils.fallbackProfile("samyak2403")
        val merged = ContributorUtils.buildMergedSocialAccounts(base, apiSocials)
        assertEquals(4, merged.map { it.url.trimEnd('/').lowercase() }.distinct().size)
    }

    @Test
    fun `parseAchievementsHtml extracts title, badgeUrl, and optional tier`() {
        val html = """
            <details data-achievement-slug="starstruck">
              <summary class="achievement-card">
                <img src="https://github.githubassets.com/assets/starstruck-silver.png" alt="Achievement: Starstruck" />
                <div>
                  <h3 class="f4 ws-normal">Starstruck</h3>
                  <span class="Label achievement-tier-label">x3</span>
                </div>
              </summary>
            </details>
            <details data-achievement-slug="yolo">
              <summary class="achievement-card">
                <img src="https://github.githubassets.com/assets/yolo-default.png" alt="Achievement: YOLO" />
                <div>
                  <h3 class="f4 ws-normal">YOLO</h3>
                </div>
              </summary>
            </details>
        """.trimIndent()

        val achievements = ContributorUtils.parseAchievementsHtml(html)
        assertEquals(2, achievements.size)
        assertEquals("starstruck", achievements[0].slug)
        assertEquals("Starstruck", achievements[0].title)
        assertEquals("x3", achievements[0].tier)
        assertEquals("yolo", achievements[1].slug)
        assertEquals("", achievements[1].tier)
    }

    @Test
    fun `parseContributorsGraphDataJson parses and sorts contributors descending`() {
        val json = """
            [
              { "author": { "id": 220171212, "login": "parth-ladage", "avatar": "https://avatars.githubusercontent.com/u/220171212?s=60&v=4" }, "total": 1 },
              { "author": { "id": 126759819, "login": "samyak2403", "avatar": "https://avatars.githubusercontent.com/u/126759819?s=60&v=4" }, "total": 147 },
              { "author": { "id": 361413173, "login": "vertex2029", "avatar": "https://avatars.githubusercontent.com/u/361413173?s=60&v=4" }, "total": 31 }
            ]
        """.trimIndent()

        val result = ContributorUtils.parseContributorsGraphDataJson(json)
        assertEquals(listOf("samyak2403", "vertex2029", "parth-ladage"), result.map { it.login })
        assertEquals("Creator & Lead Developer", result[0].roleLabel)
        assertEquals("Core Contributor", result[1].roleLabel)
        assertEquals("Bug Hunter", result[2].roleLabel)
        assertEquals("https://avatars.githubusercontent.com/u/361413173?v=4", result[1].avatarUrl)
    }

    @Test
    fun `contributorTierFor maps commit thresholds to Gray, Yellow, Purple, Blue tiers`() {
        assertEquals(ContributorTier.STARTER, ContributorUtils.contributorTierFor(1))
        assertTrue(ContributorUtils.contributorTierFor(1).isVerified)
        assertEquals(ContributorTier.ACTIVE, ContributorUtils.contributorTierFor(5))
        assertEquals(ContributorTier.CORE, ContributorUtils.contributorTierFor(20))
        assertTrue(ContributorUtils.contributorTierFor(20).isVerified)
        assertEquals(ContributorTier.ELITE, ContributorUtils.contributorTierFor(50))
        assertTrue(ContributorUtils.contributorTierFor(50).isVerified)
        assertEquals(ContributorTier.ELITE, ContributorUtils.contributorTierFor(1, isOwner = true))
    }

    @Test
    fun `roleBadgeStyle gives Bug Hunter exact amber colors and shine`() {
        val bugHunter = roleBadgeStyle("Bug Hunter", ContributorTier.STARTER, isDarkSurface = false)
        assertEquals(Color(0xFFF59E0B), bugHunter.accentColor)
        assertEquals(Color(0xFFFFF1D6), bugHunter.backgroundColor)
        assertEquals(Color(0xFF995500), bugHunter.textColor)
        assertTrue(bugHunter.isShiny)

        val regular = roleBadgeStyle("Starter", ContributorTier.STARTER, isDarkSurface = false)
        assertTrue(regular.isShiny)

        val core = roleBadgeStyle("Core Contributor", ContributorTier.CORE, isDarkSurface = false)
        assertTrue(core.isShiny)

        val elite = roleBadgeStyle("Creator & Lead Developer", ContributorTier.ELITE, isDarkSurface = true)
        assertTrue(elite.isShiny)
    }
}
