@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.ddopmago

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DISK = listOf(Color(0xFFB71C1C), Color(0xFFF9A825), Color(0xFF212121), Color(0xFFE65100))
private val NIGHT = Brush.verticalGradient(listOf(Color(0xFF1A1A1A), Color(0xFF5D1010)))

/** 汉诺塔 ꉌꆈꄤ（黑心之塔）：关卡模式 / 无尽模式；黑、红、黄三色彝族风格 */
@Composable
fun HanoiGame(st: Store, onExit: () -> Unit) {
    var endless by rememberSaveable { mutableStateOf(false) }
    var n by rememberSaveable { mutableIntStateOf(0) } // 0 = 选择界面
    if (n > 0) { HanoiPlay(st, n, endless) { n = 0 }; return }
    Column(Modifier.fillMaxSize().background(NIGHT).padding(16.dp)) {
        TextButton(onClick = onExit) { Text("‹ 返回", color = Color.White) }
        YiText("ꉌꆈꄤ", 48.sp, Gold, Color(0xFFFFE0B2))
        Text("汉诺塔（黑心之塔）", fontSize = 16.sp, color = Color.White, modifier = Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = !endless, onClick = { endless = false }, label = { Text("关卡模式") })
            FilterChip(selected = endless, onClick = { endless = true }, label = { Text("无尽模式") })
        }
        Text("把所有圆盘从左边的塔搬到右边的塔，每次只能搬一个，大盘不能压在小盘上。点一座塔选中顶上的盘，再点另一座塔放下。6 层以上有限时。",
            fontSize = 12.sp, color = Color(0xFFFFE0B2), modifier = Modifier.padding(vertical = 8.dp))
        Text(if (endless) "无尽模式：从 3 层开始，通关后自动加一层" else "关卡模式：选择层数", fontSize = 13.sp, color = Color.White)
        if (endless) Button(onClick = { n = 3 }, modifier = Modifier.padding(top = 8.dp)) { Text("开始") }
        else FlowRow(Modifier.padding(top = 8.dp)) {
            (3..10).forEach { k ->
                Column(Modifier.padding(4.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFFF9A825)).clickable { n = k }.padding(horizontal = 14.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(I18n.f("{0} 层", k), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    Text(st.hanoiBest(k)?.let { I18n.f("最好 {0} 步", it) } ?: I18n.f("最少 {0} 步", (1 shl k) - 1), fontSize = 10.sp, color = Color.Black)
                }
            }
        }
    }
}

@Composable
private fun HanoiPlay(st: Store, startN: Int, endless: Boolean, onBack: () -> Unit) {
    var n by remember { mutableIntStateOf(startN) }
    var run by remember { mutableIntStateOf(0) }
    val pegs = remember(n, run) { listOf(mutableStateListOf<Int>().apply { for (d in n downTo 1) add(d) }, mutableStateListOf<Int>(), mutableStateListOf<Int>()) }
    var sel by remember(n, run) { mutableIntStateOf(-1) }
    var moves by remember(n, run) { mutableIntStateOf(0) }
    var secs by remember(n, run) { mutableIntStateOf(0) }
    var msg by remember(n, run) { mutableStateOf("") }
    var done by remember(n, run) { mutableStateOf(false) }
    var failed by remember(n, run) { mutableStateOf(false) }
    var award by remember(n, run) { mutableIntStateOf(0) }
    val hist = remember(n, run) { mutableStateListOf<Pair<Int, Int>>() }
    val min = (1 shl n) - 1
    val factor = when { n <= 5 -> 0.0; n <= 7 -> 1.6; n <= 9 -> 1.15; n <= 12 -> 0.95; else -> 0.9 }
    val limit = if (factor == 0.0) 0 else (min * factor).toInt()
    DisposableEffect(n, run) {
        val h = Handler(Looper.getMainLooper())
        val r = object : Runnable { override fun run() { if (!done && !failed) { secs++; if (limit > 0 && secs >= limit) failed = true }; h.postDelayed(this, 1000) } }
        h.postDelayed(r, 1000)
        onDispose { h.removeCallbacks(r) }
    }
    fun tap(i: Int) {
        if (done || failed) return
        if (sel < 0) { if (pegs[i].isNotEmpty()) { sel = i; msg = "" } }
        else if (sel == i) sel = -1
        else {
            val from = pegs[sel]; val to = pegs[i]
            if (to.isNotEmpty() && to.last() < from.last()) { msg = "大盘不能压在小盘上"; sel = -1 }
            else {
                to.add(from.removeAt(from.size - 1)); hist.add(sel to i); moves++; sel = -1; msg = ""
                if (pegs[2].size == n) {
                    done = true
                    // 优秀操作才有积分：最少步数 1.0 分；不超过 120% 0.5 分；不超过 150% 0.1 分
                    award = when { moves == min -> 10; moves <= (min * 1.2).toInt() -> 5; moves <= (min * 1.5).toInt() -> 1; else -> 0 }
                    if (award > 0) st.addPoints(award, "游戏里的优秀操作")
                    st.setHanoiBest(n, moves)
                }
            }
        }
    }
    fun undo() {
        if (done || failed || hist.isEmpty()) return
        val (a, b) = hist.removeAt(hist.size - 1)
        pegs[a].add(pegs[b].removeAt(pegs[b].size - 1)); moves--; sel = -1
    }
    Column(Modifier.fillMaxSize().background(NIGHT).padding(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("‹ 返回", color = Color.White) }
            YiText("ꉌꆈꄤ", 22.sp, Gold, Color(0xFFFFE0B2))
            Spacer(Modifier.weight(1f))
            Text(I18n.f("{0} 层", n), color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Text(
            I18n.f("步数 {0} · 最少 {1} · 用时 {2} 秒", moves, min, secs) + (if (limit > 0) I18n.f(" · 限时 {0} 秒", limit) else ""),
            color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp)
        )
        Row(Modifier.weight(1f).fillMaxWidth()) {
            (0..2).forEach { i ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable { tap(i) }) {
                    Canvas(Modifier.fillMaxSize()) {
                        val w = size.width; val h = size.height; val baseH = 14f * density
                        drawRoundRect(Color(0xFF8B1A1A), Offset(w * 0.04f, h - baseH), Size(w * 0.92f, baseH), CornerRadius(8f))
                        drawRect(Color(0xFFF9A825), Offset(w / 2 - 6f * density, h * 0.1f), Size(12f * density, h * 0.9f - baseH))
                        val dh = ((h * 0.8f) / maxOf(n, 6)).coerceAtMost(46f * density)
                        pegs[i].forEachIndexed { k, d ->
                            val dw = w * (0.2f + 0.74f * d / n)
                            val lift = if (sel == i && k == pegs[i].size - 1) h * 0.16f else 0f
                            val y = h - baseH - (k + 1) * dh - lift
                            drawRoundRect(DISK[d % 4], Offset(w / 2 - dw / 2, y + 2f), Size(dw, dh - 4f), CornerRadius(12f))
                            drawRect(Color(0x55FFFFFF), Offset(w / 2 - dw / 2 + dw * 0.12f, y + dh * 0.42f), Size(dw * 0.76f, dh * 0.1f))
                        }
                    }
                }
            }
        }
        if (msg.isNotEmpty()) Text(msg, color = Gold, fontSize = 13.sp, modifier = Modifier.padding(vertical = 4.dp))
        if (done) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF9A825)), modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(I18n.f("通关！用了 {0} 步（最少 {1} 步）", moves, min), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                    Text(if (award > 0) I18n.f("优秀操作，获得 {0} 积分", (award / 10).toString() + "." + (award % 10)) else "再试试用最少的步数通关，可以得积分", fontSize = 13.sp, color = Color.Black)
                }
            }
        }
        if (failed) Text("时间到，再来一次", color = Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { undo() }, enabled = hist.isNotEmpty() && !done && !failed) { Text("撤销", color = Color.White) }
            OutlinedButton(onClick = { run++ }) { Text("重来", color = Color.White) }
            if (done && n < (if (endless) 12 else 10)) Button(onClick = { n++ }) { Text("下一层") }
        }
    }
}
