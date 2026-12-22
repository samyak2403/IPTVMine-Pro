package com.samyak.player.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

class XmltvParserTest {

    private val sampleXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <tv date="20261222">
          <programme start="20261222120000 +0000" stop="20261222130000 +0000" channel="RTP1.pt">
            <title lang="pt">Jornal da Tarde</title>
            <desc lang="pt">Noticiário</desc>
          </programme>
          <programme start="20261222130000 +0000" stop="20261222140000 +0000" channel="RTP1.pt">
            <title lang="pt">A Nossa Tarde</title>
          </programme>
          <programme start="20261222080000 -0400" stop="20261222090000 -0400" channel="Locomotion">
            <title lang="es">The Vision of Escaflowne</title>
          </programme>
          <programme start="20261222120000 +0000" stop="20261222130000 +0000" channel="Ignored.ch">
            <title>Should Be Filtered</title>
          </programme>
        </tv>
    """.trimIndent()

    @Test
    fun extractEpgUrls_parsesCommaSeparatedAndRejectsNonHttp() {
        val header =
            """#EXTM3U url-tvg="https://raw.githubusercontent.com/LITUATUI/M3UPT/main/EPG/epg-m3upt.xml.xz,https://raw.githubusercontent.com/LITUATUI/M3UPT/main/EPG/epg-locomotion.xml.xz" x-tvg-url='file:///etc/passwd, http://epg.example.com/guide.xml.gz'"""
        val urls = XmltvParser.extractEpgUrls(header)
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/LITUATUI/M3UPT/main/EPG/epg-m3upt.xml.xz",
                "https://raw.githubusercontent.com/LITUATUI/M3UPT/main/EPG/epg-locomotion.xml.xz",
                "http://epg.example.com/guide.xml.gz"
            ),
            urls
        )
    }

    @Test
    fun extractTvgId_readsAttributeCaseInsensitively() {
        val line =
            """#EXTINF:-1 group-title="TV" tvg-id="RTP1.pt" tvg-logo="https://example.com/logo.png",RTP 1"""
        assertEquals("RTP1.pt", XmltvParser.extractTvgId(line))
        assertNull(XmltvParser.extractTvgId("#EXTINF:-1,No ID"))
    }

    @Test
    fun parseXmltvTimestamp_handlesOffsetsCorrectly() {
        val utc = XmltvParser.parseXmltvTimestamp("20261222120000 +0000")
        val minus4 = XmltvParser.parseXmltvTimestamp("20261222080000 -0400")
        val colonPlus2 = XmltvParser.parseXmltvTimestamp("20261222140000 +02:00")
        assertNotNull(utc)
        assertEquals(utc, minus4)
        assertEquals(utc, colonPlus2)
        assertNull(XmltvParser.parseXmltvTimestamp("invalid"))
    }

    @Test
    fun openDecompressedStream_andParseXmltv_supportsXzGzipAndPlain() {
        val xmlBytes = sampleXml.toByteArray(StandardCharsets.UTF_8)

        // 1. XZ compressed (real LZMA2 XZ container)
        val xzBytes = ByteArrayOutputStream().use { baos ->
            XZOutputStream(baos, LZMA2Options(1)).use { xz ->
                xz.write(xmlBytes)
            }
            baos.toByteArray()
        }
        val xzParsed = XmltvParser.openDecompressedStream(ByteArrayInputStream(xzBytes)).use { stream ->
            XmltvParser.parseXmltv(stream, channelIdsFilterLower = setOf("rtp1.pt", "locomotion"))
        }

        // 2. GZIP compressed
        val gzBytes = ByteArrayOutputStream().use { baos ->
            GZIPOutputStream(baos).use { gz ->
                gz.write(xmlBytes)
            }
            baos.toByteArray()
        }
        val gzParsed = XmltvParser.openDecompressedStream(ByteArrayInputStream(gzBytes)).use { stream ->
            XmltvParser.parseXmltv(stream, channelIdsFilterLower = setOf("rtp1.pt", "locomotion"))
        }

        // 3. Plain XML
        val plainParsed = XmltvParser.openDecompressedStream(ByteArrayInputStream(xmlBytes)).use { stream ->
            XmltvParser.parseXmltv(stream, channelIdsFilterLower = setOf("rtp1.pt", "locomotion"))
        }

        for (parsed in listOf(xzParsed, gzParsed, plainParsed)) {
            assertEquals(2, parsed.size)
            assertFalse(parsed.containsKey("ignored.ch"))
            assertEquals(2, parsed["rtp1.pt"]?.size)
            assertEquals("Jornal da Tarde", parsed["rtp1.pt"]?.get(0)?.title)
            assertEquals("Noticiário", parsed["rtp1.pt"]?.get(0)?.description)
            assertEquals("The Vision of Escaflowne", parsed["locomotion"]?.get(0)?.title)
        }

        val duringFirst = XmltvParser.parseXmltvTimestamp("20261222123000 +0000")!!
        val currentMap = EpgRepository.resolveCurrentByChannelId(
            xzParsed,
            listOf("RTP1.pt", "Locomotion"),
            nowMs = duringFirst
        )
        assertEquals("Jornal da Tarde", currentMap["RTP1.pt"]?.title)
        assertEquals("The Vision of Escaflowne", currentMap["Locomotion"]?.title)
        assertTrue(XmltvParser.currentProgramme(xzParsed["rtp1.pt"], duringFirst - 3600_000L) == null)
    }
}
