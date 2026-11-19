package com.paperchat.data.attachments.office

import java.io.BufferedReader
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.nio.charset.Charset
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * FR-R10-07：ZIP 读取的全部安全约束集中在这里。
 *
 * - 只按白名单条目名读取，从不遍历解压全部文件；
 * - 单条目与总解压量都有硬上限（[OfficeLimits]），超限抛「文件内容过大」；
 * - 拒绝 `..`、绝对路径、反斜杠条目名；
 * - 加密 OOXML（CFB 容器）直接给出「文档已加密，无法读取」；
 * - 关系文件里的 `TargetMode="External"` 由调用方跳过，本对象不做网络访问。
 */
object OfficeZip {
    private val CFB_MAGIC = byteArrayOf(
        0xD0.toByte(), 0xCF.toByte(), 0x11.toByte(), 0xE0.toByte(),
        0xA1.toByte(), 0xB1.toByte(), 0x1A.toByte(), 0xE1.toByte(),
    )
    private val WINDOWS_ABSOLUTE = Regex("^[A-Za-z]:")

    fun open(file: File): ZipFile {
        if (looksEncrypted(file)) throw OfficeFormatException(OfficeMessages.ENCRYPTED)
        return try {
            ZipFile(file)
        } catch (error: ZipException) {
            throw OfficeFormatException(failureMessage(error))
        } catch (error: IOException) {
            throw OfficeFormatException(OfficeMessages.UNREADABLE)
        } catch (error: IllegalArgumentException) {
            throw OfficeFormatException(OfficeMessages.UNREADABLE)
        }
    }

    fun entries(zip: ZipFile): List<ZipEntry> = zip.entries().toList()

    fun hasEntry(zip: ZipFile, name: String): Boolean = zip.getEntry(name) != null

    /**
     * 条目名安全判定：拒绝空名、反斜杠、绝对路径（`/` 与 `X:`）和任何 `..` 段。
     *
     * 即使本功能只读取、不写盘，也按文档要求拒绝这些条目，避免后续复用解析能力时
     * 把不安全的名字带进文件系统路径。
     */
    fun isSafeEntryName(name: String): Boolean {
        if (name.isBlank()) return false
        if (name.contains('\\')) return false
        if (name.startsWith("/")) return false
        if (WINDOWS_ABSOLUTE.containsMatchIn(name)) return false
        val segments = name.split('/')
        return segments.none { it == ".." || it == "." }
    }

    /** 打开白名单条目并按 UTF-8 解码；调用方负责 `use { }`。 */
    fun openText(
        zip: ZipFile,
        entryName: String,
        maxBytes: Long,
        budget: DecompressBudget,
    ): Reader? {
        val entry = zip.getEntry(entryName) ?: return null
        if (!isSafeEntryName(entry.name)) throw OfficeFormatException(OfficeMessages.UNREADABLE)
        val stream = try {
            zip.getInputStream(entry)
        } catch (error: ZipException) {
            throw OfficeFormatException(failureMessage(error))
        } catch (error: IllegalStateException) {
            throw OfficeFormatException(OfficeMessages.UNREADABLE)
        }
        val limited = LimitedInputStream(stream, maxBytes, budget)
        return BufferedReader(InputStreamReader(limited, Charset.forName("UTF-8")), 16 * 1024)
    }

    private fun looksEncrypted(file: File): Boolean = try {
        file.inputStream().use { stream ->
            val header = ByteArray(CFB_MAGIC.size)
            var read = 0
            while (read < header.size) {
                val count = stream.read(header, read, header.size - read)
                if (count <= 0) break
                read += count
            }
            read == header.size && header.contentEquals(CFB_MAGIC)
        }
    } catch (_: IOException) {
        false
    }

    private fun failureMessage(error: ZipException): String {
        val message = error.message.orEmpty()
        return if (message.contains("encrypt", ignoreCase = true)) {
            OfficeMessages.ENCRYPTED
        } else {
            OfficeMessages.UNREADABLE
        }
    }
}

/** 整份文档共享的解压预算（默认 64MB）。 */
class DecompressBudget(private val limit: Long = OfficeLimits.MAX_ZIP_TOTAL_BYTES) {
    var consumed: Long = 0L
        private set

    fun consume(bytes: Int) {
        consumed += bytes
        if (consumed > limit) throw OfficeFormatException(OfficeMessages.TOO_LARGE)
    }
}

/** 单条目上限 + 总预算；两者任一超限都抛「文件内容过大」。 */
private class LimitedInputStream(
    input: InputStream,
    private val maxBytes: Long,
    private val budget: DecompressBudget,
) : FilterInputStream(input) {
    private var entryBytes = 0L

    override fun read(): Int {
        val value = super.read()
        if (value >= 0) count(1)
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val count = super.read(buffer, offset, length)
        if (count > 0) count(count)
        return count
    }

    override fun skip(count: Long): Long = 0L

    private fun count(bytes: Int) {
        entryBytes += bytes
        if (entryBytes > maxBytes) throw OfficeFormatException(OfficeMessages.TOO_LARGE)
        budget.consume(bytes)
    }
}

/** OOXML 关系目标路径解析：处理 `/xl/...` 绝对写法和 `../` 相对写法，拒绝外部目标。 */
internal object OfficeTargets {
    fun resolve(base: String, target: String): String? {
        val raw = target.trim()
        if (raw.isEmpty()) return null
        if (raw.contains("://")) return null

        val combined = when {
            raw.startsWith("/") -> raw.trimStart('/')
            else -> "$base/$raw"
        }
        val segments = ArrayDeque<String>()
        combined.split('/').forEach { segment ->
            when (segment) {
                "", "." -> Unit
                ".." -> if (segments.isEmpty()) return null else segments.removeLast()
                else -> segments.addLast(segment)
            }
        }
        val path = segments.joinToString("/")
        if (path.isEmpty() || !OfficeZip.isSafeEntryName(path)) return null
        return path
    }
}
