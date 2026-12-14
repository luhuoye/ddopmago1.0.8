@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.ddopmago

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.github.junrar.Junrar
import org.apache.commons.compress.archivers.sevenz.SevenZFile
import org.apache.commons.compress.archivers.sevenz.SevenZOutputFile
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

object FS {
    val CATS = listOf("全部", "图片", "视频", "文档", "压缩包", "音频", "hmo", "ddop", "其他")

    fun all(ctx: Context): List<File> = Dirs.root(ctx).walkTopDown().filter { it.isFile }.toList()

    fun cat(f: File): String = when (f.extension.lowercase()) {
        "png", "jpg", "jpeg", "gif", "webp", "bmp" -> "图片"
        "mp4", "avi", "mkv", "mov", "wmv", "3gp", "webm", "flv" -> "视频"
        "doc", "docx", "xls", "xlsx", "ppt", "pptx", "pdf", "txt", "csv", "epub", "mobi", "azw3", "azw" -> "文档"
        "zip", "rar", "7z", "tar", "gz", "tgz" -> "压缩包"
        "mp3", "wma", "wav", "ogg", "aac", "flac", "m4a" -> "音频"
        "hmo" -> "hmo"
        "ddop" -> "ddop"
        else -> "其他"
    }

    fun mime(f: File): String = when (f.extension.lowercase()) {
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "gif" -> "image/gif"; "webp" -> "image/webp"
        "mp4" -> "video/mp4"; "mkv" -> "video/x-matroska"; "avi" -> "video/x-msvideo"; "mov" -> "video/quicktime"
        "mp3" -> "audio/mpeg"; "wav" -> "audio/wav"; "ogg" -> "audio/ogg"; "pdf" -> "application/pdf"
        "txt", "csv" -> "text/plain"; "zip" -> "application/zip"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        else -> "*/*"
    }

    fun size(f: File): String { val b = f.length(); return if (b < 1024) "$b B" else if (b < 1048576) "${b / 1024} KB" else String.format(Locale.US, "%.1f MB", b / 1048576.0) }

    fun uri(ctx: Context, f: File) = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)

    fun view(ctx: Context, f: File) {
        try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri(ctx, f), mime(f)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Throwable) { Toast.makeText(ctx, e.message ?: "", Toast.LENGTH_SHORT).show() }
    }

    fun share(ctx: Context, f: File) {
        ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = mime(f); putExtra(Intent.EXTRA_STREAM, uri(ctx, f)); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** 同名时在名字后加数字：name_1.ext */
    fun unique(dir: File, name: String): File {
        var f = File(dir, name); var n = 1
        val base = name.substringBeforeLast('.', name); val ext = if ('.' in name) "." + name.substringAfterLast('.') else ""
        while (f.exists()) { f = File(dir, base + "_" + n + ext); n++ }
        return f
    }

    fun folders(ctx: Context): List<File> { val r = Dirs.root(ctx); return listOf(r) + r.walkTopDown().filter { it.isDirectory && it != r }.toList() }

    private val sp get() = FontLib.prefs()
    fun set(key: String): MutableSet<String> = (sp.getString(key, "") ?: "").split("\n").filter { it.isNotBlank() }.toMutableSet()
    fun saveSet(key: String, s: Set<String>) { sp.edit().putString(key, s.joinToString("\n")).apply() }
}

/** 文件管理：只显示 ddopmagoX 里的文件（不含软件内置文件），按格式分类，搜索、复制、排序、隐藏、置顶、移动、压缩、解压 */
@Composable
fun FileManager(st: Store, openApp: (String) -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var cat by rememberSaveable { mutableStateOf("全部") }
    var q by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    var kb by remember { mutableStateOf(false) }
    val sel = remember { mutableStateListOf<String>() }
    var target by remember { mutableStateOf<String?>(null) }   // "copy" 或 "move"：选择目标文件夹
    val root = Dirs.root(ctx)
    val hidden = remember(tick) { FS.set("fm_hidden") }
    val pinned = remember(tick) { FS.set("fm_pinned") }
    val files = remember(tick, cat, q, sort, showHidden) {
        FS.all(ctx).filter { (cat == "全部" || FS.cat(it) == cat) && (q.isBlank() || it.name.contains(q.trim(), true)) && (showHidden || it.absolutePath !in hidden) }
            .sortedWith(compareByDescending<File> { it.absolutePath in pinned }.then(when (sort) { 1 -> compareByDescending<File> { it.lastModified() }; 2 -> compareByDescending<File> { it.length() }; else -> compareBy<File> { it.name.lowercase() } }))
    }
    fun msg(s: String) = Toast.makeText(ctx, I18n.t(s), Toast.LENGTH_SHORT).show()
    val chosen = files.filter { it.absolutePath in sel }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FS.CATS.forEach { c -> FilterChip(selected = cat == c, onClick = { cat = c }, label = { Text(c) }) }
        }
        Box(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) { InputBox(q, "搜索文件", { q += it }) { kb = true } }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("名称", "时间", "大小").forEachIndexed { i, n -> FilterChip(selected = sort == i, onClick = { sort = i }, label = { Text(n) }) }
            FilterChip(selected = showHidden, onClick = { showHidden = !showHidden }, label = { Text("显示隐藏") })
            TextButton(onClick = { sel.clear(); sel.addAll(files.map { it.absolutePath }) }) { Text("全选") }
            TextButton(onClick = { sel.clear() }) { Text("取消选择") }
        }
        Text(root.absolutePath, fontSize = 10.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 14.dp), maxLines = 1)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            if (files.isEmpty()) item { Text("还没有文件", color = Color.Gray, modifier = Modifier.padding(16.dp)) }
            items(files, key = { it.absolutePath }) { f ->
                val p = f.absolutePath
                AppCard(Modifier.clickable { FS.view(ctx, f) }) {
                    Row(Modifier.padding(start = 4.dp, top = 2.dp, bottom = 2.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = p in sel, onCheckedChange = { if (it) sel.add(p) else sel.remove(p) })
                        Column(Modifier.weight(1f)) {
                            Text((if (p in pinned) "📌 " else "") + f.name, fontSize = 14.sp, maxLines = 1)
                            Text(FS.cat(f) + " · " + FS.size(f) + " · " + SimpleDateFormat("yy-MM-dd HH:mm", Locale.CHINA).format(Date(f.lastModified())) + (if (p in hidden) " · 隐藏" else ""), fontSize = 10.sp, color = Color.Gray, maxLines = 1)
                        }
                        TextButton(onClick = { st.toggleFile(p) }) { Text(if (p in st.favFiles) "★" else "☆", fontSize = 22.sp, color = Gold) }
                    }
                }
            }
        }
        if (sel.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().background(Color(0xFF263238)).horizontalScroll(rememberScrollState()).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${sel.size}", color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
                TextButton(onClick = { target = "copy" }) { Text("复制", color = Color.White) }
                TextButton(onClick = { target = "move" }) { Text("移动", color = Color.White) }
                TextButton(onClick = {
                    try { val out = FS.unique(Dirs.sub(ctx, "压缩"), "压缩_" + SimpleDateFormat("MMddHHmmss", Locale.CHINA).format(Date()) + ".zip"); Arch.compress(chosen, root, out, "zip"); msg("已压缩"); tick++ } catch (e: Throwable) { msg(e.message ?: "压缩失败") }
                }) { Text("压缩", color = Color.White) }
                TextButton(onClick = {
                    var n = 0
                    chosen.filter { FS.cat(it) == "压缩包" }.forEach { try { n += Arch.extract(it, File(Dirs.sub(ctx, "解压"), it.nameWithoutExtension)) } catch (e: Throwable) { msg(e.message ?: "解压失败") } }
                    if (n > 0) msg(I18n.f("已解压 {0} 个文件", n)); tick++
                }) { Text("解压", color = Color.White) }
                TextButton(onClick = { val s = FS.set("fm_pinned"); chosen.forEach { if (!s.remove(it.absolutePath)) s.add(it.absolutePath) }; FS.saveSet("fm_pinned", s); tick++ }) { Text("置顶", color = Color.White) }
                TextButton(onClick = { val s = FS.set("fm_hidden"); chosen.forEach { if (!s.remove(it.absolutePath)) s.add(it.absolutePath) }; FS.saveSet("fm_hidden", s); sel.clear(); tick++ }) { Text("隐藏", color = Color.White) }
                TextButton(onClick = { if (chosen.size == 1) FS.share(ctx, chosen[0]) }, enabled = chosen.size == 1) { Text("分享", color = Color.White) }
                TextButton(onClick = { chosen.forEach { it.delete() }; sel.clear(); tick++ }) { Text("删除", color = Color(0xFFFF8A80)) }
            }
        }
        if (kb) AppKeyboard(K_ZH, q, { q += it }, { q = q.dropLast(1) }, { kb = false }, { q += Clip.paste(ctx) })
    }
    target?.let { mode ->
        val dirs = remember(tick) { FS.folders(ctx) }
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text(if (mode == "copy") "复制到…" else "移动到…") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(dirs, key = { it.absolutePath }) { d ->
                        Text(if (d == root) "ddopmagoX" else d.relativeTo(root).path, fontSize = 15.sp, modifier = Modifier.fillMaxWidth().clickable {
                            chosen.forEach { f -> try { val t = FS.unique(d, f.name); f.copyTo(t); if (mode == "move") f.delete() } catch (e: Throwable) { msg(e.message ?: "失败") } }
                            sel.clear(); target = null; tick++
                        }.padding(vertical = 10.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = { target = null }) { Text("取消") } }
        )
    }
}

/** 文件批量修改：改后缀、加后缀、删后缀、改名称、替换字符、大小写；重名时用位数相同的数字结尾 */
@Composable
fun BatchRenameApp() {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var op by rememberSaveable { mutableIntStateOf(0) }
    var f1 by rememberSaveable { mutableStateOf("") }
    var f2 by rememberSaveable { mutableStateOf("") }
    var active by rememberSaveable { mutableIntStateOf(0) }
    var digits by rememberSaveable { mutableIntStateOf(0) }       // 0 = 按文件数量自动
    var seqMode by rememberSaveable { mutableIntStateOf(0) }      // 0 连续 1 奇数 2 偶数
    var upper by rememberSaveable { mutableStateOf(true) }
    var kb by remember { mutableStateOf(false) }
    val sel = remember { mutableStateListOf<String>() }
    val files = remember(tick) { FS.all(ctx).sortedBy { it.absolutePath } }
    val chosen = files.filter { it.absolutePath in sel }
    val ops = listOf("改后缀", "加后缀", "删后缀", "改名称", "替换字符", "大小写")

    /** 计算新名字（只改文件名，不改文件夹）。数字位数相同：由文件数量决定，也可以自己设置 */
    fun plan(): List<Pair<File, String>> {
        val n = chosen.size
        val w = maxOf(digits, (n * (if (seqMode == 0) 1 else 2)).toString().length)
        fun seq(i: Int): String = (when (seqMode) { 1 -> 2 * i + 1; 2 -> 2 * i + 2; else -> i + 1 }).toString().padStart(w, '0')
        val raw = chosen.mapIndexed { i, f ->
            val base = f.nameWithoutExtension; val ext = f.extension
            val dot = if (ext.isEmpty()) "" else ".$ext"
            when (op) {
                0 -> base + (if (f1.isBlank()) "" else "." + f1.trim().trimStart('.'))
                1 -> f.name + (if (f1.isBlank()) "" else "." + f1.trim().trimStart('.'))
                2 -> base
                3 -> f1.trim() + seq(i) + dot
                4 -> if (f1.isEmpty()) f.name else f.name.replace(f1, f2)
                else -> if (upper) base.uppercase() + dot else base.lowercase() + dot
            }
        }
        // 重名：以数字结尾（位数相同）
        val used = HashMap<String, Int>()
        return chosen.mapIndexed { i, f ->
            var nn = raw[i]
            val key = f.parentFile?.absolutePath + "/" + nn.lowercase()
            val c = used.getOrDefault(key, 0)
            used[key] = c + 1
            if (c > 0 || (nn != f.name && File(f.parentFile, nn).exists())) {
                val dot = nn.lastIndexOf('.')
                val b = if (dot > 0) nn.substring(0, dot) else nn; val e = if (dot > 0) nn.substring(dot) else ""
                nn = b + (c + 1).toString().padStart(maxOf(digits, n.toString().length), '0') + e
            }
            f to nn
        }
    }
    val preview = if (chosen.isEmpty()) emptyList() else plan()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ops.forEachIndexed { i, n -> FilterChip(selected = op == i, onClick = { op = i; active = 0 }, label = { Text(n) }) }
        }
        Column(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (op) {
                0, 1 -> InputBox(f1, "新的后缀，如 txt", { f1 += it }) { active = 0; kb = true }
                3 -> {
                    InputBox(f1, "新的名称（后面自动加数字）", { f1 += it }) { active = 0; kb = true }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("连续", "奇数", "偶数").forEachIndexed { i, n -> FilterChip(selected = seqMode == i, onClick = { seqMode = i }, label = { Text(n) }) }
                        Text("数字位数", fontSize = 12.sp)
                        TextButton(onClick = { digits = maxOf(0, digits - 1) }) { Text("－") }
                        Text(if (digits == 0) "自动" else "$digits")
                        TextButton(onClick = { digits = minOf(9, digits + 1) }) { Text("＋") }
                    }
                }
                4 -> {
                    InputBox(f1, "要替换的字符", { f1 += it }) { active = 0; kb = true }
                    InputBox(f2, "替换成", { f2 += it }) { active = 1; kb = true }
                }
                5 -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = upper, onClick = { upper = true }, label = { Text("全部大写") })
                    FilterChip(selected = !upper, onClick = { upper = false }, label = { Text("全部小写") })
                }
                else -> Text("删除选中文件的后缀名", fontSize = 12.sp, color = Color.Gray)
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { sel.clear(); sel.addAll(files.map { it.absolutePath }) }) { Text("全选") }
            TextButton(onClick = { sel.clear() }) { Text("取消选择") }
            Button(onClick = {
                val p = plan()
                // 先改成临时名，再改成最终名，避免互相覆盖
                val tmp = p.map { (f, _) -> File(f.parentFile, ".tmp_" + System.nanoTime() + "_" + f.name).also { t -> f.renameTo(t) } }
                var ok = 0
                p.forEachIndexed { i, (f, nn) -> if (tmp[i].renameTo(File(f.parentFile, nn))) ok++ else tmp[i].renameTo(f) }
                Toast.makeText(ctx, I18n.f("已修改 {0} 个文件", ok), Toast.LENGTH_SHORT).show()
                sel.clear(); tick++
            }, enabled = chosen.isNotEmpty()) { Text("开始修改") }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            if (files.isEmpty()) item { Text("还没有文件", color = Color.Gray, modifier = Modifier.padding(16.dp)) }
            items(files, key = { it.absolutePath }) { f ->
                val p = f.absolutePath
                val pv = preview.firstOrNull { it.first == f }?.second
                Row(Modifier.fillMaxWidth().clickable { if (p in sel) sel.remove(p) else sel.add(p) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = p in sel, onCheckedChange = { if (it) sel.add(p) else sel.remove(p) })
                    Column {
                        Text(f.name, fontSize = 13.sp, maxLines = 1)
                        if (pv != null && pv != f.name) Text("→ $pv", fontSize = 13.sp, color = Red, maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (kb) AppKeyboard(K_ZH, if (active == 0) f1 else f2, { if (active == 0) f1 += it else f2 += it }, { if (active == 0) f1 = f1.dropLast(1) else f2 = f2.dropLast(1) }, { kb = false }, { val s = Clip.paste(ctx); if (active == 0) f1 += s else f2 += s })
    }
}

/** 压缩 / 解压：ZIP、TAR、GZ（含 tar.gz）、7z；解压还支持 RAR */
object Arch {
    fun extract(src: File, dest: File): Int {
        dest.mkdirs()
        val n = src.name.lowercase()
        var count = 0
        fun safe(name: String): File {
            val f = File(dest, name)
            if (!f.canonicalPath.startsWith(dest.canonicalPath)) throw SecurityException("压缩包里有不安全的路径")
            return f
        }
        fun tar(input: InputStream) {
            TarArchiveInputStream(input).use { t ->
                var e = t.nextTarEntry
                while (e != null) {
                    val f = safe(e.name)
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { o -> t.copyTo(o) }; count++ }
                    e = t.nextTarEntry
                }
            }
        }
        when {
            n.endsWith(".zip") -> ZipInputStream(src.inputStream().buffered()).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val f = safe(e.name)
                    if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { o -> z.copyTo(o) }; count++ }
                    e = z.nextEntry
                }
            }
            n.endsWith(".tar.gz") || n.endsWith(".tgz") -> tar(GzipCompressorInputStream(src.inputStream().buffered()))
            n.endsWith(".tar") -> tar(src.inputStream().buffered())
            n.endsWith(".gz") -> { GzipCompressorInputStream(src.inputStream().buffered()).use { i -> File(dest, src.nameWithoutExtension).outputStream().use { o -> i.copyTo(o) } }; count = 1 }
            n.endsWith(".7z") -> SevenZFile(src).use { z ->
                var e = z.nextEntry
                while (e != null) {
                    val f = safe(e.name)
                    if (e.isDirectory) f.mkdirs() else {
                        f.parentFile?.mkdirs()
                        f.outputStream().use { o -> val buf = ByteArray(65536); while (true) { val r = z.read(buf); if (r < 0) break; o.write(buf, 0, r) } }
                        count++
                    }
                    e = z.nextEntry
                }
            }
            n.endsWith(".rar") -> { Junrar.extract(src, dest); count = dest.walkTopDown().count { it.isFile } }
            else -> throw IllegalArgumentException("不支持的压缩格式")
        }
        return count
    }

    fun compress(files: List<File>, root: File, out: File, fmt: String) {
        fun rel(f: File): String = try { f.relativeTo(root).path } catch (_: Throwable) { f.name }
        when (fmt) {
            "zip" -> ZipOutputStream(out.outputStream().buffered()).use { z -> files.forEach { f -> z.putNextEntry(ZipEntry(rel(f))); f.inputStream().use { i -> i.copyTo(z) }; z.closeEntry() } }
            "tar", "tar.gz" -> {
                val raw = out.outputStream().buffered()
                val os: java.io.OutputStream = if (fmt == "tar.gz") GzipCompressorOutputStream(raw) else raw
                TarArchiveOutputStream(os).use { t ->
                    t.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    files.forEach { f -> t.putArchiveEntry(TarArchiveEntry(f, rel(f))); f.inputStream().use { i -> i.copyTo(t) }; t.closeArchiveEntry() }
                    t.finish()
                }
            }
            "7z" -> SevenZOutputFile(out).use { s ->
                files.forEach { f ->
                    s.putArchiveEntry(s.createArchiveEntry(f, rel(f)))
                    f.inputStream().use { i -> val buf = ByteArray(65536); while (true) { val r = i.read(buf); if (r < 0) break; s.write(buf, 0, r) } }
                    s.closeArchiveEntry()
                }
                s.finish()
            }
            else -> throw IllegalArgumentException("不支持的压缩格式")
        }
    }
}

@Composable
fun ArchiveApp() {
    val ctx = LocalContext.current
    var mode by rememberSaveable { mutableIntStateOf(0) }   // 0 解压 1 压缩
    var fmt by rememberSaveable { mutableStateOf("zip") }
    var msg by remember { mutableStateOf("") }
    var tick by remember { mutableIntStateOf(0) }
    val sel = remember { mutableStateListOf<String>() }
    val files = remember(tick) { FS.all(ctx).sortedBy { it.absolutePath } }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val f = Dirs.copyIn(ctx, uri, "压缩")
            msg = if (f == null) "无法读取文件" else try { I18n.f("已解压 {0} 个文件", Arch.extract(f, File(Dirs.sub(ctx, "解压"), f.nameWithoutExtension))) + "  →  " + Dirs.sub(ctx, "解压").absolutePath } catch (e: Throwable) { I18n.t("解压失败：") + (e.message ?: "") }
            tick++
        }
    }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("解压") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("压缩") })
        }
        if (mode == 0) {
            Text("支持 ZIP、RAR、7z、TAR、GZ（含 tar.gz）。选一个压缩包，解压到 ddopmagoX/解压。", fontSize = 12.sp, color = Color.Gray)
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("选择压缩包") }
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("zip", "tar", "tar.gz", "7z").forEach { f -> FilterChip(selected = fmt == f, onClick = { fmt = f }, label = { Text(f) }) }
            }
            Button(onClick = {
                val picked = files.filter { it.absolutePath in sel }
                msg = try {
                    val out = FS.unique(Dirs.sub(ctx, "压缩"), "压缩_" + SimpleDateFormat("MMddHHmmss", Locale.CHINA).format(Date()) + "." + fmt)
                    Arch.compress(picked, Dirs.root(ctx), out, fmt); tick++; I18n.f("已生成 {0}", out.name)
                } catch (e: Throwable) { I18n.t("压缩失败：") + (e.message ?: "") }
            }, enabled = sel.isNotEmpty()) { Text("开始压缩") }
            Text("RAR 只能解压，不能压缩。", fontSize = 11.sp, color = Color.Gray)
            LazyColumn(Modifier.weight(1f)) {
                items(files, key = { it.absolutePath }) { f ->
                    val p = f.absolutePath
                    Row(Modifier.fillMaxWidth().clickable { if (p in sel) sel.remove(p) else sel.add(p) }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = p in sel, onCheckedChange = { if (it) sel.add(p) else sel.remove(p) })
                        Text(f.name, fontSize = 14.sp, maxLines = 1)
                    }
                }
            }
        }
        if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp)
    }
}
