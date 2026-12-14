@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.*

/** 科学计算：+ − × ÷ ^ ! % 括号、sin cos tan asin acos atan sinh cosh tanh ln log sqrt cbrt abs exp floor ceil round、π e ans */
object MathEval {
    class Err(msg: String) : Exception(msg)

    fun eval(src: String, deg: Boolean, ans: Double): Double {
        val p = P(src.replace('×', '*').replace('÷', '/').replace('−', '-').replace('π', 'p').replace(" ", ""), deg, ans)
        val v = p.expr()
        if (p.i < p.s.length) throw Err("语法错误")
        return v
    }

    private class P(val s: String, val deg: Boolean, val ans: Double) {
        var i = 0
        fun peek(): Char = if (i < s.length) s[i] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (true) {
                val c = peek()
                if (c == '+') { i++; v += term() }
                else if (c == '-') { i++; v -= term() }
                else return v
            }
        }

        fun term(): Double {
            var v = pow()
            while (true) {
                val c = peek()
                if (c == '*') { i++; v *= pow() }
                else if (c == '/') { i++; v /= pow() }
                else return v
            }
        }

        fun pow(): Double {
            val b = unary()
            if (peek() == '^') { i++; return b.pow(pow()) }
            return b
        }

        fun unary(): Double {
            val c = peek()
            if (c == '-') { i++; return -unary() }
            if (c == '+') { i++; return unary() }
            return post()
        }

        fun post(): Double {
            var v = prim()
            while (true) {
                val c = peek()
                if (c == '!') { i++; v = fact(v) }
                else if (c == '%') { i++; v /= 100.0 }
                else return v
            }
        }

        fun fact(v: Double): Double {
            if (v < 0 || v != floor(v) || v > 170) throw Err("阶乘只能用于 0~170 的整数")
            var r = 1.0
            for (k in 2..v.toInt()) r *= k
            return r
        }

        fun prim(): Double {
            val c = peek()
            if (c == '(') {
                i++
                val v = expr()
                if (peek() != ')') throw Err("缺少右括号")
                i++
                return v
            }
            if (c.isDigit() || c == '.') {
                val st = i
                while (peek().isDigit() || peek() == '.') i++
                return s.substring(st, i).toDoubleOrNull() ?: throw Err("数字格式错误")
            }
            if (c.isLetter()) {
                val st = i
                while (peek().isLetter()) i++
                val n = s.substring(st, i)
                when (n) {
                    "p" -> return PI
                    "e" -> return E
                    "ans" -> return ans
                }
                if (peek() != '(') throw Err("未知符号 $n")
                i++
                val a = expr()
                if (peek() != ')') throw Err("缺少右括号")
                i++
                val r = if (deg) a * PI / 180 else a
                return when (n) {
                    "sin" -> sin(r); "cos" -> cos(r); "tan" -> tan(r)
                    "asin" -> asin(a).let { if (deg) it * 180 / PI else it }
                    "acos" -> acos(a).let { if (deg) it * 180 / PI else it }
                    "atan" -> atan(a).let { if (deg) it * 180 / PI else it }
                    "sinh" -> sinh(a); "cosh" -> cosh(a); "tanh" -> tanh(a)
                    "ln" -> ln(a); "log" -> log10(a); "sqrt" -> sqrt(a); "cbrt" -> cbrt(a)
                    "abs" -> abs(a); "exp" -> exp(a); "floor" -> floor(a); "ceil" -> ceil(a); "round" -> round(a)
                    else -> throw Err("未知函数 $n")
                }
            }
            throw Err("语法错误")
        }
    }

    fun fmt(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "错误"
        if (v == floor(v) && abs(v) < 1e15) return v.toLong().toString()
        return String.format(java.util.Locale.US, "%.10g", v).let { s -> if ('e' in s) s else s.trimEnd('0').trimEnd('.') }
    }
}

@Composable
private fun CalcKey(label: String, modifier: Modifier, bg: Color = Color(0xFFF3E5D0), onClick: () -> Unit) {
    Box(modifier.padding(2.dp).clip(RoundedCornerShape(10.dp)).background(bg).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        androidx.compose.material3.Text(label, fontSize = 18.sp, color = Color.Black)
    }
}

/** 计算器：科学计算 + 草稿本 */
@Composable
fun CalcApp() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var expr by rememberSaveable { mutableStateOf("") }
    var res by rememberSaveable { mutableStateOf("") }
    var deg by rememberSaveable { mutableStateOf(true) }
    var ans by remember { mutableDoubleStateOf(0.0) }
    val hist = remember { mutableStateListOf<String>() }
    fun add(s: String) { expr += s; res = "" }
    fun equal() {
        if (expr.isBlank()) return
        try { val v = MathEval.eval(expr, deg, ans); ans = v; res = MathEval.fmt(v); hist.add(0, "$expr = $res"); while (hist.size > 8) hist.removeAt(hist.size - 1) }
        catch (e: Throwable) { res = e.message ?: "错误" }
    }
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab, containerColor = Color.White) {
            Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("计算") })
            Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("草稿本") })
        }
        if (tab == 1) { ScratchPanel(480.dp); return@Column }
        Column(Modifier.fillMaxWidth().background(Color.White).padding(12.dp)) {
            androidx.compose.material3.Text(expr.ifEmpty { "0" }, fontSize = 24.sp, maxLines = 2, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            androidx.compose.material3.Text(res, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Red, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth())
            hist.take(2).forEach { androidx.compose.material3.Text(it, fontSize = 11.sp, color = Color.Gray, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth()) }
        }
        val rows = listOf(
            listOf("sin(", "cos(", "tan(", "ln(", "log("),
            listOf("asin(", "acos(", "atan(", "sqrt(", "cbrt("),
            listOf("(", ")", "^", "!", "%"),
            listOf("7", "8", "9", "÷", "C"),
            listOf("4", "5", "6", "×", "⌫"),
            listOf("1", "2", "3", "−", "ans"),
            listOf("0", ".", "π", "+", "e")
        )
        Column(Modifier.weight(1f).padding(6.dp)) {
            rows.forEach { r ->
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    r.forEach { k ->
                        CalcKey(k.removeSuffix("("), Modifier.weight(1f).fillMaxHeight(), if (k == "C" || k == "⌫") Color(0xFFFFCDD2) else Color(0xFFF3E5D0)) {
                            when (k) {
                                "C" -> { expr = ""; res = "" }
                                "⌫" -> { expr = expr.dropLast(1); res = "" }
                                else -> add(k)
                            }
                        }
                    }
                }
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                CalcKey(if (deg) "DEG" else "RAD", Modifier.weight(1f).fillMaxHeight(), Color(0xFFFFE082)) { deg = !deg }
                CalcKey("x²", Modifier.weight(1f).fillMaxHeight()) { add("^2") }
                CalcKey("exp", Modifier.weight(1f).fillMaxHeight()) { add("exp(") }
                CalcKey("=", Modifier.weight(2f).fillMaxHeight(), Color(0xFFFFB74D)) { equal() }
            }
        }
    }
}
