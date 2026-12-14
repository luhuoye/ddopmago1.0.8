@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.RandomAccessFile
import java.util.zip.GZIPInputStream

/** 导入的电子书词典：StarDict（.ifo/.idx/.dict 或 .dict.dz）、文本词典（.dic / .txt，每行 词<Tab>释义），MDX/MDD 由 Mdict 负责 */
object UserDicts {
    class Lex(val name: String, val keys: List<String>, val def: (Int) -> String)
    class Hit(val dict: String, val key: String, val def: String)

    val list = mutableStateListOf<Lex>()
    private val EXTS = listOf(".dict.dz", ".dict", ".idx", ".ifo", ".syn", ".dic", ".txt", ".mdx", ".mdd")

    fun baseName(n: String): String { val l = n.lowercase(); for (e in EXTS) if (l.endsWith(e)) return n.substring(0, n.length - e.length); return n }

    private fun be(b: ByteArray, p: Int, n: Int): Long { var v = 0L; for (k in 0 until n) v = (v shl 8) or (b[p + k].toLong() and 0xFF); return v }

    private fun clean(s: String): String = s.replace(Regex("<[^>]+>"), "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace("&nbsp;", " ").trim()

    private fun undz(f: File): File {
        val out = File(f.parentFile, baseName(f.name) + ".dict")
        if (!out.exists()) GZIPInputStream(f.inputStream().buffered()).use { i -> out.outputStream().use { o -> i.copyTo(o) } }
        return out
    }

    private fun loadStar(name: String, ifo: File, idx: File, dict: File): Lex {
        val bits64 = ifo.readLines().any { it.trim().replace(" ", "").startsWith("idxoffsetbits=64") }
        val b = idx.readBytes()
        val keys = ArrayList<String>(); val offs = ArrayList<Long>(); val sizes = ArrayList<Int>()
        var p = 0
        val ow = if (bits64) 8 else 4
        while (p < b.size) {
            var e = p
            while (e < b.size && b[e] != 0.toByte()) e++
            if (e + 1 + ow + 4 > b.size) break
            keys.add(String(b, p, e - p, Charsets.UTF_8)); p = e + 1
            offs.add(be(b, p, ow)); p += ow
            sizes.add(be(b, p, 4).toInt()); p += 4
        }
        return Lex(name, keys) { i -> RandomAccessFile(dict, "r").use { r -> r.seek(offs[i]); val buf = ByteArray(sizes[i]); r.readFully(buf); clean(String(buf, Charsets.UTF_8)) } }
    }

    private fun loadText(name: String, f: File): Lex {
        val keys = ArrayList<String>(); val defs = ArrayList<String>()
        f.readLines().forEach { l ->
            var i = l.indexOf('\t'); if (i <= 0) i = l.indexOf('=')
            if (i > 0) { keys.add(l.substring(0, i).trim()); defs.add(l.substring(i + 1).trim()) }
        }
        return Lex(name, keys) { defs[it] }
    }

    fun scan(ctx: Context) {
        val dir = Dirs.sub(ctx, "词典")
        val groups = dir.listFiles()?.filter { it.isFile }?.groupBy { baseName(it.name) } ?: return
        val found = ArrayList<Lex>()
        for ((b, fs) in groups) {
            try {
                val ifo = fs.firstOrNull { it.name.endsWith(".ifo", true) }
                val idx = fs.firstOrNull { it.name.endsWith(".idx", true) }
                val dict = fs.firstOrNull { it.name.endsWith(".dict", true) } ?: fs.firstOrNull { it.name.endsWith(".dict.dz", true) }?.let { undz(it) }
                val txt = fs.firstOrNull { it.name.endsWith(".dic", true) || it.name.endsWith(".txt", true) }
                if (ifo != null && idx != null && dict != null) found.add(loadStar(b, ifo, idx, dict))
                else if (txt != null) found.add(loadText(b, txt))
            } catch (_: Throwable) {}
        }
        list.clear(); list.addAll(found)
    }

    fun search(q0: String, limit: Int = 30): List<Hit> {
        val q = q0.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = ArrayList<Hit>()
        for (d in list) {
            val ex = d.keys.indices.filter { d.keys[it].lowercase() == q }
            val pre = d.keys.indices.filter { d.keys[it].lowercase().startsWith(q) && d.keys[it].lowercase() != q }
            (ex + pre).take(limit).forEach { i -> try { out.add(Hit(d.name, d.keys[i], d.def(i))) } catch (_: Throwable) {} }
        }
        return out
    }

    fun remove(ctx: Context, base: String) {
        Dirs.sub(ctx, "词典").listFiles()?.filter { baseName(it.name) == base }?.forEach { it.delete() }
        Mdict.dicts.removeAll { it.file.parentFile == Dirs.sub(ctx, "词典") && baseName(it.file.name) == base }
        scan(ctx)
    }
}

/** 词典 → 导入词典：支持 MDX/MDD、StarDict、DIC（文本）；StarDict 需要同时选 .ifo、.idx、.dict（或 .dict.dz） */
@Composable
fun MyDictScreen(st: Store) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    var kb by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { UserDicts.scan(ctx) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        var n = 0
        uris.forEach { u -> Dirs.copyIn(ctx, u, "词典")?.let { f -> n++; if (f.name.endsWith(".mdx", true) || f.name.endsWith(".mdd", true)) Mdict.addUser(f) } }
        UserDicts.scan(ctx)
        msg = I18n.f("已导入 {0} 个文件", n)
    }
    val res = remember(q, UserDicts.list.size) { UserDicts.search(q) }
    val mdxHere = Mdict.dicts.filter { it.file.parentFile == Dirs.sub(ctx, "词典") }
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入词典文件") }
            Text("支持 MDX/MDD、StarDict（同时选 .ifo、.idx、.dict 或 .dict.dz）、DIC / TXT（每行：词 ⇥ 释义）。MDX 词典导入后，会和内置词典一起出现在“词”的查询结果里。", fontSize = 11.sp, color = Color.Gray)
            if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp)
            mdxHere.forEach { d -> Row(verticalAlignment = Alignment.CenterVertically) { Text("MDX · " + d.file.name, fontSize = 13.sp, modifier = Modifier.weight(1f)); TextButton(onClick = { UserDicts.remove(ctx, UserDicts.baseName(d.file.name)) }) { Text("删除", color = Red) } } }
            UserDicts.list.forEach { d -> Row(verticalAlignment = Alignment.CenterVertically) { Text(d.name + "（${d.keys.size}）", fontSize = 13.sp, modifier = Modifier.weight(1f)); TextButton(onClick = { UserDicts.remove(ctx, d.name) }) { Text("删除", color = Red) } } }
            InputBox(q, "在导入的 StarDict / DIC 词典里查词", { q += it }) { kb = true }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            items(res) { h ->
                AppCard {
                    Column(Modifier.padding(12.dp)) {
                        Text(h.key, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(h.def.take(400), fontSize = 14.sp)
                        Text(h.dict, fontSize = 10.sp, color = Red)
                    }
                }
            }
        }
        if (kb) AppKeyboard(K_ZH, q, { q += it }, { q = q.dropLast(1) }, { kb = false }, { q += Clip.paste(ctx) })
    }
}
