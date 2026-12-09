package com.samyak.player.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodecList
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.Tracks

/**
 * Strict Dolby Atmos stream and device capability detector.
 *
 * Plain Dolby Digital (AC-3) and Dolby Digital Plus (E-AC-3) tracks are NOT treated as
 * Dolby Atmos unless JOC (Joint Object Coding) or explicit Atmos metadata is present AND
 * the device / active audio output supports Dolby Atmos.
 */
object DolbyAtmosDetector {

    private const val ENCODING_E_AC3_JOC = 18
    private const val ENCODING_AC4 = 17
    private const val ENCODING_DOLBY_TRUEHD = 14

    data class AudioTrackDescriptor(
        val id: String?,
        val sampleMimeType: String?,
        val codecs: String?,
        val language: String?,
        val label: String?,
        val isSelected: Boolean
    )

    /** Returns true only when the given track metadata identifies Dolby Atmos. */
    fun isAtmosTrackFormat(
        sampleMimeType: String?,
        codecs: String?,
        label: String?
    ): Boolean {
        val mime = sampleMimeType?.trim()?.lowercase().orEmpty()
        if (mime == MimeTypes.AUDIO_E_AC3_JOC) return true

        val normalizedCodecs = codecs?.trim()?.lowercase().orEmpty()
        if (normalizedCodecs.contains("joc") || normalizedCodecs.contains("atmos")) {
            return true
        }

        val normalizedLabel = label?.trim()?.lowercase().orEmpty()
        return normalizedLabel.contains("atmos")
    }

    /**
     * Returns a stable identity key for the currently selected Dolby Atmos audio track,
     * or null if no Dolby Atmos audio track is active.
     */
    fun getSelectedAtmosTrackKey(tracks: Tracks): String? {
        val descriptors = buildList {
            for (group in tracks.groups) {
                if (group.type != C.TRACK_TYPE_AUDIO) continue
                for (i in 0 until group.length) {
                    val format = group.getTrackFormat(i)
                    add(
                        AudioTrackDescriptor(
                            id = format.id,
                            sampleMimeType = format.sampleMimeType,
                            codecs = format.codecs,
                            language = format.language,
                            label = format.label,
                            isSelected = group.isTrackSelected(i)
                        )
                    )
                }
            }
        }
        return findSelectedAtmosTrackKey(descriptors)
    }

    fun findSelectedAtmosTrackKey(audioTracks: List<AudioTrackDescriptor>): String? {
        val selected = audioTracks.firstOrNull {
            it.isSelected && isAtmosTrackFormat(it.sampleMimeType, it.codecs, it.label)
        } ?: return null
        return listOf(
            selected.id.orEmpty(),
            selected.sampleMimeType.orEmpty(),
            selected.codecs.orEmpty(),
            selected.language.orEmpty(),
            selected.label.orEmpty()
        ).joinToString("|")
    }

    /**
     * Checks whether the current Android device / active audio output supports Dolby Atmos
     * via direct playback, output device encodings, or vendor/hardware MediaCodec decoder.
     */
    fun isDeviceDolbyAtmosSupported(context: Context): Boolean {
        if (hasDirectAtmosPlaybackSupport()) return true

        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null && hasAtmosOutputDevice(audioManager)) {
            return true
        }

        return hasVendorAtmosCodecDecoder()
    }

    /** Badge is visible only when both the active track and the device support Dolby Atmos. */
    fun shouldShowDolbyAtmosBadge(
        selectedAtmosTrackKey: String?,
        isDeviceSupported: Boolean
    ): Boolean = !selectedAtmosTrackKey.isNullOrEmpty() && isDeviceSupported

    private fun hasDirectAtmosPlaybackSupport(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()
            val jocFormat = AudioFormat.Builder()
                .setEncoding(ENCODING_E_AC3_JOC)
                .setSampleRate(48_000)
                .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
                .build()
            AudioTrack.isDirectPlaybackSupported(jocFormat, attrs)
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasAtmosOutputDevice(audioManager: AudioManager): Boolean {
        return try {
            val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            outputs.any { device ->
                val encodings = device.encodings
                encodings.contains(ENCODING_E_AC3_JOC) ||
                    encodings.contains(ENCODING_AC4) ||
                    encodings.contains(ENCODING_DOLBY_TRUEHD)
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun hasVendorAtmosCodecDecoder(): Boolean {
        return try {
            val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            codecs.any { info ->
                if (info.isEncoder) return@any false
                val supportsJoc = info.supportedTypes.any {
                    it.equals(MimeTypes.AUDIO_E_AC3_JOC, ignoreCase = true)
                }
                if (!supportsJoc) return@any false
                val name = info.name.lowercase()
                val isVendorDolby = name.contains("dolby")
                val isHardware = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    !info.isSoftwareOnly
                } else {
                    !name.startsWith("omx.google.") && !name.startsWith("c2.android.")
                }
                isVendorDolby || isHardware
            }
        } catch (_: Throwable) {
            false
        }
    }
}
