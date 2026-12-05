package com.samyak.player

import android.content.Context
import androidx.annotation.StringRes

/** A message whose resource is resolved using the display context's current locale. */
data class UiText(
    @StringRes val resourceId: Int,
    val arguments: List<Any?> = emptyList()
) {
    fun resolve(context: Context): String =
        if (arguments.isEmpty()) context.getString(resourceId)
        else context.getString(resourceId, *arguments.toTypedArray())
}
