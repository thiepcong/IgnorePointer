package com.congthiep.ignorepointer.domain.model

import kotlinx.serialization.Serializable

const val DEFAULT_PROFILE_ID = "default"

/** Every path that can turn blocking off. */
enum class OffReason { SWITCH, HANDLE, TILE, VOLUME_KEYS, TIMEOUT }

@Serializable
data class Settings(
    val masterEnabled: Boolean = false,
    /** Temporary whole-screen block; cleared by every "turn off" path. */
    val fullScreenActive: Boolean = false,
    /** Wall-clock start (epoch ms) of the full-screen block; survives sleep and service restarts. */
    val fullScreenSince: Long = 0L,
    /** Diagnostics: which exit last turned blocking off, and when (shown by `dumpsys` of the service). */
    val lastOff: String = "",
    val activeProfileId: String = DEFAULT_PROFILE_ID,
    val profiles: List<Profile> = listOf(Profile(id = DEFAULT_PROFILE_ID, name = "Default")),
    val fullLockTimeoutSec: Int = 300,
    val panicVolumeCombo: Boolean = true,
    /** When true, zones are not rendered while this app is in the foreground, so its UI stays reachable. */
    val exemptOwnApp: Boolean = true,
    /** Floating "unblock" button drawn above the zones so blocking can always be turned off by touch. */
    val showUnlockButton: Boolean = true,
    /**
     * Keep zones on the lock screen too (accessibility overlays are drawn above it). Needed for damaged screens whose
     * ghost touches would otherwise hit the PIN pad; the unblock handle and volume keys stay available there.
     */
    val blockOnLockScreen: Boolean = true,
    /** Position of the unblock handle along the device's natural right edge (fraction of the natural height). */
    val handleY: Float = 0.4f,
) {
    val activeProfile: Profile?
        get() = profiles.firstOrNull { it.id == activeProfileId } ?: profiles.firstOrNull()

    val fullLockActive: Boolean
        get() = masterEnabled && fullScreenActive

    /** The single "stop blocking" transition used by the switch, unlock button, tile, panic keys and timeout. */
    fun turnedOff(reason: OffReason): Settings =
        copy(masterEnabled = false, fullScreenActive = false, lastOff = "${reason.name}@${System.currentTimeMillis()}")

    fun withFullScreen(nowMs: Long): Settings = copy(masterEnabled = true, fullScreenActive = true, fullScreenSince = nowMs)

    /** Epoch ms when the full-screen block auto-releases, or null when it never does / is not active. */
    val fullLockDeadline: Long?
        get() = if (fullLockActive && fullLockTimeoutSec > 0) fullScreenSince + fullLockTimeoutSec * 1000L else null

    /** Zones (natural-orientation fractions) that must be rendered right now for the given foreground app. */
    fun activeZones(foregroundPackage: String?, ownAppVisible: Boolean = false): List<BlockZone> {
        if (!masterEnabled) return emptyList()
        if (exemptOwnApp && ownAppVisible) return emptyList()
        if (fullScreenActive) return listOf(BlockZone.fullScreen())
        val profile = activeProfile ?: return emptyList()
        if (!profile.appliesTo(foregroundPackage)) return emptyList()
        return profile.zones.filter { it.enabled }.map { it.normalized() }
    }

    fun updateProfile(id: String, transform: (Profile) -> Profile): Settings =
        copy(profiles = profiles.map { if (it.id == id) transform(it) else it })
}
