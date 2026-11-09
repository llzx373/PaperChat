package com.paperchat.feature.chat

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.paperchat.data.AttachmentEntity
import com.paperchat.data.AttachmentKind
import com.paperchat.data.attachments.DraftAttachment
import com.paperchat.ui.theme.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

@Composable
fun DraftAttachmentStrip(
    drafts: List<DraftAttachment>,
    busy: Boolean,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (drafts.isEmpty() && !busy) return
    val colors = PaperTheme.colors

    Column(modifier = modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)) {
        if (busy) {
            Text(
                text = "正在读取附件…",
                style = MaterialTheme.typography.bodySmall,
                color = colors.inkTertiary,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            drafts.forEach { draft ->
                DraftAttachmentCard(draft = draft, onRemove = { onRemove(draft.id) })
            }
        }
    }
}

@Composable
private fun DraftAttachmentCard(
    draft: DraftAttachment,
    onRemove: () -> Unit,
) {
    val colors = PaperTheme.colors
    val shape = RoundedCornerShape(10.dp)

    if (AttachmentKind.isImage(draft.kind)) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(shape)
                .background(colors.wash),
        ) {
            AsyncImage(
                model = File(draft.sendPath ?: draft.localPath),
                contentDescription = draft.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .minimumInteractiveComponentSize()
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(role = Role.Button, onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除附件 ${draft.fileName}",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp),
                )
            }
        }
    } else {
        Row(
            modifier = Modifier
                .widthIn(max = 190.dp)
                .clip(shape)
                .background(colors.wash.copy(alpha = 0.65f))
                .padding(start = 8.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Rounded.Description,
                contentDescription = null,
                tint = colors.accent,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(7.dp))
            Column(Modifier.weight(1f, fill = false)) {
                Text(
                    text = draft.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatFileSize(draft.sizeBytes),
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                    color = colors.inkTertiary,
                )
            }
            IconButton(onClick = onRemove) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "移除附件 ${draft.fileName}",
                    tint = colors.inkTertiary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
fun MessageAttachmentList(
    attachments: List<AttachmentEntity>,
    onOpen: (AttachmentEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (attachments.isEmpty()) return
    val images = attachments.filter { AttachmentKind.isImage(it.kind) }
    val documents = attachments.filterNot { AttachmentKind.isImage(it.kind) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (images.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                images.forEach { attachment ->
                    val shape = RoundedCornerShape(12.dp)
                    AsyncImage(
                        model = File(attachment.sendPath ?: attachment.localPath),
                        contentDescription = attachment.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(width = 142.dp, height = 100.dp)
                            .clip(shape)
                            .background(PaperTheme.colors.wash)
                            .clickable(role = Role.Button) { onOpen(attachment) },
                    )
                }
            }
        }

        documents.forEach { attachment ->
            DocumentAttachmentRow(attachment = attachment, onClick = { onOpen(attachment) })
        }
    }
}

@Composable
private fun DocumentAttachmentRow(
    attachment: AttachmentEntity,
    onClick: () -> Unit,
) {
    val colors = PaperTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(colors.wash.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = Icons.Rounded.Description,
            contentDescription = null,
            tint = colors.accent,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = attachment.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = buildString {
                    append(formatFileSize(attachment.sizeBytes))
                    if (attachment.textTruncated) append(" · 内容已截断")
                },
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 10.sp),
                color = colors.inkTertiary,
            )
        }
    }
}

@Composable
fun AttachmentViewerDialog(
    attachment: AttachmentEntity,
    onDismiss: () -> Unit,
) {
    if (AttachmentKind.isImage(attachment.kind)) {
        ImageAttachmentDialog(attachment = attachment, onDismiss = onDismiss)
    } else {
        DocumentAttachmentDialog(attachment = attachment, onDismiss = onDismiss)
    }
}

@Composable
fun ImageAttachmentDialog(
    attachment: AttachmentEntity,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saveStatus by remember(attachment.id) { mutableStateOf<Boolean?>(null) }
    var saving by remember(attachment.id) { mutableStateOf(false) }

    LaunchedEffect(saveStatus) {
        if (saveStatus != null) {
            kotlinx.coroutines.delay(1500)
            saveStatus = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xEE0B0A09)),
        ) {
            ZoomableImage(
                model = attachment.localPath,
                description = attachment.fileName,
                modifier = Modifier.fillMaxSize(),
            )

            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 36.dp, end = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                saveStatus?.let { saved ->
                    Text(
                        text = if (saved) "已保存到相册" else "保存失败",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.padding(end = 6.dp),
                    )
                }
                IconButton(
                    enabled = !saving,
                    onClick = {
                        scope.launch {
                            saving = true
                            saveStatus = runCatching {
                                saveImageToGallery(context, attachment)
                            }.getOrDefault(false)
                            saving = false
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = "保存到相册",
                        tint = Color.White,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = Color.White,
                    )
                }
            }

            Text(
                text = attachment.fileName,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 30.dp, start = 24.dp, end = 24.dp),
            )
        }
    }
}

@Composable
private fun ZoomableImage(
    model: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    var scale by remember(model) { mutableFloatStateOf(1f) }
    var offsetX by remember(model) { mutableFloatStateOf(0f) }
    var offsetY by remember(model) { mutableFloatStateOf(0f) }
    val imageModel = if (
        model.startsWith("http://") ||
        model.startsWith("https://") ||
        model.startsWith("data:image/")
    ) {
        model
    } else {
        File(model)
    }

    Box(
        modifier = modifier
            .pointerInput(model) {
                detectTransformGestures { _, pan, zoom, _ ->
                    scale = (scale * zoom).coerceIn(1f, 5f)
                    if (scale > 1f) {
                        offsetX += pan.x
                        offsetY += pan.y
                    } else {
                        offsetX = 0f
                        offsetY = 0f
                    }
                }
            }
            .pointerInput(model) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(
            model = imageModel,
            contentDescription = description,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offsetX
                    translationY = offsetY
                },
        )
    }
}

@Composable
private fun DocumentAttachmentDialog(
    attachment: AttachmentEntity,
    onDismiss: () -> Unit,
) {
    val colors = PaperTheme.colors
    val text = attachment.extractedText.orEmpty()

    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(colors.paperElevated)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = null,
                    tint = colors.accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = attachment.fileName,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        tint = colors.inkTertiary,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (text.isBlank()) {
                Text(
                    text = "没有可预览的文本",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                )
            } else {
                SelectionContainer {
                    Text(
                        text = if (attachment.textTruncated) {
                            "$text\n\n[内容已截断，仅保留前 40,000 字]"
                        } else {
                            text
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                        modifier = Modifier
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}

private suspend fun saveImageToGallery(
    context: Context,
    attachment: AttachmentEntity,
): Boolean = withContext(Dispatchers.IO) {
    val path = attachment.sendPath ?: attachment.localPath
    val file = File(path)
    val response = if (!file.exists()) {
        val scheme = runCatching { java.net.URI(path).scheme }.getOrNull()
        if (!scheme.equals("http", true) && !scheme.equals("https", true)) {
            return@withContext false
        }
        okhttp3.OkHttpClient.Builder()
            .connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
            .newCall(okhttp3.Request.Builder().url(path).get().build())
            .execute()
            .let {
                if (it.isSuccessful) {
                    it
                } else {
                    it.close()
                    return@withContext false
                }
            }
    } else {
        null
    }

    try {
        val mimeType = response?.body?.contentType()?.toString()
            ?.substringBefore(';')
            ?.takeIf { it.startsWith("image/") }
            ?: attachment.mimeType.takeIf { it.startsWith("image/") }
            ?: "image/jpeg"
        val extension = android.webkit.MimeTypeMap.getSingleton()
            .getExtensionFromMimeType(mimeType) ?: "jpg"
        val base = attachment.fileName.ifBlank { "paperchat" }
            .replace(Regex("(?i)\\.(png|jpe?g|webp|gif|heic|heif)$"), "")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .ifBlank { "paperchat" }
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$base.$extension")
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            put(
                MediaStore.Images.Media.RELATIVE_PATH,
                Environment.DIRECTORY_PICTURES + "/PaperChat",
            )
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }

        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext false
        val saved = runCatching {
            resolver.openOutputStream(uri)?.use { output ->
                if (file.exists()) {
                    file.inputStream().use { input -> input.copyTo(output) }
                } else {
                    response?.body?.byteStream()?.use { input -> input.copyTo(output) }
                        ?: error("无法读取远程图片")
                }
            } != null
        }.getOrDefault(false)

        if (saved) {
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            resolver.delete(uri, null, null)
        }
        saved
    } finally {
        response?.close()
    }
}

fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${(bytes / 1024.0).roundToInt()} KB"
    else -> "$bytes B"
}
