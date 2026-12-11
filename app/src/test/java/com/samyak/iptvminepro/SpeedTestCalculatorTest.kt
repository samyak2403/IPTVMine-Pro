package com.samyak.iptvminepro

import com.samyak.iptvminepro.ui.screens.settings.calculateJitterMs
import com.samyak.iptvminepro.ui.screens.settings.calculateMbps
import com.samyak.iptvminepro.ui.screens.settings.evaluateStreamingReadiness
import org.junit.Assert.assertEquals
import org.junit.Test

class SpeedTestCalculatorTest {

    @Test
    fun calculateMbps_handlesThroughputAndEdgeCases() {
        assertEquals(0f, calculateMbps(0L, 1000L), 0.001f)
        assertEquals(0f, calculateMbps(1_000_000L, 0L), 0.001f)
        // 1,250,000 bytes in 1 second = 10 Mbps
        assertEquals(10f, calculateMbps(1_250_000L, 1000L), 0.01f)
        // 6,250,000 bytes in 500 ms = 100 Mbps
        assertEquals(100f, calculateMbps(6_250_000L, 500L), 0.01f)
    }

    @Test
    fun calculateJitterMs_computesMeanAbsoluteDelta() {
        assertEquals(0L, calculateJitterMs(emptyList()))
        assertEquals(0L, calculateJitterMs(listOf(42L)))
        // |30-20|=10, |25-30|=5, |35-25|=10 -> mean 25/3 = 8
        assertEquals(8L, calculateJitterMs(listOf(20L, 30L, 25L, 35L)))
    }

    @Test
    fun evaluateStreamingReadiness_classifiesBandwidthAndPing() {
        assertEquals("", evaluateStreamingReadiness(null, 20L))
        assertEquals("4K UHD IPTV & HDR Streaming Ready", evaluateStreamingReadiness(42f, 25L))
        assertEquals("Full HD (1080p) Streaming Ready", evaluateStreamingReadiness(18f, 30L))
        assertEquals("Full HD (1080p) Streaming Ready", evaluateStreamingReadiness(30f, 180L))
        assertEquals("HD (720p) Streaming Ready", evaluateStreamingReadiness(6.5f, 40L))
        assertEquals("Low Bandwidth · Best at SD / Adaptive", evaluateStreamingReadiness(2.1f, 40L))
    }
}
