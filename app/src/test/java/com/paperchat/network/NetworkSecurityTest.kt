package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

class NetworkSecurityTest {

    @Test
    fun rejectsCleartextWhenNotAllowed() {
        val error = NetworkSecurity.validateEndpoint(
            baseUrl = "http://10.0.2.2:11434/v1",
            allowCleartext = false,
        )
        assertThat(error).contains("HTTP")
    }

    @Test
    fun allowsCleartextWhenEnabled() {
        val error = NetworkSecurity.validateEndpoint(
            baseUrl = "http://10.0.2.2:11434/v1",
            allowCleartext = true,
        )
        assertThat(error).isNull()
    }

    @Test
    fun allowsHttpsWithoutCleartext() {
        val error = NetworkSecurity.validateEndpoint(
            baseUrl = "https://api.example.com/v1",
            allowCleartext = false,
        )
        assertThat(error).isNull()
    }

    @Test
    fun rejectsMalformedEndpoint() {
        assertThat(NetworkSecurity.validateEndpoint("api.example.com", false)).isNotNull()
        assertThat(NetworkSecurity.validateEndpoint("", true)).isNotNull()
    }

    @Test
    fun marksCleartextAndInsecureTlsAsInsecure() {
        assertThat(
            NetworkSecurity.isInsecureConnection("http://host:11434/v1", true, false),
        ).isTrue()
        assertThat(
            NetworkSecurity.isInsecureConnection("https://host/v1", false, true),
        ).isTrue()
        assertThat(
            NetworkSecurity.isInsecureConnection("https://host/v1", false, false),
        ).isFalse()
        assertThat(
            NetworkSecurity.isInsecureConnection("http://host/v1", false, false),
        ).isFalse()
    }

    @Test
    fun requireHttpsRejectsCleartextBeforeConnecting() {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse.Builder().body("ok").build())
            val client = NetworkSecurity.requireHttps(OkHttpClient())
            val request = Request.Builder().url(server.url("/")).build()

            val failure = runCatching {
                client.newCall(request).execute().use { it.body.string() }
            }.exceptionOrNull()

            assertThat(failure).isInstanceOf(IOException::class.java)
            assertThat(server.takeRequest(1, TimeUnit.SECONDS)).isNull()
        } finally {
            server.close()
        }
    }

    @Test
    fun explainsNetworkFailures() {
        assertThat(NetworkErrors.readable(UnknownHostException("host")))
            .contains("主机")
        assertThat(NetworkErrors.readable(ConnectException("refused")))
            .contains("拒绝")
        assertThat(NetworkErrors.readable(SocketTimeoutException("timeout")))
            .contains("超时")
        assertThat(NetworkErrors.readable(SSLHandshakeException("cert")))
            .contains("证书")
    }
}
