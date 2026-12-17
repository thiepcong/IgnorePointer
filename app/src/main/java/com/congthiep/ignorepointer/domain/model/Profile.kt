package com.congthiep.ignorepointer.domain.model

import kotlinx.serialization.Serializable

enum class Orientation { PORTRAIT, LANDSCAPE }

enum class AppScope { ALL_APPS, ONLY_LISTED, EXCEPT_LISTED }

@Serializable
data class Profile(
    val id: String,
    val name: String,
    val portraitZones: List<BlockZone> = emptyList(),
    val landscapeZones: List<BlockZone> = emptyList(),
    val targetPackages: Set<String> = emptySet(),
    val mode: AppScope = AppScope.ALL_APPS,
) {
    fun zones(orientation: Orientation): List<BlockZone> =
        if (orientation == Orientation.PORTRAIT) portraitZones else landscapeZones

    fun withZones(orientation: Orientation, zones: List<BlockZone>): Profile =
        if (orientation == Orientation.PORTRAIT) copy(portraitZones = zones) else copy(landscapeZones = zones)

    /** [pkg] is the foreground app; null (unknown) is treated as "not listed". */
    fun appliesTo(pkg: String?): Boolean = when (mode) {
        AppScope.ALL_APPS -> true
        AppScope.ONLY_LISTED -> pkg != null && pkg in targetPackages
        AppScope.EXCEPT_LISTED -> pkg == null || pkg !in targetPackages
    }
}
