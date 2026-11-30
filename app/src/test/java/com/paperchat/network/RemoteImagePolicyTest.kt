package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RemoteImagePolicyTest {
    @Test
    fun allowsPublicHttpsImage() {
        assertThat(RemoteImagePolicy.isAllowed("https://example.com/image.png")).isTrue()
        assertThat(RemoteImagePolicy.isAllowed("https://cdn.example.com/a/b.jpg?x=1")).isTrue()
    }

    @Test
    fun rejectsCleartextAndNonWebSchemes() {
        assertThat(RemoteImagePolicy.isAllowed("http://example.com/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("ftp://example.com/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("not a url")).isFalse()
    }

    @Test
    fun rejectsLoopbackAndPrivateHosts() {
        assertThat(RemoteImagePolicy.isAllowed("https://localhost/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://app.local/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://127.0.0.1/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://10.0.0.1/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://172.16.0.1/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://192.168.1.1/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://169.254.1.1/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://[::1]/image.png")).isFalse()
        assertThat(RemoteImagePolicy.isAllowed("https://[fc00::1]/image.png")).isFalse()
    }

    @Test
    fun rejectsUserInfo() {
        assertThat(RemoteImagePolicy.isAllowed("https://user:pass@example.com/image.png")).isFalse()
    }

    @Test
    fun allowsInlineDataImage() {
        assertThat(RemoteImagePolicy.isAllowed("data:image/png;base64,AAAA")).isTrue()
    }
}
