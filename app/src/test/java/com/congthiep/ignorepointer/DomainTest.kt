package com.congthiep.ignorepointer

import com.congthiep.ignorepointer.domain.model.AppScope
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.OffReason
import com.congthiep.ignorepointer.domain.model.Profile
import com.congthiep.ignorepointer.domain.model.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DomainTest {

    private fun zone(l: Float, t: Float, r: Float, b: Float, enabled: Boolean = true) =
        BlockZone("z", "z", l, t, r, b, enabled)

    @Test
    fun normalizedClampsToUnitRange() {
        val z = zone(-0.5f, -1f, 2f, 3f).normalized()
        assertEquals(0f, z.left, 0f)
        assertEquals(0f, z.top, 0f)
        assertEquals(1f, z.right, 0f)
        assertEquals(1f, z.bottom, 0f)
    }

    @Test
    fun normalizedSwapsInvertedCorners() {
        val z = zone(0.8f, 0.9f, 0.2f, 0.3f).normalized()
        assertEquals(0.2f, z.left, 0f)
        assertEquals(0.3f, z.top, 0f)
        assertEquals(0.8f, z.right, 0f)
        assertEquals(0.9f, z.bottom, 0f)
    }

    @Test
    fun normalizedKeepsNonEmptyAtEdge() {
        val z = zone(1f, 1f, 1f, 1f).normalized()
        assertTrue(z.left < z.right && z.top < z.bottom)
        assertTrue(z.right <= 1f && z.bottom <= 1f)
    }

    @Test
    fun appliesToScopes() {
        val targets = setOf("a")
        fun p(mode: AppScope) = Profile("p", "p", targetPackages = targets, mode = mode)
        assertTrue(p(AppScope.ALL_APPS).appliesTo("x"))
        assertTrue(p(AppScope.ONLY_LISTED).appliesTo("a"))
        assertFalse(p(AppScope.ONLY_LISTED).appliesTo("b"))
        assertFalse(p(AppScope.ONLY_LISTED).appliesTo(null))
        assertFalse(p(AppScope.EXCEPT_LISTED).appliesTo("a"))
        assertTrue(p(AppScope.EXCEPT_LISTED).appliesTo("b"))
    }

    @Test
    fun activeZonesRespectsMasterOwnAppAndFullScreen() {
        val portrait = listOf(zone(0f, 0f, 0.5f, 0.5f), zone(0.5f, 0.5f, 1f, 1f, enabled = false))
        val profile = Profile("default", "d", zones = portrait)
        val base = Settings(masterEnabled = true, profiles = listOf(profile))
        assertEquals(1, base.activeZones(null).size)
        assertTrue(base.activeZones("me", ownAppVisible = true).isEmpty())
        assertEquals(1, base.copy(exemptOwnApp = false).activeZones("me", ownAppVisible = true).size)
        assertTrue(base.copy(masterEnabled = false).activeZones(null).isEmpty())
        val full = base.copy(fullScreenActive = true)
        assertEquals(listOf(BlockZone.FULL_SCREEN_ID), full.activeZones(null).map { it.id })
    }

    @Test
    fun turnedOffClearsFullScreenAndFullScreenIgnoresScope() {
        val profile = Profile("default", "d", targetPackages = setOf("a"), mode = AppScope.ONLY_LISTED)
        val full = Settings(masterEnabled = true, fullScreenActive = true, profiles = listOf(profile))
        assertEquals(listOf(BlockZone.FULL_SCREEN_ID), full.activeZones("other").map { it.id })
        val off = full.turnedOff(OffReason.SWITCH)
        assertFalse(off.masterEnabled || off.fullScreenActive)
        assertTrue(off.copy(masterEnabled = true).activeZones("other").isEmpty())
    }

    @Test
    fun fullScreenDeadlineUsesWallClockStartAndTimeout() {
        val s = Settings(fullLockTimeoutSec = 300).withFullScreen(nowMs = 1_000L)
        assertEquals(301_000L, s.fullLockDeadline)
        assertEquals(null, s.copy(fullLockTimeoutSec = 0).fullLockDeadline)
        assertEquals(null, s.turnedOff(OffReason.SWITCH).fullLockDeadline)
    }
}
