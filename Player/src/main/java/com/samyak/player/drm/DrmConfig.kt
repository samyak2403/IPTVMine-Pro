package com.samyak.player.drm

import android.os.Parcel
import android.os.Parcelable
import java.io.Serializable
import java.util.UUID

/**
 * Normalized DRM configuration parsed from playlist `#KODIPROP` directives.
 */
data class DrmConfig(
    val schemeUuid: String,
    val licenseUrl: String? = null,
    val licenseHeaders: HashMap<String, String> = HashMap(),
    val clearKeyJson: String? = null,
    val multiSession: Boolean = false
) : Parcelable, Serializable {

    val uuid: UUID
        get() = UUID.fromString(schemeUuid)

    constructor(parcel: Parcel) : this(
        schemeUuid = parcel.readString() ?: "",
        licenseUrl = parcel.readString(),
        licenseHeaders = readHeaders(parcel),
        clearKeyJson = parcel.readString(),
        multiSession = parcel.readByte() != 0.toByte()
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(schemeUuid)
        parcel.writeString(licenseUrl)
        parcel.writeInt(licenseHeaders.size)
        for ((k, v) in licenseHeaders) {
            parcel.writeString(k)
            parcel.writeString(v)
        }
        parcel.writeString(clearKeyJson)
        parcel.writeByte(if (multiSession) 1 else 0)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<DrmConfig> {
        override fun createFromParcel(parcel: Parcel): DrmConfig = DrmConfig(parcel)
        override fun newArray(size: Int): Array<DrmConfig?> = arrayOfNulls(size)

        private fun readHeaders(parcel: Parcel): HashMap<String, String> {
            val size = parcel.readInt().coerceAtLeast(0)
            val map = HashMap<String, String>(size)
            repeat(size) {
                val k = parcel.readString()
                val v = parcel.readString()
                if (k != null && v != null) map[k] = v
            }
            return map
        }
    }
}
