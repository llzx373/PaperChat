package com.paperchat.ui.markdown

internal enum class MathDelimiter {
    DOLLAR,
    BRACKET,
    RAW,
}

internal data class ProtectedMath(
    val latex: String,
    val delimiter: MathDelimiter,
    val block: Boolean,
)

internal data class MathProtectedMarkdown(
    val markdown: String,
    val formulas: Map<String, ProtectedMath>,
)

private const val TOKEN_START = '\uE000'
private const val TOKEN_END = '\uE001'

internal val mathTokenPattern = Regex("$TOKEN_START(\\d+)$TOKEN_END")

internal fun protectMath(markdown: String): MathProtectedMarkdown {
    val output = StringBuilder(markdown.length)
    val formulas = mutableMapOf<String, ProtectedMath>()
    var cursor = 0
    var fence: Fence? = null

    fun copyUntil(end: Int) {
        output.append(markdown, cursor, end)
        cursor = end
    }

    fun protect(end: Int, latex: String, delimiter: MathDelimiter, forceBlock: Boolean = false) {
        val id = formulas.size.toString()
        val token = "$TOKEN_START$id$TOKEN_END"
        formulas[id] = ProtectedMath(
            latex = latex,
            delimiter = delimiter,
            block = forceBlock || markdown.substring(cursor, end).trim().let {
                it.startsWith("$$") || it.startsWith("\\[")
            },
        )
        output.append(token)
        cursor = end
    }

    while (cursor < markdown.length) {
        val lineStart = markdown.lineStart(cursor)
        if (cursor == lineStart) {
            val activeFence = fence
            if (activeFence != null) {
                val lineEnd = markdown.lineEnd(cursor)
                if (activeFence.closes(markdown.substring(cursor, lineEnd))) fence = null
                copyUntil(markdown.nextLine(cursor))
                continue
            }
            val newFence = Fence.open(markdown.substring(cursor, markdown.lineEnd(cursor)))
            if (newFence != null) {
                fence = newFence
                copyUntil(markdown.nextLine(cursor))
                continue
            }
            if (markdown.startsWith("    ", cursor) || markdown[cursor] == '\t') {
                copyUntil(markdown.nextLine(cursor))
                continue
            }
        }

        when {
            markdown[cursor] == '\\' && cursor + 1 < markdown.length -> {
                when (markdown[cursor + 1]) {
                    '[' -> {
                        val end = markdown.findMathEnd(cursor + 2, "\\]", multiline = true)
                        if (end >= 0 && markdown.substring(cursor + 2, end).isNotBlank()) {
                            protect(end + 2, markdown.substring(cursor + 2, end).trim(), MathDelimiter.BRACKET)
                        } else {
                            copyUntil(cursor + 2)
                        }
                    }
                    '(' -> {
                        val end = markdown.findMathEnd(cursor + 2, "\\)", multiline = false)
                        if (end >= 0 && markdown.substring(cursor + 2, end).isNotBlank()) {
                            protect(end + 2, markdown.substring(cursor + 2, end).trim(), MathDelimiter.BRACKET)
                        } else {
                            copyUntil(cursor + 2)
                        }
                    }
                    else -> copyUntil(cursor + 2)
                }
            }

            markdown[cursor] == '`' -> {
                val ticks = markdown.runLength(cursor, '`')
                val close = markdown.findRun(cursor + ticks, '`', ticks)
                copyUntil(if (close >= 0) close + ticks else cursor + ticks)
            }

            markdown.startsWith("](", cursor) -> {
                val close = markdown.findLinkDestinationEnd(cursor + 2)
                copyUntil(if (close >= 0) close else cursor + 2)
            }

            markdown.startsWith("http://", cursor) ||
                markdown.startsWith("https://", cursor) ||
                markdown.startsWith("www.", cursor) -> {
                var end = cursor
                while (end < markdown.length && !markdown[end].isWhitespace() && markdown[end] != '>') end++
                copyUntil(end)
            }

            markdown.startsWith("$$", cursor) -> {
                val end = markdown.findMathEnd(cursor + 2, "$$", multiline = true)
                val latex = if (end >= 0) markdown.substring(cursor + 2, end) else ""
                if (end >= 0 && latex.isNotBlank()) {
                    protect(end + 2, latex.trim(), MathDelimiter.DOLLAR)
                } else {
                    copyUntil(cursor + 2)
                }
            }

            markdown[cursor] == '$' && markdown.canOpenDollarMath(cursor) -> {
                val end = markdown.findInlineDollarEnd(cursor + 1)
                if (end >= 0) {
                    protect(end + 1, markdown.substring(cursor + 1, end).trim(), MathDelimiter.DOLLAR)
                } else {
                    copyUntil(cursor + 1)
                }
            }

            else -> copyUntil(cursor + 1)
        }
    }
    return MathProtectedMarkdown(output.toString(), formulas)
}

private data class Fence(val marker: Char, val length: Int) {
    fun closes(line: String): Boolean {
        val trimmed = line.trimStart().takeIf { line.length - it.length <= 3 } ?: return false
        val count = trimmed.takeWhile { it == marker }.length
        return count >= length && trimmed.drop(count).isBlank()
    }

    companion object {
        fun open(line: String): Fence? {
            val trimmed = line.trimStart().takeIf { line.length - it.length <= 3 } ?: return null
            val marker = trimmed.firstOrNull()?.takeIf { it == '`' || it == '~' } ?: return null
            val count = trimmed.takeWhile { it == marker }.length
            return if (count >= 3) Fence(marker, count) else null
        }
    }
}

private fun String.lineStart(index: Int): Int = lastIndexOf('\n', (index - 1).coerceAtLeast(0)) + 1
private fun String.lineEnd(index: Int): Int = indexOf('\n', index).let { if (it < 0) length else it }
private fun String.nextLine(index: Int): Int = indexOf('\n', index).let { if (it < 0) length else it + 1 }
private fun String.runLength(start: Int, char: Char): Int {
    var end = start
    while (end < length && this[end] == char) end++
    return end - start
}

private fun String.findRun(start: Int, char: Char, count: Int): Int {
    var cursor = start
    while (cursor < length) {
        if (this[cursor] == char && runLength(cursor, char) == count) return cursor
        cursor++
    }
    return -1
}

private fun String.findMathEnd(start: Int, delimiter: String, multiline: Boolean): Int {
    var cursor = start
    while (cursor <= length - delimiter.length) {
        val char = this[cursor]
        if (startsWith(delimiter, cursor)) return cursor
        if (char == '\\') {
            cursor += 2
            continue
        }
        if (!multiline && char == '\n') return -1
        cursor++
    }
    return -1
}

private fun String.canOpenDollarMath(index: Int): Boolean {
    val next = getOrNull(index + 1) ?: return false
    return !next.isWhitespace() && next != '$' && !next.isDigit()
}

private fun String.findInlineDollarEnd(start: Int): Int {
    var cursor = start
    while (cursor < length) {
        when (this[cursor]) {
            '\\' -> cursor += 2
            '\n', '`' -> return -1
            '$' -> {
                val previous = this[cursor - 1]
                val next = getOrNull(cursor + 1)
                return if (!previous.isWhitespace() && next?.isDigit() != true) cursor else -1
            }
            else -> cursor++
        }
    }
    return -1
}

private fun String.findLinkDestinationEnd(start: Int): Int {
    var cursor = start
    var depth = 0
    while (cursor < length) {
        when (this[cursor]) {
            '\\' -> cursor++
            '\n' -> return -1
            '(' -> depth++
            ')' -> if (depth == 0) return cursor + 1 else depth--
        }
        cursor++
    }
    return -1
}
