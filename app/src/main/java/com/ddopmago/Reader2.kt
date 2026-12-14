@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.util.zip.ZipFile

/** 电子书：TXT、EPUB、MOBI / AZW / AZW3（PalmDOC 压缩）；PDF 用 PDF 阅读器打开 */
object Ebook {
    private fun htmlText(h: String): String = h
        .replace(Regex("(?is)<(script|style|head)[^>]*>.*?</\\1>"), "")
        .replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</h\\d>|</li>|</tr>"), "\n")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
        .replace(Regex("&#(\\d+);")) { m -> m.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: "" }
        .replace(Regex("[ \\t]+\\n"), "\n").replace(Regex("\\n{3,}"), "\n\n").trim()

    private fun decode(b: ByteArray): String {
        val u = String(b, Charsets.UTF_8)
        return if ('\uFFFD' in u) String(b, Charset.forName("GB18030")) else u
    }

    private fun split(text: String): List<Pair<String, String>> {
        val re = Regex("^第[零〇一二三四五六七八九十百千0-9]+[章节回卷篇].{0,30}$")
        val out = ArrayList<Pair<String, String>>(); var title = "开头"; val cur = StringBuilder()
        text.lines().forEach { l ->
            if (re.matches(l.trim())) { if (cur.isNotBlank()) out.add(title to cur.toString().trim()); title = l.trim(); cur.setLength(0) } else cur.append(l).append('\n')
        }
        if (cur.isNotBlank()) out.add(title to cur.toString().trim())
        if (out.size > 1) return out
        val t = text.trim(); val chunks = ArrayList<Pair<String, String>>()
        var i = 0; var n = 1
        while (i < t.length) { val e = minOf(t.length, i + 6000); chunks.add(I18n.f("第 {0} 部分", n) to t.substring(i, e)); i = e; n++ }
        return chunks
    }

    fun chapters(f: File): List<Pair<String, String>> = when (f.extension.lowercase()) {
        "epub" -> epub(f)
        "mobi", "azw", "azw3" -> mobi(f)
        else -> split(decode(f.readBytes()))
    }

    private fun epub(f: File): List<Pair<String, String>> = ZipFile(f).use { z ->
        fun read(name: String): String? = z.getEntry(name)?.let { z.getInputStream(it).readBytes().toString(Charsets.UTF_8) }
        val container = read("META-INF/container.xml") ?: throw IllegalArgumentException("不是有效的 EPUB")
        val opfPath = Regex("full-path=\"([^\"]+)\"").find(container)?.groupValues?.get(1) ?: throw IllegalArgumentException("不是有效的 EPUB")
        val opf = read(opfPath) ?: throw IllegalArgumentException("不是有效的 EPUB")
        val dir = if ('/' in opfPath) opfPath.substringBeforeLast('/') + "/" else ""
        val manifest = Regex("<item\\s[^>]*>").findAll(opf).associate { m ->
            val s = m.value
            (Regex("\\bid=\"([^\"]*)\"").find(s)?.groupValues?.get(1) ?: "") to (Regex("href=\"([^\"]*)\"").find(s)?.groupValues?.get(1) ?: "")
        }
        val spine = Regex("<itemref\\s[^>]*idref=\"([^\"]*)\"").findAll(opf).map { it.groupValues[1] }.toList()
        val out = ArrayList<Pair<String, String>>()
        spine.forEachIndexed { i, id ->
            val href = (manifest[id] ?: return@forEachIndexed).substringBefore('#')
            val raw = read(dir + java.net.URLDecoder.decode(href, "UTF-8")) ?: read(dir + href) ?: return@forEachIndexed
            val text = htmlText(raw)
            if (text.length > 20) {
                val title = Regex("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").find(raw)?.groupValues?.get(1)?.let { htmlText(it) }?.take(40)?.ifBlank { null }
                out.add((title ?: I18n.f("第 {0} 部分", i + 1)) to text)
            }
        }
        out
    }

    private fun u16(b: ByteArray, p: Int) = ((b[p].toInt() and 0xFF) shl 8) or (b[p + 1].toInt() and 0xFF)
    private fun u32(b: ByteArray, p: Int) = (u16(b, p).toLong() shl 16) or u16(b, p + 2).toLong()

    private fun palmDoc(d: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(d.size * 3)
        val buf = ArrayList<Byte>(d.size * 3)
        var i = 0
        while (i < d.size) {
            val c = d[i++].toInt() and 0xFF
            when {
                c == 0 || c in 9..0x7F -> buf.add(c.toByte())
                c in 1..8 -> { var k = 0; while (k < c && i < d.size) { buf.add(d[i++]); k++ } }
                c >= 0xC0 -> { buf.add(' '.code.toByte()); buf.add((c xor 0x80).toByte()) }
                else -> {
                    if (i >= d.size) break
                    val v = ((c shl 8) or (d[i++].toInt() and 0xFF)) and 0x3FFF
                    val len = (v and 7) + 3; val dist = v shr 3
                    for (k in 0 until len) { val idx = buf.size - dist; if (idx >= 0) buf.add(buf[idx]) }
                }
            }
        }
        buf.forEach { o.write(it.toInt()) }
        return o.toByteArray()
    }

    private fun trailing(d: ByteArray, flags: Int): Int {
        var size = 0
        for (bit in 15 downTo 1) if (((flags shr bit) and 1) == 1) {
            var p = d.size - size; var v = 0; var shift = 0
            while (true) {
                val b = d[p - 1].toInt() and 0xFF
                v = v or ((b and 0x7F) shl shift); shift += 7; p--
                if ((b and 0x80) != 0 || shift >= 28 || p <= 0) break
            }
            size += v
        }
        if ((flags and 1) == 1 && d.size - size - 1 >= 0) size += (d[d.size - size - 1].toInt() and 3) + 1
        return size
    }

    private fun mobi(f: File): List<Pair<String, String>> {
        val b = f.readBytes()
        val n = u16(b, 76)
        val offs = IntArray(n + 1) { if (it < n) u32(b, 78 + 8 * it).toInt() else b.size }
        val r0 = offs[0]
        val comp = u16(b, r0); val recCount = u16(b, r0 + 8)
        if (comp != 1 && comp != 2) throw IllegalArgumentException("这个电子书使用了 HUFF/CDIC 压缩，暂不支持")
        val hdrLen = if (String(b, r0 + 16, 4, Charsets.ISO_8859_1) == "MOBI") u32(b, r0 + 20).toInt() else 0
        val enc = if (hdrLen >= 12) u32(b, r0 + 28).toInt() else 1252
        val flags = if (hdrLen >= 0xE4) u16(b, r0 + 0xF2) else 0
        val all = ByteArrayOutputStream()
        for (i in 1..minOf(recCount, n - 1)) {
            var rec = b.copyOfRange(offs[i], offs[i + 1])
            rec = rec.copyOfRange(0, maxOf(0, rec.size - trailing(rec, flags)))
            all.write(if (comp == 2) palmDoc(rec) else rec)
        }
        val html = String(all.toByteArray(), if (enc == 65001) Charsets.UTF_8 else Charset.forName("windows-1252"))
        val parts = html.split(Regex("(?i)<mbp:pagebreak\\s*/?>"))
        val out = ArrayList<Pair<String, String>>()
        parts.forEachIndexed { i, p -> val t = htmlText(p); if (t.length > 20) out.add(I18n.f("第 {0} 部分", i + 1) to t) }
        if (out.isEmpty()) throw IllegalArgumentException("没有读到文字")
        return out
    }
}

/** 阅读 → 书架：导入 EPUB、PDF、MOBI、AZW3、TXT 电子书（保存在 ddopmagoX/书籍） */
@Composable
fun ShelfScreen(st: Store) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var chap by rememberSaveable { mutableIntStateOf(-1) }
    var msg by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { Dirs.copyIn(ctx, uri, "书籍"); tick++ } }
    val books = remember(tick) { Dirs.sub(ctx, "书籍").listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList() }
    val f = books.firstOrNull { it.name == open }
    if (f != null && f.extension.equals("pdf", true)) { PdfViewer(f) { open = null }; return }
    val chapters = remember(open) { if (f == null) emptyList<Pair<String, String>>() else try { Ebook.chapters(f) } catch (e: Throwable) { msg = e.message ?: "无法打开"; emptyList<Pair<String, String>>() } }
    if (f != null && chapters.isNotEmpty()) {
        val c = chapters.getOrNull(chap)
        if (c == null) {
            Column(Modifier.fillMaxSize()) {
                BackBar(f.nameWithoutExtension.take(24), { open = null })
                Text("目录", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    items(chapters.indices.toList()) { i ->
                        Row(Modifier.fillMaxWidth().clickable { chap = i }.padding(vertical = 10.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(chapters[i].first, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(st.progLabel("eb:${f.name}:$i"), fontSize = 11.sp, color = Red)
                        }
                    }
                }
            }
        } else Column(Modifier.fillMaxSize()) {
            BackBar(c.first.take(24), { chap = -1 }) {
                TextButton(onClick = { if (chap > 0) chap-- }, enabled = chap > 0) { Text("‹") }
                TextButton(onClick = { if (chap < chapters.size - 1) chap++ }, enabled = chap < chapters.size - 1) { Text("›") }
            }
            Box(Modifier.weight(1f)) { ReaderText(c.second, true, st, f.nameWithoutExtension + "·" + c.first, "eb:${f.name}:$chap") }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        item {
            Button(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.padding(4.dp)) { Text("导入电子书") }
            Text("支持 EPUB、PDF、MOBI、AZW3、TXT。", fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 8.dp))
            if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            if (books.isEmpty()) Text("还没有电子书", color = Color.Gray, modifier = Modifier.padding(16.dp))
        }
        items(books, key = { it.name }) { b ->
            AppCard(Modifier.clickable { msg = ""; open = b.name; chap = -1 }) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(b.extension.uppercase(), fontSize = 12.sp, color = Red, modifier = Modifier.width(52.dp))
                    Text(b.nameWithoutExtension, fontSize = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    TextButton(onClick = { b.delete(); tick++ }) { Text("删除", color = Red) }
                }
            }
        }
    }
}
