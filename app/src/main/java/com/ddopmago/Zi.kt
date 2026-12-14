@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package com.ddopmago

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** 超高清文字图片：按字形边界裁切（无边框），大字号渲染，缩放不模糊 */
object Hd {
    fun render(s: String, tf: Typeface?, px: Int = 2048): Bitmap {
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            textSize = px * 0.8f; typeface = tf ?: Typeface.DEFAULT; color = android.graphics.Color.BLACK
        }
        val r = Rect(); p.getTextBounds(s, 0, s.length, r)
        val m = (maxOf(r.width(), r.height()) * 0.05f).toInt().coerceAtLeast(8)
        val b = Bitmap.createBitmap(maxOf(1, r.width() + 2 * m), maxOf(1, r.height() + 2 * m), Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(android.graphics.Color.WHITE)
        c.drawText(s, (m - r.left).toFloat(), (m - r.top).toFloat(), p)
        return b
    }

    fun save(ctx: Context, s: String, tf: Typeface?) {
        val app = ctx.applicationContext
        Toast.makeText(app, I18n.t("正在保存 PNG…"), Toast.LENGTH_SHORT).show()
        Thread {
            val msg = try {
                Printer.save(app, render(s, tf), "hd_${System.currentTimeMillis() / 1000}.png")
                I18n.f("已保存 {0} 张 PNG 到 ddopmagoX/图片", 1)
            } catch (t: Throwable) { I18n.t("保存失败：") + (t.message ?: "") }
            Handler(Looper.getMainLooper()).post { Toast.makeText(app, msg, Toast.LENGTH_LONG).show() }
        }.start()
    }
}

@Composable
fun ModernInfo(c: Char) {
    val ci = Repo.chars[c]
    Column(Modifier.padding(10.dp).widthIn(max = 260.dp)) {
        Text(I18n.f("凉山拼音：{0}", ci?.py ?: Repo.rom(c) ?: "-"), fontSize = 13.sp)
        if (ci != null && ci.ipa.isNotEmpty()) Text(I18n.f("国际拼音：{0}", ci.ipa), fontSize = 13.sp)
        if (ci != null && ci.mean.isNotEmpty()) Text(I18n.f("释义：{0}", ci.mean), fontSize = 13.sp)
        if (ci != null && ci.cat.isNotEmpty()) Text(I18n.f("类别：{0}", ci.cat), fontSize = 11.sp, color = Color.Gray)
    }
}

@Composable
fun AncInfo(a: Anc?) {
    Column(Modifier.padding(10.dp).widthIn(max = 260.dp)) {
        if (a == null) { Text("（无释义）", fontSize = 13.sp); return@Column }
        Text(a.mean.ifBlank { "（无释义）" }, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Text(I18n.f("{0} 画 · 第{1}页", a.n, a.page), fontSize = 12.sp, color = Color.Gray)
        a.pron.take(3).forEach { Text(it[0] + it[1] + " " + it[2], fontSize = 11.sp) }
    }
}

/** 检字板块文字观看规则：单击 → 文字信息（再单击关闭）；双击 → 全屏超高清 PNG 观看（再双击退出）；长按 → 复制 / 保存高清 PNG */
@Composable
fun ZiTile(ch: String, ancient: Boolean = false, label: String? = null, size: TextUnit = 28.sp, info: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var infoOpen by remember { mutableStateOf(false) }
    var full by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val tf = if (ancient) Fonts.ancientTypeface() else Fonts.typeface()
    Box(
        Modifier.padding(3.dp).clip(RoundedCornerShape(8.dp)).background(Color.White)
            .combinedClickable(onClick = { infoOpen = !infoOpen }, onDoubleClick = { infoOpen = false; full = true }, onLongClick = { infoOpen = false; menu = true })
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (ancient) AncientText(ch, size) else Text(ch, fontSize = size, fontFamily = Fonts.family)
            if (label != null) Text(label, fontSize = 10.sp, color = PyColor, maxLines = 1)
        }
        if (infoOpen) {
            Popup(alignment = Alignment.TopStart, offset = IntOffset(0, 140), properties = PopupProperties(focusable = false)) {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF8E1)), elevation = CardDefaults.cardElevation(6.dp)) {
                    Row(Modifier.padding(start = 10.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (ancient) AncientText(ch, 40.sp) else Text(ch, fontSize = 40.sp, fontFamily = Fonts.family)
                    }
                    info()
                }
            }
        }
    }
    if (full) GlyphHdViewer(ch, tf) { full = false }
    if (menu) {
        AlertDialog(
            onDismissRequest = { menu = false },
            title = { Text("文字") },
            text = { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { if (ancient) AncientText(ch, 64.sp) else Text(ch, fontSize = 64.sp, fontFamily = Fonts.family) } },
            confirmButton = { TextButton(onClick = { Hd.save(ctx, ch, tf); menu = false }) { Text("保存高清 PNG") } },
            dismissButton = { TextButton(onClick = { Clip.copy(ctx, ch); menu = false }) { Text("复制") } }
        )
    }
}

/** 全屏超高清观看：可缩放、平移；再次双击退出 */
@Composable
fun GlyphHdViewer(ch: String, tf: Typeface?, onExit: () -> Unit) {
    val bmp = remember(ch) { Hd.render(ch, tf) }
    var scale by remember { mutableFloatStateOf(1f) }
    var off by remember { mutableStateOf(Offset.Zero) }
    Dialog(onDismissRequest = onExit, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(
            Modifier.fillMaxSize().background(Color.White)
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onExit() }) }
                .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(0.5f, 10f); off += pan } }
        ) {
            Image(
                bitmap = bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, filterQuality = FilterQuality.High,
                modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = off.x, translationY = off.y)
            )
        }
    }
}

// ---------------- 拼音检字表：声母 → 韵母 → 声调 → 文字 ----------------

private class Syl(val ch: Char, val ini: Int, val fin: Int, val tone: Int)

private val SYLS: List<Syl> by lazy {
    (0xA000..0xA48C).mapNotNull { c ->
        val ch = c.toChar()
        val r = Repo.rom(ch) ?: return@mapNotNull null
        val p = YiIme.parse(r)
        if (p != null) Syl(ch, p / 100, (p / 10) % 10, p % 10)
        else YiIme.INI.indexOf(r).takeIf { it > 0 }?.let { Syl(ch, it, -1, 0) }   // 只有声母的字（如 w）
    }
}

@Composable
fun PinyinIndex() {
    var ini by rememberSaveable { mutableIntStateOf(-1) }
    var fin by rememberSaveable { mutableIntStateOf(-2) }   // -2 未选；-1 只有声母
    var tone by rememberSaveable { mutableIntStateOf(-1) }
    val tn = listOf("无声调", "t", "x", "p")
    fun iniName(i: Int) = if (i == 0) I18n.t("零声母") else YiIme.INI[i]
    fun back() { if (tone >= 0) tone = -1 else if (fin != -2) fin = -2 else ini = -1 }
    Column(Modifier.fillMaxSize()) {
        if (ini >= 0) {
            val path = iniName(ini) + (if (fin >= 0) " › " + YiIme.FIN[fin] else "") + (if (tone >= 1) " › " + tn[tone] else "")
            BackBar(path, { back() })
        } else Text("拼音检字表：先选声母，再选韵母，再选声调，找到彝文字", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            item {
                when {
                    ini < 0 -> FlowRow {
                        YiIme.INI.indices.forEach { i ->
                            val n = SYLS.count { it.ini == i }
                            if (n > 0) Column(Modifier.padding(3.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable { ini = i }.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(iniName(i), fontSize = 22.sp, color = Red, fontWeight = FontWeight.Bold)
                                Text("$n", fontSize = 10.sp, color = Color.Gray)
                            }
                        }
                    }
                    fin == -2 -> {
                        val only = SYLS.filter { it.ini == ini && it.fin == -1 }
                        if (only.isNotEmpty()) { SecLabel("只有声母"); FlowRow { only.forEach { s -> ModernTile(s.ch) } } }
                        SecLabel("韵母")
                        FlowRow {
                            YiIme.FIN.indices.forEach { f ->
                                val n = SYLS.count { it.ini == ini && it.fin == f }
                                if (n > 0) Column(Modifier.padding(3.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable { fin = f }.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(iniName(ini).takeIf { ini > 0 }.orEmpty() + YiIme.FIN[f], fontSize = 20.sp, color = Red, fontWeight = FontWeight.Bold)
                                    Text("$n", fontSize = 10.sp, color = Color.Gray)
                                }
                            }
                        }
                    }
                    tone < 0 -> {
                        val here = SYLS.filter { it.ini == ini && it.fin == fin }
                        val plain = here.filter { it.tone == 0 }
                        if (plain.isNotEmpty()) { SecLabel("无声调"); FlowRow { plain.forEach { s -> ModernTile(s.ch) } } }
                        SecLabel("声调")
                        FlowRow {
                            (1..3).forEach { t ->
                                val n = here.count { it.tone == t }
                                if (n > 0) Column(Modifier.padding(3.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable { tone = t }.padding(horizontal = 18.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(tn[t], fontSize = 22.sp, color = Red, fontWeight = FontWeight.Bold)
                                    Text("$n", fontSize = 10.sp, color = Color.Gray)
                                }
                            }
                        }
                    }
                    else -> FlowRow { SYLS.filter { it.ini == ini && it.fin == fin && it.tone == tone }.forEach { s -> ModernTile(s.ch) } }
                }
            }
        }
    }
}

@Composable
private fun SecLabel(s: String) { Text(s, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Red, modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) }

@Composable
fun ModernTile(c: Char) {
    ZiTile(c.toString(), false, Repo.annot(c)) { ModernInfo(c) }
}
