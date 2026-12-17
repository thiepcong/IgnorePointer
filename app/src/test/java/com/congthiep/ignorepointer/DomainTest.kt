package com.congthiep.ignorepointer

import com.congthiep.ignorepointer.domain.model.AppScope
import com.congthiep.ignorepointer.domain.model.BlockZone
import com.congthiep.ignorepointer.domain.model.Orientation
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
    fun activeZonesRespectsMasterOrientationAndFullScreen() {
        val portrait = listOf(zone(0f, 0f, 0.5f, 0.5f), zone(0.5f, 0.5f, 1f, 1f, enabled = false))
        val profile = Profile("default", "d", portraitZones = portrait)
        val base = Settings(masterEnabled = true, profiles = listOf(profile))
        assertEquals(1, base.activeZones(null, Orientation.PORTRAIT).size)
        assertTrue(base.activeZones("me", Orientation.PORTRAIT, ownPackage = "me").isEmpty())
        assertEquals(1, base.copy(exemptOwnApp = false).activeZones("me", Orientation.PORTRAIT, ownPackage = "me").size)
        assertTrue(base.activeZones(null, Orientation.LANDSCAPE).isEmpty())
        assertTrue(base.copy(masterEnabled = false).activeZones(null, Orientation.PORTRAIT).isEmpty())
        val full = base.copy(fullScreenActive = true)
        assertEquals(listOf(BlockZone.FULL_SCREEN_ID), full.activeZones(null, Orientation.LANDSCAPE).map { it.id })
    }

    @Test
    fun turnedOffClearsFullScreenAndFullScreenIgnoresScope() {
        val profile = Profile("default", "d", targetPackages = setOf("a"), mode = AppScope.ONLY_LISTED)
        val full = Settings(masterEnabled = true, fullScreenActive = true, profiles = listOf(profile))
        assertEquals(listOf(BlockZone.FULL_SCREEN_ID), full.activeZones("other", Orientation.PORTRAIT).map { it.id })
        val off = full.turnedOff()
        assertFalse(off.masterEnabled || off.fullScreenActive)
        assertTrue(off.copy(masterEnabled = true).activeZones("other", Orientation.PORTRAIT).isEmpty())
    }
}
