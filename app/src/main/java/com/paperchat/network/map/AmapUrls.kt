package com.paperchat.network.map

/**
 * 高德请求 URL 的 Key 脱敏工具。
 *
 * 高德 Web 接口把 Key 放在 query 的 `key` 参数里（见 [AmapWebClient.staticMapUrl] 与各接口的请求构造），
 * 一旦完整 URL 落到日志或错误上报里，Key 就直接泄露。**日志与错误上报必须经过 [redact]**，
 * 不得直接打印、拼接或上报原始 URL。
 *
 * 规则：
 * - 只改写 `?` 之后、`#` 之前的 query；scheme、host、path 与 fragment 原样保留；
 * - 参数名按完整名字做大小写不敏感匹配，只有 `key` 会被替换，`keyword`、`keys`、`key2` 等不受影响；
 * - 命中后值一律换成 [PLACEHOLDER]，空值（`key=`）与无值形式（`&key&`）同样处理；
 * - 其它参数的名字、值、顺序与百分号编码保持不变，多次出现的 `key` 全部替换；
 * - 不含 `?`（没有 query）、query 中没有 `key` 参数时原样返回；空串返回空串。
 */
internal object AmapUrls {

    /** 替换 Key 值使用的固定占位符，不保留原始 Key 的任何字符。 */
    const val PLACEHOLDER = "***"

    private const val KEY_PARAMETER = "key"
    private const val PARAMETER_SEPARATOR = "&"
    private const val VALUE_SEPARATOR = '='
    private const val QUERY_START = '?'
    private const val FRAGMENT_START = '#'

    /**
     * 返回把 query 中 `key` 参数值替换为 [PLACEHOLDER] 后的 URL；输入为空时返回空串。
     * 结果可以直接写日志或错误上报，不包含原始 Key 的任何片段。
     */
    fun redact(url: String): String {
        if (url.isEmpty()) return url

        val fragmentStart = url.indexOf(FRAGMENT_START)
        val withoutFragment = if (fragmentStart >= 0) url.substring(0, fragmentStart) else url
        val fragment = if (fragmentStart >= 0) url.substring(fragmentStart) else ""

        val queryStart = withoutFragment.indexOf(QUERY_START)
        if (queryStart < 0) return url
        val query = withoutFragment.substring(queryStart + 1)
        if (query.isEmpty()) return url

        val redactedQuery = query
            .split(PARAMETER_SEPARATOR)
            .joinToString(PARAMETER_SEPARATOR) { redactParameter(it) }
        return withoutFragment.substring(0, queryStart + 1) + redactedQuery + fragment
    }

    private fun redactParameter(parameter: String): String {
        val valueStart = parameter.indexOf(VALUE_SEPARATOR)
        val name = if (valueStart >= 0) parameter.substring(0, valueStart) else parameter
        if (!name.equals(KEY_PARAMETER, ignoreCase = true)) return parameter
        // 保留参数名原样（含大小写），只替换值，其余部分不做任何规范化。
        return "$name$VALUE_SEPARATOR$PLACEHOLDER"
    }
}
