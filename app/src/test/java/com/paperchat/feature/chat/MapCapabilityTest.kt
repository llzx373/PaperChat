package com.paperchat.feature.chat

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MapCapabilityTest {

    @Test
    fun arm64OnlySupportsInteractiveMap() {
        assertThat(supportsInteractiveMap(listOf("arm64-v8a"))).isTrue()
    }

    @Test
    fun armeabiV7aSupportsInteractiveMap() {
        assertThat(supportsInteractiveMap(listOf("armeabi-v7a"))).isTrue()
    }

    @Test
    fun armVariantsAreTolerated() {
        assertThat(supportsInteractiveMap(listOf("arm64"))).isTrue()
        assertThat(supportsInteractiveMap(listOf("aarch64"))).isTrue()
        assertThat(supportsInteractiveMap(listOf("armeabi"))).isTrue()
    }

    @Test
    fun arm64PlusX86_64StillSupportsInteractiveMap() {
        assertThat(supportsInteractiveMap(listOf("arm64-v8a", "x86_64"))).isTrue()
        assertThat(supportsInteractiveMap(listOf("x86_64", "armeabi-v7a", "arm64-v8a"))).isTrue()
    }

    @Test
    fun x86_64OnlyDoesNotSupportInteractiveMap() {
        assertThat(supportsInteractiveMap(listOf("x86_64"))).isFalse()
    }

    @Test
    fun emptyAbiListDoesNotSupportInteractiveMap() {
        assertThat(supportsInteractiveMap(emptyList())).isFalse()
    }

    @Test
    fun blankAbiEntriesDoNotSupportInteractiveMap() {
        assertThat(supportsInteractiveMap(listOf("", " ", "x86"))).isFalse()
    }

    @Test
    fun disabledMapIsUnavailableEvenOnArm() {
        assertThat(mapAvailable(enabled = false, abis = listOf("arm64-v8a"))).isFalse()
    }

    @Test
    fun enabledMapStillRequiresArmAbi() {
        assertThat(mapAvailable(enabled = true, abis = listOf("x86_64"))).isFalse()
    }

    @Test
    fun enabledMapOnArmIsAvailable() {
        assertThat(mapAvailable(enabled = true, abis = listOf("arm64-v8a"))).isTrue()
    }
}
