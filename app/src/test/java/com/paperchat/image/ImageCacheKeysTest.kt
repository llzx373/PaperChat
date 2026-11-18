package com.paperchat.image

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ImageCacheKeysTest {

    private val amapBase = "https://restapi.amap.com/v3/staticmap" +
        "?location=116.39,39.90&zoom=15&size=168*124&scale=2" +
        "&markers=mid,0x8C6E4A,0:116.39,39.90"

    @Test
    fun dropsAmapKeyParameter() {
        assertThat(stableHttpCacheKey("$amapBase&key=first")).isEqualTo(amapBase)
    }

    @Test
    fun keyRotationKeepsSameCacheKey() {
        val before = stableHttpCacheKey("$amapBase&key=old-key")
        val after = stableHttpCacheKey("$amapBase&key=new-key")

        assertThat(before).isNotNull()
        assertThat(after).isEqualTo(before)
    }

    @Test
    fun differentContentParametersKeepDifferentCacheKeys() {
        val zoom15 = stableHttpCacheKey("$amapBase&key=shared")
        val zoom16 = stableHttpCacheKey(
            "https://restapi.amap.com/v3/staticmap" +
                "?location=116.39,39.90&zoom=16&size=168*124&scale=2" +
                "&markers=mid,0x8C6E4A,0:116.39,39.90&key=shared",
        )

        assertThat(zoom15).isNotNull()
        assertThat(zoom16).isNotEqualTo(zoom15)
    }

    @Test
    fun urlWithoutKeyIsReturnedUnchanged() {
        val url = "https://example.com/cover.png?size=large"

        assertThat(stableHttpCacheKey(url)).isEqualTo(url)
    }

    @Test
    fun nonHttpInputReturnsNull() {
        assertThat(stableHttpCacheKey("file:///data/user/0/com.paperchat/files/a.png")).isNull()
        assertThat(stableHttpCacheKey("content://media/external/images/1")).isNull()
        assertThat(stableHttpCacheKey("data:image/png;base64,iVBORw0KGgo=")).isNull()
        assertThat(stableHttpCacheKey("")).isNull()
        assertThat(stableHttpCacheKey(null)).isNull()
    }
}
