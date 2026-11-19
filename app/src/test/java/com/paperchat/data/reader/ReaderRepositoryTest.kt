package com.paperchat.data.reader

import com.google.common.truth.Truth.assertThat
import com.paperchat.data.SearchCredentials
import com.paperchat.network.search.DeepSeekSearchClient
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * R-07：抓取顺序与回退。两个 MockWebServer 分别扮演 DeepSeek 与目标站点：
 * 前者失败（超时 / 非 2xx / 空正文）时必须回退到直连，而不是直接报错。
 */
class ReaderRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private lateinit var deepSeekServer: MockWebServer
    private lateinit var siteServer: MockWebServer
    private lateinit var cache: ReaderCache

    private val fastClient = OkHttpClient.Builder()
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    private val slowClient = OkHttpClient.Builder()
        .readTimeout(250, TimeUnit.MILLISECONDS)
        .build()

    @Before
    fun setUp() {
        deepSeekServer = MockWebServer().apply { start() }
        siteServer = MockWebServer().apply { start() }
        cache = ReaderCache(dir = File(folder.root, "reader"), clock = { NOW })
    }

    @After
    fun tearDown() {
        deepSeekServer.close()
        siteServer.close()
    }

    private fun repository(
        deepSeekKey: String = "key",
        deepSeekClient: OkHttpClient = fastClient,
        online: Boolean = true,
        clock: () -> Long = { NOW },
    ): ReaderRepository = ReaderRepository(
        cache = cache,
        direct = DirectPageFetcher(
            client = OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .build(),
            policy = ReaderUrlPolicy(allowLocalForTesting = true),
        ),
        remote = ReaderRemoteFetch { apiKey, baseUrl, url ->
            DeepSeekSearchClient(client = deepSeekClient, allowCleartext = true)
                .fetchContent(apiKey, baseUrl, url)
        },
        credentials = { SearchCredentials(apiKey = deepSeekKey, baseUrl = deepSeekServer.url("/").toString()) },
        online = { online },
        clock = clock,
        policy = ReaderUrlPolicy(allowLocalForTesting = true),
    )

    private fun siteUrl(path: String): String = siteServer.url(path).toString()

    @Test
    fun deepSeekContentIsUsedAndCached() = runBlocking {
        deepSeekServer.enqueue(
            MockResponse.Builder().body("""{"content":"<p>供应商抓到的正文</p>"}""").build(),
        )
        // 直连不应被调用：不排队的请求一旦发生就会失败。
        val result = repository().load(siteUrl("/post"), fallbackTitle = "来源标题")

        val success = result as ReaderLoad.Success
        assertThat(success.fromCache).isFalse()
        assertThat(success.page.text).isEqualTo("供应商抓到的正文")
        assertThat(success.page.method).isEqualTo(ReaderMethod.DEEPSEEK)
        assertThat(success.page.title).isEqualTo("来源标题")
        assertThat(success.page.url).isEqualTo(siteUrl("/post"))

        assertThat(deepSeekServer.requestCount).isEqualTo(1)
        assertThat(siteServer.requestCount).isEqualTo(0)
        val request = deepSeekServer.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/v1/tools/fetch")
        assertThat(request.headers["Authorization"]).isEqualTo("Bearer key")
        assertThat(request.body?.utf8()).contains("\"url\"")

        // 写入缓存后再次点击直接命中，不再请求。
        val second = repository().load(siteUrl("/post"))
        assertThat((second as ReaderLoad.Success).fromCache).isTrue()
        assertThat(second.stale).isFalse()
        assertThat(deepSeekServer.requestCount).isEqualTo(1)
    }

    @Test
    fun deepSeekTimeoutFallsBackToDirect() = runBlocking {
        deepSeekServer.enqueue(
            MockResponse.Builder()
                .body("""{"content":"太慢了"}""")
                .bodyDelay(800, TimeUnit.MILLISECONDS)
                .build(),
        )
        siteServer.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body("<p>直连正文</p>")
                .build(),
        )

        val result = repository(deepSeekClient = slowClient).load(siteUrl("/slow"))

        val success = result as ReaderLoad.Success
        assertThat(success.page.text).isEqualTo("直连正文")
        assertThat(success.page.method).isEqualTo(ReaderMethod.DIRECT)
    }

    @Test
    fun deepSeekNon2xxFallsBackToDirect() = runBlocking {
        deepSeekServer.enqueue(MockResponse.Builder().code(500).body("boom").build())
        siteServer.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/plain")
                .body("纯文本正文")
                .build(),
        )

        val result = repository().load(siteUrl("/fallback"))

        val success = result as ReaderLoad.Success
        assertThat(success.page.text).isEqualTo("纯文本正文")
        assertThat(success.page.method).isEqualTo(ReaderMethod.DIRECT)
    }

    @Test
    fun deepSeekEmptyContentFallsBackToDirect() = runBlocking {
        deepSeekServer.enqueue(MockResponse.Builder().body("""{"content":"  "}""").build())
        siteServer.enqueue(
            MockResponse.Builder()
                .setHeader("Content-Type", "text/html")
                .body("<p>直连兜底</p>")
                .build(),
        )

        val result = repository().load(siteUrl("/empty"))

        assertThat((result as ReaderLoad.Success).page.text).isEqualTo("直连兜底")
    }

    @Test
    fun bothPathsFailingReportsConcreteReason() = runBlocking {
        siteServer.enqueue(MockResponse.Builder().code(404).body("missing").build())

        val result = repository(deepSeekKey = "").load(siteUrl("/missing"))

        val failure = result as ReaderLoad.Failure
        assertThat(failure.reason).contains("404")
    }

    @Test
    fun freshCacheSkipsNetwork() = runBlocking {
        cache.write(
            ReaderPage(
                url = ReaderUrls.normalize(siteUrl("/cached"))!!,
                title = "缓存标题",
                domain = siteServer.hostName,
                text = "缓存正文",
                fetchedAt = NOW - 1_000,
                method = ReaderMethod.DIRECT,
            ),
        )

        val result = repository().load(siteUrl("/cached"))

        val success = result as ReaderLoad.Success
        assertThat(success.fromCache).isTrue()
        assertThat(success.stale).isFalse()
        assertThat(success.page.text).isEqualTo("缓存正文")
        assertThat(deepSeekServer.requestCount).isEqualTo(0)
        assertThat(siteServer.requestCount).isEqualTo(0)
    }

    @Test
    fun staleCacheIsKeptWhenRefreshFails() = runBlocking {
        val staleFetchedAt = NOW - 8L * 24L * 60L * 60L * 1000L
        cache.write(
            ReaderPage(
                url = ReaderUrls.normalize(siteUrl("/stale"))!!,
                title = "旧标题",
                domain = siteServer.hostName,
                text = "上次的正文",
                fetchedAt = staleFetchedAt,
                method = ReaderMethod.DIRECT,
            ),
        )
        siteServer.enqueue(MockResponse.Builder().code(500).body("err").build())

        val result = repository(deepSeekKey = "").load(siteUrl("/stale"))

        val success = result as ReaderLoad.Success
        assertThat(success.fromCache).isTrue()
        assertThat(success.stale).isTrue()
        assertThat(success.warning).isEqualTo("刷新失败，仍显示上次内容")
        assertThat(success.page.text).isEqualTo("上次的正文")
    }

    @Test
    fun offlineShowsStaleCacheWithoutNetwork() = runBlocking {
        cache.write(
            ReaderPage(
                url = ReaderUrls.normalize(siteUrl("/offline"))!!,
                title = "离线标题",
                domain = siteServer.hostName,
                text = "离线正文",
                fetchedAt = NOW - 10L * 24L * 60L * 60L * 1000L,
                method = ReaderMethod.DIRECT,
            ),
        )

        val result = repository(deepSeekKey = "", online = false).load(siteUrl("/offline"))

        val success = result as ReaderLoad.Success
        assertThat(success.fromCache).isTrue()
        assertThat(success.stale).isTrue()
        assertThat(siteServer.requestCount).isEqualTo(0)
    }

    @Test
    fun concurrentLoadsShareOneFetch() = runBlocking {
        deepSeekServer.enqueue(
            MockResponse.Builder()
                .body("""{"content":"<p>并发正文</p>"}""")
                .bodyDelay(150, TimeUnit.MILLISECONDS)
                .build(),
        )

        val repository = repository()
        val results = listOf(
            async { repository.load(siteUrl("/same")) },
            async { repository.load(siteUrl("/same")) },
            async { repository.load(siteUrl("/same")) },
        ).awaitAll()

        assertThat(results.filterIsInstance<ReaderLoad.Success>()).hasSize(3)
        assertThat(deepSeekServer.requestCount).isEqualTo(1)
    }

    @Test
    fun invalidUrlFailsWithoutNetwork() = runBlocking {
        val result = repository().load("file:///data/local/tmp/x.html")

        assertThat(result).isInstanceOf(ReaderLoad.Failure::class.java)
        assertThat(deepSeekServer.requestCount).isEqualTo(0)
        assertThat(siteServer.requestCount).isEqualTo(0)
    }

    @Test
    fun refreshIgnoresFreshCache() = runBlocking {
        cache.write(
            ReaderPage(
                url = ReaderUrls.normalize(siteUrl("/refresh"))!!,
                title = "旧",
                domain = siteServer.hostName,
                text = "旧正文",
                fetchedAt = NOW - 1_000,
                method = ReaderMethod.DIRECT,
            ),
        )
        deepSeekServer.enqueue(
            MockResponse.Builder().body("""{"content":"<p>新正文</p>"}""").build(),
        )

        val result = repository().load(siteUrl("/refresh"), forceRefresh = true)

        val success = result as ReaderLoad.Success
        assertThat(success.fromCache).isFalse()
        assertThat(success.page.text).isEqualTo("新正文")
        assertThat(deepSeekServer.requestCount).isEqualTo(1)
    }

    @Test
    fun refreshDoesNotJoinInFlightPlainLoad() = runBlocking {
        // 复用同一个仓库：第一次普通加载先拿到缓存，随后刷新必须自己发新请求，
        // 不能因为 map 里还有条目就并入旧任务、返回同一份缓存结果。
        cache.write(
            ReaderPage(
                url = ReaderUrls.normalize(siteUrl("/join"))!!,
                title = "旧",
                domain = siteServer.hostName,
                text = "旧正文",
                fetchedAt = NOW - 1_000,
                method = ReaderMethod.DIRECT,
            ),
        )
        deepSeekServer.enqueue(
            MockResponse.Builder().body("""{"content":"<p>新正文</p>"}""").build(),
        )

        val repository = repository()
        val plain = repository.load(siteUrl("/join"))
        val refreshed = repository.load(siteUrl("/join"), forceRefresh = true)

        assertThat((plain as ReaderLoad.Success).page.text).isEqualTo("旧正文")
        val success = refreshed as ReaderLoad.Success
        assertThat(success.page.text).isEqualTo("新正文")
        assertThat(success.fromCache).isFalse()
        assertThat(deepSeekServer.requestCount).isEqualTo(1)
    }

    private companion object {
        const val NOW = 1_700_000_000_000L
    }
}
