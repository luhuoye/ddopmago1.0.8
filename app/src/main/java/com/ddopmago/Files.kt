@file:OptIn(ExperimentalMaterial3Api::class)

package com.ddopmago

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** 文件的读写与格式转换：TXT / DOCX / XLSX / PPTX / PDF（不依赖第三方库，按 OOXML 最小结构读写） */
object DocIO {
    fun dir(ctx: Context): File = Dirs.sub(ctx, "文档")
    fun ext(f: File) = f.extension.lowercase()
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    private fun unesc(s: String) = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")
    private fun zipText(f: File, name: String): String? = try { ZipFile(f).use { z -> z.getEntry(name)?.let { z.getInputStream(it).readBytes().toString(Charsets.UTF_8) } } } catch (_: Throwable) { null }

    // ---- 文字类：TXT（整段文字）/ DOCX（每行一段）/ PPTX（每页文字，页与页用单独一行 --- 分隔）----
    fun readText(f: File): String = when (ext(f)) {
        "docx" -> zipText(f, "word/document.xml")?.let { x ->
            Regex("<w:p[ >].*?</w:p>", RegexOption.DOT_MATCHES_ALL).findAll(x).joinToString("\n") { p ->
                Regex("<w:t[^>]*>(.*?)</w:t>", RegexOption.DOT_MATCHES_ALL).findAll(p.value).joinToString("") { unesc(it.groupValues[1]) }
            }
        } ?: ""
        "pptx" -> try {
            ZipFile(f).use { z ->
                z.entries().toList().filter { Regex("ppt/slides/slide\\d+\\.xml").matches(it.name) }
                    .sortedBy { it.name.filter { c -> c.isDigit() }.toInt() }
                    .joinToString("\n---\n") { e ->
                        val x = z.getInputStream(e).readBytes().toString(Charsets.UTF_8)
                        Regex("<a:p>.*?</a:p>", RegexOption.DOT_MATCHES_ALL).findAll(x).joinToString("\n") { p ->
                            Regex("<a:t>(.*?)</a:t>", RegexOption.DOT_MATCHES_ALL).findAll(p.value).joinToString("") { unesc(it.groupValues[1]) }
                        }
                    }
            }
        } catch (_: Throwable) { "" }
        else -> try { f.readText(Charsets.UTF_8) } catch (_: Throwable) { "" }
    }

    fun writeText(f: File, text: String, font: String) {
        when (ext(f)) {
            "docx" -> zip(f, mapOf(
                "[Content_Types].xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>",
                "_rels/.rels" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>",
                "word/document.xml" to "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>" +
                    text.split("\n").joinToString("") { "<w:p><w:r><w:rPr><w:rFonts w:ascii=\"${esc(font)}\" w:hAnsi=\"${esc(font)}\" w:eastAsia=\"${esc(font)}\" w:cs=\"${esc(font)}\"/><w:sz w:val=\"28\"/></w:rPr><w:t xml:space=\"preserve\">${esc(it)}</w:t></w:r></w:p>" } +
                    "<w:sectPr/></w:body></w:document>"))
            "pptx" -> writePptx(f, text.split(Regex("\n---\n|\n---$")).filter { it.isNotBlank() }.ifEmpty { listOf(" ") }, font)
            else -> f.writeText(text, Charsets.UTF_8)
        }
    }

    /** 一组 PNG 图片写成 DOCX（每张图一段，宽度最多 16 厘米） */
    fun writeDocxImages(f: File, pngs: List<ByteArray>) {
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        ZipOutputStream(FileOutputStream(f)).use { z ->
            fun put(n: String, s: String) { z.putNextEntry(ZipEntry(n)); z.write(s.toByteArray(Charsets.UTF_8)); z.closeEntry() }
            put("[Content_Types].xml", head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Default Extension=\"png\" ContentType=\"image/png\"/><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>")
            put("_rels/.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
            put("word/_rels/document.xml.rels", head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                pngs.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image${it + 1}.png\"/>" } + "</Relationships>")
            val body = StringBuilder()
            pngs.forEachIndexed { i, b ->
                val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeByteArray(b, 0, b.size, o)
                val w = maxOf(1, o.outWidth); val h = maxOf(1, o.outHeight)
                val cx = minOf(w * 9525L, 5760000L); val cy = cx * h / w
                body.append("<w:p><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"${i + 1}\" name=\"p${i + 1}\"/>" +
                    "<a:graphic xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\"><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\">" +
                    "<pic:nvPicPr><pic:cNvPr id=\"0\" name=\"p${i + 1}.png\"/><pic:cNvPicPr/></pic:nvPicPr><pic:blipFill><a:blip r:embed=\"rId${i + 1}\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>" +
                    "<pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
            }
            put("word/document.xml", head + "<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><w:body>$body<w:sectPr/></w:body></w:document>")
            pngs.forEachIndexed { i, b -> z.putNextEntry(ZipEntry("word/media/image${i + 1}.png")); z.write(b); z.closeEntry() }
        }
    }

    private fun zip(f: File, parts: Map<String, String>) {
        ZipOutputStream(FileOutputStream(f)).use { z -> parts.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray(Charsets.UTF_8)); z.closeEntry() } }
    }

    private fun writePptx(f: File, slides: List<String>, font: String) {
        val ns = "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        val parts = LinkedHashMap<String, String>()
        parts["[Content_Types].xml"] = head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
            "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
            "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
            "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
            slides.indices.joinToString("") { "<Override PartName=\"/ppt/slides/slide${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>" } + "</Types>"
        parts["_rels/.rels"] = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/></Relationships>"
        parts["ppt/presentation.xml"] = head + "<p:presentation $ns><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst><p:sldIdLst>" +
            slides.indices.joinToString("") { "<p:sldId id=\"${256 + it}\" r:id=\"rId${it + 2}\"/>" } + "</p:sldIdLst><p:sldSz cx=\"9144000\" cy=\"6858000\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>"
        parts["ppt/_rels/presentation.xml.rels"] = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>" +
            slides.indices.joinToString("") { "<Relationship Id=\"rId${it + 2}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide${it + 1}.xml\"/>" } + "</Relationships>"
        val tree = "<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/></p:spTree></p:cSld>"
        parts["ppt/slideMasters/slideMaster1.xml"] = head + "<p:sldMaster $ns>$tree<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/><p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst></p:sldMaster>"
        parts["ppt/slideMasters/_rels/slideMaster1.xml.rels"] = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/><Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/></Relationships>"
        parts["ppt/slideLayouts/slideLayout1.xml"] = head + "<p:sldLayout $ns type=\"blank\">$tree<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"
        parts["ppt/slideLayouts/_rels/slideLayout1.xml.rels"] = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/></Relationships>"
        val clr = listOf("dk1" to "000000", "lt1" to "FFFFFF", "dk2" to "44546A", "lt2" to "E7E6E6", "accent1" to "B71C1C", "accent2" to "F9A825", "accent3" to "212121", "accent4" to "E65100", "accent5" to "5D4037", "accent6" to "2E7D32", "hlink" to "0563C1", "folHlink" to "954F72")
        val fill = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
        val ln = "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
        parts["ppt/theme/theme1.xml"] = head + "<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"ddopmago\"><a:themeElements><a:clrScheme name=\"yi\">" +
            clr.joinToString("") { "<a:${it.first}><a:srgbClr val=\"${it.second}\"/></a:${it.first}>" } + "</a:clrScheme><a:fontScheme name=\"f\"><a:majorFont><a:latin typeface=\"${esc(font)}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont><a:minorFont><a:latin typeface=\"${esc(font)}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont></a:fontScheme>" +
            "<a:fmtScheme name=\"f\"><a:fillStyleLst>$fill$fill$fill</a:fillStyleLst><a:lnStyleLst>$ln$ln$ln</a:lnStyleLst><a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst><a:bgFillStyleLst>$fill$fill$fill</a:bgFillStyleLst></a:fmtScheme></a:themeElements></a:theme>"
        slides.forEachIndexed { i, s ->
            val lines = s.trim('\n').split("\n")
            fun box(id: Int, y: Int, h: Int, sz: Int, ls: List<String>) = "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"t$id\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x=\"457200\" y=\"$y\"/><a:ext cx=\"8229600\" cy=\"$h\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr><p:txBody><a:bodyPr wrap=\"square\"/><a:lstStyle/>" +
                ls.joinToString("") { "<a:p><a:r><a:rPr lang=\"zh-CN\" sz=\"$sz\"><a:latin typeface=\"${esc(font)}\"/><a:ea typeface=\"${esc(font)}\"/></a:rPr><a:t>${esc(it)}</a:t></a:r></a:p>" } + "</p:txBody></p:sp>"
            parts["ppt/slides/slide${i + 1}.xml"] = head + "<p:sld $ns><p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr><p:grpSpPr/>" +
                box(2, 365125, 1000000, 3600, listOf(lines.first())) + box(3, 1500000, 4800000, 2400, lines.drop(1).ifEmpty { listOf("") }) + "</p:spTree></p:cSld></p:sld>"
            parts["ppt/slides/_rels/slide${i + 1}.xml.rels"] = head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/></Relationships>"
        }
        zip(f, parts)
    }

    // ---- 表格：XLSX / CSV ----
    private fun colIdx(ref: String): Int { var n = 0; for (c in ref) { if (c.isLetter()) n = n * 26 + (c.uppercaseChar() - 'A' + 1) else break }; return n - 1 }
    private fun colName(i: Int): String { var n = i + 1; var s = ""; while (n > 0) { val r = (n - 1) % 26; s = ('A' + r) + s; n = (n - 1) / 26 }; return s }
    fun colLabel(i: Int) = colName(i)

    fun readSheet(f: File): List<MutableList<String>> {
        if (ext(f) != "xlsx") return f.readText().lines().filter { it.isNotEmpty() }.map { l -> l.split(if ('\t' in l) '\t' else ',').toMutableList() }
        val shared = zipText(f, "xl/sharedStrings.xml")?.let { x -> Regex("<si>(.*?)</si>", RegexOption.DOT_MATCHES_ALL).findAll(x).map { si -> Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(si.groupValues[1]).joinToString("") { unesc(it.groupValues[1]) } }.toList() } ?: emptyList()
        val sheet = zipText(f, "xl/worksheets/sheet1.xml") ?: return mutableListOf()
        val cells = HashMap<Pair<Int, Int>, String>(); var mr = 0; var mc = 0
        for (m in Regex("<c ([^>]*?)(?:/>|>(.*?)</c>)", RegexOption.DOT_MATCHES_ALL).findAll(sheet)) {
            val at = m.groupValues[1]; val body = m.groupValues[2]
            val ref = Regex("r=\"([A-Z]+)(\\d+)\"").find(at) ?: continue
            val c = colIdx(ref.groupValues[1]); val r = ref.groupValues[2].toInt() - 1
            val t = Regex("t=\"(\\w+)\"").find(at)?.groupValues?.get(1)
            val v = Regex("<v>(.*?)</v>", RegexOption.DOT_MATCHES_ALL).find(body)?.groupValues?.get(1) ?: ""
            val s = when (t) { "s" -> shared.getOrElse(v.toIntOrNull() ?: -1) { "" }; "inlineStr" -> Regex("<t[^>]*>(.*?)</t>", RegexOption.DOT_MATCHES_ALL).findAll(body).joinToString("") { unesc(it.groupValues[1]) }; else -> unesc(v) }
            cells[r to c] = s; mr = maxOf(mr, r + 1); mc = maxOf(mc, c + 1)
        }
        return List(maxOf(mr, 1)) { r -> MutableList(maxOf(mc, 1)) { c -> cells[r to c] ?: "" } }
    }

    fun writeSheet(f: File, rows: List<List<String>>) {
        if (ext(f) != "xlsx") { f.writeText(rows.joinToString("\n") { it.joinToString(",") }); return }
        val data = rows.mapIndexed { r, row -> "<row r=\"${r + 1}\">" + row.mapIndexed { c, s -> if (s.isEmpty()) "" else "<c r=\"${colName(c)}${r + 1}\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(s)}</t></is></c>" }.joinToString("") + "</row>" }.joinToString("")
        val head = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
        zip(f, mapOf(
            "[Content_Types].xml" to head + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/><Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/><Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/></Types>",
            "_rels/.rels" to head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
            "xl/workbook.xml" to head + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"Sheet1\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to head + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/worksheets/sheet1.xml" to head + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>$data</sheetData></worksheet>"))
    }

    // ---- PDF ----
    fun textToPdf(f: File, text: String, tf: android.graphics.Typeface?) {
        val doc = PdfDocument()
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14f; color = AColor.BLACK; typeface = tf ?: android.graphics.Typeface.DEFAULT }
        var page: PdfDocument.Page? = null; var cv: Canvas? = null; var y = 0f; var n = 0
        fun newPage() { page?.let { doc.finishPage(it) }; n++; page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, n).create()); cv = page!!.canvas; y = 50f }
        newPage()
        for (line in text.split("\n")) {
            var cur = ""
            val parts = ArrayList<String>()
            for (ch in line) { if (p.measureText(cur + ch) > 495f) { parts.add(cur); cur = "" }; cur += ch }
            parts.add(cur)
            for (s in parts) { if (y > 790f) newPage(); cv!!.drawText(s, 50f, y, p); y += 20f }
        }
        page?.let { doc.finishPage(it) }
        FileOutputStream(f).use { doc.writeTo(it) }; doc.close()
    }

    fun pdfPages(f: File): Pair<PdfRenderer, ParcelFileDescriptor>? = try {
        val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY); PdfRenderer(fd) to fd
    } catch (_: Throwable) { null }

    fun renderPdfPage(r: PdfRenderer, i: Int, w: Int = 1080): Bitmap {
        val pg = r.openPage(i)
        val b = Bitmap.createBitmap(w, (w.toFloat() * pg.height / pg.width).toInt(), Bitmap.Config.ARGB_8888)
        b.eraseColor(AColor.WHITE); pg.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); pg.close(); return b
    }

    /** 格式转换：文字类 ↔ TXT/DOCX/PPTX/PDF；XLSX ↔ CSV(TXT)；PDF → PNG 图片（存入 ddopmagoX/图片） */
    fun convert(ctx: Context, f: File, to: String, font: String, tf: android.graphics.Typeface?): String {
        val from = ext(f); val out = File(dir(ctx), f.nameWithoutExtension + "." + to)
        try {
            when {
                from == "pdf" && to == "png" -> {
                    val (r, fd) = pdfPages(f) ?: return "无法打开 PDF"
                    for (i in 0 until r.pageCount) Printer.save(ctx, renderPdfPage(r, i, 1600), f.nameWithoutExtension + "_" + (i + 1) + ".png")
                    val n = r.pageCount; r.close(); fd.close(); return I18n.f("已保存 {0} 张 PNG 到 ddopmagoX/图片", n)
                }
                from == "xlsx" && (to == "txt" || to == "csv") -> { out.writeText(readSheet(f).joinToString("\n") { it.joinToString(",") }) }
                (from == "txt" || from == "csv") && to == "xlsx" -> writeSheet(out, readSheet(f))
                from in listOf("txt", "docx", "pptx") && to == "pdf" -> textToPdf(out, readText(f), tf)
                from in listOf("txt", "docx", "pptx") && to in listOf("txt", "docx", "pptx") -> writeText(out, readText(f), font)
                else -> return "不支持这种转换"
            }
        } catch (t: Throwable) { return "转换失败：" + (t.message ?: "") }
        return I18n.f("已生成 {0}", out.name)
    }

    fun share(ctx: Context, f: File) {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", f)
        val mime = when (ext(f)) { "txt", "csv" -> "text/plain"; "pdf" -> "application/pdf"; "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"; "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"; else -> "*/*" }
        val i = Intent(Intent.ACTION_SEND).apply { type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        ctx.startActivity(Intent.createChooser(i, f.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** 文件字体 = 内置 13 款 + 用户在「字体库」里自己加的字体中被勾选的（自己加的字体不会默认加入） */
object FileFonts {
    private val sp get() = FontLib.prefs()
    val picked = androidx.compose.runtime.mutableStateListOf<String>()
    fun load() { picked.clear(); picked.addAll((sp.getString("file_fonts", "") ?: "").split("|").filter { it.isNotBlank() }) }
    fun toggle(id: String) { if (!picked.remove(id)) picked.add(id); sp.edit().putString("file_fonts", picked.joinToString("|")).apply() }
    fun available(): List<FontEntry> = FontLib.builtin + FontLib.user.filter { it.id in picked }
}

@Composable
fun FontChooser(current: String, onPick: (FontEntry) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var manage by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (FileFonts.picked.isEmpty()) FileFonts.load() }
    OutlinedButton(onClick = { open = true }) { Text(FontLib.find(current)?.name ?: "字体", maxLines = 1) }
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text("文件字体") },
        text = { LazyColumn(Modifier.heightIn(max = 380.dp)) { items(FileFonts.available(), key = { it.id }) { e ->
            Row(Modifier.fillMaxWidth().clickable { onPick(e); open = false }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = e.id == current, onClick = null); Text(e.name, modifier = Modifier.padding(start = 8.dp))
            } } } },
        confirmButton = { TextButton(onClick = { open = false }) { Text("关闭") } },
        dismissButton = { TextButton(onClick = { open = false; manage = true }) { Text("添加我的字体") } })
    if (manage) AlertDialog(
        onDismissRequest = { manage = false }, title = { Text("我的字体（勾选后可用作文件字体）") },
        text = { if (FontLib.user.isEmpty()) Text("字体库里还没有自己添加的字体", color = Color.Gray) else LazyColumn(Modifier.heightIn(max = 380.dp)) { items(FontLib.user.toList(), key = { it.id }) { e ->
            Row(Modifier.fillMaxWidth().clickable { FileFonts.toggle(e.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = e.id in FileFonts.picked, onCheckedChange = null); Text(e.name, modifier = Modifier.padding(start = 8.dp))
            } } } },
        confirmButton = { TextButton(onClick = { manage = false }) { Text("完成") } })
}

@Composable
fun FilesScreen(st: Store) {
    val ctx = LocalContext.current
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var newDlg by remember { mutableStateOf(false) }
    var conv by remember { mutableStateOf<File?>(null) }
    var del by remember { mutableStateOf<File?>(null) }
    val files = remember(tick) { DocIO.dir(ctx).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList() }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "file.txt"
            try { ctx.contentResolver.openInputStream(uri)?.use { i -> File(DocIO.dir(ctx), name).outputStream().use { o -> i.copyTo(o) } }; tick++; st.addRecord("导入", name, "文件") }
            catch (e: Throwable) { Toast.makeText(ctx, e.message ?: "", Toast.LENGTH_SHORT).show() }
        }
    }
    val f = files.firstOrNull { it.name == open }
    if (f != null) {
        when (DocIO.ext(f)) {
            "xlsx", "csv" -> SheetEditor(f, st) { open = null; tick++ }
            "pdf" -> PdfViewer(f) { open = null }
            else -> TextEditor(f, st) { open = null; tick++ }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().padding(8.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { newDlg = true }) { Text("新建") }
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("导入文件") }
            }
            Text("支持 Word(.docx)、Excel(.xlsx)、PowerPoint(.pptx)、PDF、TXT：导入、打开、编辑、新建、保存、分享、格式转换。", fontSize = 11.sp, color = Color.Gray, modifier = Modifier.padding(8.dp))
            if (files.isEmpty()) Text("还没有文件", color = Color.Gray, modifier = Modifier.padding(12.dp))
        }
        items(files, key = { it.name }) { x ->
            AppCard(Modifier.clickable { open = x.name }) {
                Row(Modifier.padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(DocIO.ext(x).uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Red, modifier = Modifier.width(48.dp))
                    Column(Modifier.weight(1f)) { Text(x.name, fontSize = 15.sp, maxLines = 1); Text("${x.length() / 1024} KB", fontSize = 11.sp, color = Color.Gray) }
                    TextButton(onClick = { DocIO.share(ctx, x) }) { Text("分享", fontSize = 12.sp) }
                    TextButton(onClick = { conv = x }) { Text("转换", fontSize = 12.sp) }
                    TextButton(onClick = { del = x }) { Text("删除", fontSize = 12.sp, color = Red) }
                }
            }
        }
    }
    if (newDlg) AlertDialog(
        onDismissRequest = { newDlg = false }, title = { Text("新建") },
        text = { Column { listOf("txt" to "TXT", "docx" to "Word (.docx)", "xlsx" to "Excel (.xlsx)", "pptx" to "PowerPoint (.pptx)").forEach { (e, n) ->
            TextButton(onClick = {
                val nf = File(DocIO.dir(ctx), "新建_" + SimpleDateFormat("MMddHHmmss", Locale.CHINA).format(Date()) + "." + e)
                if (e == "xlsx") DocIO.writeSheet(nf, List(10) { MutableList(5) { "" } }) else DocIO.writeText(nf, "", FontLib.builtin.firstOrNull()?.name ?: "")
                newDlg = false; tick++; open = nf.name
            }) { Text(n) } } } },
        confirmButton = { TextButton(onClick = { newDlg = false }) { Text("取消") } })
    conv?.let { x ->
        val from = DocIO.ext(x)
        val targets = when (from) { "pdf" -> listOf("png"); "xlsx" -> listOf("csv"); "csv", "txt" -> listOf("xlsx", "docx", "pptx", "pdf"); else -> listOf("txt", "docx", "pptx", "pdf").filter { it != from } }
        AlertDialog(
            onDismissRequest = { conv = null }, title = { Text("格式转换") },
            text = { Column { targets.forEach { t -> TextButton(onClick = {
                val fe = FileFonts.available().firstOrNull()
                Toast.makeText(ctx, I18n.t(DocIO.convert(ctx, x, t, fe?.name ?: "", fe?.parts?.firstOrNull()?.typeface)), Toast.LENGTH_LONG).show(); conv = null; tick++
            }) { Text("→ " + t.uppercase()) } } } },
            confirmButton = { TextButton(onClick = { conv = null }) { Text("取消") } })
    }
    del?.let { x -> AlertDialog(onDismissRequest = { del = null }, title = { Text("删除") }, text = { Text(x.name) },
        confirmButton = { TextButton(onClick = { x.delete(); del = null; tick++ }) { Text("删除") } }, dismissButton = { TextButton(onClick = { del = null }) { Text("取消") } }) }
}

/** TXT / DOCX / PPTX 文字编辑（用内置键盘输入）；PPTX 里单独一行 --- 表示换页 */
@Composable
fun TextEditor(f: File, st: Store, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var text by remember(f.name) { mutableStateOf(DocIO.readText(f)) }
    var fontId by remember { mutableStateOf(FontLib.builtin.firstOrNull()?.id ?: "") }
    var kb by remember { mutableStateOf(true) }
    var dirty by remember { mutableStateOf(false) }
    val fe = FontLib.find(fontId)
    fun save() { DocIO.writeText(f, text, fe?.name ?: ""); dirty = false; Toast.makeText(ctx, I18n.t("已保存"), Toast.LENGTH_SHORT).show(); st.addRecord("文件", f.name, "保存") }
    fun edit(s: String) { text = s; dirty = true }
    Column(Modifier.fillMaxSize()) {
        BackBar(f.name, { if (dirty) save(); onBack() })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            FontChooser(fontId) { fontId = it.id }
            OutlinedButton(onClick = { save() }) { Text("保存") }
            OutlinedButton(onClick = { save(); DocIO.share(ctx, f) }) { Text("分享") }
            OutlinedButton(onClick = { edit(text + "\n") }) { Text("换行") }
            if (DocIO.ext(f) == "pptx") OutlinedButton(onClick = { edit(text + "\n---\n") }) { Text("新幻灯片") }
            OutlinedButton(onClick = { edit("") }) { Text("清空") }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).background(Color.White).padding(10.dp)) {
            val ff = fe?.parts?.firstOrNull()?.family
            if (text.isEmpty()) Text("点下方键盘输入…", color = Color.Gray) else Text(text + "|", fontSize = 18.sp, fontFamily = ff)
        }
        if (kb) AppKeyboard(K_ZH, text, { edit(text + it) }, { if (text.isNotEmpty()) edit(text.dropLast(1)) }, { kb = false }, { edit(text + Clip.paste(ctx)) })
        else TextButton(onClick = { kb = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("键盘") }
    }
}

/** XLSX / CSV 表格编辑：点单元格，用内置键盘输入 */
@Composable
fun SheetEditor(f: File, st: Store, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val init = remember(f.name) { DocIO.readSheet(f) }
    var cols by remember { mutableIntStateOf(maxOf(5, init.maxOfOrNull { it.size } ?: 5)) }
    var rows by remember { mutableIntStateOf(maxOf(10, init.size)) }
    val cells = remember(f.name) { mutableStateMapOf<Pair<Int, Int>, String>().apply { init.forEachIndexed { r, row -> row.forEachIndexed { c, s -> if (s.isNotEmpty()) put(r to c, s) } } } }
    var sel by remember { mutableStateOf(0 to 0) }
    var fontId by remember { mutableStateOf(FontLib.builtin.firstOrNull()?.id ?: "") }
    val fe = FontLib.find(fontId)
    fun save() { DocIO.writeSheet(f, List(rows) { r -> List(cols) { c -> cells[r to c] ?: "" } }); Toast.makeText(ctx, I18n.t("已保存"), Toast.LENGTH_SHORT).show(); st.addRecord("文件", f.name, "保存") }
    Column(Modifier.fillMaxSize()) {
        BackBar(f.name, { save(); onBack() })
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            FontChooser(fontId) { fontId = it.id }
            OutlinedButton(onClick = { save() }) { Text("保存") }
            OutlinedButton(onClick = { save(); DocIO.share(ctx, f) }) { Text("分享") }
            OutlinedButton(onClick = { rows++ }) { Text("加行") }
            OutlinedButton(onClick = { cols++ }) { Text("加列") }
        }
        Text(DocIO.colLabel(sel.second) + (sel.first + 1) + " = " + (cells[sel] ?: ""), fontSize = 13.sp, color = Red, modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp))
        Box(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            LazyColumn {
                item { Row { Box(Modifier.width(36.dp)); (0 until cols).forEach { c -> Text(DocIO.colLabel(c), Modifier.width(90.dp).background(Color(0xFFEEEEEE)).padding(4.dp), fontSize = 12.sp, fontWeight = FontWeight.Bold) } } }
                items((0 until rows).toList()) { r ->
                    Row {
                        Text("${r + 1}", Modifier.width(36.dp).background(Color(0xFFEEEEEE)).padding(4.dp), fontSize = 12.sp)
                        (0 until cols).forEach { c ->
                            val s = r to c
                            Text(cells[s] ?: "", Modifier.width(90.dp).height(34.dp).border(0.5.dp, Color.LightGray).background(if (sel == s) Color(0xFFFFE082) else Color.White).clickable { sel = s }.padding(4.dp),
                                fontSize = 13.sp, maxLines = 1, fontFamily = fe?.parts?.firstOrNull()?.family)
                        }
                    }
                }
            }
        }
        AppKeyboard(K_ZH, cells[sel] ?: "", { cells[sel] = (cells[sel] ?: "") + it }, { cells[sel] = (cells[sel] ?: "").dropLast(1) }, null, { cells[sel] = (cells[sel] ?: "") + Clip.paste(ctx) })
    }
}

@Composable
fun PdfViewer(f: File, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val pair = remember(f.name) { DocIO.pdfPages(f) }
    var page by remember { mutableIntStateOf(0) }
    DisposableEffect(f.name) { onDispose { try { pair?.first?.close(); pair?.second?.close() } catch (_: Throwable) {} } }
    Column(Modifier.fillMaxSize()) {
        BackBar(f.name, onBack) { TextButton(onClick = { DocIO.share(ctx, f) }) { Text("分享") } }
        if (pair == null) { Text("无法打开这个 PDF", color = Red, modifier = Modifier.padding(16.dp)); return@Column }
        val r = pair.first
        val bmp = remember(page) { DocIO.renderPdfPage(r, page) }
        Image(bmp.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()))
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { if (page > 0) page-- }, enabled = page > 0) { Text("上一页") }
            Text("${page + 1} / ${r.pageCount}", modifier = Modifier.weight(1f), fontSize = 14.sp)
            OutlinedButton(onClick = { if (page < r.pageCount - 1) page++ }, enabled = page < r.pageCount - 1) { Text("下一页") }
            OutlinedButton(onClick = { Printer.save(ctx, DocIO.renderPdfPage(r, page, 1600), f.nameWithoutExtension + "_" + (page + 1) + ".png") }) { Text("保存 PNG") }
        }
    }
}
