package com.samyak.iptvminepro

import com.samyak.iptvminepro.utils.PersonDetailResolver
import com.samyak.iptvminepro.utils.SocialPlatform
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonDetailResolverTest {
    @Test
    fun `fetchPersonDetails resolves biography, personal info, and official social accounts`() = runBlocking {
        val details = PersonDetailResolver.fetchPersonDetails(
            name = "Nayanthara",
            initialRole = "Mookuthi Amman / Shakthi"
        )
        assertTrue("Expected non-blank biography", details.biography.isNotBlank())
        assertTrue("Expected non-blank birthday", details.birthday.isNotBlank())
        assertTrue(
            "Expected official social accounts (Instagram/Twitter/IMDb/Wikipedia), got ${details.socialAccounts}",
            details.socialAccounts.any { it.platform == SocialPlatform.INSTAGRAM || it.platform == SocialPlatform.TWITTER }
        )
    }
}
