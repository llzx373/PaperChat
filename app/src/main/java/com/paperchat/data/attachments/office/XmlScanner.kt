package com.paperchat.data.attachments.office

import java.io.BufferedReader
import java.io.Reader

/**
 * 极小的 XML 扫描器（事件回调，不建 DOM）。
 *
 * 之所以不用 `XmlPullParser` / SAX：Android 的 `XmlPullParser` 在 JVM 单测里不可用，
 * 而 SAX 的 `disallow-doctype-decl` 在 Android 的 Expat 实现上并非稳定支持。这里自己
 * 扫描标签，**从不处理 DTD、从不解析自定义实体、从不访问外部资源**，因此不存在 XXE
 * 与实体膨胀；`XmlScannerTest` / `OfficeZipSecurityTest` 覆盖这两点。
 */
internal interface XmlHandler {
    fun startElement(name: String, attributes: Map<String, String>) {}
    fun endElement(name: String) {}
    fun text(content: String) {}
}

internal fun String.xmlLocalName(): String = substringAfterLast(':')

internal fun Map<String, String>.xmlAttribute(name: String): String? =
    this[name] ?: entries.firstOrNull { it.key.substringAfterLast(':') == name }?.value

internal class XmlScanner(source: Reader) {
    private val reader: BufferedReader =
        if (source is BufferedReader) source else BufferedReader(source, BUFFER_SIZE)

    private var pushed: Int = -1

    fun scan(handler: XmlHandler) {
        val text = StringBuilder()
        while (true) {
            val char = read()
            if (char < 0) break
            if (char == '<'.code) {
                if (text.isNotEmpty()) {
                    handler.text(unescape(text.toString()))
                    text.setLength(0)
                }
                readMarkup(handler)
            } else {
                text.append(char.toChar())
            }
        }
        if (text.isNotEmpty()) handler.text(unescape(text.toString()))
    }

    private fun readMarkup(handler: XmlHandler) {
        when (val first = read()) {
            -1 -> return
            '!'.code -> readDeclaration(handler)
            '?'.code -> skipUntil("?>")
            '/'.code -> {
                val name = readName(read())
                skipUntil(">")
                if (name.isNotEmpty()) handler.endElement(name)
            }
            else -> readElement(first, handler)
        }
    }

    private fun readElement(first: Int, handler: XmlHandler) {
        val name = readName(first)
        if (name.isEmpty()) {
            skipUntil(">")
            return
        }

        val attributes = LinkedHashMap<String, String>()
        var selfClosing = false
        while (true) {
            var char = read()
            while (char >= 0 && char.toChar().isWhitespace()) char = read()
            if (char < 0) break
            if (char == '>'.code) break
            if (char == '/'.code) {
                selfClosing = true
                continue
            }

            val attribute = readName(char)
            if (attribute.isEmpty()) continue

            var next = read()
            while (next >= 0 && next.toChar().isWhitespace()) next = read()
            if (next == '='.code) {
                var quote = read()
                while (quote >= 0 && quote.toChar().isWhitespace()) quote = read()
                if (quote == '"'.code || quote == '\''.code) {
                    attributes[attribute] = unescape(readUntil(quote.toChar()))
                } else {
                    val value = readUntilAny(ATTRIBUTE_END)
                    attributes[attribute] = unescape(value)
                    if (quote >= 0) push(quote)
                }
            } else {
                attributes[attribute] = ""
                if (next >= 0) push(next)
            }
        }

        handler.startElement(name, attributes)
        if (selfClosing) handler.endElement(name)
    }

    /** `<!-- -->`、`<![CDATA[ ]]>`、`<!DOCTYPE ...>` 与其它声明。 */
    private fun readDeclaration(handler: XmlHandler) {
        val first = read()
        if (first == '-'.code) {
            if (read() == '-'.code) skipUntil("-->") else skipUntil(">")
            return
        }
        if (first == '['.code) {
            val marker = buildString {
                repeat(CDATA_PREFIX.length) {
                    val char = read()
                    if (char >= 0) append(char.toChar())
                }
            }
            if (marker == CDATA_PREFIX) {
                val cdata = readRawUntil("]]>")
                if (cdata.isNotEmpty()) handler.text(cdata)
            } else {
                skipUntil(">")
            }
            return
        }
        skipDeclarationBody()
    }

    /**
     * 跳过 DOCTYPE 等声明。内部子集用 `[` / `]` 配对跳过；这里**不解析**任何实体定义，
     * 因此 `<!ENTITY xxe SYSTEM "file:///...">` 永远不会被求值。
     */
    private fun skipDeclarationBody() {
        var depth = 0
        while (true) {
            val char = read()
            if (char < 0) return
            when (char.toChar()) {
                '[' -> depth++
                ']' -> if (depth > 0) depth--
                '>' -> if (depth == 0) return
            }
        }
    }

    private fun readName(first: Int): String {
        if (first < 0) return ""
        val char = first.toChar()
        if (char.isWhitespace() || char == '>' || char == '/' || char == '=') return ""
        val builder = StringBuilder()
        builder.append(char)
        while (true) {
            val next = read()
            if (next < 0) break
            val value = next.toChar()
            if (value.isWhitespace() || value == '>' || value == '/' || value == '=') {
                push(next)
                break
            }
            builder.append(value)
        }
        return builder.toString()
    }

    private fun readUntil(terminator: Char): String {
        val builder = StringBuilder()
        while (true) {
            val char = read()
            if (char < 0) break
            if (char.toChar() == terminator) break
            builder.append(char.toChar())
        }
        return builder.toString()
    }

    private fun readUntilAny(delimiters: Set<Char>): String {
        val builder = StringBuilder()
        while (true) {
            val char = read()
            if (char < 0) break
            val value = char.toChar()
            if (value in delimiters) {
                push(char)
                break
            }
            builder.append(value)
        }
        return builder.toString()
    }

    private fun skipUntil(token: String) {
        var matched = 0
        while (true) {
            val char = read()
            if (char < 0) return
            val value = char.toChar()
            if (value == token[matched]) {
                matched++
                if (matched == token.length) return
            } else {
                matched = if (value == token[0]) 1 else 0
            }
        }
    }

    private fun readRawUntil(token: String): String {
        val builder = StringBuilder()
        var matched = 0
        while (true) {
            val char = read()
            if (char < 0) return builder.toString()
            val value = char.toChar()
            if (value == token[matched]) {
                matched++
                if (matched == token.length) {
                    builder.setLength(builder.length - (token.length - 1))
                    return builder.toString()
                }
            } else {
                matched = if (value == token[0]) 1 else 0
            }
            builder.append(value)
        }
    }

    private fun read(): Int =
        if (pushed >= 0) {
            val value = pushed
            pushed = -1
            value
        } else {
            reader.read()
        }

    private fun push(value: Int) {
        pushed = value
    }

    private fun unescape(raw: String): String {
        if (raw.indexOf('&') < 0) return raw
        val builder = StringBuilder(raw.length)
        var index = 0
        while (index < raw.length) {
            val char = raw[index]
            if (char == '&') {
                val end = raw.indexOf(';', index + 1)
                if (end > index + 1 && end - index <= MAX_ENTITY_LENGTH) {
                    val decoded = decodeEntity(raw.substring(index + 1, end))
                    if (decoded != null) {
                        builder.append(decoded)
                        index = end + 1
                        continue
                    }
                }
            }
            builder.append(char)
            index++
        }
        return builder.toString()
    }

    private fun decodeEntity(entity: String): String? = when (entity) {
        "lt" -> "<"
        "gt" -> ">"
        "amp" -> "&"
        "quot" -> "\""
        "apos" -> "'"
        else -> when {
            entity.startsWith("#x") || entity.startsWith("#X") ->
                entity.substring(2).toIntOrNull(16)?.let(::codePoint)
            entity.startsWith("#") -> entity.substring(1).toIntOrNull()?.let(::codePoint)
            else -> null
        }
    }

    private fun codePoint(code: Int): String? =
        if (code in 1..0x10FFFF) String(Character.toChars(code)) else null

    private companion object {
        const val BUFFER_SIZE = 16 * 1024
        const val MAX_ENTITY_LENGTH = 12
        const val CDATA_PREFIX = "CDATA["
        val ATTRIBUTE_END = setOf(' ', '\t', '\r', '\n', '>', '/')
    }
}
