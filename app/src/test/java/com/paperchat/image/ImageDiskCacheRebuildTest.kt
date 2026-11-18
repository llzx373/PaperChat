package com.paperchat.image

import coil3.disk.DiskCache
import com.google.common.truth.Truth.assertThat
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 「清理缓存」会直接删除 cacheDir 下的子目录；删除之后 Coil 仍应能重新写入图片缓存。
 *
 * 这里直接用 [DiskCache] 复现 [com.paperchat.PaperChatApp] 里的构建方式（独立子目录 + 固定上限）。
 */
class ImageDiskCacheRebuildTest {

    private lateinit var root: File

    @Before
    fun setUp() {
        root = Files.createTempDirectory("paperchat-image-cache").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    @Test
    fun rebuildsCacheAfterDirectoryIsDeleted() {
        val cache = newCache(File(root, "image_cache"), maxSizeBytes = 1024L * 1024)
        try {
            val key = "https://restapi.amap.com/v3/staticmap?location=116.39,39.90&zoom=15"

            write(cache, key, "first")
            assertThat(read(cache, key)).isEqualTo("first")

            // 模拟「清理缓存」：整目录递归删除。
            root.deleteRecursively()
            assertThat(read(cache, key)).isNull()

            write(cache, key, "second")
            assertThat(read(cache, key)).isEqualTo("second")
        } finally {
            cache.shutdown()
        }
    }

    @Test
    fun trimsCacheToConfiguredMaxSize() {
        val maxSizeBytes = 16L * 1024
        val cache = newCache(File(root, "bounded"), maxSizeBytes)
        try {
            repeat(64) { index ->
                write(cache, "https://example.com/$index.png", "x".repeat(1024))
            }
            awaitTrim(cache)
            assertThat(cache.maxSize).isEqualTo(maxSizeBytes)
            assertThat(cache.size).isAtMost(maxSizeBytes)
        } finally {
            cache.shutdown()
        }
    }

    private fun newCache(directory: File, maxSizeBytes: Long): DiskCache = DiskCache.Builder()
        .directory(directory.toOkioPath())
        .maxSizeBytes(maxSizeBytes)
        .build()

    private fun write(cache: DiskCache, key: String, value: String) {
        val editor = checkNotNull(cache.openEditor(key)) { "openEditor($key) returned null" }
        cache.fileSystem.write(editor.metadata) { writeUtf8("metadata") }
        cache.fileSystem.write(editor.data) { writeUtf8(value) }
        editor.commit()
    }

    private fun read(cache: DiskCache, key: String): String? {
        val snapshot = cache.openSnapshot(key) ?: return null
        try {
            return cache.fileSystem.read(snapshot.data) { readUtf8() }
        } finally {
            snapshot.close()
        }
    }

    /** 超出上限的条目由后台协程异步淘汰，这里等它收敛。 */
    private fun awaitTrim(cache: DiskCache) {
        val deadline = System.currentTimeMillis() + 5_000
        while (cache.size > cache.maxSize && System.currentTimeMillis() < deadline) {
            Thread.sleep(20)
        }
    }
}
