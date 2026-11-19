package com.paperchat.ui.component

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/** 存图长边上限，超过则等比缩小，避免 MediaStore 失败（R-05 FR-R05-06）。 */
const val GalleryMaxBitmapSidePx: Int = 4_096

private const val GALLERY_ALBUM = "PaperChat"
private const val GALLERY_NAME_PATTERN = "[\\\\/:*?\"<>|\\u0000-\\u001F]"
private val GALLERY_FILE_EXTENSION = Regex("\\.[A-Za-z0-9]{1,5}$")

/**
 * R-05 FR-R05-06：相册保存的唯一入口。
 *
 * 位图或图片流都走同一套 MediaStore 逻辑：写入 `Pictures/PaperChat/`、先 `IS_PENDING=1`，
 * 写完再置 0；中途失败删除占位条目，不留下半个文件。
 */
suspend fun saveBitmapToGallery(
    context: Context,
    bitmap: Bitmap,
    displayName: String,
    mimeType: String = "image/png",
): Result<Unit> = saveToGallery(context, displayName, mimeType) { output ->
    val format = when {
        mimeType.equals("image/jpeg", ignoreCase = true) -> Bitmap.CompressFormat.JPEG
        mimeType.equals("image/webp", ignoreCase = true) -> Bitmap.CompressFormat.WEBP_LOSSLESS
        else -> Bitmap.CompressFormat.PNG
    }
    check(bitmap.compress(format, 100, output)) { "位图编码失败" }
}

/**
 * 已经拿到字节流（本地文件或远程图片）时的相册保存，行为与 [saveBitmapToGallery] 一致。
 */
suspend fun saveStreamToGallery(
    context: Context,
    displayName: String,
    mimeType: String,
    write: (OutputStream) -> Unit,
): Result<Unit> = saveToGallery(context, displayName, mimeType, write)

/** `PaperChat-Mermaid-20261119-142530.png` 形式的导出文件名。 */
fun galleryExportFileName(kind: String, timestamp: Long = System.currentTimeMillis()): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(timestamp))
    return "PaperChat-$kind-$stamp.png"
}

/** 去掉路径与非法字符，并补上 MIME 对应的扩展名。 */
fun sanitizeGalleryFileName(displayName: String, mimeType: String): String {
    val cleaned = displayName
        .substringAfterLast('/')
        .substringAfterLast('\\')
        .replace(Regex(GALLERY_NAME_PATTERN), "_")
        .trim()
        .ifBlank { galleryExportFileName("Image") }
    if (GALLERY_FILE_EXTENSION.containsMatchIn(cleaned)) return cleaned
    val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType) ?: "png"
    return "$cleaned.$extension"
}

/**
 * 把位图放进纸色画布：四周 [paddingPx] 留白，长边不超过 [maxSidePx]。
 *
 * 用不透明纸色打底，因此源位图的透明区域会被纸色替换，导出的 PNG 不会出现黑底或透明底。
 */
fun composeFramedBitmap(
    source: Bitmap,
    backgroundColor: Int,
    paddingPx: Int,
    maxSidePx: Int = GalleryMaxBitmapSidePx,
): Bitmap {
    val padding = paddingPx.coerceAtLeast(0)
    val paddedWidth = source.width + padding * 2
    val paddedHeight = source.height + padding * 2
    val longSide = maxOf(paddedWidth, paddedHeight).coerceAtLeast(1)
    val scale = if (maxSidePx > 0) min(1f, maxSidePx.toFloat() / longSide) else 1f

    val width = (paddedWidth * scale).roundToInt().coerceAtLeast(1)
    val height = (paddedHeight * scale).roundToInt().coerceAtLeast(1)
    val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawColor(backgroundColor)

    val offset = (padding * scale).roundToInt()
    val target = Rect(
        offset,
        offset,
        (offset + source.width * scale).roundToInt().coerceAtMost(width),
        (offset + source.height * scale).roundToInt().coerceAtMost(height),
    )
    canvas.drawBitmap(
        source,
        null,
        target,
        Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
    )
    return result
}

private suspend fun saveToGallery(
    context: Context,
    displayName: String,
    mimeType: String,
    write: (OutputStream) -> Unit,
): Result<Unit> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, sanitizeGalleryFileName(displayName, mimeType))
        put(MediaStore.Images.Media.MIME_TYPE, mimeType)
        put(
            MediaStore.Images.Media.RELATIVE_PATH,
            Environment.DIRECTORY_PICTURES + "/" + GALLERY_ALBUM,
        )
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }

    val uri: Uri = runCatching {
        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    }.getOrNull() ?: return@withContext Result.failure(IllegalStateException("无法创建相册条目"))

    try {
        val output = resolver.openOutputStream(uri) ?: error("无法打开相册写入流")
        output.use(write)
        val committed = ContentValues().apply {
            put(MediaStore.Images.Media.IS_PENDING, 0)
        }
        resolver.update(uri, committed, null, null)
        Result.success(Unit)
    } catch (cancel: CancellationException) {
        runCatching { resolver.delete(uri, null, null) }
        throw cancel
    } catch (error: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        Result.failure(error)
    }
}
