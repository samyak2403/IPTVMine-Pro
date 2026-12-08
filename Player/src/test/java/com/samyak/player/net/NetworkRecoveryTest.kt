package com.samyak.player.net

import com.samyak.player.dns.DnsPreferenceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ExecutionException

class NetworkRecoveryTest {

    @Test
    fun isHostUnreachable_detectsNestedExecutionAndConnectExceptionChain() {
        val rootConnect = ConnectException("Failed to connect to example.r2.cloudflarestorage.com/[2606:4700:2ff9::1]:443").apply {
            addSuppressed(ConnectException("failed to connect to /172.64.190.1 after 12000ms: ECONNREFUSED"))
        }
        val wrapped = IOException(ExecutionException(rootConnect))

        assertTrue(NetworkErrorUtils.isHostUnreachable(wrapped))
        assertFalse(NetworkErrorUtils.isUnknownHost(wrapped))
    }

    @Test
    fun isUnknownHost_detectsSuppressedAndNestedUnknownHost() {
        val wrapper = IOException("outer").apply {
            addSuppressed(UnknownHostException("Unable to resolve host"))
        }
        assertTrue(NetworkErrorUtils.isUnknownHost(wrapper))
        assertTrue(NetworkErrorUtils.isHostUnreachable(wrapper))
    }

    @Test
    fun preferIpv4_ordersIpv4BeforeIpv6WhilePreservingRelativeOrder() {
        val v6a = InetAddress.getByAddress(byteArrayOf(0x26, 0x06, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1))
        val v4a = InetAddress.getByAddress(byteArrayOf(172.toByte(), 64, 190.toByte(), 1))
        val v6b = InetAddress.getByAddress(byteArrayOf(0x26, 0x06, 0x47, 0x00, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 2))
        val v4b = InetAddress.getByAddress(byteArrayOf(172.toByte(), 64, 66, 1))

        val sorted = DnsPreferenceManager.preferIpv4(listOf(v6a, v4a, v6b, v4b))
        assertEquals(listOf(v4a, v4b, v6a, v6b), sorted)
        assertEquals(listOf(v6a, v6b), DnsPreferenceManager.preferIpv4(listOf(v6a, v6b)))
    }

    @Test
    fun markHostForSystemFallback_activatesAndExpires() {
        DnsPreferenceManager.clearCache()
        DnsPreferenceManager.markHostForSystemFallback("net52.cc")
        assertTrue(DnsPreferenceManager.isSystemFallbackActive("NET52.CC"))
        assertFalse(DnsPreferenceManager.isSystemFallbackActive("1.1.1.1"))
        DnsPreferenceManager.markHostForSystemFallback("1.1.1.1")
        assertFalse(DnsPreferenceManager.isSystemFallbackActive("1.1.1.1"))
        assertFalse(DnsPreferenceManager.isSystemFallbackActive("net52.cc", System.currentTimeMillis() + 6 * 60 * 1000L))
    }
}
