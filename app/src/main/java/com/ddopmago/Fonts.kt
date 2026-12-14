package com.ddopmago

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontFamily
import org.json.JSONArray

/** 现代彝文字体（可更换）；古彝文字体固定内置，不参与更换 */
object Fonts {
    class Item(val name: String, val file: String, val big: String = "")

    var items: List<Item> = emptyList()
    var idx by mutableIntStateOf(0)
    var family by mutableStateOf<FontFamily?>(null)
    var ancient: FontFamily? = null
    private var ancientTf: Typeface? = null
    private val tfCache = HashMap<Int, Typeface>()
    private val famCache = HashMap<Int, FontFamily>()
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences

    fun init(ctx: Context) {
        app = ctx.applicationContext
        prefs = app.getSharedPreferences("yi_font", Context.MODE_PRIVATE)
        val a = JSONArray(app.assets.open("fonts/fonts.json").bufferedReader().use { it.readText() })
        items = (0 until a.length()).map { val o = a.getJSONObject(it); Item(o.getString("name"), o.optString("file", ""), o.optString("big", "")) }
        ancientTf = Typeface.createFromAsset(app.assets, "fonts/ancient_lsty.ttf")
        ancient = FontFamily(ancientTf!!)
        select(prefs.getInt("idx", 0).coerceIn(0, maxOf(0, items.size - 1)), false)
    }

    /** Engenu 字体只含古彝文私用区字符，选作软件字体时现代彝文回退到第一个内置字体 */
    val effIdx: Int get() = if (items.getOrNull(idx)?.big?.isNotEmpty() == true) 0 else idx

    fun typeface(i: Int = effIdx): Typeface? = items.getOrNull(i)?.takeIf { it.big.isEmpty() }?.let { tfCache.getOrPut(i) { Typeface.createFromAsset(app.assets, "fonts/" + it.file) } }
    fun ancientTypeface(): Typeface? = ancientTf
    fun familyOf(i: Int): FontFamily? = typeface(i)?.let { tf -> famCache.getOrPut(i) { FontFamily(tf) } }

    fun select(i: Int, save: Boolean = true) {
        idx = i
        family = familyOf(effIdx)
        if (save) prefs.edit().putInt("idx", i).apply()
    }

    fun bytes(): ByteArray? = items.getOrNull(effIdx)?.takeIf { it.big.isEmpty() }?.let { app.assets.open("fonts/" + it.file).readBytes() }
    fun ancientBytes(): ByteArray = app.assets.open("fonts/ancient_lsty.ttf").readBytes()
}

data class ClipItem(val text: String, val pinned: Boolean = false, val fav: Boolean = false)

object ClipHistory {
    val items = androidx.compose.runtime.mutableStateListOf<ClipItem>()
    private var sp: android.content.SharedPreferences? = null

    fun init(ctx: Context) {
        if (sp != null) return
        sp = ctx.applicationContext.getSharedPreferences("yi_clip", Context.MODE_PRIVATE)
        try {
            val a = org.json.JSONArray(sp!!.getString("c", "[]"))
            for (k in 0 until a.length()) { val o = a.getJSONObject(k); items.add(ClipItem(o.getString("t"), o.optBoolean("p"), o.optBoolean("f"))) }
        } catch (_: Throwable) {}
    }

    fun save() {
        val a = org.json.JSONArray(items.map { org.json.JSONObject().put("t", it.text).put("p", it.pinned).put("f", it.fav) })
        sp?.edit()?.putString("c", a.toString())?.apply()
    }

    fun add(s: String) {
        if (s.isBlank()) return
        val old = items.firstOrNull { it.text == s }
        items.removeAll { it.text == s }
        items.add(items.count { it.pinned }, ClipItem(s, old?.pinned ?: false, old?.fav ?: false).let { if (it.pinned) it else it })
        // 置顶的排在最前面
        val sorted = items.sortedByDescending { it.pinned }
        items.clear(); items.addAll(sorted)
        while (items.size > 60) { val k = items.indexOfLast { !it.pinned && !it.fav }; if (k < 0) break; items.removeAt(k) }
        save()
    }

    fun update(list: List<ClipItem>) { items.clear(); items.addAll(list.sortedByDescending { it.pinned }); save() }
}

object Clip {
    fun copy(ctx: Context, text: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("ddopmago", text))
        ClipHistory.add(text)
        Toast.makeText(ctx, I18n.t("已复制"), Toast.LENGTH_SHORT).show()
    }

    fun paste(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val c = cm.primaryClip
        val s = if (c != null && c.itemCount > 0) c.getItemAt(0).coerceToText(ctx).toString() else ""
        ClipHistory.add(s)
        return s
    }
}
