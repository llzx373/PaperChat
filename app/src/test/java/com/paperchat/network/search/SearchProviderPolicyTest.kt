package com.paperchat.network.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchProviderPolicyTest {

    @Test
    fun deepSeekRequiresSwitchAndKey() {
        assertTrue(
            SearchProviderPolicy.isAvailable(
                kind = SearchKind.DEEPSEEK,
                deepSeekEnabled = true,
                bochaEnabled = false,
                bochaKeyConfigured = false,
            ),
        )
        assertFalse(
            SearchProviderPolicy.isAvailable(
                kind = SearchKind.DEEPSEEK,
                deepSeekEnabled = false,
                bochaEnabled = true,
                bochaKeyConfigured = true,
            ),
        )
        assertFalse(
            SearchProviderPolicy.isAvailable(
                kind = SearchKind.DEEPSEEK,
                deepSeekEnabled = true,
                bochaEnabled = true,
                bochaKeyConfigured = true,
                deepSeekKeyConfigured = false,
            ),
        )
    }

    @Test
    fun bochaRequiresBothSwitchAndKey() {
        assertFalse(
            SearchProviderPolicy.isAvailable(
                kind = SearchKind.BOCHA,
                deepSeekEnabled = false,
                bochaEnabled = true,
                bochaKeyConfigured = false,
            ),
        )
        assertTrue(
            SearchProviderPolicy.isAvailable(
                kind = SearchKind.BOCHA,
                deepSeekEnabled = false,
                bochaEnabled = true,
                bochaKeyConfigured = true,
            ),
        )
    }

    @Test
    fun resolveFallsBackToFirstAvailable() {
        assertEquals(
            SearchKind.DEEPSEEK,
            SearchProviderPolicy.resolve(
                selected = SearchKind.BOCHA,
                deepSeekEnabled = true,
                bochaEnabled = false,
                bochaKeyConfigured = true,
            ),
        )
        assertEquals(
            SearchKind.BOCHA,
            SearchProviderPolicy.resolve(
                selected = SearchKind.DEEPSEEK,
                deepSeekEnabled = false,
                bochaEnabled = true,
                bochaKeyConfigured = true,
            ),
        )
    }

    @Test
    fun resolveFallsBackWhenDeepSeekKeyIsMissing() {
        assertEquals(
            SearchKind.BOCHA,
            SearchProviderPolicy.resolve(
                selected = SearchKind.DEEPSEEK,
                deepSeekEnabled = true,
                bochaEnabled = true,
                bochaKeyConfigured = true,
                deepSeekKeyConfigured = false,
            ),
        )
    }

    @Test
    fun resolveReturnsNullWhenNothingIsAvailable() {
        assertNull(
            SearchProviderPolicy.resolve(
                selected = SearchKind.DEEPSEEK,
                deepSeekEnabled = false,
                bochaEnabled = false,
                bochaKeyConfigured = true,
            ),
        )
    }
}
