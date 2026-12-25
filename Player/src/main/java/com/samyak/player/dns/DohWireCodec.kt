package com.samyak.player.dns

import java.io.ByteArrayOutputStream
import java.net.InetAddress

data class WireDnsResponse(
    val rcode: Int,
    val addresses: List<InetAddress>,
    val minTtlSeconds: Long
)

/**
 * Pure Kotlin RFC 1035 / RFC 8484 DNS wire-format codec for DoH (`application/dns-message`).
 * Zero Android dependencies so JVM unit tests run directly without mocking.
 */
object DohWireCodec {
    const val TYPE_A = 1
    const val TYPE_AAAA = 28
    const val RCODE_NOERROR = 0
    const val RCODE_NXDOMAIN = 3

    private const val HEADER_SIZE = 12
    private const val MAX_HOSTNAME_LENGTH = 253
    private const val MAX_LABEL_LENGTH = 63
    private const val MAX_COMPRESSION_JUMPS = 16
    private const val CLASS_IN = 1
    private const val FLAGS_RD = 0x0100

    fun encodeQuery(hostname: String, qtype: Int = TYPE_A): ByteArray? {
        val normalized = hostname.trim().trimEnd('.')
        if (normalized.isEmpty() || normalized.length > MAX_HOSTNAME_LENGTH) return null

        val labels = normalized.split('.')
        if (labels.isEmpty()) return null

        val out = ByteArrayOutputStream(HEADER_SIZE + normalized.length + 6)
        // 12-byte RFC 1035 header: ID=0 (per RFC 8484 §4.1), RD=1, QDCOUNT=1
        out.write(0)
        out.write(0)
        out.write((FLAGS_RD shr 8) and 0xFF)
        out.write(FLAGS_RD and 0xFF)
        out.write(0)
        out.write(1)
        repeat(6) { out.write(0) }

        for (label in labels) {
            val bytes = label.toByteArray(Charsets.US_ASCII)
            if (bytes.isEmpty() || bytes.size > MAX_LABEL_LENGTH) return null
            for (i in label.indices) {
                if (label[i].code !in 0x21..0x7E) return null
            }
            out.write(bytes.size)
            out.write(bytes)
        }
        out.write(0) // root terminator

        out.write((qtype shr 8) and 0xFF)
        out.write(qtype and 0xFF)
        out.write((CLASS_IN shr 8) and 0xFF)
        out.write(CLASS_IN and 0xFF)
        return out.toByteArray()
    }

    fun decodeResponse(packet: ByteArray): WireDnsResponse? {
        if (packet.size < HEADER_SIZE) return null

        val flags = readUInt16(packet, 2)
        val rcode = flags and 0x0F
        val qdCount = readUInt16(packet, 4)
        val anCount = readUInt16(packet, 6)

        var offset = HEADER_SIZE

        // Skip Question section
        for (i in 0 until qdCount) {
            val next = skipName(packet, offset) ?: return null
            if (next + 4 > packet.size) return null
            offset = next + 4 // QTYPE (2) + QCLASS (2)
        }

        val addresses = mutableListOf<InetAddress>()
        var minTtl = Long.MAX_VALUE

        // Parse Answer section
        for (i in 0 until anCount) {
            val next = skipName(packet, offset) ?: return null
            if (next + 10 > packet.size) return null

            val type = readUInt16(packet, next)
            // clazz at next + 2
            val ttl = readUInt32(packet, next + 4)
            val rdLength = readUInt16(packet, next + 8)
            val rdataStart = next + 10
            val rdataEnd = rdataStart + rdLength
            if (rdataEnd > packet.size) return null

            if ((type == TYPE_A && rdLength == 4) || (type == TYPE_AAAA && rdLength == 16)) {
                val addrBytes = packet.copyOfRange(rdataStart, rdataEnd)
                runCatching { InetAddress.getByAddress(addrBytes) }.getOrNull()?.let { addr ->
                    addresses.add(addr)
                    if (ttl < minTtl) minTtl = ttl
                }
            }

            offset = rdataEnd
        }

        return WireDnsResponse(
            rcode = rcode,
            addresses = addresses,
            minTtlSeconds = if (addresses.isNotEmpty() && minTtl != Long.MAX_VALUE) minTtl else 0L
        )
    }

    /**
     * Parses a literal IPv4 or IPv6 address strictly without ever invoking system DNS.
     * Returns null for hostnames or malformed IP strings.
     */
    fun parseLiteralIp(raw: String): InetAddress? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        if (!trimmed.contains(':')) {
            val parts = trimmed.split('.')
            if (parts.size != 4) return null
            val bytes = ByteArray(4)
            for (i in 0 until 4) {
                val part = parts[i]
                if (part.isEmpty() || part.length > 3) return null
                for (c in part) {
                    if (c !in '0'..'9') return null
                }
                val value = part.toIntOrNull() ?: return null
                if (value !in 0..255) return null
                bytes[i] = value.toByte()
            }
            return runCatching { InetAddress.getByAddress(bytes) }.getOrNull()
        }

        // Strict IPv6 literal character check so InetAddress.getByName never falls back to DNS
        if (trimmed.length > 45) return null
        for (c in trimmed) {
            val valid = (c in '0'..'9') || (c in 'a'..'f') || (c in 'A'..'F') || c == ':' || c == '.'
            if (!valid) return null
        }
        return runCatching { InetAddress.getByName(trimmed) }.getOrNull()
    }

    private fun skipName(packet: ByteArray, startOffset: Int): Int? {
        var offset = startOffset
        var jumps = 0
        while (offset < packet.size) {
            val len = packet[offset].toInt() and 0xFF
            when {
                len == 0 -> return offset + 1
                (len and 0xC0) == 0xC0 -> {
                    if (offset + 1 >= packet.size) return null
                    if (++jumps > MAX_COMPRESSION_JUMPS) return null
                    // Per RFC 1035, a compression pointer terminates the encoded name in the record.
                    return offset + 2
                }
                (len and 0xC0) != 0 -> return null
                else -> {
                    offset += 1 + len
                    if (offset > packet.size) return null
                }
            }
        }
        return null
    }

    private fun readUInt16(packet: ByteArray, offset: Int): Int {
        return ((packet[offset].toInt() and 0xFF) shl 8) or (packet[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32(packet: ByteArray, offset: Int): Long {
        return ((packet[offset].toLong() and 0xFFL) shl 24) or
            ((packet[offset + 1].toLong() and 0xFFL) shl 16) or
            ((packet[offset + 2].toLong() and 0xFFL) shl 8) or
            (packet[offset + 3].toLong() and 0xFFL)
    }
}
