package com.andytransport.tuxing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// MARK: - 规划图（多图列表；用户从相册选图，只存本机私有目录，不上传、不进安装包）

data class PlanMapItem(
    val id: String,
    val name: String,
    val pixelW: Int,
    val pixelH: Int,
    val bytes: Long,
    val createdAt: Long
)

object PlanMapStore {
    private fun dir(context: Context): File {
        val d = File(context.filesDir, "planmap")
        if (!d.exists()) d.mkdirs()
        return d
    }

    private fun indexFile(context: Context) = File(dir(context), "index.json")
    fun file(context: Context, id: String) = File(dir(context), "$id.img")
    fun thumb(context: Context, id: String) = File(dir(context), "$id-thumb.jpg")

    fun loadIndex(context: Context): List<PlanMapItem> {
        return try {
            val f = indexFile(context)
            if (!f.exists()) return emptyList()
            val arr = JSONArray(f.readText(Charsets.UTF_8))
            val out = ArrayList<PlanMapItem>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val item = PlanMapItem(
                    id = o.optString("id"),
                    name = o.optString("name", "规划图"),
                    pixelW = o.optInt("pixelW"),
                    pixelH = o.optInt("pixelH"),
                    bytes = o.optLong("bytes"),
                    createdAt = o.optLong("createdAt")
                )
                if (item.id.isNotEmpty() && file(context, item.id).exists()) out.add(item)
            }
            out.sortedByDescending { it.createdAt }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveIndex(context: Context, items: List<PlanMapItem>) {
        try {
            val arr = JSONArray()
            for (item in items) {
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("name", item.name)
                    put("pixelW", item.pixelW)
                    put("pixelH", item.pixelH)
                    put("bytes", item.bytes)
                    put("createdAt", item.createdAt)
                })
            }
            indexFile(context).writeText(arr.toString(), Charsets.UTF_8)
        } catch (_: Throwable) {
        }
    }

    private fun displayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "规划图"
        } catch (_: Throwable) {
            "规划图"
        }
    }

    private fun readBytes(context: Context, uri: Uri): ByteArray? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyExifOrientation(context: Context, uri: Uri, bitmap: Bitmap): Bitmap {
        return try {
            val orientation = context.contentResolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> return bitmap
            }
            val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            if (rotated != bitmap) bitmap.recycle()
            rotated
        } catch (_: Throwable) {
            bitmap
        }
    }

    private fun decodeSampled(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (maxOf(w, h) / 2 >= maxDim) {
                sample *= 2; w /= 2; h /= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            if (bmp == null) null else applyExifOrientation(context, uri, bmp)
        } catch (_: Throwable) {
            null
        }
    }

    /// 读取相册图片并落盘（原图字节 + 缩略图）。失败抛异常（界面提示）。
    fun add(context: Context, uri: Uri): PlanMapItem {
        val bytes = readBytes(context, uri) ?: throw IllegalStateException("这张图片打不开")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IllegalStateException("这张图片打不开")
        val thumb = decodeSampled(context, uri, 512) ?: throw IllegalStateException("这张图片打不开")
        val id = UUID.randomUUID().toString()
        val dir = dir(context)
        File(dir, "$id.img").writeBytes(bytes)
        try {
            File(dir, "$id-thumb.jpg").outputStream().use { out ->
                thumb.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
        } catch (_: Throwable) {
        }
        thumb.recycle()
        val item = PlanMapItem(
            id = id,
            name = displayName(context, uri),
            pixelW = bounds.outWidth,
            pixelH = bounds.outHeight,
            bytes = bytes.size.toLong(),
            createdAt = System.currentTimeMillis()
        )
        val items = ArrayList(loadIndex(context))
        items.add(0, item)
        saveIndex(context, items)
        return item
    }

    fun delete(context: Context, item: PlanMapItem) {
        try {
            file(context, item.id).delete()
            thumb(context, item.id).delete()
        } catch (_: Throwable) {
        }
        saveIndex(context, loadIndex(context).filter { it.id != item.id })
    }

    /// 解码查看用位图（最大边约 maxDim，控制内存；EXIF 旋转已应用）。
    fun loadForViewer(context: Context, item: PlanMapItem, maxDim: Int = 2048): Bitmap? {
        return try {
            val f = file(context, item.id)
            if (!f.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, bounds)
            var sample = 1
            var w = bounds.outWidth
            var h = bounds.outHeight
            while (maxOf(w, h) / 2 >= maxDim) {
                sample *= 2; w /= 2; h /= 2
            }
            val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            if (bmp == null) null else {
                try {
                    val exif = ExifInterface(f.absolutePath)
                    val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                    val matrix = Matrix()
                    when (orientation) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                        else -> bmp
                    }
                    if (!matrix.isIdentity) {
                        val rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                        if (rotated != bmp) bmp.recycle()
                        rotated
                    } else {
                        bmp
                    }
                } catch (_: Throwable) {
                    bmp
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun thumbBitmap(context: Context, id: String): ImageBitmap? {
        return try {
            val f = thumb(context, id)
            if (!f.exists()) return null
            BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap()
        } catch (_: Throwable) {
            null
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private val planDateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

@Composable
fun PlanMapContent(store: TuxingStore) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<PlanMapItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<PlanMapItem?>(null) }

    fun reload() {
        scope.launch {
            items = withContext(Dispatchers.IO) { PlanMapStore.loadIndex(context) }
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                errorText = null
                try {
                    withContext(Dispatchers.IO) { PlanMapStore.add(context, uri) }
                } catch (e: Exception) {
                    errorText = "添加失败：${e.message ?: "这张图片打不开"}"
                }
                reload()
            }
        }
    }

    // 悬浮「添加图片」胶囊触发系统相册选择器（Android Photo Picker，零存储权限）。
    LaunchedEffect(store.planAddTrigger) {
        if (store.planAddTrigger > 0) {
            store.planAddTrigger = 0
            runCatching {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                BasicText(
                    "从相册选入铁路规划图等图片，多图列表管理；只保存在本机 App 私有目录，不上传、不进安装包。",
                    style = textStyle(p.textSecondary, 12f, lineHeight = 17f)
                )
            }
            if (errorText != null) {
                item {
                    SolidCard(padding = 12.dp) {
                        BasicText(errorText ?: "", style = textStyle(p.red, 13f, lineHeight = 18f))
                    }
                }
            }
            if (!loading && items.isEmpty()) {
                item {
                    EmptyCard(
                        "还没有规划图",
                        "点右上角「添加图片」从相册选入图片。支持多张，随时点开双指缩放查看。"
                    )
                }
            }
            if (items.isNotEmpty()) {
                item {
                    BasicText("共 ${items.size} 张 · 仅存本机私有目录", style = textStyle(p.textSecondary, 12f))
                }
                items(items, key = { it.id }) { item ->
                    PlanMapCard(
                        item = item,
                        context = context,
                        onClick = { store.planViewerId = item.id },
                        onDelete = { pendingDelete = item }
                    )
                }
            }
        }

        // 删除确认（实色弹层，内容层内无 backdrop 采样）
        val del = pendingDelete
        if (del != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.42f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                        pendingDelete = null
                    }
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                SolidCard(
                    modifier = Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
                    corner = 16.dp
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        BasicText("删除这张规划图？", style = textStyle(p.textPrimary, 16f, FontWeight.Bold))
                        BasicText(
                            "「${del.name}」将从本机私有目录中删除，无法恢复。",
                            style = textStyle(p.textSecondary, 13f, lineHeight = 18f)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Spacer(Modifier.weight(1f))
                            GlassButton(onClick = { pendingDelete = null }) {
                                BasicText("取消", style = textStyle(p.textSecondary, 13f, FontWeight.SemiBold))
                            }
                            GlassButton(
                                onClick = {
                                    pendingDelete = null
                                    scope.launch {
                                        withContext(Dispatchers.IO) { PlanMapStore.delete(context, del) }
                                        reload()
                                    }
                                },
                                tone = GlassTone.SELECTED
                            ) {
                                BasicText("删除", style = textStyle(p.red, 13f, FontWeight.Bold))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanMapCard(
    item: PlanMapItem,
    context: Context,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalPalette.current
    val thumb by produceState<ImageBitmap?>(initialValue = null, item.id) {
        value = withContext(Dispatchers.IO) { PlanMapStore.thumbBitmap(context, item.id) }
    }
    SolidCard(modifier = Modifier, padding = 12.dp) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 96.dp, height = 72.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(p.inner),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp,
                        contentDescription = item.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    GlyphIcon(Glyph.IMAGE, p.textMuted, 22.dp)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                BasicText(
                    item.name,
                    style = textStyle(p.textPrimary, 14f, FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    "${item.pixelW} × ${item.pixelH} · ${formatBytes(item.bytes)}",
                    style = textStyle(p.textSecondary, 12f)
                )
                BasicText(
                    planDateFmt.format(Date(item.createdAt)),
                    style = textStyle(p.textMuted, 11f)
                )
            }
            GlassButton(onClick = onDelete, horizontalPadding = 10.dp, verticalPadding = 6.dp) {
                BasicText("删除", style = textStyle(p.red, 12f, FontWeight.SemiBold))
            }
        }
    }
}

// MARK: - 全屏看图浮层（双指缩放 / 拖动，盖过底部导航栏）

@Composable
fun PlanMapViewerOverlay(store: TuxingStore) {
    val p = LocalPalette.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val id = store.planViewerId ?: return
    val item = remember(id) { PlanMapStore.loadIndex(context).firstOrNull { it.id == id } }

    val bitmap by produceState<ImageBitmap?>(initialValue = null, id) {
        value = withContext(Dispatchers.IO) {
            item?.let { PlanMapStore.loadForViewer(context, it)?.asImageBitmap() }
        }
    }
    var scale by remember(id) { mutableFloatStateOf(1f) }
    var offset by remember(id) { mutableStateOf(Offset.Zero) }
    var boxSize by remember(id) { mutableStateOf(IntSize.Zero) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = item?.name ?: "规划图",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { boxSize = it }
                    .pointerInput(id) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (scale * zoom).coerceIn(1f, 8f)
                            val maxX = (newScale - 1f) * boxSize.width / 2f
                            val maxY = (newScale - 1f) * boxSize.height / 2f
                            val newOffset = if (newScale <= 1.001f) Offset.Zero else Offset(
                                (offset.x + pan.x).coerceIn(-maxX, maxX),
                                (offset.y + pan.y).coerceIn(-maxY, maxY)
                            )
                            scale = newScale
                            offset = newOffset
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        } else {
            BasicText(
                "正在打开图片…",
                style = textStyle(Color.White.copy(alpha = 0.8f), 14f),
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // 顶栏：关闭 + 文件名 + 缩放倍率
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GlassSurface(
                modifier = Modifier.size(40.dp),
                shape = RoundedCornerShape(50),
                tone = GlassTone.NEUTRAL,
                onClick = { store.planViewerId = null }
            ) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    GlyphIcon(Glyph.CLOSE, Color.White, 17.dp, strokeWidth = 1.9.dp)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    item?.name ?: "规划图",
                    style = textStyle(Color.White, 15f, FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                BasicText(
                    "双指缩放 · 拖动查看 · 本机私有目录",
                    style = textStyle(Color.White.copy(alpha = 0.72f), 11f)
                )
            }
            if (scale > 1.01f) {
                BasicText(
                    String.format(Locale.US, "%.1f×", scale),
                    style = textStyle(Color.White, 12f, FontWeight.SemiBold, mono = true),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }
    }
}
