package com.paperchat

import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.paperchat.data.settings.SettingsStore
import com.paperchat.image.StableDiskCacheKeyInterceptor
import com.paperchat.image.StableHttpKeyer
import com.paperchat.network.NetworkSecurity
import com.paperchat.network.RemoteImagePolicy
import com.paperchat.network.map.MapPrivacy
import com.paperchat.ui.markdown.trimMathCache
import com.paperchat.ui.markdown.trimMermaidCache
import java.io.File

class PaperChatApp : Application(), SingletonImageLoader.Factory {
    val container: AppContainer by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        // 3dmap 要求在任何 MapView 创建前完成隐私合规初始化。同意状态来自用户的选择，
        // 未同意时明确告诉 SDK，不能由应用替用户同意。
        if (BuildConfig.AMAP_ENABLED) {
            val agreed = SettingsStore(this).amapPrivacyAgreed
            MapPrivacy.prepare(this, agreed)
        }
    }

    /** 进程级缓存没有页面生命周期，内存压力统一在这里回收，分级策略见 ui/markdown/BitmapCacheTrim.kt。 */
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        trimMermaidCache(level)
        trimMathCache(level)
    }

    /** 系统极度缺内存时没有 level 回调，按 TRIM_MEMORY_COMPLETE 处理，等价于全部清空。 */
    override fun onLowMemory() {
        super.onLowMemory()
        trimMermaidCache(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
        trimMathCache(ComponentCallbacks2.TRIM_MEMORY_COMPLETE)
    }

    override fun newImageLoader(context: Context): ImageLoader = ImageLoader.Builder(context)
        .components {
            // 显式注册 OkHttp 网络加载器：自定义 ImageLoader 不能依赖隐式的网络能力（Release 裁剪后尤其不可靠），
            // 漏注册会让所有 http(s) 图片加载失败。远程图片单独套用 HTTPS / 非内网策略，
            // 不影响可指向本机的 LLM 供应商端点。
            add(
                OkHttpNetworkFetcherFactory(
                    callFactory = RemoteImagePolicy.secureClient(NetworkSecurity.sharedClient),
                ),
            )
            add(StableHttpKeyer())
            add(StableDiskCacheKeyInterceptor())
        }
        // 内存缓存保留 Coil 默认上限（约应用可用内存的 25%），这里只给磁盘缓存设硬上限。
        .diskCache {
            DiskCache.Builder()
                .directory(File(context.cacheDir, IMAGE_CACHE_DIR_NAME))
                .maxSizeBytes(IMAGE_CACHE_MAX_BYTES)
                .build()
        }
        .build()

    private companion object {
        /** 放在 cacheDir 下的独立子目录，和相机临时文件等其它缓存分开，「清理缓存」时整目录删除。 */
        const val IMAGE_CACHE_DIR_NAME = "image_cache"

        /** 地点缩略图单张约 20KB：64MB 足够覆盖数千张常看的地点图，同时把磁盘占用限制在 64MB 以内，不再无限增长。 */
        const val IMAGE_CACHE_MAX_BYTES = 64L * 1024 * 1024
    }
}
