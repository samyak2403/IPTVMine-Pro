package com.samyak.player.dns

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

class DohWireCodecTest {

    @Test
    fun encodeQuery_buildsValidRfc1035PacketForAAndAAAA() {
        val aPacket = DohWireCodec.encodeQuery("example.com", DohWireCodec.TYPE_A)
        assertNotNull(aPacket)
        aPacket!!
        val expectedHeaderAndBody = byteArrayOf(
            // Header: ID=0, Flags=0x0100 (RD=1), QDCOUNT=1, AN/NS/AR=0
            0x00, 0x00, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            // QNAME: 7example3com0
            0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
            'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00,
            // QTYPE=A (1), QCLASS=IN (1)
            0x00, 0x01, 0x00, 0x01
        )
        assertArrayEquals(expectedHeaderAndBody, aPacket)

        val aaaaPacket = DohWireCodec.encodeQuery("example.com.", DohWireCodec.TYPE_AAAA)
        assertNotNull(aaaaPacket)
        aaaaPacket!!
        assertEquals(aPacket.size, aaaaPacket.size)
        assertEquals(DohWireCodec.TYPE_AAAA, aaaaPacket[aaaaPacket.size - 3].toInt() and 0xFF)
        assertEquals(1, aaaaPacket[aaaaPacket.size - 1].toInt() and 0xFF)
    }

    @Test
    fun encodeQuery_rejectsEmptyOrInvalidHostnames() {
        assertNull(DohWireCodec.encodeQuery(""))
        assertNull(DohWireCodec.encodeQuery("   "))
        assertNull(DohWireCodec.encodeQuery("."))
        assertNull(DohWireCodec.encodeQuery("a..b"))
        assertNull(DohWireCodec.encodeQuery("bad host.com"))
        assertNull(DohWireCodec.encodeQuery("a".repeat(64) + ".com"))
        assertNull(DohWireCodec.encodeQuery(("a".repeat(50) + ".").repeat(6) + "com"))
    }

    @Test
    fun decodeResponse_parsesARecordWithCompressionPointerAndTtl() {
        val out = ByteArrayOutputStream()
        // Header: ID=0, Flags=0x8180 (QR=1, RD=1, RA=1, NOERROR=0), QD=1, AN=1
        out.write(byteArrayOf(0x00, 0x00, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
        // Question: example.com A IN
        out.write(byteArrayOf(7, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(), 'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(), 3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 1, 0, 1))
        // Answer: pointer 0xC00C, TYPE=A(1), CLASS=IN(1), TTL=180 (0x000000B4), RDLENGTH=4, RDATA=93.184.216.34
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 0xB4.toByte(), 0, 4, 93, 184.toByte(), 216.toByte(), 34))

        val decoded = DohWireCodec.decodeResponse(out.toByteArray())
        assertNotNull(decoded)
        decoded!!
        assertEquals(DohWireCodec.RCODE_NOERROR, decoded.rcode)
        assertEquals(180L, decoded.minTtlSeconds)
        assertEquals(1, decoded.addresses.size)
        assertTrue(decoded.addresses[0] is Inet4Address)
        assertEquals("93.184.216.34", decoded.addresses[0].hostAddress)
    }

    @Test
    fun decodeResponse_parsesAAAARecord() {
        val ipv6Bytes = byteArrayOf(
            0x26, 0x06, 0x28, 0x00, 0x02, 0x20, 0x00, 0x01,
            0x02, 0x48, 0x18, 0x93.toByte(), 0x25, 0xC8.toByte(), 0x19, 0x46
        )
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x00, 0x00, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00))
        out.write(byteArrayOf(1, 'a'.code.toByte(), 0, 0, 28, 0, 1))
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 28, 0, 1, 0, 0, 0x01, 0x2C, 0, 16))
        out.write(ipv6Bytes)

        val decoded = DohWireCodec.decodeResponse(out.toByteArray())
        assertNotNull(decoded)
        decoded!!
        assertEquals(DohWireCodec.RCODE_NOERROR, decoded.rcode)
        assertEquals(300L, decoded.minTtlSeconds)
        assertEquals(1, decoded.addresses.size)
        assertTrue(decoded.addresses[0] is Inet6Address)
        assertArrayEquals(ipv6Bytes, decoded.addresses[0].address)
    }

    @Test
    fun decodeResponse_parsesCnamePlusAChain() {
        val out = ByteArrayOutputStream()
        // Header: QD=1, AN=2
        out.write(byteArrayOf(0x00, 0x00, 0x81.toByte(), 0x80.toByte(), 0x00, 0x01, 0x00, 0x02, 0x00, 0x00, 0x00, 0x00))
        // Question: a.com A IN (at offset 12)
        out.write(byteArrayOf(1, 'a'.code.toByte(), 3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0, 0, 1, 0, 1))
        // Answer 1: CNAME a.com -> b.com (TYPE=5, TTL=120)
        val targetName = byteArrayOf(1, 'b'.code.toByte(), 3, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(), 0)
        out.write(byteArrayOf(0xC0.toByte(), 0x0C, 0, 5, 0, 1, 0, 0, 0, 120, 0, targetName.size.toByte()))
        out.write(targetName)
        // Answer 2: b.com (inline) A IN, TTL=90, RDATA=1.2.3.4
        out.write(targetName)
        out.write(byteArrayOf(0, 1, 0, 1, 0, 0, 0, 90, 0, 4, 1, 2, 3, 4))

        val decoded = DohWireCodec.decodeResponse(out.toByteArray())
        assertNotNull(decoded)
        decoded!!
        assertEquals(DohWireCodec.RCODE_NOERROR, decoded.rcode)
        assertEquals(90L, decoded.minTtlSeconds)
        assertEquals(listOf(InetAddress.getByAddress(byteArrayOf(1, 2, 3, 4))), decoded.addresses)
    }

    @Test
    fun decodeResponse_handlesNxDomain() {
        val out = ByteArrayOutputStream()
        // Flags=0x8183 -> RCODE=3 (NXDOMAIN)
        out.write(byteArrayOf(0x00, 0x00, 0x81.toByte(), 0x83.toByte(), 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00))
        out.write(byteArrayOf(3, 'b'.code.toByte(), 'a'.code.toByte(), 'd'.code.toByte(), 0, 0, 1, 0, 1))

        val decoded = DohWireCodec.decodeResponse(out.toByteArray())
        assertNotNull(decoded)
        decoded!!
        assertEquals(DohWireCodec.RCODE_NXDOMAIN, decoded.rcode)
        assertTrue(decoded.addresses.isEmpty())
    }

    @Test
    fun decodeResponse_returnsNullOnTruncatedOrMalformedPackets() {
        assertNull(DohWireCodec.decodeResponse(byteArrayOf()))
        assertNull(DohWireCodec.decodeResponse(ByteArray(11)))
        // Claims 1 question but packet ends immediately after header
        assertNull(DohWireCodec.decodeResponse(byteArrayOf(0, 0, 0x81.toByte(), 0, 0, 1, 0, 0, 0, 0, 0, 0)))
        // Truncated compression pointer (single 0xC0 byte)
        assertNull(DohWireCodec.decodeResponse(byteArrayOf(0, 0, 0x81.toByte(), 0, 0, 1, 0, 0, 0, 0, 0, 0, 0xC0.toByte())))
        // Truncated answer RDATA
        val truncatedAnswer = byteArrayOf(
            0, 0, 0x81.toByte(), 0x80.toByte(), 0, 1, 0, 1, 0, 0, 0, 0,
            1, 'a'.code.toByte(), 0, 0, 1, 0, 1,
            0xC0.toByte(), 0x0C, 0, 1, 0, 1, 0, 0, 0, 60, 0, 4, 1, 2
        )
        assertNull(DohWireCodec.decodeResponse(truncatedAnswer))
        // Cyclic/invalid reserved label type (0x40)
        val badLabelType = byteArrayOf(
            0, 0, 0x81.toByte(), 0, 0, 1, 0, 0, 0, 0, 0, 0,
            0x40, 0x0C, 0, 1, 0, 1
        )
        assertNull(DohWireCodec.decodeResponse(badLabelType))
    }

    @Test
    fun parseLiteralIp_parsesValidIpsAndRejectsHostnamesOrMalformed() {
        assertEquals("1.1.1.1", DohWireCodec.parseLiteralIp("1.1.1.1")?.hostAddress)
        assertEquals("192.168.0.255", DohWireCodec.parseLiteralIp("  192.168.0.255 ")?.hostAddress)
        assertTrue(DohWireCodec.parseLiteralIp("::1") is Inet6Address)
        assertTrue(DohWireCodec.parseLiteralIp("2606:4700:4700::1111") is Inet6Address)

        assertNull(DohWireCodec.parseLiteralIp("999.1.1.1"))
        assertNull(DohWireCodec.parseLiteralIp("1.2.3"))
        assertNull(DohWireCodec.parseLiteralIp("example.com"))
        assertNull(DohWireCodec.parseLiteralIp("dns.google"))
        assertNull(DohWireCodec.parseLiteralIp("fe80::1%eth0"))
        assertNull(DohWireCodec.parseLiteralIp(""))
    }

    @Test
    fun validateCustomDohUrl_acceptsHttpsAndRejectsInvalidInputs() {
        assertEquals(
            "https://dns.quad9.net/dns-query",
            DnsPreferenceManager.validateCustomDohUrl("  https://dns.quad9.net/dns-query  ")
        )
        assertEquals(
            "https://dns.nextdns.io/abc123",
            DnsPreferenceManager.validateCustomDohUrl("https://dns.nextdns.io/abc123")
        )
        assertEquals(
            "https://1.1.1.1/dns-query",
            DnsPreferenceManager.validateCustomDohUrl("https://1.1.1.1/dns-query")
        )
        assertEquals(
            "https://dns.adguard-dns.com/resolve",
            DnsPreferenceManager.validateCustomDohUrl("https://dns.adguard-dns.com/resolve")
        )

        assertNull(DnsPreferenceManager.validateCustomDohUrl(""))
        assertNull(DnsPreferenceManager.validateCustomDohUrl("   "))
        assertNull(DnsPreferenceManager.validateCustomDohUrl("http://dns.quad9.net/dns-query"))
        assertNull(DnsPreferenceManager.validateCustomDohUrl("https://dns.quad9.net/dns query"))
        assertNull(DnsPreferenceManager.validateCustomDohUrl("dns.quad9.net/dns-query"))
        assertNull(DnsPreferenceManager.validateCustomDohUrl("not a url"))
    }
}
