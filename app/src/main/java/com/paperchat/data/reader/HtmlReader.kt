package com.paperchat.data.reader

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * R-07：本地 HTML → 纯文本的提取结果。
 *
 * [title] 可能为 null（页面没有 `<title>` 且调用方没有给出回退标题）；
 * [text] 已经折叠空白、限制连续空行并截断到 [HtmlReader.MAX_TEXT_LENGTH]；
 * [truncated] 为 true 时页面底部显示「内容过长，已截断」。
 */
data class ReaderDocument(
    val title: String?,
    val text: String,
    val truncated: Boolean,
    val charCount: Int,
)

/**
 * R-07：纯 JVM 的 HTML 文本提取器，不依赖 Android，也不执行任何脚本。
 *
 * 只做「按标签边界扫描 + 维护忽略深度」这一件事：不构建 DOM，不用正则解析嵌套结构，
 * 因此对任意脏 HTML 都不会爆栈；[read] 负责字符集判定与解码，[extract] 负责正文。
 */
object HtmlReader {
    /** 正文上限：超出截断并标记。 */
    const val MAX_TEXT_LENGTH = 100_000

    /** 标题上限：页面 `<title>` 可能很长，截断后再写入缓存与顶栏。 */
    const val MAX_TITLE_LENGTH = 200

    /** 连续换行上限：最多两个连续空行（即 3 个 `\n`）。 */
    const val MAX_CONSECUTIVE_NEWLINES = 3

    private const val META_SCAN_BYTES = 8 * 1024
    private const val FALLBACK_CHARSET = "GB18030"

    /** 忽略整棵子树的标签：里面的文本不是正文，脚本也不执行。 */
    private val ignoredTags = setOf(
        "script", "style", "noscript", "svg", "iframe", "object", "embed", "form", "template",
    )

    /** 结束（或开始）时转成一个换行的块级标签。 */
    private val lineBreakTags = setOf(
        "br", "p", "div", "li", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "td", "th",
        "section", "article", "header", "footer", "main", "nav", "aside", "blockquote",
        "ul", "ol", "dl", "dt", "dd", "table", "thead", "tbody", "pre", "figure", "figcaption",
    )

    private val namedEntities = mapOf(
        "nbsp" to "\u00A0",
        "ensp" to "\u2002",
        "emsp" to "\u2003",
        "thinsp" to "\u2009",
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
        "sect" to "§",
        "middot" to "·",
        "bull" to "•",
        "hellip" to "…",
        "mdash" to "—",
        "ndash" to "–",
        "lsquo" to "‘",
        "rsquo" to "’",
        "ldquo" to "“",
        "rdquo" to "”",
        "laquo" to "«",
        "raquo" to "»",
        "copy" to "©",
        "reg" to "®",
        "trade" to "™",
        "deg" to "°",
        "times" to "×",
        "divide" to "÷",
        "plusmn" to "±",
        "euro" to "€",
        "pound" to "£",
        "yen" to "¥",
        "shy" to "",
        "zwnj" to "",
        "zwj" to "",
    )

    private val metaCharsetRegex = Regex(
        """<meta[^>]*charset\s*=\s*["']?\s*([A-Za-z0-9_\-:.]+)""",
        RegexOption.IGNORE_CASE,
    )

    /** 字节 + Content-Type charset → 正文；解码全部失败或没有正文时返回 null。 */
    fun read(
        bytes: ByteArray,
        contentTypeCharset: String? = null,
        fallbackTitle: String? = null,
    ): ReaderDocument? = extract(decode(bytes, contentTypeCharset), fallbackTitle)

    /**
     * 字符集优先级：HTTP `charset` → `<meta charset>` / `http-equiv` → UTF-8。
     *
     * 解码是严格的：声明与实际不符时（中文站点常见）按 [FALLBACK_CHARSET] 重试一次，
     * 仍失败再退到 UTF-8 的替换解码，保证不抛异常、不白屏。
     */
    fun decode(bytes: ByteArray, contentTypeCharset: String? = null): String {
        if (bytes.isEmpty()) return ""
        val declared = resolveCharset(bytes, contentTypeCharset)
        val decoded = decodeStrict(bytes, declared)
            ?: decodeStrict(bytes, fallbackCharset())
            ?: String(bytes, Charsets.UTF_8)
        return decoded.removePrefix("\uFEFF")
    }

    /** 解析实际使用的字符集（可单独测试）。 */
    fun resolveCharset(bytes: ByteArray, contentTypeCharset: String? = null): Charset {
        supportedOrNull(contentTypeCharset)?.let { return it }
        metaCharset(bytes)?.let { supportedOrNull(it) }?.let { return it }
        return Charsets.UTF_8
    }

    /**
     * 提取正文。没有可读文本（空页面、只有脚本 / 导航的页面）时返回 null，调用方按抓取失败处理。
     */
    fun extract(html: String, fallbackTitle: String? = null): ReaderDocument? {
        if (html.isEmpty()) return null

        val sink = TextSink()
        var title: String? = null
        // 忽略深度：> 0 时整段文本丢掉，只数同名标签的进出，不解析嵌套结构。
        var ignoreDepth = 0
        var index = 0
        val length = html.length

        while (index < length) {
            val tagStart = html.indexOf('<', index)
            if (tagStart < 0) {
                if (ignoreDepth == 0) sink.append(decodeEntities(html.substring(index)))
                break
            }
            if (tagStart > index && ignoreDepth == 0) {
                sink.append(decodeEntities(html.substring(index, tagStart)))
            }
            index = tagStart

            // 忽略区里只有结束标签有意义：脚本里的 `a < b` 不能被当成标签解析。
            if (ignoreDepth > 0 && !html.startsWith("</", index)) {
                val next = html.indexOf("</", index + 1)
                index = if (next < 0) length else next
                continue
            }

            // 注释
            if (html.startsWith("<!--", index)) {
                val end = html.indexOf("-->", index + 4)
                index = if (end < 0) length else end + 3
                continue
            }
            // doctype / CDATA / 处理指令：跳到本段结束，不产出文本
            if (html.startsWith("<!", index) || html.startsWith("<?", index)) {
                val end = html.indexOf('>', index)
                index = if (end < 0) length else end + 1
                continue
            }

            // `<` 后面不是字母、`/`、`!`、`?` 时按普通文本处理（例如「1 < 2」），不当标签解析。
            val nextChar = html.getOrNull(index + 1)
            if (nextChar == null || !(nextChar.isLetter() || nextChar == '/' || nextChar == '?')) {
                if (ignoreDepth == 0) sink.append("<")
                index++
                continue
            }

            val tagEnd = findTagEnd(html, index)
            if (tagEnd < 0) break
            val rawTag = html.substring(index + 1, tagEnd)
            index = tagEnd + 1

            val closing = rawTag.startsWith("/")
            val name = tagName(rawTag, closing)
            if (name.isEmpty()) continue
            val selfClosing = rawTag.trimEnd().endsWith("/")

            if (ignoreDepth > 0) {
                // 忽略区里只认结束标签：脚本中的 `a < b` 不能被当成标签，
                // 否则 `findTagEnd` 会把 `</script>` 一起吞掉，忽略深度再也回不来。
                if (name in ignoredTags && closing) {
                    ignoreDepth = (ignoreDepth - 1).coerceAtLeast(0)
                }
                continue
            }

            if (name in ignoredTags) {
                if (!closing && !selfClosing) ignoreDepth++
                continue
            }

            when {
                name == "title" && !closing -> {
                    // `<title>` 里的文本同时作为页面标题；跳过整段，避免混进正文。
                    val end = indexOfIgnoreCase(html, "</title", index)
                    if (end < 0) {
                        index = length
                    } else {
                        title = decodeEntities(html.substring(index, end))
                            .trim()
                            .take(MAX_TITLE_LENGTH)
                            .ifBlank { null }
                        val gt = html.indexOf('>', end)
                        index = if (gt < 0) length else gt + 1
                    }
                }

                // `<br>` 自身换行；其余块级标签按「结束标签」换行（`<p>` 开头不额外空行）。
                name == "br" -> sink.breakLine()

                // `<li>` 只在开头加前缀，换行交给 `</li>`，避免每个条目之间多出空行。
                name == "li" && !closing -> sink.append("· ")

                name in lineBreakTags && closing -> sink.breakLine()

                else -> Unit
            }
        }

        val text = sink.build()
        if (text.isBlank()) return null

        val truncated = text.length > MAX_TEXT_LENGTH
        val body = if (truncated) text.take(MAX_TEXT_LENGTH) else text
        val resolvedTitle = title
            ?: fallbackTitle?.trim()?.take(MAX_TITLE_LENGTH)?.ifBlank { null }

        return ReaderDocument(
            title = resolvedTitle,
            text = body,
            truncated = truncated,
            charCount = body.length,
        )
    }

    /** 解码常见 HTML 实体与数字实体；未知实体原样保留。 */
    fun decodeEntities(raw: String): String {
        if ('&' !in raw) return raw
        val out = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char != '&') {
                out.append(char)
                index++
                continue
            }
            val semicolon = raw.indexOf(';', index + 1)
            // 实体名最长 10 个字符；找不到分号就当作普通 "&"。
            if (semicolon < 0 || semicolon - index > 10) {
                out.append(char)
                index++
                continue
            }
            val body = raw.substring(index + 1, semicolon)
            val decoded = decodeEntity(body)
            if (decoded == null) {
                out.append(char)
                index++
            } else {
                out.append(decoded)
                index = semicolon + 1
            }
        }
        return out.toString()
    }

    private fun decodeEntity(body: String): String? {
        if (body.isEmpty()) return null
        if (body[0] == '#') {
            if (body.length < 2) return null
            val isHex = body[1] == 'x' || body[1] == 'X'
            val digits = if (isHex) body.substring(2) else body.substring(1)
            if (digits.isEmpty()) return null
            val code = digits.toIntOrNull(if (isHex) 16 else 10) ?: return null
            if (code !in 0x1..0x10FFFF) return null
            if (code in 0xD800..0xDFFF) return null
            return String(Character.toChars(code))
        }
        return namedEntities[body.lowercase()]
    }

    private fun decodeStrict(bytes: ByteArray, charset: Charset): String? = runCatching {
        charset.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()

    private fun supportedOrNull(name: String?): Charset? {
        val trimmed = name?.trim()?.trim('"', '\'', ' ')?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { Charset.forName(trimmed) }.getOrNull()
    }

    private fun fallbackCharset(): Charset =
        runCatching { Charset.forName(FALLBACK_CHARSET) }.getOrDefault(Charsets.UTF_8)

    /** 只看头部若干字节：meta 声明一定在 head 里，不必扫完整页。 */
    private fun metaCharset(bytes: ByteArray): String? {
        if (bytes.isEmpty()) return null
        val size = minOf(bytes.size, META_SCAN_BYTES)
        val head = String(bytes, 0, size, Charsets.ISO_8859_1)
        return metaCharsetRegex.find(head)?.groupValues?.getOrNull(1)
    }

    /** 找到标签的 `>`，跳过引号里的内容（属性值里可能有 `>`）。 */
    private fun findTagEnd(html: String, start: Int): Int {
        var index = start + 1
        var quote: Char? = null
        while (index < html.length) {
            val char = html[index]
            when {
                quote != null -> if (char == quote) quote = null
                char == '"' || char == '\'' -> quote = char
                char == '>' -> return index
            }
            index++
        }
        return -1
    }

    private fun tagName(rawTag: String, closing: Boolean): String {
        var index = if (closing) 1 else 0
        val out = StringBuilder(8)
        while (index < rawTag.length) {
            val char = rawTag[index]
            if (char.isLetterOrDigit() || char == '-' || char == '_' || char == ':') {
                out.append(char.lowercaseChar())
                index++
            } else {
                break
            }
        }
        return out.toString()
    }

    private fun indexOfIgnoreCase(html: String, needle: String, start: Int): Int {
        var index = start
        val last = html.length - needle.length
        while (index <= last) {
            if (html.regionMatches(index, needle, 0, needle.length, ignoreCase = true)) return index
            index++
        }
        return -1
    }

    /**
     * 正文装配：空白折叠成一个空格、块级标签之间最多 [MAX_CONSECUTIVE_NEWLINES] 个换行。
     *
     * 换行先挂起，等下一个非空白字符出现时才真正写入，因此正文不会以空行开头或结尾。
     */
    private class TextSink {
        private val out = StringBuilder()
        private var pendingSpace = false
        private var pendingNewlines = 0

        fun append(text: String) {
            for (char in text) {
                if (char.isWhitespace() || char == '\u00A0' || char == '\u2007' || char == '\u202F') {
                    if (out.isNotEmpty()) pendingSpace = true
                } else {
                    flush()
                    out.append(char)
                }
            }
        }

        fun breakLine() {
            pendingSpace = false
            if (out.isEmpty()) return
            if (pendingNewlines < MAX_CONSECUTIVE_NEWLINES) pendingNewlines++
        }

        fun build(): String = out.toString().trim()

        private fun flush() {
            if (out.isEmpty()) {
                pendingNewlines = 0
                pendingSpace = false
                return
            }
            if (pendingNewlines > 0) {
                repeat(minOf(pendingNewlines, MAX_CONSECUTIVE_NEWLINES)) { out.append('\n') }
                pendingNewlines = 0
                pendingSpace = false
            } else if (pendingSpace) {
                out.append(' ')
                pendingSpace = false
            }
        }
    }
}
