package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** R-07：阅读缓存的键、TTL 与 LRU 淘汰。 */
class ReaderCacheTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val day = 24L * 60L * 60L * 1000L

    private fun cache(
        dir: File = File(folder.root, "reader"),
        clock: () -> Long = { 1_000_000L },
        maxEntries: Int = ReaderCache.MAX_ENTRIES,
        maxBytes: Long = ReaderCache.MAX_BYTES,
    ) = ReaderCache(
        dir = dir,
        clock = clock,
        maxEntries = maxEntries,
        maxBytes = maxBytes,
    )

    private fun page(url: String, fetchedAt: Long, text: String = "正文") = ReaderPage(
        url = ReaderUrls.normalize(url)!!,
        title = "标题",
        domain = "example.com",
        text = text,
        fetchedAt = fetchedAt,
        method = ReaderMethod.DIRECT,
        truncated = false,
    )

    @Test
    fun writesAndReadsByNormalizedUrl() {
        val cache = cache()
        val page = page("https://example.com/a?b=1#frag", fetchedAt = 1_000L)

        assertThat(cache.write(page)).isTrue()

        val stored = cache.read(ReaderUrls.normalize("https://example.com/a?b=1#other")!!)!!
        assertThat(stored.url).isEqualTo("https://example.com/a?b=1")
        assertThat(stored.text).isEqualTo("正文")
        assertThat(stored.method).isEqualTo(ReaderMethod.DIRECT)
        // 文件名是规范化 URL 的 sha256，且写入后不残留临时文件。
        assertThat(cache.fileFor(page.url).name).isEqualTo(
            "${ReaderUrls.cacheKey(page.url)}.json",
        )
        assertThat(File(cache.fileFor(page.url).parentFile, cache.fileFor(page.url).name + ".tmp").exists())
            .isFalse()
    }

    @Test
    fun ttlIsSevenDays() {
        val now = 10 * day
        val cache = cache(clock = { now })

        assertThat(cache.isFresh(page("https://example.com/a", fetchedAt = now - 6 * day))).isTrue()
        assertThat(cache.isFresh(page("https://example.com/a", fetchedAt = now - 7 * day))).isTrue()
        assertThat(cache.isFresh(page("https://example.com/a", fetchedAt = now - 8 * day))).isFalse()
    }

    @Test
    fun evictsOldestEntriesBeyondLimit() {
        val cache = cache(maxEntries = 3)

        (1..5).forEach { index ->
            cache.write(page("https://example.com/$index", fetchedAt = index.toLong()))
        }

        assertThat(cache.entryCount()).isEqualTo(3)
        assertThat(cache.read(ReaderUrls.normalize("https://example.com/1")!!)).isNull()
        assertThat(cache.read(ReaderUrls.normalize("https://example.com/2")!!)).isNull()
        assertThat(cache.read(ReaderUrls.normalize("https://example.com/5")!!)).isNotNull()
    }

    @Test
    fun evictsOldestEntriesBeyondByteLimit() {
        // 单条约 1.1KB：上限 1.5KB 只装得下一条，写入第二条时淘汰最旧的那条。
        val bigText = "x".repeat(1_000)
        val cache = cache(maxBytes = 1_500L)

        cache.write(page("https://example.com/old", fetchedAt = 1, text = bigText))
        cache.write(page("https://example.com/new", fetchedAt = 2, text = bigText))

        assertThat(cache.read(ReaderUrls.normalize("https://example.com/old")!!)).isNull()
        assertThat(cache.read(ReaderUrls.normalize("https://example.com/new")!!)).isNotNull()
    }

    @Test
    fun dropsCorruptedFiles() {
        val dir = File(folder.root, "reader")
        // 上限 2 条：写入两条合法 + 一条损坏后越界，prune 走淘汰路径时会顺手删掉损坏文件。
        val cache = cache(dir = dir, maxEntries = 2)
        cache.write(page("https://example.com/a", fetchedAt = 1))
        cache.write(page("https://example.com/b", fetchedAt = 2))
        val brokenUrl = ReaderUrls.normalize("https://example.com/broken")!!
        File(dir, "${ReaderUrls.cacheKey(brokenUrl)}.json").writeText("{ not json")

        assertThat(cache.read(brokenUrl)).isNull()
        cache.prune()

        assertThat(File(dir, "${ReaderUrls.cacheKey(brokenUrl)}.json").exists()).isFalse()
        assertThat(cache.entryCount()).isAtMost(2)
    }

    @Test
    fun clearRemovesOnlyReaderCache() {
        val dir = File(folder.root, "reader")
        val sibling = File(folder.root, "image_cache").apply { mkdirs() }
        File(sibling, "keep").writeText("x")
        val cache = cache(dir = dir)
        cache.write(page("https://example.com/a", fetchedAt = 1))

        cache.clear()

        assertThat(cache.entryCount()).isEqualTo(0)
        assertThat(File(sibling, "keep").exists()).isTrue()
    }
}
