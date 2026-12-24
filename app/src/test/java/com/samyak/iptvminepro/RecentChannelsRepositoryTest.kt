package com.samyak.iptvminepro

import com.samyak.iptvminepro.model.Channel
import com.samyak.iptvminepro.provider.RecentChannelsRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class RecentChannelsRepositoryTest {

    @Test
    fun mergeChannel_movesDuplicateToFrontAndCapsSize() {
        val ch1 = Channel(name = "Channel 1", logoUrl = "", streamUrl = "https://example.com/1.m3u8")
        val ch2 = Channel(name = "Channel 2", logoUrl = "", streamUrl = "https://example.com/2.m3u8")
        val ch3 = Channel(name = "Channel 3", logoUrl = "", streamUrl = "https://example.com/3.m3u8")

        val list1 = RecentChannelsRepository.mergeChannel(emptyList(), ch1, maxEntries = 2)
        val list2 = RecentChannelsRepository.mergeChannel(list1, ch2, maxEntries = 2)
        val list3 = RecentChannelsRepository.mergeChannel(list2, ch1, maxEntries = 2)
        assertEquals(listOf(ch1, ch2), list3)

        val list4 = RecentChannelsRepository.mergeChannel(list3, ch3, maxEntries = 2)
        assertEquals(listOf(ch3, ch1), list4)
    }

    @Test
    fun mergeChannel_ignoresBlankStreamUrl() {
        val existing = listOf(Channel(name = "Channel 1", logoUrl = "", streamUrl = "https://example.com/1.m3u8"))
        val blank = Channel(name = "Offline", logoUrl = "", streamUrl = "   ")
        assertEquals(existing, RecentChannelsRepository.mergeChannel(existing, blank))
    }
}
