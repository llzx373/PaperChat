package com.paperchat.network

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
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
