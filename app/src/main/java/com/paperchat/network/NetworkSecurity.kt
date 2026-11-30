package com.paperchat.network

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import java.io.IOException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

object NetworkSecurity {
    fun validateEndpoint(baseUrl: String, allowCleartext: Boolean): String? {
        val trimmed = baseUrl.trim()
        if (trimmed.isBlank()) return "请填写接入端点"
        val url = trimmed.toHttpUrlOrNull()
            ?: return "接入端点格式不正确，需要以 http:// 或 https:// 开头"
        if (url.scheme == "http" && !allowCleartext) {
            return "仅允许 HTTPS；该供应商未允许 HTTP 明文连接，请先在供应商设置中开启「允许 HTTP」"
        }
        return null
    }

    fun isInsecureConnection(
        baseUrl: String,
        allowCleartext: Boolean,
        allowInsecureTls: Boolean,
    ): Boolean {
        if (allowInsecureTls) return true
        val url = baseUrl.trim().toHttpUrlOrNull() ?: return false
        return allowCleartext && url.scheme == "http"
    }

    val sharedClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    /**
     * 未显式允许明文的链路加一道逐跳校验。
     *
     * 端点校验只能拦住初始 URL；重定向仍可能从 https 降到 http。网络拦截器会在
     * 每一个实际请求（含重定向）上再次拒绝明文，供应商显式开启“允许 HTTP”时不套用。
     */
    fun requireHttps(base: OkHttpClient): OkHttpClient = base.newBuilder()
        .addNetworkInterceptor { chain ->
            val url = chain.request().url
            if (!url.isHttps) {
                throw IOException("该连接未允许 HTTP 明文，请先在供应商设置中开启「允许 HTTP」")
            }
            chain.proceed(chain.request())
        }
        .build()

    fun insecureClient(): OkHttpClient {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        return OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .readTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }
}
