package com.samyak.player.epg

import com.samyak.player.net.HttpSecurityUtils
import org.tukaani.xz.XZInputStream
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler
import java.io.BufferedInputStream
import java.io.InputStream
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPInputStream
import javax.xml.parsers.SAXParserFactory

/**
 * Streaming XMLTV parser with automatic XZ, GZIP, and plain-XML decompression,
 * plus M3U `url-tvg` / `x-tvg-url` and `tvg-id` attribute extractors.
 */
object XmltvParser {

    private val EPG_ATTR_REGEX = Regex(
        """(?:url-tvg|x-tvg-url)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,>]+))""",
        RegexOption.IGNORE_CASE
    )
    private val TVG_ID_REGEX = Regex(
        """tvg-id\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""",
        RegexOption.IGNORE_CASE
    )
    private val TIMESTAMP_REGEX = Regex(
        """^(\d{4})(\d{2})(\d{2})(\d{2})(\d{2})(\d{2})(?:\s*([+-]\d{2}:?\d{2}|Z))?"""
    )

    private val XZ_MAGIC = byteArrayOf(
        0xFD.toByte(), 0x37, 0x7A, 0x58, 0x5A, 0x00
    )

    fun extractEpgUrls(extM3uLine: String): List<String> {
        val urls = LinkedHashSet<String>()
        for (match in EPG_ATTR_REGEX.findAll(extM3uLine)) {
            val raw = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: continue
            for (part in raw.split(',')) {
                val candidate = part.trim()
                if (HttpSecurityUtils.isAllowedHttpUrl(candidate)) {
                    urls.add(candidate)
                }
            }
        }
        return urls.toList()
    }

    fun extractTvgId(extInfLine: String): String? {
        val match = TVG_ID_REGEX.find(extInfLine) ?: return null
        val value = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.trim()
        return value?.takeIf { it.isNotEmpty() }
    }

    /**
     * Wraps [rawStream] in the matching decompressor (XZ or GZIP) by inspecting magic bytes,
     * falling back to [urlHint] extension if needed.
     */
    fun openDecompressedStream(rawStream: InputStream, urlHint: String? = null): InputStream {
        val buffered = if (rawStream is BufferedInputStream) rawStream else BufferedInputStream(rawStream, 16 * 1024)
        buffered.mark(8)
        val header = ByteArray(6)
        var read = 0
        while (read < header.size) {
            val n = buffered.read(header, read, header.size - read)
            if (n <= 0) break
            read += n
        }
        buffered.reset()

        val cleanPath = urlHint?.substringBefore('?')?.substringBefore('#')?.lowercase().orEmpty()
        val isXz = (read >= 6 && header.contentEquals(XZ_MAGIC)) || (read == 0 && cleanPath.endsWith(".xz"))
        val isGzip = (read >= 2 && header[0] == 0x1F.toByte() && header[1] == 0x8B.toByte()) ||
            (read == 0 && cleanPath.endsWith(".gz"))

        return when {
            isXz -> XZInputStream(buffered)
            isGzip -> GZIPInputStream(buffered)
            else -> buffered
        }
    }

    fun parseXmltvTimestamp(raw: String?): Long? {
        val trimmed = raw?.trim() ?: return null
        val m = TIMESTAMP_REGEX.matchEntire(trimmed) ?: return null
        val year = m.groupValues[1].toIntOrNull() ?: return null
        val month = m.groupValues[2].toIntOrNull() ?: return null
        val day = m.groupValues[3].toIntOrNull() ?: return null
        val hour = m.groupValues[4].toIntOrNull() ?: return null
        val minute = m.groupValues[5].toIntOrNull() ?: return null
        val second = m.groupValues[6].toIntOrNull() ?: return null
        val tzRaw = m.groupValues[7]

        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC"), Locale.US).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, hour, minute, second)
        }
        val utcMs = try {
            cal.timeInMillis
        } catch (_: Exception) {
            return null
        }

        val offsetMs = parseOffsetMs(tzRaw)
        return utcMs - offsetMs
    }

    private fun parseOffsetMs(tzRaw: String): Long {
        if (tzRaw.isEmpty() || tzRaw.equals("Z", ignoreCase = true)) return 0L
        val compact = tzRaw.replace(":", "")
        if (compact.length != 5) return 0L
        val sign = when (compact[0]) {
            '+' -> 1L
            '-' -> -1L
            else -> return 0L
        }
        val hours = compact.substring(1, 3).toLongOrNull() ?: return 0L
        val mins = compact.substring(3, 5).toLongOrNull() ?: return 0L
        return sign * ((hours * 60L) + mins) * 60_000L
    }

    /**
     * Stream-parses an uncompressed XMLTV [inputStream] into channelId -> sorted [EpgProgramme] list.
     * When [channelIdsFilterLower] is provided, programmes for unreferenced channels are discarded on the fly.
     */
    fun parseXmltv(
        inputStream: InputStream,
        channelIdsFilterLower: Set<String>? = null,
        windowStartMs: Long = Long.MIN_VALUE,
        windowEndMs: Long = Long.MAX_VALUE
    ): Map<String, List<EpgProgramme>> {
        val result = LinkedHashMap<String, MutableList<EpgProgramme>>()
        val factory = SAXParserFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            try { setFeature("http://xml.org/sax/features/external-general-entities", false) } catch (_: Exception) {}
            try { setFeature("http://xml.org/sax/features/external-parameter-entities", false) } catch (_: Exception) {}
            try { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) } catch (_: Exception) {}
        }

        val handler = object : DefaultHandler() {
            private var inProgramme = false
            private var currentChannel: String = ""
            private var currentStartMs: Long = -1L
            private var currentStopMs: Long = -1L
            private var currentTag: String? = null
            private val titleBuf = StringBuilder()
            private val descBuf = StringBuilder()
            private var hasTitle = false
            private var hasDesc = false

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName).orEmpty().lowercase(Locale.US)
                if (tag == "programme") {
                    val channel = attributes?.getValue("channel")?.trim().orEmpty()
                    val startMs = parseXmltvTimestamp(attributes?.getValue("start"))
                    val stopMs = parseXmltvTimestamp(attributes?.getValue("stop"))
                    val matchesFilter = channel.isNotEmpty() &&
                        (channelIdsFilterLower == null || channelIdsFilterLower.contains(channel.lowercase(Locale.US)))
                    val inWindow = startMs != null && stopMs != null &&
                        stopMs > windowStartMs && startMs < windowEndMs
                    if (matchesFilter && inWindow) {
                        inProgramme = true
                        currentChannel = channel
                        currentStartMs = startMs!!
                        currentStopMs = stopMs!!
                        titleBuf.setLength(0)
                        descBuf.setLength(0)
                        hasTitle = false
                        hasDesc = false
                    } else {
                        inProgramme = false
                    }
                    currentTag = null
                } else if (inProgramme) {
                    currentTag = tag
                }
            }

            override fun characters(ch: CharArray?, start: Int, length: Int) {
                if (!inProgramme || ch == null || length <= 0) return
                when (currentTag) {
                    "title" -> if (!hasTitle) titleBuf.append(ch, start, length)
                    "desc" -> if (!hasDesc) descBuf.append(ch, start, length)
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                val tag = (localName?.takeIf { it.isNotEmpty() } ?: qName).orEmpty().lowercase(Locale.US)
                if (inProgramme && tag == currentTag) {
                    if (tag == "title" && titleBuf.isNotEmpty()) hasTitle = true
                    if (tag == "desc" && descBuf.isNotEmpty()) hasDesc = true
                    currentTag = null
                } else if (tag == "programme") {
                    if (inProgramme) {
                        val title = titleBuf.toString().trim()
                        if (title.isNotEmpty()) {
                            val desc = descBuf.toString().trim().takeIf { it.isNotEmpty() }
                            val key = currentChannel.lowercase(Locale.US)
                            result.getOrPut(key) { ArrayList() }.add(
                                EpgProgramme(
                                    channelId = currentChannel,
                                    title = title,
                                    startMs = currentStartMs,
                                    stopMs = currentStopMs,
                                    description = desc
                                )
                            )
                        }
                    }
                    inProgramme = false
                    currentTag = null
                }
            }
        }

        factory.newSAXParser().parse(inputStream, handler)
        for (list in result.values) {
            list.sortBy { it.startMs }
        }
        return result
    }

    fun currentProgramme(programmes: List<EpgProgramme>?, nowMs: Long = System.currentTimeMillis()): EpgProgramme? {
        if (programmes.isNullOrEmpty()) return null
        return programmes.firstOrNull { nowMs >= it.startMs && nowMs < it.stopMs }
    }
}
