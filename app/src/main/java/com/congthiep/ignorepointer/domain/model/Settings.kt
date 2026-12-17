package com.congthiep.ignorepointer.domain.model

import kotlinx.serialization.Serializable

const val DEFAULT_PROFILE_ID = "default"

@Serializable
data class Settings(
    val masterEnabled: Boolean = false,
    /** Temporary whole-screen block; cleared by every "turn off" path. */
    val fullScreenActive: Boolean = false,
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val profiles: List<Profile> = listOf(Profile(id = DEFAULT_PROFILE_ID, name = "Default")),
    val fullLockTimeoutSec: Int = 300,
    val panicVolumeCombo: Boolean = true,
    /** When true, zones are not rendered while this app is in the foreground, so its UI stays reachable. */
    val exemptOwnApp: Boolean = true,
    /** Floating "unblock" button drawn above the zones so blocking can always be turned off by touch. */
    val showUnlockButton: Boolean = true,
    /** Vertical position (fraction of display height) of the unblock handle on the right edge. */
    val handleY: Float = 0.4f,
) {
    val activeProfile: Profile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    val fullLockActive: Boolean
        get() = masterEnabled && fullScreenActive

    /** The single "stop blocking" transition used by the switch, unlock button, tile, panic keys and timeout. */
    fun turnedOff(): Settings = copy(masterEnabled = false, fullScreenActive = false)

    /** Zones that must be rendered right now for the given foreground app and orientation. */
    fun activeZones(foregroundPackage: String?, orientation: Orientation, ownPackage: String? = null): List<BlockZone> {
        if (!masterEnabled) return emptyList()
        if (exemptOwnApp && ownPackage != null && foregroundPackage == ownPackage) return emptyList()
        if (fullScreenActive) return listOf(BlockZone.fullScreen())
        val profile = activeProfile ?: return emptyList()
        if (!profile.appliesTo(foregroundPackage)) return emptyList()
        return profile.zones(orientation).filter { it.enabled }.map { it.normalized() }
    }

    fun updateProfile(id: String, transform: (Profile) -> Profile): Settings =
        copy(profiles = profiles.map { if (it.id == id) transform(it) else it })
}
