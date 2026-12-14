@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File

/** 所有保存的文件（不含软件内置文件）都放在文件夹 ddopmagoX：优先 /sdcard/ddopmagoX（授权“所有文件访问”后），否则放在应用的外部文件目录；找不到时自动新建 */
object Dirs {
    fun publicOk(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    fun root(ctx: Context): File {
        val pub = File(Environment.getExternalStorageDirectory(), "ddopmagoX")
        val d = if (publicOk(ctx)) pub else File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "ddopmagoX")
        if (!d.exists()) d.mkdirs()
        if (!d.exists()) return File(ctx.filesDir, "ddopmagoX").also { it.mkdirs() }
        return d
    }

    fun sub(ctx: Context, name: String): File = File(root(ctx), name).also { if (!it.exists()) it.mkdirs() }

    fun copyIn(ctx: Context, uri: Uri, subDir: String): File? = try {
        val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: ("file_" + System.currentTimeMillis())
        var out = File(sub(ctx, subDir), name)
        var n = 1
        while (out.exists()) { out = File(sub(ctx, subDir), name.substringBeforeLast('.') + "_" + n + (if ('.' in name) "." + name.substringAfterLast('.') else "")); n++ }
        ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o, 1 shl 16) } }
        out
    } catch (_: Throwable) { null }
}

/** 主屏幕壁纸：默认 ddopmago-UI.png；可在「主题」里换成图片、视频，并可设置壁纸音频 */
object ThemePrefs {
    var kind by mutableIntStateOf(0)       // 0 默认 1 图片 2 视频
    var path by mutableStateOf("")
    var audio by mutableStateOf("")
    private var sp: android.content.SharedPreferences? = null

    fun init(ctx: Context) {
        val s = ctx.getSharedPreferences("yi_theme", Context.MODE_PRIVATE); sp = s
        kind = s.getInt("kind", 0); path = s.getString("path", "") ?: ""; audio = s.getString("audio", "") ?: ""
        if (kind != 0 && !File(path).exists()) { kind = 0; path = "" }
        if (audio.isNotEmpty() && !File(audio).exists()) audio = ""
    }

    fun set(k: Int, p: String, a: String = audio) {
        kind = k; path = p; audio = a
        sp?.edit()?.putInt("kind", k)?.putString("path", p)?.putString("audio", a)?.apply()
    }
}

fun decodeBitmap(path: String, maxDim: Int = 1600): Bitmap? = try {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, o)
    var s = 1
    while (o.outWidth / s > maxDim || o.outHeight / s > maxDim) s *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
} catch (_: Throwable) { null }

class AppDef(val id: String, val name: String, val glyph: String)

val APPS = listOf(
    AppDef("dict", "词典", "📖"), AppDef("quiz", "做题", "✏️"), AppDef("read", "阅读", "📚"), AppDef("player", "播放器", "▶️"),
    AppDef("fun", "休闲", "🎮"), AppDef("office", "Office", "📄"), AppDef("fav", "收藏", "⭐"), AppDef("note", "笔记", "📝"),
    AppDef("calc", "计算器", "🧮"), AppDef("files", "文件管理", "📁"), AppDef("batch", "文件批量修改", "🔧"), AppDef("zip", "解压缩", "📦"),
    AppDef("theme", "主题", "🎨"), AppDef("camera", "相机", "📷"), AppDef("crop", "裁剪", "✂️"), AppDef("album", "图册", "🖼️"),
    AppDef("alarm", "闹钟", "⏰"), AppDef("rec", "录音机", "🎙️"), AppDef("settings", "设置", "⚙️")
)

@Composable
fun HomeScreen(onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // 壁纸
        val bmp = remember(ThemePrefs.kind, ThemePrefs.path) { if (ThemePrefs.kind == 1) decodeBitmap(ThemePrefs.path) else null }
        when {
            ThemePrefs.kind == 2 -> AndroidView(
                factory = { c -> VideoView(c).apply { setOnPreparedListener { mp -> mp.isLooping = true; mp.setVolume(0f, 0f) } } },
                update = { v -> if (v.tag != ThemePrefs.path) { v.tag = ThemePrefs.path; v.setVideoPath(ThemePrefs.path); v.start() } },
                modifier = Modifier.fillMaxSize()
            )
            bmp != null -> Image(bmp.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else -> Image(painterResource(R.drawable.bg_ui), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        // 壁纸音频（只在主屏幕上播放）
        DisposableEffect(ThemePrefs.audio) {
            var mp: MediaPlayer? = null
            if (ThemePrefs.audio.isNotEmpty()) try { mp = MediaPlayer().apply { setDataSource(ThemePrefs.audio); isLooping = true; prepare(); start() } } catch (_: Throwable) { mp = null }
            onDispose { try { mp?.stop() } catch (_: Throwable) {}; mp?.release() }
        }
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                YiText("ꅇꂷꇬ", 28.sp, Color.White, Color(0xFFFFE0B2))
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.Text("v" + appVersion(ctx), color = Color(0xCCFFFFFF), fontSize = 11.sp)
            }
            LazyVerticalGrid(GridCells.Fixed(4), Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                items(APPS) { a ->
                    Column(Modifier.padding(vertical = 8.dp).clickable { onOpen(a.id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier.size(58.dp).clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xE6B71C1C), Color(0xE6E65100), Color(0xE6212121)))),
                            contentAlignment = Alignment.Center
                        ) { androidx.compose.material3.Text(a.glyph, fontSize = 28.sp) }
                        Text(a.name, color = Color.White, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }
    }
}

fun appVersion(ctx: Context): String = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (_: Throwable) { "" }

@Composable
fun AppBar(title: String, onBack: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Red, Color(0xFFE65100), Ink))).statusBarsPadding().padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { androidx.compose.material3.Text("‹", color = Color.White, fontSize = 26.sp) }
            Text(title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        Box(Modifier.fillMaxWidth().height(3.dp).background(Brush.horizontalGradient(listOf(Gold, Red, Gold))))
    }
}

/** 还没有完成的 app 占位 */
@Composable
fun ComingScreen(name: String) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(name, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text("敬请期待", color = Color.Gray, fontSize = 16.sp, modifier = Modifier.padding(top = 8.dp))
    }
}

/** 主屏幕 → app：每个 app 单独一页，返回键回主屏幕 */
@Composable
fun AppRoot(st: Store) {
    val exam = remember { ExamState() }
    var cur by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    val startSet: (String, List<Q>) -> Unit = { title, qs -> if (qs.isNotEmpty()) { exam.startWith(title, qs); cur = "quiz" } }
    BackHandler(enabled = cur != null) { cur = null }
    val id = cur
    if (id == null) HomeScreen { cur = it }
    else {
        val def = APPS.firstOrNull { it.id == id }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFFFFF3E0), Color(0xFFFFE0B2), Color(0xFFFFCCBC))))) {
            Image(painterResource(R.drawable.bg_ui), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = 0.42f)
            Column(Modifier.fillMaxSize()) {
                AppBar(def?.name ?: "", { cur = null })
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (id) {
                        "dict" -> TranslateHub(st, query) { query = it }
                        "quiz" -> PracticeHub(st, exam)
                        "read" -> StudyScreen(st, startSet)
                        "player" -> PlayerApp()
                        "fun" -> GamePane(st)
                        "office" -> FilesScreen(st)
                        "fav" -> FavScreen(st, startSet) { cur = it }
                        "note" -> NotesScreen(st)
                        "calc" -> CalcApp()
                        "files" -> FileManager(st) { cur = it }
                        "batch" -> BatchRenameApp()
                        "zip" -> ArchiveApp()
                        "theme" -> ThemeApp()
                        "settings" -> SettingsApp(st)
                        "rec" -> RecorderApp()
                        "crop" -> CropApp()
                        else -> ComingScreen(def?.name ?: "")
                    }
                }
            }
        }
    }
}

/** 主题：壁纸（图片 / 视频）、壁纸音频、软件字体 */
@Composable
fun ThemeApp() {
    val ctx = LocalContext.current
    var msg by remember { mutableStateOf("") }
    val imgPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) Dirs.copyIn(ctx, u, "壁纸")?.let { ThemePrefs.set(1, it.absolutePath); msg = "已设置图片壁纸" }
    }
    val vidPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) Dirs.copyIn(ctx, u, "壁纸")?.let { ThemePrefs.set(2, it.absolutePath); msg = "已设置视频壁纸" }
    }
    val audPick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        if (u != null) Dirs.copyIn(ctx, u, "壁纸")?.let { ThemePrefs.set(ThemePrefs.kind, ThemePrefs.path, it.absolutePath); msg = "已设置壁纸音频" }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("壁纸", fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(when (ThemePrefs.kind) { 1 -> "当前：图片壁纸"; 2 -> "当前：视频壁纸"; else -> "当前：默认壁纸" }, fontSize = 13.sp, color = Color.Gray)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { imgPick.launch(arrayOf("image/*")) }) { Text("图片壁纸") }
            Button(onClick = { vidPick.launch(arrayOf("video/*")) }) { Text("视频壁纸") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { audPick.launch(arrayOf("audio/*")) }) { Text("壁纸音频") }
            OutlinedButton(onClick = { ThemePrefs.set(ThemePrefs.kind, ThemePrefs.path, "") }, enabled = ThemePrefs.audio.isNotEmpty()) { Text("关闭壁纸音频") }
            OutlinedButton(onClick = { ThemePrefs.set(0, "", ""); msg = "已恢复默认壁纸" }) { Text("恢复默认") }
        }
        if (msg.isNotEmpty()) Text(msg, color = Red, fontSize = 13.sp)
        Text("字体", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
        Box(Modifier.height(380.dp)) { AppFontsPane() }
    }
}

/** 设置：语言、拼音模式、输入法、输入法词库、存储位置、记录 */
@Composable
fun SettingsApp(st: Store) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        item { LanguagePane() }
        item {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("存储位置", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(Dirs.root(ctx).absolutePath, fontSize = 12.sp, color = Color.Gray)
                if (!Dirs.publicOk(ctx)) {
                    Text("现在文件保存在应用自己的目录里。授权“所有文件访问”后，会改用 手机存储/ddopmagoX。", fontSize = 12.sp, color = Color.Gray)
                    Button(onClick = {
                        val i = if (Build.VERSION.SDK_INT >= 30) Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + ctx.packageName))
                        else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                        ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }) { Text("授权文件访问") }
                }
            }
        }
        item { Text("记录", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp, 8.dp)) }
        if (st.records.isEmpty()) item { Text("还没有记录。做过的练习、考试、试卷、导入的文件会记在这里。", color = Color.Gray, modifier = Modifier.padding(12.dp)) }
        items(st.records.toList()) { r ->
            val p = r.split("|")
            AppCard {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.getOrElse(2) { "" }.ifBlank { p.getOrElse(1) { "" } }, fontSize = 15.sp)
                        Text(I18n.f("{0} · {1}", p.getOrElse(1) { "" }, p.getOrElse(3) { "" }), fontSize = 12.sp, color = Color.Gray)
                    }
                    Text(p.getOrElse(0) { "" }, fontSize = 11.sp, color = Color.Gray)
                }
            }
        }
    }
}
