package com.paperchat.ui.markdown

import androidx.compose.ui.graphics.Color
import com.paperchat.ui.theme.PaperColors

enum class CodeTokenKind { KEYWORD, STRING, COMMENT, NUMBER, TAG, ANNOTATION }

data class CodeToken(val start: Int, val end: Int, val kind: CodeTokenKind)

object CodeHighlighter {

    fun highlight(code: String, language: String?): List<CodeToken> {
        if (code.isEmpty()) return emptyList()
        val spec = specFor(language)
        val tokens = mutableListOf<CodeToken>()
        var index = 0
        while (index < code.length) {
            val char = code[index]
            if (char.isWhitespace()) {
                index++
                continue
            }

            if (spec.markup && code.startsWith("<!--", index)) {
                index = consumeUntil(code, index, "-->", CodeTokenKind.COMMENT, tokens)
                continue
            }

            val blockComment = spec.blockComments.firstOrNull { code.startsWith(it.first, index) }
            if (blockComment != null) {
                index = consumeUntil(
                    code = code,
                    start = index,
                    terminator = blockComment.second,
                    kind = CodeTokenKind.COMMENT,
                    tokens = tokens,
                    openingLength = blockComment.first.length,
                )
                continue
            }

            val lineComment = spec.lineComments.firstOrNull { code.startsWith(it, index) }
            if (lineComment != null) {
                val end = code.indexOf('\n', index).let { if (it < 0) code.length else it }
                tokens += CodeToken(index, end, CodeTokenKind.COMMENT)
                index = end
                continue
            }

            if (spec.markup && char == '<') {
                val end = code.indexOf('>', index).let { if (it < 0) code.length else it + 1 }
                tokens += CodeToken(index, end, CodeTokenKind.TAG)
                index = end
                continue
            }

            val stringDelimiter = spec.stringDelimiters.firstOrNull { code.startsWith(it, index) }
            if (stringDelimiter != null) {
                val end = stringEnd(code, index, stringDelimiter, spec)
                tokens += CodeToken(index, end, CodeTokenKind.STRING)
                index = end
                continue
            }

            if (char.isDigit() || (char == '.' && index + 1 < code.length && code[index + 1].isDigit())) {
                val end = numberEnd(code, index)
                tokens += CodeToken(index, end, CodeTokenKind.NUMBER)
                index = end
                continue
            }

            if (spec.annotations && char == '@' && index + 1 < code.length && isIdentifierStart(code[index + 1])) {
                var end = index + 2
                while (end < code.length && isIdentifierPart(code[end])) end++
                tokens += CodeToken(index, end, CodeTokenKind.ANNOTATION)
                index = end
                continue
            }

            if (isIdentifierStart(char)) {
                var end = index + 1
                while (end < code.length && isIdentifierPart(code[end])) end++
                val word = code.substring(index, end)
                if (spec.keywords.any { it.equals(word, ignoreCase = spec.ignoreCaseKeywords) }) {
                    tokens += CodeToken(index, end, CodeTokenKind.KEYWORD)
                }
                index = end
                continue
            }

            index++
        }
        return tokens
    }

    private fun consumeUntil(
        code: String,
        start: Int,
        terminator: String,
        kind: CodeTokenKind,
        tokens: MutableList<CodeToken>,
        openingLength: Int = 0,
    ): Int {
        val close = code.indexOf(terminator, start + openingLength)
        val end = if (close < 0) code.length else close + terminator.length
        tokens += CodeToken(start, end, kind)
        return end
    }

    private fun stringEnd(
        code: String,
        start: Int,
        delimiter: String,
        spec: LanguageSpec,
    ): Int {
        var index = start + delimiter.length
        val multiline = delimiter.length > 1 || delimiter == "`"
        while (index < code.length) {
            val char = code[index]
            if (!multiline && char == '\n') return index
            if (spec.escapes && char == '\\') {
                index += 2
                continue
            }
            if (code.startsWith(delimiter, index)) {
                if (
                    spec.doubledQuoteEscape &&
                    delimiter.length == 1 &&
                    index + 1 < code.length &&
                    code[index + 1] == char
                ) {
                    index += 2
                    continue
                }
                return index + delimiter.length
            }
            index++
        }
        return code.length
    }

    private fun numberEnd(code: String, start: Int): Int {
        var index = start
        if (code.startsWith("0x", start, ignoreCase = true)) {
            index = start + 2
            while (index < code.length && (code[index].isLetterOrDigit() || code[index] == '_')) index++
            return index
        }
        while (index < code.length) {
            val char = code[index]
            when {
                char.isDigit() || char == '_' -> index++
                char == '.' && index + 1 < code.length && code[index + 1].isDigit() -> index++
                (char == 'e' || char == 'E') &&
                    index + 1 < code.length &&
                    (code[index + 1].isDigit() ||
                        ((code[index + 1] == '+' || code[index + 1] == '-') &&
                            index + 2 < code.length &&
                            code[index + 2].isDigit())) -> index += 2
                else -> return index
            }
        }
        return index
    }

    private fun isIdentifierStart(char: Char): Boolean =
        char.isLetter() || char == '_' || char == '$'

    private fun isIdentifierPart(char: Char): Boolean =
        char.isLetterOrDigit() || char == '_' || char == '$'
}

internal fun CodeTokenKind.color(colors: PaperColors): Color = when (this) {
    CodeTokenKind.KEYWORD -> colors.accent
    CodeTokenKind.STRING -> colors.success
    CodeTokenKind.COMMENT -> colors.inkTertiary
    CodeTokenKind.NUMBER -> colors.accentWarm
    CodeTokenKind.TAG -> colors.accent
    CodeTokenKind.ANNOTATION -> colors.gold
}

private data class LanguageSpec(
    val keywords: Set<String> = emptySet(),
    val ignoreCaseKeywords: Boolean = false,
    val lineComments: List<String> = listOf("//"),
    val blockComments: List<Pair<String, String>> = listOf("/*" to "*/"),
    val stringDelimiters: List<String> = listOf("\"", "'"),
    val escapes: Boolean = true,
    val doubledQuoteEscape: Boolean = false,
    val markup: Boolean = false,
    val annotations: Boolean = false,
)

private fun keywords(text: String): Set<String> =
    text.trim().split(Regex("\\s+")).toSet()

private val unitSpec = LanguageSpec()

private val kotlinSpec = LanguageSpec(
    keywords = keywords(
        "as break by catch class companion const constructor continue crossinline data delegate do dynamic " +
            "else enum expect external false field file final finally for fun get if import in infix init " +
            "inline inner interface internal is lateinit noinline null object open operator out override " +
            "package param private protected public reified return sealed set setparam super suspend tailrec " +
            "this throw true try typealias typeof val var vararg when where while",
    ),
    stringDelimiters = listOf("\"\"\"", "\"", "'"),
    annotations = true,
)

private val javaSpec = LanguageSpec(
    keywords = keywords(
        "abstract assert boolean break byte case catch char class const continue default do double else " +
            "enum extends final finally float for goto if implements import instanceof int interface long " +
            "native new package permits private protected public record return sealed short static strictfp " +
            "super switch synchronized this throw throws transient true false null try var void volatile while",
    ),
    annotations = true,
)

private val pythonSpec = LanguageSpec(
    keywords = keywords(
        "and as assert async await break class continue def del elif else except False finally for from " +
            "global if import in is lambda None nonlocal not or pass raise return True try while with yield match case",
    ),
    lineComments = listOf("#"),
    blockComments = emptyList(),
    stringDelimiters = listOf("\"\"\"", "'''", "\"", "'"),
    annotations = true,
)

private val jsSpec = LanguageSpec(
    keywords = keywords(
        "as async await break case catch class const continue debugger declare default delete do else enum " +
            "export extends false finally for from function get if implements import in infer instanceof " +
            "interface is keyof let namespace new null of private protected public readonly return set static " +
            "super switch this throw true try type typeof undefined var void while with yield",
    ),
    stringDelimiters = listOf("\"", "'", "`"),
)

private val cFamilySpec = LanguageSpec(
    keywords = keywords(
        "auto bool break case catch char class const constexpr continue default delete do double else enum " +
            "explicit extern false float for friend goto if inline int long mutable namespace new noexcept " +
            "nullptr operator override private protected public register reinterpret_cast return short signed " +
            "sizeof static static_cast struct switch template this throw true try typedef typename union " +
            "unsigned using virtual void volatile while",
    ),
)

private val cSharpSpec = LanguageSpec(
    keywords = keywords(
        "abstract as base bool break byte case catch char checked class const continue decimal default " +
            "delegate do double else enum event explicit extern false finally fixed float for foreach goto " +
            "if implicit in int interface internal is lock long namespace new null object operator out " +
            "override params private protected public readonly record ref return sbyte sealed short sizeof " +
            "stackalloc static string struct switch this throw true try typeof uint ulong unchecked unsafe " +
            "ushort using var virtual void volatile while async await init",
    ),
)

private val goSpec = LanguageSpec(
    keywords = keywords(
        "break case chan const continue default defer else fallthrough for func go goto if import " +
            "interface map package range return select struct switch type var true false nil",
    ),
    stringDelimiters = listOf("\"", "`"),
)

private val rustSpec = LanguageSpec(
    keywords = keywords(
        "as async await break const continue crate dyn else enum extern false fn for if impl in let loop " +
            "match mod move mut pub ref return self Self static struct super trait true type unsafe use where while yield",
    ),
    annotations = true,
)

private val swiftSpec = LanguageSpec(
    keywords = keywords(
        "associatedtype break case catch class continue default defer deinit do else enum extension " +
            "fallthrough false fileprivate for func guard if import in init inout internal is let nil open " +
            "operator private protocol public repeat rethrows return self Self static struct subscript super " +
            "switch throw throws true try typealias var where while async await",
    ),
    stringDelimiters = listOf("\"\"\"", "\"", "'"),
    annotations = true,
)

private val shellSpec = LanguageSpec(
    keywords = keywords(
        "if then else elif fi for while until do done case esac function in select time break continue " +
            "return exit export local readonly shift unset alias source",
    ),
    lineComments = listOf("#"),
    blockComments = emptyList(),
)

private val sqlSpec = LanguageSpec(
    keywords = keywords(
        "add all alter and any as asc between by case check column constraint create database default " +
            "delete desc distinct drop else end exists false foreign from full group having if in index " +
            "inner insert into is join key left like limit not null offset on or order outer primary " +
            "references right select set table then true union unique update values view when where",
    ),
    ignoreCaseKeywords = true,
    lineComments = listOf("--"),
    blockComments = listOf("/*" to "*/"),
    stringDelimiters = listOf("'"),
    escapes = false,
    doubledQuoteEscape = true,
)

private val jsonSpec = LanguageSpec(
    keywords = keywords("true false null"),
    lineComments = emptyList(),
    blockComments = emptyList(),
    stringDelimiters = listOf("\""),
)

private val yamlSpec = LanguageSpec(
    keywords = keywords("true false null yes no on off"),
    lineComments = listOf("#"),
    blockComments = emptyList(),
)

private val tomlSpec = LanguageSpec(
    keywords = keywords("true false"),
    lineComments = listOf("#", ";"),
    blockComments = emptyList(),
)

private val rubySpec = LanguageSpec(
    keywords = keywords(
        "alias and begin break case class def defined do else elsif end ensure false for if in module " +
            "next nil not or redo rescue retry return self super then true undef unless until when while yield",
    ),
    lineComments = listOf("#"),
    blockComments = emptyList(),
)

private val phpSpec = LanguageSpec(
    keywords = keywords(
        "abstract and array as break callable case catch class clone const continue declare default do " +
            "echo else elseif empty enddeclare endfor endforeach endif endswitch endwhile extends false " +
            "final finally fn for foreach function global goto if implements include include_once instanceof " +
            "interface isset list match namespace new null or print private protected public readonly require " +
            "require_once return static switch throw trait true try unset use var while xor yield",
    ),
    lineComments = listOf("//", "#"),
)

private val dartSpec = LanguageSpec(
    keywords = keywords(
        "abstract as assert async await break case catch class const continue covariant default deferred do " +
            "dynamic else enum export extends extension external factory false final finally for function get " +
            "hide if implements import in interface is late library mixin new null on operator part required " +
            "rethrow return set show static super switch sync this throw true try typedef var void while with yield",
    ),
    annotations = true,
)

private val luaSpec = LanguageSpec(
    keywords = keywords(
        "and break do else elseif end false for function goto if in local nil not or repeat return then true until while",
    ),
    lineComments = listOf("--"),
    blockComments = listOf("--[[" to "]]"),
)

private val rSpec = LanguageSpec(
    keywords = keywords(
        "if else repeat while function for in next break TRUE FALSE NULL Inf NaN NA NA_integer_ NA_real_ NA_character_",
    ),
    lineComments = listOf("#"),
    blockComments = emptyList(),
)

private val powerShellSpec = LanguageSpec(
    keywords = keywords(
        "begin break catch class continue data define do dynamicparam else elseif end enum exit filter " +
            "finally for foreach from function if in param process return switch throw trap try until using var while",
    ),
    ignoreCaseKeywords = true,
    lineComments = listOf("#"),
    blockComments = listOf("<#" to "#>"),
)

private val markupSpec = LanguageSpec(
    lineComments = emptyList(),
    blockComments = emptyList(),
    stringDelimiters = emptyList(),
    markup = true,
)

private val cssSpec = LanguageSpec(
    lineComments = emptyList(),
    blockComments = listOf("/*" to "*/"),
)

private fun specFor(language: String?): LanguageSpec =
    when (language?.trim()?.lowercase()) {
        "kotlin", "kt", "kts" -> kotlinSpec
        "java" -> javaSpec
        "python", "py" -> pythonSpec
        "javascript", "js", "mjs", "cjs", "typescript", "ts", "jsx", "tsx" -> jsSpec
        "c", "h", "cpp", "c++", "cc", "cxx", "hpp", "hxx", "objc", "objective-c" -> cFamilySpec
        "csharp", "cs", "c#" -> cSharpSpec
        "go", "golang" -> goSpec
        "rust", "rs" -> rustSpec
        "swift" -> swiftSpec
        "shell", "sh", "bash", "zsh", "fish", "console", "shellscript" -> shellSpec
        "sql", "mysql", "postgresql", "postgres", "sqlite" -> sqlSpec
        "json", "jsonc", "json5" -> jsonSpec
        "yaml", "yml" -> yamlSpec
        "toml", "ini", "cfg", "conf", "properties" -> tomlSpec
        "ruby", "rb" -> rubySpec
        "php" -> phpSpec
        "dart" -> dartSpec
        "lua" -> luaSpec
        "r" -> rSpec
        "powershell", "ps1", "pwsh" -> powerShellSpec
        "html", "xml", "svg", "xhtml", "vue", "markup" -> markupSpec
        "css", "scss", "sass", "less" -> cssSpec
        "groovy", "gradle" -> cFamilySpec
        else -> unitSpec
    }
