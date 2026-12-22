package com.samyak.television.model

import android.os.Parcel
import android.os.Parcelable
import com.samyak.player.drm.DrmConfig

data class Channel(
    val name: String,
    val logoUrl: String,
    val streamUrl: String,
    val streamType: String = "HTTP",
    val category: String = "Uncategorized",
    val drmConfig: DrmConfig? = null,
    val tvgId: String = ""
) : Parcelable {
    constructor(parcel: Parcel) : this(
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "",
        parcel.readString() ?: "HTTP",
        parcel.readString() ?: "Uncategorized",
        if (parcel.readByte() != 0.toByte()) DrmConfig(parcel) else null,
        parcel.readString() ?: ""
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        parcel.writeString(name)
        parcel.writeString(logoUrl)
        parcel.writeString(streamUrl)
        parcel.writeString(streamType)
        parcel.writeString(category)
        if (drmConfig != null) {
            parcel.writeByte(1)
            drmConfig.writeToParcel(parcel, flags)
        } else {
            parcel.writeByte(0)
        }
        parcel.writeString(tvgId)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<Channel> {
        override fun createFromParcel(parcel: Parcel): Channel = Channel(parcel)
        override fun newArray(size: Int): Array<Channel?> = arrayOfNulls(size)
    }
}
