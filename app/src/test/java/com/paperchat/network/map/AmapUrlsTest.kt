package com.paperchat.network.map

import com.google.common.truth.Truth.assertThat
import okhttp3.OkHttpClient
import org.junit.Test

class AmapUrlsTest {

    @Test
    fun redactsKeyAndKeepsOtherParametersInOrder() {
        val url = "https://restapi.amap.com/v3/place/text?keywords=%E5%92%96%E5%95%A1" +
            "&offset=10&key=abcdef123456&city=%E6%9D%AD%E5%B7%9E"

        val redacted = AmapUrls.redact(url)

        assertThat(redacted).isEqualTo(
            "https://restapi.amap.com/v3/place/text?keywords=%E5%92%96%E5%95%A1" +
                "&offset=10&key=***&city=%E6%9D%AD%E5%B7%9E",
        )
        assertThat(redacted).doesNotContain("abcdef123456")
    }

    @Test
    fun redactsEmptyKeyValue() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/geocode/geo?key="))
            .isEqualTo("https://restapi.amap.com/v3/geocode/geo?key=***")
    }

    @Test
    fun redactsKeyWithoutValueFollowedByAmpersand() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?a=1&key&b=2"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?a=1&key=***&b=2")
    }

    @Test
    fun redactsKeyInMiddleAndAtEnd() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?key=first&page=1"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?key=***&page=1")
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?page=1&key=last"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?page=1&key=***")
    }

    @Test
    fun redactsEveryOccurrence() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?key=a&page=1&key=b"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?key=***&page=1&key=***")
    }

    @Test
    fun redactsKeyNameCaseInsensitively() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?Key=abc"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?Key=***")
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?KEY=abc&page=1"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?KEY=***&page=1")
    }

    @Test
    fun leavesQueryWithoutKeyUntouched() {
        val url = "https://restapi.amap.com/v3/place/text?keywords=%E5%92%96%E5%95%A1&offset=10"

        assertThat(AmapUrls.redact(url)).isEqualTo(url)
    }

    @Test
    fun returnsInputWithoutQueryUnchanged() {
        val url = "https://restapi.amap.com/v3/staticmap"

        assertThat(AmapUrls.redact(url)).isEqualTo(url)
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/key/info")).isEqualTo(
            "https://restapi.amap.com/v3/key/info",
        )
    }

    @Test
    fun returnsEmptyStringForEmptyInput() {
        assertThat(AmapUrls.redact("")).isEqualTo("")
    }

    @Test
    fun redactsRelativePathWithoutScheme() {
        assertThat(AmapUrls.redact("/v3/place/text?keywords=%E5%92%96%E5%95%A1&key=abc"))
            .isEqualTo("/v3/place/text?keywords=%E5%92%96%E5%95%A1&key=***")
    }

    @Test
    fun redactsPercentEncodedValue() {
        val redacted = AmapUrls.redact("https://restapi.amap.com/v3/geocode/geo?key=ab%2Bcd%3D&address=x")

        assertThat(redacted).isEqualTo("https://restapi.amap.com/v3/geocode/geo?key=***&address=x")
        assertThat(redacted).doesNotContain("ab%2Bcd%3D")
    }

    @Test
    fun doesNotTouchParametersWhoseNameContainsKey() {
        val url = "https://restapi.amap.com/v3/place/text?keyword=key%3Dabc&keys=abc" +
            "&key2=bcd&monkey=efg&key=secret"

        assertThat(AmapUrls.redact(url)).isEqualTo(
            "https://restapi.amap.com/v3/place/text?keyword=key%3Dabc&keys=abc" +
                "&key2=bcd&monkey=efg&key=***",
        )
    }

    @Test
    fun keepsFragmentAfterRedaction() {
        assertThat(AmapUrls.redact("https://restapi.amap.com/v3/place/text?key=abc#section"))
            .isEqualTo("https://restapi.amap.com/v3/place/text?key=***#section")
    }

    @Test
    fun redactionIsIdempotent() {
        val once = AmapUrls.redact("https://restapi.amap.com/v3/place/text?key=abc&page=1")

        assertThat(AmapUrls.redact(once)).isEqualTo(once)
    }

    @Test
    fun staticMapUrlCarriesNoRawKeyAfterRedaction() {
        val apiKey = "web-key-0123456789abcdef"
        val url = AmapWebClient(OkHttpClient()).staticMapUrl(
            apiKey = apiKey,
            latitude = 30.25,
            longitude = 120.14,
            markers = listOf(MapPlace(id = "A", name = "点", latitude = 30.25, longitude = 120.14)),
        )

        val redacted = AmapUrls.redact(url)

        assertThat(url).contains("key=$apiKey")
        assertThat(redacted).doesNotContain(apiKey)
        assertThat(redacted).doesNotContain(apiKey.take(8))
        assertThat(redacted).contains("key=***")
        assertThat(redacted).contains("/v3/staticmap")
        assertThat(redacted).contains("markers=mid%2C0x8C6E4A%2C0%3A120.14%2C30.25")
    }
}
