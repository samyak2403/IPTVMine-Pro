package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.CategoryBanner
import com.samyak.iptvminepro.model.CategoryBannerCandidate
import com.samyak.iptvminepro.model.VegaCatalog
import com.samyak.iptvminepro.model.VegaPost
import com.samyak.iptvminepro.ui.screens.settings.CategoryCardStyle
import com.samyak.iptvminepro.ui.screens.settings.GridLayoutPreferenceManager
import com.samyak.iptvminepro.utils.CategoryBannerUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryBannerUtilsTest {

    @Test
    fun `normalizeImageUrl upgrades protocol-relative and rejects invalid schemes`() {
        assertEquals("https://cdn.example.com/a.jpg", CategoryBannerUtils.normalizeImageUrl("//cdn.example.com/a.jpg"))
        assertEquals("https://cdn.example.com/a.jpg", CategoryBannerUtils.normalizeImageUrl("  https://cdn.example.com/a.jpg  "))
        assertEquals("http://cdn.example.com/a.jpg", CategoryBannerUtils.normalizeImageUrl("http://cdn.example.com/a.jpg"))
        assertNull(CategoryBannerUtils.normalizeImageUrl(""))
        assertNull(CategoryBannerUtils.normalizeImageUrl("   "))
        assertNull(CategoryBannerUtils.normalizeImageUrl("file:///sdcard/a.jpg"))
        assertNull(CategoryBannerUtils.normalizeImageUrl("data:image/png;base64,abc"))
    }

    @Test
    fun `isValidBannerUrl rejects placeholders svg and ico`() {
        assertTrue(CategoryBannerUtils.isValidBannerUrl("https://image.tmdb.org/t/p/w1280/abc.jpg"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/placeholder.jpg"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/no_image.png"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/no-image.webp"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/default_poster.jpg"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/blank.gif"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/logo.svg"))
        assertFalse(CategoryBannerUtils.isValidBannerUrl("https://cdn.example.com/favicon.ico"))
    }

    @Test
    fun `scoreCandidate prefers landscape backdrop over portrait poster`() {
        val landscape = CategoryBannerCandidate(
            imageUrl = "https://image.tmdb.org/t/p/w1280/backdrop_1.jpg",
            title = "Movie A",
            aspectRatio = 16f / 9f,
            positionIndex = 2
        )
        val portrait = CategoryBannerCandidate(
            imageUrl = "https://image.tmdb.org/t/p/w500/poster_1.jpg",
            title = "Movie B",
            aspectRatio = 0.67f,
            positionIndex = 0
        )
        assertTrue(CategoryBannerUtils.scoreCandidate(landscape) > CategoryBannerUtils.scoreCandidate(portrait))
    }

    @Test
    fun `scoreCandidate prefers high-res clean image over low-res thumbnail`() {
        val highRes = CategoryBannerCandidate(
            imageUrl = "https://cdn.example.com/movie/w1280.jpg",
            title = "Movie High",
            positionIndex = 1
        )
        val thumb = CategoryBannerCandidate(
            imageUrl = "https://cdn.example.com/movie/thumb_w154.jpg",
            title = "Movie Low",
            positionIndex = 0
        )
        assertTrue(CategoryBannerUtils.scoreCandidate(highRes) > CategoryBannerUtils.scoreCandidate(thumb))
    }

    @Test
    fun `scoreCandidate breaks ties using featured rank decay`() {
        val first = CategoryBannerCandidate("https://cdn.example.com/a.jpg", "A", positionIndex = 0)
        val fifth = CategoryBannerCandidate("https://cdn.example.com/b.jpg", "B", positionIndex = 4)
        assertTrue(CategoryBannerUtils.scoreCandidate(first) > CategoryBannerUtils.scoreCandidate(fifth))
    }

    @Test
    fun `selectBannersForCatalogs deduplicates across sibling categories and falls back when all shared`() {
        val post1 = VegaPost("Movie 1", "https://example.com/1", "https://cdn.example.com/banner1.jpg", aspectRatio = 16f / 9f)
        val post2 = VegaPost("Movie 2", "https://example.com/2", "https://cdn.example.com/banner2.jpg", aspectRatio = 16f / 9f)
        val catA = VegaCatalog("Trending", "trending")
        val catB = VegaCatalog("Hot", "hot")
        val catC = VegaCatalog("Recommended", "recommended")

        val result = CategoryBannerUtils.selectBannersForCatalogs(
            catalogs = listOf(catA, catB, catC),
            postsByCategoryKey = mapOf(
                "trending" to listOf(post1, post2),
                "hot" to listOf(post1, post2),
                "recommended" to listOf(post1, post2)
            )
        )

        assertEquals("https://cdn.example.com/banner1.jpg", result["trending"]?.imageUrl)
        assertEquals("https://cdn.example.com/banner2.jpg", result["hot"]?.imageUrl)
        assertEquals("https://cdn.example.com/banner1.jpg", result["recommended"]?.imageUrl)
    }

    @Test
    fun `fallbackUrls are ordered and urlAt respects bounds`() {
        val banner = CategoryBannerUtils.selectBestBanner(
            categoryKey = "trending",
            candidates = listOf(
                CategoryBannerCandidate("https://cdn.example.com/thumb.jpg", "Low", positionIndex = 0),
                CategoryBannerCandidate("https://cdn.example.com/backdrop_w1280.jpg", "Best", aspectRatio = 16f / 9f, positionIndex = 1),
                CategoryBannerCandidate("https://cdn.example.com/cover.jpg", "Second", aspectRatio = 1.0f, positionIndex = 2),
                CategoryBannerCandidate("https://cdn.example.com/poster.jpg", "Third", positionIndex = 3)
            )
        )

        assertNotNull(banner)
        banner!!
        assertEquals("https://cdn.example.com/backdrop_w1280.jpg", banner.imageUrl)
        assertEquals(listOf("https://cdn.example.com/cover.jpg", "https://cdn.example.com/poster.jpg"), banner.fallbackUrls)
        assertEquals(banner.imageUrl, banner.urlAt(0))
        assertEquals("https://cdn.example.com/cover.jpg", banner.urlAt(1))
        assertEquals("https://cdn.example.com/poster.jpg", banner.urlAt(2))
        assertNull(banner.urlAt(3))
        assertNull(banner.urlAt(-1))
    }

    @Test
    fun `extractReferer extracts registrable domain`() {
        assertEquals("https://tmdb.org/", CategoryBannerUtils.extractReferer("https://image.tmdb.org/t/p/w1280/abc.jpg"))
        assertEquals("https://example.com/", CategoryBannerUtils.extractReferer("https://a.b.cdn.example.com/img.webp"))
        assertEquals("https://localhost/", CategoryBannerUtils.extractReferer("http://localhost/img.jpg"))
        assertNull(CategoryBannerUtils.extractReferer("not a url"))
    }

    @Test
    fun `selectBestBannerForPosts consults knownAspectRatios callback`() {
        val posts = listOf(
            VegaPost("Portrait", "https://example.com/1", "https://cdn.example.com/p1.jpg"),
            VegaPost("Landscape", "https://example.com/2", "//cdn.example.com/p2.jpg")
        )
        val banner = CategoryBannerUtils.selectBestBannerForPosts(
            categoryKey = "hot",
            posts = posts,
            knownAspectRatios = { url -> if (url.endsWith("p2.jpg")) 16f / 9f else 0.7f }
        )
        assertEquals("https://cdn.example.com/p2.jpg", banner?.imageUrl)
    }

    @Test
    fun `CategoryBanner urlAt works with empty fallbacks`() {
        val banner = CategoryBanner(categoryKey = "k", imageUrl = "https://cdn.example.com/only.jpg")
        assertEquals("https://cdn.example.com/only.jpg", banner.urlAt(0))
        assertNull(banner.urlAt(1))
    }

    @Test
    fun `parseCategoryCardStyle defaults to COLOR and parses valid values`() {
        assertEquals(CategoryCardStyle.COLOR, GridLayoutPreferenceManager.DEFAULT_CATEGORY_CARD_STYLE)
        assertEquals(CategoryCardStyle.COLOR, GridLayoutPreferenceManager.parseCategoryCardStyle(null))
        assertEquals(CategoryCardStyle.COLOR, GridLayoutPreferenceManager.parseCategoryCardStyle(""))
        assertEquals(CategoryCardStyle.COLOR, GridLayoutPreferenceManager.parseCategoryCardStyle("UNKNOWN"))
        assertEquals(CategoryCardStyle.COLOR, GridLayoutPreferenceManager.parseCategoryCardStyle("COLOR"))
        assertEquals(CategoryCardStyle.BANNER, GridLayoutPreferenceManager.parseCategoryCardStyle("BANNER"))
    }
}
