@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.ddopmago

import androidx.compose.foundation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.Slider
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val PyColor = Color(0xFF8D6E63)

/** 古彝文：固定使用内置古彝文字体，不参与字体更换 */
@Composable
fun AncientText(s: String, size: TextUnit = 36.sp, color: Color = Color.Unspecified) {
    Text(s, fontSize = size, color = color, fontFamily = Fonts.ancient)
}

/** 彝文逐字标注拼音（ruby 排版）；py=false 时只显示彝文（用于拼音题）。古彝文用内置古彝文字体 */
@Composable
fun YiText(s: String, size: TextUnit = 22.sp, color: Color = Color.Unspecified, pyColor: Color = PyColor, py: Boolean = true, pyList: List<String>? = null) {
    val cps = s.codePoints().toArray()
    val pys = pyList?.takeIf { it.size == cps.size }
    val pySize = (size.value * 0.48f).coerceAtLeast(9f).sp
    // 彝文字与拼音的上下距离缩小一半：行高等于字号并去掉上下留白
    val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
    FlowRow {
        cps.forEachIndexed { i, cp ->
            val str = String(Character.toChars(cp))
            val anc = Repo.isAncientCp(cp)
            val modern = cp in 0xA000..0xA48C || cp in 0xA490..0xA4C6
            val ff: FontFamily? = if (anc) Fonts.ancient else if (modern) Fonts.family else null
            Column(Modifier.padding(horizontal = 1.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                androidx.compose.material3.Text(str, fontSize = size, color = color, fontFamily = ff, style = TextStyle(lineHeight = size, lineHeightStyle = tight))
                if (py) androidx.compose.material3.Text(
                    pys?.get(i) ?: (if (cp in 0xA000..0xA48C) (Repo.annot(cp.toChar()) ?: "") else " "),
                    fontSize = pySize, color = pyColor, style = TextStyle(lineHeight = pySize, lineHeightStyle = tight)
                )
            }
        }
    }
}

/** 多行文本：含彝文的行自动标拼音，其余行按普通文字显示 */
@Composable
fun MixText(text: String, yiSize: TextUnit = 22.sp, zhSize: TextUnit = 16.sp, color: Color = Color.Unspecified) {
    Column {
        text.split("\n").forEach { l ->
            if (Repo.hasYi(l)) YiText(l, yiSize, color) else Text(l, fontSize = zhSize, color = color)
        }
    }
}

/** 输入栏：形状大小固定，只显示最近输入的内容；非做题界面（传入 onPaste）长按出现 复制 / 粘贴 / 剪切板 三个按钮 */
@Composable
fun InputBox(value: String, hint: String, onPaste: ((String) -> Unit)? = null, onClick: () -> Unit = {}) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var clipDlg by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
            .border(1.dp, Color(0xFFE0C9A6), RoundedCornerShape(12.dp))
            .combinedClickable(onClick = onClick, onLongClick = { if (onPaste != null) menu = true })
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        when {
            value.isEmpty() -> Text(hint, color = Color.Gray, maxLines = 1)
            Repo.hasYi(value) -> YiText(tailOf(value, 14) + "|", 22.sp)
            else -> Text(tailOf(value, 26) + "|", fontSize = 20.sp, maxLines = 1)
        }
        if (menu && onPaste != null) {
            Popup(alignment = Alignment.TopStart, offset = IntOffset(0, -150), onDismissRequest = { menu = false }, properties = PopupProperties(focusable = true)) {
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(Color(0xFF263238)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { Clip.copy(ctx, value); menu = false }, enabled = value.isNotEmpty()) { Text("复制", color = Color.White) }
                    TextButton(onClick = { onPaste(Clip.paste(ctx)); menu = false }) { Text("粘贴", color = Color.White) }
                    TextButton(onClick = { clipDlg = true; menu = false }) { Text("剪切板", color = Color.White) }
                }
            }
        }
    }
    if (clipDlg && onPaste != null) ClipDialog({ onPaste(it) }) { clipDlg = false }
}

/** 最后 n 个字符（按码点），前面用 … 省略 */
fun tailOf(s: String, n: Int): String {
    val cps = s.codePoints().toArray()
    return if (cps.size <= n) s else "…" + String(cps, cps.size - n, n)
}

@Composable
fun ClipDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("剪切板") },
        text = {
            if (ClipHistory.items.isEmpty()) Text("暂无内容", color = Color.Gray)
            else LazyColumn(Modifier.heightIn(max = 320.dp)) {
                items(ClipHistory.items.toList()) { c ->
                    Text((if (c.pinned) "📌 " else "") + (if (c.fav) "★ " else "") + c.text.take(80), fontSize = 15.sp, maxLines = 2, modifier = Modifier.fillMaxWidth().clickable { onPick(c.text); onDismiss() }.padding(vertical = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
        dismissButton = { TextButton(onClick = { ClipHistory.items.clear() }) { Text("清空") } }
    )
}

const val K_YI = 0
const val K_ZH = 1
const val K_ABC = 2

private const val SYMS = "0123456789，。、；：？！…—～·“”‘’（）《》【】「」『』.,;:?!'\"()[]{}<>/\\|_-+=*&^%\$#@~`￥¥£€+−×÷=≠≈≤≥±∓√∛π∞∑∏∫∂∆∇°′″∠⊥∥∈∉⊂⊃∪∩∅∴∵∝‰‱²³¹⁰⁴⁵⁶⁷⁸⁹½⅓¼¾℃℉αβγδεθλμνξρσφψωΩΔΣ★☆○●◎□■△▲▽▼◇◆→←↑↓↔⇒⇔✓✗©®™§¶†‡•※"
private val KeyBg = Color(0xEBFFFFFF)
private val KbBrush = Brush.verticalGradient(listOf(Color(0xFFB71C1C), Color(0xFFF9A825), Color(0xFF212121))) // 彝族红、黄、黑

/** 手写草稿本的笔画 */
class SStroke(val color: Color, val width: Float) { val pts = mutableStateListOf<Offset>() }
object Scratch {
    val strokes = mutableStateListOf<SStroke>()
    var color by mutableStateOf(Color.Black)
    var width by mutableFloatStateOf(6f)
}

fun evalExpr(s: String): String {
    try {
        val toks = ArrayList<String>(); var cur = ""
        for (c in s) {
            if (c in "+−×÷") { if (cur.isEmpty() && c == '−') cur = "-" else { toks.add(cur); toks.add(c.toString()); cur = "" } } else cur += c
        }
        toks.add(cur)
        val a = ArrayList<String>(); a.add(toks[0]); var i = 1
        while (i < toks.size) {
            val op = toks[i]; val n = toks[i + 1]
            if (op == "×" || op == "÷") { val l = a.removeAt(a.size - 1).toDouble(); val r = n.toDouble(); a.add((if (op == "×") l * r else l / r).toString()) }
            else { a.add(op); a.add(n) }
            i += 2
        }
        var v = a[0].toDouble(); i = 1
        while (i < a.size) { val r = a[i + 1].toDouble(); v = if (a[i] == "+") v + r else v - r; i += 2 }
        if (v.isNaN() || v.isInfinite()) return "错误"
        return if (v == Math.floor(v) && Math.abs(v) < 1e15) v.toLong().toString() else String.format(java.util.Locale.US, "%.8f", v).trimEnd('0').trimEnd('.')
    } catch (e: Throwable) { return "错误" }
}

/** 内置输入法：彝文(拼音候选+字表) / 中文拼音(ü用v) / EN。数字行、符号、键盘菜单（文本编辑、剪切板、草稿本、计算器）。
 *  长按语言键：弹出三个圆圈（右：彝文 ꆈꌠ，右上45°：中文，上：EN）。onPaste==null 时（做题/考试）不提供复制粘贴 */
@Composable
fun AppKeyboard(
    kind: Int, text: String, onTextRaw: (String) -> Unit, onBackRaw: () -> Unit,
    onHide: (() -> Unit)? = null, onPaste: (() -> Unit)? = null, onEnter: (() -> Unit)? = null, ctl: ImeControl? = null
) {
    val ctx = LocalContext.current
    var mode by remember(kind) { mutableIntStateOf(kind) }
    var buf by remember { mutableStateOf("") }
    var panel by remember { mutableIntStateOf(0) } // 0键盘 1符号 2文本编辑 3剪切板 4草稿本 5计算器 6彝文字表 7部首 8笔画 9输入法
    // 剪切板“搜索/编辑”时，键盘输入进入搜索框/编辑框而不是目标文本
    var route by remember { mutableIntStateOf(0) } // 0正常 1剪切板搜索 2剪切板编辑
    var routeBuf by remember { mutableStateOf("") }
    var clipQuery by remember { mutableStateOf("") }
    var editIdx by remember { mutableIntStateOf(-1) }
    val onText: (String) -> Unit = { s -> when (route) { 1 -> clipQuery += s; 2 -> routeBuf += s; else -> onTextRaw(s) } }
    val onBack: () -> Unit = { when (route) { 1 -> clipQuery = clipQuery.dropLast(1); 2 -> routeBuf = routeBuf.dropLast(1); else -> onBackRaw() } }
    LaunchedEffect(Unit) { ClipHistory.init(ctx) }
    var shift by remember { mutableStateOf(false) }
    val clipOk = onPaste != null
    var method by remember { mutableIntStateOf(0) } // 彝文输入法：0 拼音 1 五笔（笔画码）
    val ime = remember(buf, mode, method) { if (mode == K_YI) (if (method == 1) YiIme.wubiResult(buf) else YiIme.candidates(buf)) else YiIme.ImeResult(emptyList(), emptyList()) }
    val zhC = remember(buf, text, mode) {
        if (mode == K_ZH) (if (buf.isEmpty()) Repo.zhNext(text) else Repo.pyCands(buf.replace("'", ""))) else emptyList()
    }
    fun setMode(m: Int) { mode = m; buf = ""; if (panel == 6) panel = 0 }
    fun clearAll() { repeat(text.length) { onBack() } }

    Column(Modifier.fillMaxWidth().background(KbBrush).padding(4.dp)) {
        // 最近输入的内容（输入栏高于键盘，方便看见刚输入的字）
        Box(Modifier.fillMaxWidth().height(30.dp).padding(bottom = 2.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x66FFFFFF)).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) Text("…", color = Color.White, fontSize = 13.sp)
            else if (Repo.hasYi(text)) Text(tailOf(text, 24), fontSize = 18.sp, color = Color.White, maxLines = 1, fontFamily = Fonts.family)
            else Text(tailOf(text, 36), fontSize = 16.sp, color = Color.White, maxLines = 1)
        }
        // 键盘菜单
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(2 to "文本编辑", 3 to "剪切板", 9 to "输入法", 4 to "草稿本", 5 to "计算器").forEach { (p, n) ->
                Box(Modifier.clip(RoundedCornerShape(14.dp)).background(if (panel == p) Color(0xFFFFD54F) else Color(0x55FFFFFF)).clickable { panel = if (panel == p) 0 else p }.padding(horizontal = 12.dp, vertical = 5.dp)) {
                    Text(I18n.t(n), fontSize = 13.sp, color = if (panel == p) Color.Black else Color.White)
                }
            }
            if (onHide != null) Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x55FFFFFF)).clickable { onHide() }.padding(horizontal = 12.dp, vertical = 5.dp)) { Text("⌄", fontSize = 13.sp, color = Color.White) }
        }
        // 候选栏
        Row(Modifier.fillMaxWidth().height(46.dp).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
            when (mode) {
                K_YI -> {
                    Text(if (buf.isEmpty()) I18n.t(if (method == 1) "点击笔画图标输入：横、竖、撇、捺、弧" else "输入拼音如 ne，或点「字表」") else ime.segs.joinToString(" ' ").ifEmpty { buf }, fontSize = 13.sp, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
                    ime.cands.forEach { c ->
                        Column(Modifier.clickable { onText(c.text); YiIme.learn(c.text); buf = c.rest }.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.text, fontSize = 24.sp, color = Color.White, maxLines = 1, fontFamily = Fonts.family)
                            Text(Repo.pinyin(c.text), fontSize = 9.sp, color = Color(0xFFFFE0B2), maxLines = 1)
                            YiIme.meaning(c.text).takeIf { it.isNotEmpty() }?.let { Text(it, fontSize = 9.sp, color = Color.White, maxLines = 1) }
                        }
                    }
                }
                K_ZH -> {
                    Text(if (buf.isEmpty()) I18n.t("拼音输入（ü 用 v），如 ni；联想：") else buf, fontSize = 13.sp, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
                    zhC.forEach { c -> Text(c.toString(), fontSize = 26.sp, color = Color.White, modifier = Modifier.clickable { onText(c.toString()); buf = "" }.padding(horizontal = 10.dp)) }
                }
                else -> Text(if (shift) I18n.t("字母输入（大写）") else I18n.t("字母输入"), fontSize = 13.sp, color = Color.White, modifier = Modifier.padding(horizontal = 6.dp))
            }
        }
        if (route != 0 && panel == 0) {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xCCFFFFFF)).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text((if (route == 1) I18n.t("搜索") else I18n.t("编辑")) + "：" + tailOf(if (route == 1) clipQuery else routeBuf, 20), fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                TextButton(onClick = {
                    if (route == 2 && editIdx in ClipHistory.items.indices) { val l = ClipHistory.items.toMutableList(); l[editIdx] = l[editIdx].copy(text = routeBuf); ClipHistory.update(l) }
                    route = 0; panel = 3
                }) { Text("完成") }
            }
        }
        // 面板 / 键区
        when (panel) {
            6 -> LazyVerticalGrid(GridCells.Fixed(8), Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF))) {
                items((0xA000..0xA48C).toList()) { cp ->
                    val ch = cp.toChar()
                    Column(Modifier.fillMaxWidth().clickable { onText(ch.toString()) }.padding(vertical = 3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(ch.toString(), fontSize = 22.sp, textAlign = TextAlign.Center, fontFamily = Fonts.family)
                        Text(Repo.annot(ch) ?: "", fontSize = 9.sp, color = PyColor)
                    }
                }
            }
            1 -> LazyVerticalGrid(GridCells.Fixed(9), Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF))) {
                items(SYMS.toList()) { ch ->
                    Text(ch.toString(), fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable { onText(ch.toString()) }.padding(vertical = 9.dp))
                }
            }
            2 -> EditPanel(text, clipOk, ctl, onTextRaw, onBackRaw) { s -> if (s.isNotEmpty()) Clip.copy(ctx, s) }
            3 -> ClipPanel(
                clipOk, onText,
                onSearch = { route = 1; panel = 0 }, onEdit = { i, s -> editIdx = i; routeBuf = s; route = 2; panel = 0 },
                query = clipQuery
            )
            8 -> StrokePanel(onText)
            9 -> Column(Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val yi = mode == K_YI
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { method = 0; buf = ""; panel = 0 }, modifier = Modifier.weight(1f)) { Text("拼音") }
                    Button(onClick = { method = 1; buf = ""; panel = 0 }, modifier = Modifier.weight(1f), enabled = yi) { Text("五笔（笔画）") }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { panel = 7 }, modifier = Modifier.weight(1f), enabled = yi) { Text("部首") }
                    Button(onClick = { panel = 8 }, modifier = Modifier.weight(1f), enabled = yi) { Text("笔画检字") }
                }
                if (!yi) Text("部首、笔画输入只在彝文输入模式可用", fontSize = 12.sp, color = Color.Gray)
            }
            7 -> RadicalPanel(onText)
            4 -> ScratchPanel()
            5 -> CalcPanel(onText)
            else -> {
                if (mode == K_YI && method == 1) {
                    Row(Modifier.fillMaxWidth().height(62.dp).padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(
                            Triple("横", R.drawable.stroke_heng, "横"),
                            Triple("竖", R.drawable.stroke_shu, "竖"),
                            Triple("撇", R.drawable.stroke_pie, "撇"),
                            Triple("捺", R.drawable.stroke_na, "捺"),
                            Triple("弧", R.drawable.stroke_hu, "弧")
                        ).forEach { (label, icon, code) ->
                            Column(
                                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFFF7F1E8)).clickable { buf += code }
                                    .padding(2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Image(painterResource(icon), contentDescription = label, modifier = Modifier.weight(1f).fillMaxWidth())
                                Text(label, fontSize = 10.sp, color = Color.Black)
                            }
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        "1234567890".forEach { ch -> Key(ch.toString(), Modifier.weight(1f)) { if (mode == K_YI && method == 0 && buf.isNotEmpty() && ch in '1'..'3') buf += ch else onText(ch.toString()) } }
                    }
                }
                if (!(mode == K_YI && method == 1)) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    "qwertyuiop".forEach { ch ->
                        val label = if (mode == K_ABC && shift) ch.uppercaseChar().toString() else ch.toString()
                        Key(label, Modifier.weight(1f)) { if (mode == K_ABC) onText(label) else if (!(mode == K_YI && method == 1)) buf += ch }
                    }
                }
                if (!(mode == K_YI && method == 1)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    "asdfghjkl".forEach { ch ->
                        val label = if (mode == K_ABC && shift) ch.uppercaseChar().toString() else ch.toString()
                        Key(label, Modifier.weight(1f)) { if (mode == K_ABC) onText(label) else if (!(mode == K_YI && method == 1)) buf += ch }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Key(I18n.t("符号"), Modifier.weight(1.3f)) { panel = 1 }
                    "zxcvbnm".forEach { ch ->
                        val label = if (mode == K_ABC && shift) ch.uppercaseChar().toString() else ch.toString()
                        Key(label, Modifier.weight(1f)) { if (mode == K_ABC) onText(label) else if (!(mode == K_YI && method == 1)) buf += ch }
                    }
                    // 撇号：彝文输入模式下是隔字符（不输出），字母输入模式下输出 '
                    Key("'", Modifier.weight(1f)) { if (mode == K_ABC) onText("'") else if (buf.isNotEmpty() && !buf.endsWith("'")) buf += "'" }
                }
                }
            }
        }
        // 底行
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            LangKey(mode, Modifier.weight(1.3f), onTap = { setMode((mode + 1) % 3) }, onPick = { setMode(it) })
            if (panel != 0 && panel != 6) Key("⌨", Modifier.weight(1f)) { panel = 0 }
            if (mode == K_YI) Key(if (panel == 6) "ABC" else I18n.t("字表"), Modifier.weight(1.2f)) { panel = if (panel == 6) 0 else 6 }
            if (mode == K_ABC) {
                Key(if (shift) "⇧开" else "⇧", Modifier.weight(1f)) { shift = !shift }
                Key(",", Modifier.weight(0.8f)) { onText(",") }
                Key(".", Modifier.weight(0.8f)) { onText(".") }
            } else {
                Key("，", Modifier.weight(0.9f)) { onText("，") }
                Key("。", Modifier.weight(0.9f)) { onText("。") }
            }
            Key(I18n.t("空格"), Modifier.weight(1.8f)) {
                if (mode == K_YI && buf.isNotEmpty()) { ime.cands.firstOrNull()?.let { onText(it.text); YiIme.learn(it.text); buf = it.rest } }
                else if (mode == K_ZH && buf.isNotEmpty()) { zhC.firstOrNull()?.let { onText(it.toString()) }; buf = "" }
                else onText(" ")
            }
            Key("⌫", Modifier.weight(1.2f)) { if ((mode == K_YI || mode == K_ZH) && buf.isNotEmpty()) buf = buf.dropLast(1) else onBack() }
            if (onEnter != null) Key("⏎", Modifier.weight(1f)) { onEnter() }
            if (onPaste != null) Key(I18n.t("粘贴"), Modifier.weight(1.1f)) { onPaste() }
        }
    }
}

@Composable
private fun LangKey(mode: Int, modifier: Modifier, onTap: () -> Unit, onPick: (Int) -> Unit) {
    var radial by remember { mutableStateOf(false) }
    Box(
        modifier.height(46.dp).clip(RoundedCornerShape(6.dp)).background(KeyBg).combinedClickable(onClick = onTap, onLongClick = { radial = true }),
        contentAlignment = Alignment.Center
    ) {
        Text(listOf("ꆈꌠ", "中文", "EN")[mode], fontSize = 14.sp, fontFamily = Fonts.family)
        if (radial) {
            Popup(alignment = Alignment.BottomStart, onDismissRequest = { radial = false }, properties = PopupProperties(focusable = true)) {
                Box(Modifier.size(130.dp, 160.dp)) {
                    Circle("ꆈꌠ", Modifier.offset(67.dp, 116.dp)) { onPick(0); radial = false }   // 右：彝文
                    Circle("中文", Modifier.offset(52.dp, 65.dp)) { onPick(1); radial = false }   // 右上 45°：中文
                    Circle("EN", Modifier.offset(1.dp, 50.dp)) { onPick(2); radial = false }      // 上：英文
                }
            }
        }
    }
}

@Composable
private fun Circle(label: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(44.dp).clip(CircleShape).background(Color(0xFFF9A825)).border(2.dp, Color(0xFFB71C1C), CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 13.sp, color = Color.Black, fontFamily = Fonts.family) }
}

@Composable
fun ScratchPanel(h: androidx.compose.ui.unit.Dp = 216.dp) {
    Column(Modifier.fillMaxWidth().height(h).background(Color(0xF2FFFFFF))) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf(Color.Black, Color(0xFFB71C1C), Color(0xFF1565C0), Color(0xFF2E7D32), Color(0xFFF57C00), Color(0xFF6A1B9A)).forEach { c ->
                Box(Modifier.size(26.dp).clip(CircleShape).background(c).border(if (Scratch.color == c) 3.dp else 0.dp, Color(0xFFF9A825), CircleShape).clickable { Scratch.color = c })
            }
            Text(I18n.t("粗细"), fontSize = 12.sp)
            Slider(value = Scratch.width, onValueChange = { Scratch.width = it }, valueRange = 2f..30f, modifier = Modifier.width(120.dp))
            TextButton(onClick = { if (Scratch.strokes.isNotEmpty()) Scratch.strokes.removeAt(Scratch.strokes.size - 1) }) { Text("撤销") }
            TextButton(onClick = { Scratch.strokes.clear() }) { Text("清除") }
        }
        Canvas(
            Modifier.fillMaxSize().pointerInput(Unit) {
                detectDragGestures(
                    onDragStart = { o -> val s = SStroke(Scratch.color, Scratch.width); s.pts.add(o); Scratch.strokes.add(s) },
                    onDrag = { ch, _ -> Scratch.strokes.lastOrNull()?.pts?.add(ch.position) }
                )
            }
        ) {
            Scratch.strokes.forEach { s ->
                for (i in 1 until s.pts.size) drawLine(color = s.color, start = s.pts[i - 1], end = s.pts[i], strokeWidth = s.width, cap = StrokeCap.Round)
                if (s.pts.size == 1) drawCircle(color = s.color, radius = s.width / 2, center = s.pts[0])
            }
        }
    }
}

@Composable
private fun CalcPanel(onInsert: (String) -> Unit) {
    var expr by remember { mutableStateOf("") }
    var res by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth().height(216.dp).background(Color(0xF2FFFFFF)).padding(4.dp)) {
        Text(expr.ifEmpty { "0" } + (if (res.isNotEmpty()) " = $res" else ""), fontSize = 18.sp, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "−"), listOf("0", ".", "=", "+")).forEach { r ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                r.forEach { k ->
                    Key(k, Modifier.weight(1f).fillMaxHeight().padding(2.dp)) { if (k == "=") res = evalExpr(expr) else { expr += k; res = "" } }
                }
            }
        }
        Row(Modifier.fillMaxWidth().height(40.dp)) {
            Key("C", Modifier.weight(1f).padding(2.dp)) { expr = ""; res = "" }
            Key("⌫", Modifier.weight(1f).padding(2.dp)) { expr = expr.dropLast(1); res = "" }
            Key(I18n.t("插入"), Modifier.weight(2f).padding(2.dp)) { val v = if (res.isNotEmpty() && res != "错误") res else expr; if (v.isNotEmpty()) onInsert(v) }
        }
    }
}

@Composable
private fun Key(t: String, m: Modifier, onClick: () -> Unit) {
    Box(
        m.height(46.dp).clip(RoundedCornerShape(6.dp)).background(KeyBg).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(t, fontSize = 14.sp, color = Color.Black) }
}

/** 部首检字输入：26 个部首（键位 a–z 为提示）→ 该部首的字，按附加笔画数分组；点字即输入 */
@Composable
private fun RadicalPanel(onText: (String) -> Unit) {
    var sel by remember { mutableIntStateOf(-1) }
    val r = Repo.radicals.getOrNull(sel)
    Column(Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF))) {
        if (r == null) {
            LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxSize()) {
                itemsIndexed(Repo.radicals) { i, x ->
                    Column(Modifier.clickable { sel = i }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(x.rad.substringBefore('（'), fontSize = 24.sp, fontFamily = Fonts.family)
                        Text(('a' + i).toString() + " · " + x.groups.sumOf { it.second.length }, fontSize = 9.sp, color = PyColor)
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { sel = -1 }) { Text("‹ 返回") }
                Text(r.rad.substringBefore('（'), fontSize = 22.sp, fontFamily = Fonts.family)
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 6.dp)) {
                r.groups.forEach { (n, chars) ->
                    item {
                        Text(if (n == 0) I18n.t("部首本身") else I18n.f("{0} 画", n), fontSize = 12.sp, color = Color.Gray)
                        FlowRow {
                            chars.forEach { c ->
                                Column(Modifier.clickable { onText(c.toString()) }.padding(horizontal = 6.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(c.toString(), fontSize = 24.sp, fontFamily = Fonts.family)
                                    Text(Repo.annot(c) ?: "", fontSize = 9.sp, color = PyColor)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 输入法控制：由系统输入法服务提供（移动光标、选择文本等） */
class ImeControl(
    val move: (Int) -> Unit,            // -1 左 +1 右 -2 到开头 +2 到末尾
    val toggleSelect: () -> Boolean,    // 切换“选择”状态，返回是否处于选择状态
    val selectAll: () -> Unit,
    val copy: () -> Unit,
    val delete: () -> Unit,
    val clear: () -> Unit
)

@Composable
private fun CtlKey(label: String, modifier: Modifier = Modifier, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.padding(2.dp).clip(RoundedCornerShape(8.dp)).background(if (on) Color(0xFFFFD54F) else if (enabled) Color(0xFFF3E5D0) else Color(0xFFE0E0E0))
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) { Text(label, fontSize = 15.sp, color = if (enabled) Color.Black else Color.Gray, fontFamily = Fonts.family) }
}

/** 文本编辑：左半是十字方向键（上∧ 下V 左< 右>，中间“选择”，左下 ｜← 到开头，右下 →｜ 到末尾）；右半 4 行 2 列：全选、复制、删除、清空 */
@Composable
private fun EditPanel(text: String, clipOk: Boolean, ctl: ImeControl?, onText: (String) -> Unit, onBack: () -> Unit, copyText: (String) -> Unit) {
    var selecting by remember { mutableStateOf(false) }
    var allSel by remember { mutableStateOf(false) }
    val has = ctl != null
    Row(Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF)).padding(6.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.weight(1f)) { Spacer(Modifier.weight(1f)); CtlKey("∧", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(-3) }; Spacer(Modifier.weight(1f)) }
            Row(Modifier.weight(1f)) {
                CtlKey("<", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(-1) }
                CtlKey(I18n.t("选择"), Modifier.weight(1f).fillMaxHeight(), on = selecting, enabled = has) { selecting = ctl?.toggleSelect?.invoke() ?: false }
                CtlKey(">", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(1) }
            }
            Row(Modifier.weight(1f)) {
                CtlKey("｜←", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(-2) }
                CtlKey("V", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(3) }
                CtlKey("→｜", Modifier.weight(1f).fillMaxHeight(), enabled = has) { ctl?.move?.invoke(2) }
            }
        }
        Spacer(Modifier.width(6.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            Row(Modifier.weight(1f)) {
                CtlKey(I18n.t("全选"), Modifier.weight(1f).fillMaxHeight()) { if (ctl != null) ctl.selectAll() else allSel = true }
                CtlKey(I18n.t("复制"), Modifier.weight(1f).fillMaxHeight(), enabled = clipOk) { if (ctl != null) ctl.copy() else copyText(text) }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.weight(1f)) {
                CtlKey(I18n.t("删除"), Modifier.weight(1f).fillMaxHeight()) { if (ctl != null) ctl.delete() else if (allSel) { repeat(text.length) { onBack() }; allSel = false } else onBack() }
                CtlKey(I18n.t("清空"), Modifier.weight(1f).fillMaxHeight()) { if (ctl != null) ctl.clear() else repeat(text.length) { onBack() } }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

/** 剪切板：搜索、收藏、编辑、置顶、删除、多选、全选 */
@Composable
private fun ClipPanel(clipOk: Boolean, onText: (String) -> Unit, onSearch: () -> Unit, onEdit: (Int, String) -> Unit, query: String) {
    val sel = remember { mutableStateListOf<String>() }
    var multi by remember { mutableStateOf(false) }
    val shown = ClipHistory.items.filter { query.isEmpty() || it.text.contains(query, true) }
    fun mutate(f: (ClipItem) -> ClipItem) { ClipHistory.update(ClipHistory.items.map { if (it.text in sel) f(it) else it }) }
    Column(Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF)).padding(4.dp)) {
        if (!clipOk) { Text("做题和考试时不能复制、粘贴", fontSize = 12.sp, color = Color.Gray); return@Column }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            TextButton(onClick = onSearch) { Text(if (query.isEmpty()) "搜索" else "搜索：" + query) }
            TextButton(onClick = { mutate { it.copy(fav = !it.fav) } }, enabled = sel.isNotEmpty()) { Text("收藏") }
            TextButton(onClick = { val i = ClipHistory.items.indexOfFirst { it.text == sel.firstOrNull() }; if (sel.size == 1 && i >= 0) onEdit(i, ClipHistory.items[i].text) }, enabled = sel.size == 1) { Text("编辑") }
            TextButton(onClick = { mutate { it.copy(pinned = !it.pinned) } }, enabled = sel.isNotEmpty()) { Text("置顶") }
            TextButton(onClick = { ClipHistory.update(ClipHistory.items.filter { it.text !in sel }); sel.clear() }, enabled = sel.isNotEmpty()) { Text("删除") }
            TextButton(onClick = { multi = !multi; if (!multi && sel.size > 1) { val f = sel.first(); sel.clear(); sel.add(f) } }) { Text(if (multi) "多选 ✓" else "多选") }
            TextButton(onClick = { sel.clear(); sel.addAll(shown.map { it.text }) }) { Text("全选") }
        }
        if (shown.isEmpty()) Text("暂无内容", fontSize = 13.sp, color = Color.Gray, modifier = Modifier.padding(8.dp))
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.text }) { c ->
                val on = c.text in sel
                Row(Modifier.fillMaxWidth().background(if (on) Color(0xFFFFE082) else Color.Transparent).clickable { if (multi) { if (on) sel.remove(c.text) else sel.add(c.text) } else { sel.clear(); if (!on) sel.add(c.text) } }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((if (c.pinned) "📌 " else "") + (if (c.fav) "★ " else "") + c.text.take(60), fontSize = 14.sp, maxLines = 2, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onText(c.text) }) { Text("↵") }
                }
            }
        }
    }
}

/** 笔画输入：按附加笔画数找字（数据来自部首检字表） */
@Composable
private fun StrokePanel(onText: (String) -> Unit) {
    val byN = remember { val m = java.util.TreeMap<Int, MutableList<Char>>(); Repo.radicals.forEach { r -> r.groups.forEach { (n, cs) -> m.getOrPut(n) { ArrayList() }.addAll(cs.toList()) } }; m }
    var n by remember { mutableIntStateOf(byN.firstKey()) }
    Column(Modifier.fillMaxWidth().height(216.dp).background(Color(0xE6FFFFFF)).padding(4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            byN.keys.forEach { k -> Box(Modifier.clip(RoundedCornerShape(12.dp)).background(if (k == n) Color(0xFFFFD54F) else Color(0xFFF3E5D0)).clickable { n = k }.padding(horizontal = 12.dp, vertical = 6.dp)) { Text(if (k == 0) I18n.t("部首本身") else I18n.f("{0} 画", k), fontSize = 13.sp) } }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            item {
                FlowRow(Modifier.padding(top = 4.dp)) {
                    (byN[n] ?: emptyList<Char>()).forEach { c ->
                        Column(Modifier.clickable { onText(c.toString()) }.padding(horizontal = 6.dp, vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(c.toString(), fontSize = 24.sp, fontFamily = Fonts.family)
                            Text(Repo.annot(c) ?: "", fontSize = 9.sp, color = PyColor)
                        }
                    }
                }
            }
        }
    }
}
