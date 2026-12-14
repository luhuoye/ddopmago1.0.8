@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.ddopmago

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray

// ================= 暮苏词典 =================

object Musu {
    class E(val w: String, val py: List<String>, val mean: String) { val pyJoin = py.joinToString("").lowercase() }
    private var list: List<E>? = null

    fun load(ctx: Context): List<E> = list ?: run {
        val a = JSONArray(ctx.assets.open("musu.json").bufferedReader().use { it.readText() })
        (0 until a.length()).map { i ->
            val r = a.getJSONArray(i); val p = r.getJSONArray(1)
            E(r.getString(0), (0 until p.length()).map { p.getString(it) }, r.getString(2))
        }.also { list = it }
    }

    /** 可搜索暮苏彝文、暮苏拼音、中文释义 */
    fun search(ctx: Context, q0: String): List<E> {
        val all = load(ctx); val q = q0.trim()
        if (q.isEmpty()) return all.take(100)
        val letters = q.lowercase().filter { it in 'a'..'z' }
        val yi = q.filter { it.code in 0xA000..0xA48C }
        val han = q.filter { it.code in 0x4E00..0x9FFF }
        return all.mapNotNull { e ->
            var s = 0
            if (yi.isNotEmpty()) { if (e.w == yi) s = maxOf(s, 100) else if (e.w.startsWith(yi)) s = maxOf(s, 80) else if (e.w.contains(yi)) s = maxOf(s, 60) else { val c = yi.toSet().count { it in e.w }; if (c > 0) s = maxOf(s, 10 + c) } }
            if (letters.isNotEmpty()) { if (e.pyJoin == letters) s = maxOf(s, 95) else if (e.pyJoin.startsWith(letters)) s = maxOf(s, 75) else if (e.pyJoin.contains(letters)) s = maxOf(s, 55) }
            if (han.isNotEmpty() && e.mean.contains(han)) s = maxOf(s, if (e.mean.contains("：$han") || e.mean == han) 70 else 50)
            if (s > 0) e to s else null
        }.sortedWith(compareByDescending<Pair<E, Int>> { it.second }.thenBy { it.first.w.length }).map { it.first }.take(100)
    }
}

/** 暮苏词典：暮苏彝文词（暮苏拼音）：中文释义 */
@Composable
fun MusuScreen(st: Store, query: String, onQuery: (String) -> Unit) {
    val ctx = LocalContext.current
    var kb by remember { mutableStateOf(true) }
    val res = remember(query) { Musu.search(ctx, query) }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { InputBox(query, "搜索暮苏彝文、暮苏拼音、中文释义", { onQuery(query + it) }) { kb = true } }
        Text(I18n.f("共 {0} 个词", Musu.load(ctx).size), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            items(res, key = { it.w + it.pyJoin }) { e ->
                val s = Sent("暮苏", e.w, "", e.mean)
                val fav = st.favS.any { it.yi == e.w && it.zh == e.mean }
                AppCard {
                    Row(Modifier.padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp)) {
                        Column(Modifier.weight(1f)) {
                            // 暮苏有自己的拼音：一个字对应一个拼音时逐字标注，否则整体写在下面
                            if (e.py.size == e.w.length) YiText(e.w, 26.sp, pyList = e.py)
                            else { YiText(e.w, 26.sp, py = false); Text(e.py.joinToString(" "), fontSize = 12.sp, color = PyColor) }
                            if (e.mean.isNotEmpty()) Text(e.mean, fontSize = 16.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            TextButton(onClick = { st.toggleS(s) }) { Text(if (fav) "★" else "☆", fontSize = 24.sp, color = Gold) }
                            TextButton(onClick = { Clip.copy(ctx, e.w + "\n" + e.py.joinToString(" ") + (if (e.mean.isNotEmpty()) "\n" + e.mean else "")) }) { Text("复制", fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
        if (kb) AppKeyboard(K_YI, query, { onQuery(query + it) }, { onQuery(query.dropLast(1)) }, { kb = false }, { onQuery(query + Clip.paste(ctx)) })
    }
}

// ================= 格言（彝族尔比 16926 句） =================

object Maxims {
    private val INI = "b p bb nb hm m f v d t dd nd hn n hl l g k gg mg hx ng h w z c zz nz s ss zh ch rr nr sh r j q jj nj ny x y".split(" ")
    private val FIN = "i ie a uo o e u ur y yr".split(" ")
    private var sorted: List<String>? = null
    private var py: List<String> = emptyList()

    private fun firstYi(s: String): Char? = s.firstOrNull { it.code in 0xA000..0xA48C }

    /** 排序键：声母（b p bb nb … y）→ 韵母（i ie a uo o e u ur y yr）→ 声调（t、x、无符号、p）→ 字码 */
    fun rank(c: Char): Long {
        val r = Repo.rom(c) ?: return Long.MAX_VALUE
        val p = YiIme.parse(r)
        val ini: Int; val fin: Int; val tone: Int
        if (p != null) {
            val n = YiIme.INI[p / 100]
            ini = if (n.isEmpty()) -1 else INI.indexOf(n)
            fin = FIN.indexOf(YiIme.FIN[(p / 10) % 10])
            tone = when (p % 10) { 1 -> 0; 2 -> 1; 0 -> 2; else -> 3 }
        } else { ini = INI.indexOf(r).coerceAtLeast(0); fin = -1; tone = 2 }
        return (((ini + 1) * 20L + (fin + 1)) * 10 + tone) * 100000 + c.code
    }

    fun data(ctx: Context): List<String> = sorted ?: run {
        val ls = ctx.assets.open("maxims.txt").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }
        val keyed = ls.map { (firstYi(it)?.let { c -> rank(c) } ?: Long.MAX_VALUE) to it }
        val s = keyed.sortedWith(compareBy({ it.first }, { it.second })).map { it.second }
        py = s.map { Repo.pinyin(it).replace(" ", "") }
        s.also { sorted = it }
    }

    fun lines(ctx: Context): List<String> = ctx.assets.open("maxims.txt").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }

    fun firsts(ctx: Context): List<Pair<Char, Int>> = data(ctx).mapNotNull { firstYi(it) }.groupingBy { it }.eachCount().toList().sortedBy { rank(it.first) }

    fun byFirst(ctx: Context, c: Char): List<String> = data(ctx).filter { firstYi(it) == c }

    /** 搜索彝文字或彝文拼音；按与搜索内容相似（相同内容多少）排序 */
    fun search(ctx: Context, q0: String): List<String> {
        val all = data(ctx); val q = q0.trim()
        if (q.isEmpty()) return emptyList()
        val yi = q.filter { it.code in 0xA000..0xA48C }
        val letters = q.lowercase().filter { it in 'a'..'z' }
        val qs = yi.toSet()
        val scored = ArrayList<Pair<Int, Int>>()
        for (i in all.indices) {
            var s = 0.0
            if (yi.isNotEmpty()) { val l = all[i]; if (l.contains(yi)) s += 1000.0; s += qs.count { it in l } * 10.0 / qs.size }
            if (letters.isNotEmpty()) { val p = py[i]; if (p.contains(letters)) s += 800.0; s += Repo.sim(letters, p) * 100 }
            if (s >= 5) scored.add((s * 10).toInt() to i)
        }
        return scored.sortedWith(compareByDescending<Pair<Int, Int>> { it.first }.thenBy { it.second }).take(300).map { all[it.second] }
    }
}

@Composable
private fun MaximRow(line: String, st: Store) {
    val fav = st.notes.any { it.text == line }
    AppCard {
        Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { YiText(line, 20.sp) }
            TextButton(onClick = { st.toggleNote("格言", line) }) { Text(if (fav) "★" else "☆", fontSize = 22.sp, color = Gold) }
        }
    }
}

/** 学习 → 格言：按第一个字的凉山拼音排序分类；「第一个」按首字查看；「搜索」 */
@Composable
fun MaximsScreen(st: Store) {
    val ctx = LocalContext.current
    var sub by rememberSaveable { mutableIntStateOf(0) }
    var first by rememberSaveable { mutableStateOf("") }
    var q by rememberSaveable { mutableStateOf("") }
    var kb by remember { mutableStateOf(true) }
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { Maxims.data(ctx); ready = true }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = sub == 0, onClick = { sub = 0 }, label = { Text("全部") })
            FilterChip(selected = sub == 1, onClick = { sub = 1; first = "" }, label = { Text("第一个") })
            FilterChip(selected = sub == 2, onClick = { sub = 2 }, label = { Text("搜索") })
        }
        if (!ready) { Text("加载中…", color = Color.Gray, modifier = Modifier.padding(16.dp)); return@Column }
        val all = remember { Maxims.data(ctx) }
        when (sub) {
            0 -> {
                val rows = remember { var last: Char? = null; val l = ArrayList<Any>(); all.forEach { s -> val c = s.firstOrNull { it.code in 0xA000..0xA48C }; if (c != last) { last = c; if (c != null) l.add(c) }; l.add(s) }; l }
                Text(I18n.f("共 {0} 句", all.size), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp))
                LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    items(rows) { r ->
                        if (r is Char) Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { YiText(r.toString(), 26.sp, Red); Text("  " + (Repo.annot(r) ?: ""), fontSize = 12.sp, color = Color.Gray) }
                        else MaximRow(r as String, st)
                    }
                }
            }
            1 -> {
                if (first.isEmpty()) {
                    val fs = remember { Maxims.firsts(ctx) }
                    Text(I18n.f("共 {0} 个开头字，点一个字看以它开头的格言", fs.size), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp))
                    LazyVerticalGrid(GridCells.Adaptive(70.dp), Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        gridItems(fs) { (c, n) ->
                            Column(Modifier.padding(3.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).clickable { first = c.toString() }.padding(vertical = 6.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(c.toString(), fontSize = 26.sp, fontFamily = Fonts.family)
                                Text((Repo.annot(c) ?: "") + " · " + n, fontSize = 10.sp, color = PyColor)
                            }
                        }
                    }
                } else {
                    val ls = remember(first) { Maxims.byFirst(ctx, first[0]) }
                    BackBar(I18n.f("{0} 开头 · {1} 句", first, ls.size), { first = "" })
                    LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) { items(ls) { MaximRow(it, st) } }
                }
            }
            else -> {
                val res = remember(q) { Maxims.search(ctx, q) }
                Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) { InputBox(q, "搜索彝文字或彝文拼音", { q += it }) { kb = true } }
                if (q.isNotBlank()) Text(I18n.f("找到 {0} 句（按相似内容多少排序，最多 300）", res.size), fontSize = 12.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp))
                LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) { items(res) { MaximRow(it, st) } }
                if (kb) AppKeyboard(K_YI, q, { q += it }, { q = q.dropLast(1) }, { kb = false }, { q += Clip.paste(ctx) })
            }
        }
    }
}

// ================= 中国彝族通史：阅读 + 做题 =================

object Tongshi {
    class Item(val lv: Int, val t: String, val text: String)
    private val cache = HashMap<Int, List<Item>>()
    private var qs: List<Q>? = null

    fun load(ctx: Context, v: Int): List<Item> = cache.getOrPut(v) {
        val a = JSONArray(ctx.assets.open("tongshi/v$v.json").bufferedReader().use { it.readText() })
        (0 until a.length()).map { val o = a.getJSONObject(it); Item(o.getInt("lv"), o.getString("t"), o.getString("text")) }
    }

    fun questions(ctx: Context): List<Q> = qs ?: run {
        val a = JSONArray(ctx.assets.open("tongshi_qs.json").bufferedReader().use { it.readText() })
        (0 until a.length()).map { Q.from(a.getJSONObject(it)) }.also { qs = it }
    }
}

/** 学习 → 阅读：《中国彝族通史》1~4 卷，有目录；做题：选择、判断、填空、短文阅读（含理解题、逻辑题） */
@Composable
fun TongshiScreen(st: Store, onStart: (String, List<Q>) -> Unit) {
    val ctx = LocalContext.current
    var mode by rememberSaveable { mutableIntStateOf(0) } // 0 阅读 1 做题
    var vol by rememberSaveable { mutableIntStateOf(1) }
    var open by rememberSaveable { mutableIntStateOf(-1) }
    var qv by rememberSaveable { mutableIntStateOf(0) }    // 做题范围：0 全部卷 1~4
    var qt by rememberSaveable { mutableIntStateOf(0) }    // 题型：0 全部 1 选择 2 判断 3 填空 4 短文阅读
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("阅读") })
            FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("做题") })
        }
        if (mode == 0) {
            val items = remember(vol) { Tongshi.load(ctx, vol) }
            val it0 = items.getOrNull(open)
            if (it0 == null) {
                Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { v -> FilterChip(selected = vol == v, onClick = { vol = v }, label = { Text(I18n.f("第 {0} 卷", v)) }) }
                }
                Text("中国彝族通史 · 目录", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp))
                LazyColumn(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    itemsIndexed(items) { i, x ->
                        Row(Modifier.fillMaxWidth().clickable { open = i }.padding(start = (x.lv * 16).dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(x.t, fontSize = if (x.lv == 0) 17.sp else 15.sp, fontWeight = if (x.lv < 2) FontWeight.Bold else FontWeight.Normal, color = if (x.lv == 0) Red else Color.Unspecified, modifier = Modifier.weight(1f))
                            if (x.text.isNotEmpty()) Text(st.progLabel("ts:$vol:$i"), fontSize = 11.sp, color = Red)
                        }
                    }
                }
            } else {
                BackBar(it0.t.take(24), { open = -1 }) {
                    Text(st.progLabel("ts:$vol:$open"), fontSize = 12.sp, color = Red)
                    TextButton(onClick = { if (open > 0) open-- }, enabled = open > 0) { Text("‹") }
                    TextButton(onClick = { if (open < items.size - 1) open++ }, enabled = open < items.size - 1) { Text("›") }
                }
                if (it0.text.isEmpty()) Text("（本部分只有标题，请看下面的章节）", color = Color.Gray, modifier = Modifier.padding(16.dp))
                else Box(Modifier.weight(1f)) { ReaderText(it0.text, false, st, I18n.f("中国彝族通史 {0}", it0.t), "ts:$vol:$open") }
            }
        } else {
            val qsAll = remember { Tongshi.questions(ctx) }
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("范围", fontSize = 13.sp, color = Color.Gray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = qv == 0, onClick = { qv = 0 }, label = { Text("全部") })
                    (1..4).forEach { v -> FilterChip(selected = qv == v, onClick = { qv = v }, label = { Text(I18n.f("第 {0} 卷", v)) }) }
                }
                Text("题型", fontSize = 13.sp, color = Color.Gray)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("全部", "选择题", "判断题", "填空题", "短文阅读").forEachIndexed { i, n -> FilterChip(selected = qt == i, onClick = { qt = i }, label = { Text(n) }) }
                }
                val pool = qsAll.filter { q ->
                    (qv == 0 || q.tag == "ts$qv") && when (qt) {
                        1 -> q.type == 0 && !q.prompt.startsWith("短文阅读")
                        2 -> q.type == 2 && !q.prompt.startsWith("短文阅读")
                        3 -> q.type == 7 && !q.prompt.startsWith("短文阅读")
                        4 -> q.prompt.startsWith("短文阅读")
                        else -> true
                    }
                }
                Text(I18n.f("共 {0} 题，随机抽 10 题", pool.size), fontSize = 12.sp, color = Color.Gray)
                Button(onClick = { onStart("中国彝族通史", pool.shuffled().take(10)) }, enabled = pool.isNotEmpty()) { Text("开始做题") }
                Text("短文阅读：先读短文，再回答选择题、判断题、填空题、理解题和逻辑题。", fontSize = 12.sp, color = Color.Gray)
            }
        }
    }
}
