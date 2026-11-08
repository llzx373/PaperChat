package com.paperchat.network

import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException

object NetworkErrors {
    fun readable(error: Throwable): String = when (error) {
        is UnknownHostException ->
            "无法解析主机地址，请检查 IP / 域名是否正确"

        is ConnectException ->
            "连接被拒绝，请确认服务已启动、端口正确，并检查防火墙"

        is NoRouteToHostException ->
            "网络不可达，请检查设备与电脑是否在同一网络"

        is SocketTimeoutException ->
            "连接超时，请检查地址、网络与防火墙"

        is SSLHandshakeException ->
            "证书校验失败，可尝试开启「跳过 HTTPS 校验」（仅限可信网络）"

        is SSLException ->
            "TLS 连接失败，请检查端点与证书配置"

        else -> error.message ?: "网络连接失败"
    }
}
