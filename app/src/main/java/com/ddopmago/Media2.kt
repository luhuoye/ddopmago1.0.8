@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as ACanvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ================= 录音机：手动 / 定时 / 隔时 / 条件（连点三次屏幕）=================

@Composable
fun RecorderApp() {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var rec by remember { mutableStateOf<MediaRecorder?>(null) }
    var recording by remember { mutableStateOf(false) }
    var secs by remember { mutableIntStateOf(0) }
    var msg by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    var hh by remember { mutableIntStateOf(8) }
    var mm by remember { mutableIntStateOf(0) }
    var durMin by remember { mutableIntStateOf(1) }
    var gap by remember { mutableIntStateOf(60) }
    var len by remember { mutableIntStateOf(10) }
    var times by remember { mutableIntStateOf(3) }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val granted = remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted.value = it }
    val taps = remember { ArrayList<Long>() }

    fun startRec(): Boolean {
        if (recording) return true
        if (!granted.value) { perm.launch(Manifest.permission.RECORD_AUDIO); return false }
        return try {
            val f = File(Dirs.sub(ctx, "录音"), "rec_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".m4a")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setOutputFile(f.absolutePath)
            r.prepare(); r.start()
            rec = r; recording = true; secs = 0; true
        } catch (e: Throwable) { msg = e.message ?: "无法录音"; false }
    }
    fun stopRec() {
        try { rec?.stop() } catch (_: Throwable) {}
        try { rec?.release() } catch (_: Throwable) {}
        rec = null; recording = false; tick++
    }
    DisposableEffect(Unit) {
        val r = object : Runnable { override fun run() { if (recording) secs++; handler.postDelayed(this, 1000) } }
        handler.postDelayed(r, 1000)
        onDispose { handler.removeCallbacksAndMessages(null); stopRec() }
    }
    val files = remember(tick) { Dirs.sub(ctx, "录音").listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList() }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab, containerColor = Color.White) {
            listOf("手动", "定时", "隔时", "条件").forEachIndexed { i, n -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(n) }) }
        }
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            androidx.compose.material3.Text((if (recording) "● " else "○ ") + "%02d:%02d".format(secs / 60, secs % 60), fontSize = 28.sp, color = if (recording) Red else Color.Gray, fontWeight = FontWeight.Bold)
            when (tab) {
                0 -> Button(onClick = { if (recording) stopRec() else startRec() }) { Text(if (recording) "停止录音" else "开始录音") }
                1 -> {
                    Text("定时录音：到设定的时间自动开始，录到设定的时长后停止（需要保持软件在前台）", fontSize = 12.sp, color = Color.Gray)
                    Stepper("开始时间（时）", hh, 0, 23) { hh = it }
                    Stepper("开始时间（分）", mm, 0, 59) { mm = it }
                    Stepper("录音时长（分钟）", durMin, 1, 600) { durMin = it }
                    Button(onClick = {
                        val c = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hh); set(Calendar.MINUTE, mm); set(Calendar.SECOND, 0) }
                        if (c.timeInMillis <= System.currentTimeMillis()) c.add(Calendar.DAY_OF_YEAR, 1)
                        handler.removeCallbacksAndMessages(null)
                        handler.postDelayed({ if (startRec()) handler.postDelayed({ stopRec() }, durMin * 60000L) }, c.timeInMillis - System.currentTimeMillis())
                        msg = I18n.f("将在 {0} 开始录音", "%02d:%02d".format(hh, mm))
                    }) { Text("设定") }
                }
                2 -> {
                    Text("隔时录音：每隔一段时间录一次，可设置间隔、每次时长和录音次数（需要保持软件在前台）", fontSize = 12.sp, color = Color.Gray)
                    Stepper("间隔（秒）", gap, 1, 86400) { gap = it }
                    Stepper("每次时长（秒）", len, 1, 3600) { len = it }
                    Stepper("录音次数", times, 1, 100) { times = it }
                    Button(onClick = {
                        handler.removeCallbacksAndMessages(null)
                        var go: (Int) -> Unit = {}
                        go = { i -> if (i < times && startRec()) handler.postDelayed({ stopRec(); handler.postDelayed({ go(i + 1) }, gap * 1000L) }, len * 1000L) }
                        go(0)
                        msg = "隔时录音已开始"
                    }) { Text("开始") }
                }
                else -> {
                    Text("条件录音：在下面的区域里连点三次，开始或停止录音", fontSize = 12.sp, color = Color.Gray)
                    Box(
                        Modifier.fillMaxWidth().height(160.dp).background(if (recording) Color(0xFFFFCDD2) else Color(0xFFFFF3E0))
                            .pointerInput(Unit) {
                                detectTapGestures {
                                    val now = System.currentTimeMillis()
                                    taps.add(now); while (taps.size > 3) taps.removeAt(0)
                                    if (taps.size == 3 && now - taps[0] < 1500) { taps.clear(); if (recording) stopRec() else startRec() }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) { Text(if (recording) "录音中，连点三次停止" else "连点三次开始录音", fontSize = 16.sp) }
                }
            }
            if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp)
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            items(files, key = { it.absolutePath }) { f ->
                AppCard(Modifier.clickable { FS.view(ctx, f) }) {
                    Row(Modifier.padding(start = 14.dp, top = 4.dp, bottom = 4.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(f.name, fontSize = 14.sp, maxLines = 1); Text(FS.size(f), fontSize = 10.sp, color = Color.Gray) }
                        TextButton(onClick = { FS.share(ctx, f) }) { Text("分享") }
                        TextButton(onClick = { f.delete(); tick++ }) { Text("删除", color = Red) }
                    }
                }
            }
        }
    }
}

@Composable
fun Stepper(label: String, v: Int, lo: Int, hi: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = { onChange((v - 1).coerceIn(lo, hi)) }) { Text("－") }
        androidx.compose.material3.Text("$v", fontSize = 16.sp, modifier = Modifier.widthIn(min = 44.dp))
        TextButton(onClick = { onChange((v + 1).coerceIn(lo, hi)) }) { Text("＋") }
    }
}

// ================= 裁剪：在图片/PDF 页上画方框或圆，依次单独保存 =================

private class Shape(val l: Float, val t: Float, val r: Float, val b: Float, val circle: Boolean)

private fun cropShape(src: Bitmap, s: Shape, jpg: Boolean): Bitmap {
    val x = (s.l * src.width).toInt().coerceIn(0, src.width - 1); val y = (s.t * src.height).toInt().coerceIn(0, src.height - 1)
    val w = ((s.r - s.l) * src.width).toInt().coerceIn(1, src.width - x); val h = ((s.b - s.t) * src.height).toInt().coerceIn(1, src.height - y)
    val piece = Bitmap.createBitmap(src, x, y, w, h)
    if (!s.circle) return piece
    val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = ACanvas(out)
    if (jpg) c.drawColor(android.graphics.Color.WHITE)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val layer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val lc = ACanvas(layer)
    lc.drawOval(RectF(0f, 0f, w.toFloat(), h.toFloat()), p)
    p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
    lc.drawBitmap(piece, 0f, 0f, p)
    c.drawBitmap(layer, 0f, 0f, null)
    return out
}

private fun encode(b: Bitmap, jpg: Boolean): ByteArray {
    val o = ByteArrayOutputStream()
    if (jpg) {
        val w = Bitmap.createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888); val c = ACanvas(w); c.drawColor(android.graphics.Color.WHITE); c.drawBitmap(b, 0f, 0f, null)
        w.compress(Bitmap.CompressFormat.JPEG, 95, o)
    } else b.compress(Bitmap.CompressFormat.PNG, 100, o)
    return o.toByteArray()
}

@Composable
fun CropApp() {
    val ctx = LocalContext.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var pdfFile by remember { mutableStateOf<File?>(null) }
    var page by remember { mutableIntStateOf(0) }
    var pages by remember { mutableIntStateOf(0) }
    val shapes = remember { mutableStateListOf<Shape>() }
    var circle by remember { mutableStateOf(false) }
    var fmt by rememberSaveable { mutableStateOf("png") }
    var drag by remember { mutableStateOf<Pair<Offset, Offset>?>(null) }
    var msg by remember { mutableStateOf("") }
    val stamp = remember { SimpleDateFormat("MMddHHmmss", Locale.US).format(Date()) }

    fun loadPage(f: File, i: Int) {
        val pr = DocIO.pdfPages(f) ?: return
        try { pages = pr.first.pageCount; bmp = DocIO.renderPdfPage(pr.first, i.coerceIn(0, pages - 1), 1400) } finally { try { pr.first.close(); pr.second.close() } catch (_: Throwable) {} }
    }
    fun decode(uri: Uri): Bitmap? = try { ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } } catch (_: Throwable) { null }

    val pickImg = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) { pdfFile = null; bmp = decode(u); shapes.clear(); msg = if (bmp == null) "无法打开图片" else "" }
    }
    val pickPdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) Dirs.copyIn(ctx, u, "文档")?.let { f -> pdfFile = f; page = 0; shapes.clear(); loadPage(f, 0) }
    }
    val pickMore = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { us ->
        // 批量：对其他图片做相同的裁剪（按比例）
        var n = 0
        us.forEachIndexed { k, u -> decode(u)?.let { b -> n += saveShapes(ctx, listOf(b), shapes.toList(), fmt, "批量${k + 1}_$stamp") } }
        msg = I18n.f("已保存 {0} 个文件", n)
    }
    fun save(all: List<Bitmap>, tag: String) { msg = I18n.f("已保存 {0} 个文件", saveShapes(ctx, all, shapes.toList(), fmt, tag)) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { pickImg.launch(arrayOf("image/*")) }) { Text("选择图片") }
            Button(onClick = { pickPdf.launch(arrayOf("application/pdf")) }) { Text("选择 PDF") }
        }
        val b = bmp
        if (b != null) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(selected = !circle, onClick = { circle = false }, label = { Text("方框") })
                FilterChip(selected = circle, onClick = { circle = true }, label = { Text("圆") })
                TextButton(onClick = { if (shapes.isNotEmpty()) shapes.removeAt(shapes.size - 1) }) { Text("撤销") }
                TextButton(onClick = { shapes.clear() }) { Text("清除") }
                listOf("png", "jpg", "docx", "pdf").forEach { f -> FilterChip(selected = fmt == f, onClick = { fmt = f }, label = { Text(f) }) }
            }
            Box(Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height)) {
                Image(b.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
                Canvas(
                    Modifier.fillMaxSize().pointerInput(circle) {
                        var start = Offset.Zero
                        detectDragGestures(
                            onDragStart = { o -> start = o; drag = o to o },
                            onDrag = { ch, _ -> drag = start to ch.position },
                            onDragEnd = {
                                drag?.let { (a, c) ->
                                    val w = size.width.toFloat(); val h = size.height.toFloat()
                                    val l = minOf(a.x, c.x) / w; val r = maxOf(a.x, c.x) / w; val t = minOf(a.y, c.y) / h; val bt = maxOf(a.y, c.y) / h
                                    if (r - l > 0.02f && bt - t > 0.02f) shapes.add(Shape(l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), bt.coerceIn(0f, 1f), circle))
                                }
                                drag = null
                            }
                        )
                    }
                ) {
                    val all = shapes.map { it } 
                    all.forEachIndexed { i, s ->
                        val tl = Offset(s.l * size.width, s.t * size.height); val sz = Size((s.r - s.l) * size.width, (s.b - s.t) * size.height)
                        if (s.circle) drawOval(Color.Red, tl, sz, style = DStroke(width = 4f)) else drawRect(Color.Red, tl, sz, style = DStroke(width = 4f))
                    }
                    drag?.let { (a, c) ->
                        val tl = Offset(minOf(a.x, c.x), minOf(a.y, c.y)); val sz = Size(kotlin.math.abs(a.x - c.x), kotlin.math.abs(a.y - c.y))
                        if (circle) drawOval(Color(0xFFFFB300), tl, sz, style = DStroke(width = 3f)) else drawRect(Color(0xFFFFB300), tl, sz, style = DStroke(width = 3f))
                    }
                }
            }
            Text(I18n.f("已框选 {0} 处。依次保存为单独的文件。", shapes.size), fontSize = 12.sp, color = Color.Gray)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { save(listOf(b), "裁剪_$stamp") }, enabled = shapes.isNotEmpty()) { Text("保存") }
                OutlinedButton(onClick = { pickMore.launch(arrayOf("image/*")) }, enabled = shapes.isNotEmpty()) { Text("批量裁剪其他图片") }
            }
            pdfFile?.let { f ->
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { if (page > 0) { page--; loadPage(f, page) } }, enabled = page > 0) { Text("上一页") }
                    Text("${page + 1} / $pages")
                    TextButton(onClick = { if (page < pages - 1) { page++; loadPage(f, page) } }, enabled = page < pages - 1) { Text("下一页") }
                    OutlinedButton(onClick = {
                        // 批量：对每一页做相同的裁剪（PDF 默认保存为 PDF）
                        val pr = DocIO.pdfPages(f)
                        if (pr != null) try { save((0 until pr.first.pageCount).map { DocIO.renderPdfPage(pr.first, it, 1400) }, "全部页_$stamp") } finally { try { pr.first.close(); pr.second.close() } catch (_: Throwable) {} }
                    }, enabled = shapes.isNotEmpty()) { Text("全部页批量裁剪") }
                }
            }
        }
        if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp)
        Text("默认保存为 PNG；PDF 文件默认可选保存为 PDF。保存位置：ddopmagoX/裁剪。", fontSize = 11.sp, color = Color.Gray)
    }
}

/** 把 shapes 里的每个区域依次裁出来保存（按顺序命名）。png/jpg：每处一个文件；pdf：一个文件每处一页；docx：一个文件每处一张图。返回保存的文件数 */
private fun saveShapes(ctx: android.content.Context, srcs: List<Bitmap>, shapes: List<Shape>, fmt: String, tag: String): Int {
    val dir = Dirs.sub(ctx, "裁剪")
    val pieces = ArrayList<Bitmap>()
    srcs.forEach { s -> shapes.forEach { sh -> pieces.add(cropShape(s, sh, fmt == "jpg")) } }
    if (pieces.isEmpty()) return 0
    return when (fmt) {
        "pdf" -> {
            val doc = PdfDocument()
            pieces.forEachIndexed { i, p ->
                val pg = doc.startPage(PdfDocument.PageInfo.Builder(p.width, p.height, i + 1).create())
                pg.canvas.drawColor(android.graphics.Color.WHITE); pg.canvas.drawBitmap(p, 0f, 0f, null); doc.finishPage(pg)
            }
            FileOutputStream(FS.unique(dir, "$tag.pdf")).use { doc.writeTo(it) }; doc.close(); 1
        }
        "docx" -> { DocIO.writeDocxImages(FS.unique(dir, "$tag.docx"), pieces.map { encode(it, false) }); 1 }
        else -> {
            val ext = if (fmt == "jpg") "jpg" else "png"
            pieces.forEachIndexed { i, p -> FS.unique(dir, tag + "_" + (i + 1).toString().padStart(2, '0') + "." + ext).writeBytes(encode(p, fmt == "jpg")) }
            pieces.size
        }
    }
}
