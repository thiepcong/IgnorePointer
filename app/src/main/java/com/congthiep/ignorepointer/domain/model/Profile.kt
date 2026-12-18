package com.congthiep.ignorepointer.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class AppScope { ALL_APPS, ONLY_LISTED, EXCEPT_LISTED }

@Serializable
data class Profile(
    val id: String,
    val name: String,
    /**
     * Zones in the device's natural (portrait) orientation. They are pinned to the physical screen: on rotation
     * they are rotated with the panel, never rescaled or moved to another part of the glass.
     */
    @SerialName("portraitZones") val zones: List<BlockZone> = emptyList(),
    val targetPackages: Set<String> = emptySet(),
    val mode: AppScope = AppScope.ALL_APPS,
) {
    /** [pkg] is the foreground app; null (unknown) is treated as "not listed". */
    fun appliesTo(pkg: String?): Boolean = when (mode) {
        AppScope.ALL_APPS -> true
        AppScope.ONLY_LISTED -> pkg != null && pkg in targetPackages
        AppScope.EXCEPT_LISTED -> pkg == null || pkg !in targetPackages
    }
}
