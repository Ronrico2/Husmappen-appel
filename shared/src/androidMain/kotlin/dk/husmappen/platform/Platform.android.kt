package dk.husmappen.platform

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.FileProvider
import dk.husmappen.core.tr
import dk.husmappen.notify.Reminders
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.zip.Inflater
import kotlinx.datetime.LocalDate

/** Android: en Uri (indhold valgt af brugeren). */
actual class PlatformUri(val uri: Uri)

private val ctx get() = AndroidPlatform.context

actual fun filesDirPath(): String = ctx.filesDir.absolutePath

actual fun cacheDirPath(): String = ctx.cacheDir.absolutePath

actual fun scheduleReminders() = Reminders.schedule(ctx)

actual fun cancelReminders() = Reminders.cancel(ctx)

actual fun hasNotificationPermission(): Boolean = Reminders.hasPermission(ctx)

actual fun importPicked(uri: PlatformUri, destDir: String, newId: String, fallbackMime: String?): ImportedFile? {
    return try {
        val resolver = ctx.contentResolver
        val uri = uri.uri
        var name = tr("Fil")
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (i >= 0) c.getString(i)?.let { if (it.isNotBlank()) name = it }
            }
        }
        val ext = name.substringAfterLast('.', "").lowercase()
        var mime: String = resolver.getType(uri) ?: ""
        if (mime.isBlank() || mime == "application/octet-stream") {
            mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: fallbackMime ?: "application/octet-stream"
        }
        val fileExt = when {
            ext.length in 1..5 && ext.all { it.isLetterOrDigit() } -> ".$ext"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { ".$it" } ?: ""
        }
        val dest = File(destDir, "$newId$fileExt")
        val input = resolver.openInputStream(uri) ?: return null
        input.use { src -> dest.outputStream().use { out -> src.copyTo(out) } }
        ImportedFile(name, dest.name, mime)
    } catch (e: Exception) {
        null
    }
}

actual fun copyPickedTo(uri: PlatformUri, destPath: String): Boolean {
    return try {
        val input = ctx.contentResolver.openInputStream(uri.uri) ?: return false
        input.use { src -> File(destPath).outputStream().use { out -> src.copyTo(out) } }
        true
    } catch (e: Exception) {
        false
    }
}

private fun uriForPath(path: String): Uri =
    FileProvider.getUriForFile(ctx, ctx.packageName + AndroidPlatform.FILE_AUTHORITY_SUFFIX, File(path))

actual fun openFile(path: String, mime: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uriForPath(path), mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    return try {
        ctx.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}

actual fun shareFile(path: String, mime: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uriForPath(path))
        .putExtra(Intent.EXTRA_SUBJECT, title)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

actual fun decodeThumb(path: String): ImageBitmap? = try {
    val source = ImageDecoder.createSource(File(path))
    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val longest = maxOf(info.size.width, info.size.height)
        decoder.setTargetSampleSize(maxOf(1, longest / 480))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
    }.asImageBitmap()
} catch (e: Exception) {
    null
}

actual fun <T> runOnMainBlocking(block: () -> T): T {
    if (Looper.myLooper() == Looper.getMainLooper()) return block()
    val task = FutureTask { block() }
    Handler(Looper.getMainLooper()).post(task)
    try {
        return task.get()
    } catch (e: ExecutionException) {
        throw e.cause ?: e
    }
}

actual fun applyPlatformLanguage(tag: String?) {
    // Android henter sproget igen, når skærmen genstartes (se MainActivity.attachBaseContext).
}

actual fun recreateForLanguage() {
    AndroidPlatform.activity?.recreate()
}

actual fun readBundledI18n(code: String): String? = try {
    ctx.assets.open("i18n/$code.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
} catch (e: Exception) {
    null
}

actual fun inflateRaw(src: ByteArray, offset: Int, length: Int, expectedSize: Int): ByteArray {
    val inflater = Inflater(true)
    try {
        inflater.setInput(src, offset, length)
        val out = ByteArray(expectedSize)
        var n = 0
        while (n < expectedSize) {
            val r = inflater.inflate(out, n, expectedSize - n)
            if (r == 0 && (inflater.finished() || inflater.needsInput())) break
            n += r
        }
        return out
    } finally {
        inflater.end()
    }
}

actual fun writePdf(ops: List<PdfOp>, footerPattern: String, outPath: String) {
    val doc = PdfDocument()
    try {
        val w = PdfWriter(doc, footerPattern)
        for (op in ops) {
            when (op) {
                is PdfOp.Space -> w.space(op.height)
                is PdfOp.Text -> w.text(op.text, w.paintFor(op.style), op.indent, op.gap)
            }
        }
        w.finish()
        File(outPath).outputStream().use { doc.writeTo(it) }
    } finally {
        doc.close()
    }
}

private class PdfWriter(val doc: PdfDocument, val footerPattern: String) {
    val width = 595
    val height = 842
    val margin = 48f
    var pageNo = 0
    var page: PdfDocument.Page? = null
    var canvas: Canvas? = null
    var y = 0f

    private fun paint(size: Float, bold: Boolean, color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
    }

    private val h1 = paint(24f, true, 0xFF1B1F1E.toInt())
    private val h2 = paint(15f, true, 0xFF2E6F62.toInt())
    private val bold = paint(11f, true, 0xFF1B1F1E.toInt())
    private val body = paint(10.5f, false, 0xFF1B1F1E.toInt())
    private val small = paint(9f, false, 0xFF5B605E.toInt())
    private val footer = paint(8f, false, 0xFF8B908D.toInt())

    fun paintFor(style: PdfStyle): Paint = when (style) {
        PdfStyle.H1 -> h1
        PdfStyle.H2 -> h2
        PdfStyle.BOLD -> bold
        PdfStyle.BODY -> body
        PdfStyle.SMALL -> small
    }

    private fun newPage() {
        finish()
        pageNo++
        val p = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNo).create())
        page = p
        canvas = p.canvas
        y = margin
        p.canvas.drawText(footerPattern.replace("{0}", pageNo.toString()), margin, height - 24f, footer)
    }

    fun finish() {
        page?.let { doc.finishPage(it) }
        page = null
        canvas = null
    }

    fun space(h: Float) {
        y += h
    }

    fun text(s: String, paint: Paint, indent: Float = 0f, gap: Float = 4f) {
        val lineH = paint.textSize * 1.35f
        val lines = wrap(s, paint, width - 2 * margin - indent)
        for (line in lines) {
            if (page == null || y + lineH > height - margin) newPage()
            y += lineH
            canvas?.drawText(line, margin + indent, y - paint.textSize * 0.25f, paint)
        }
        y += gap
    }

    private fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
        val out = ArrayList<String>()
        for (para in text.split("\n")) {
            var rest = para.trim()
            if (rest.isEmpty()) {
                out.add("")
                continue
            }
            while (rest.isNotEmpty()) {
                var n = paint.breakText(rest, true, maxWidth, null)
                if (n <= 0) n = 1
                if (n >= rest.length) {
                    out.add(rest)
                    break
                }
                var cut = rest.lastIndexOf(' ', n)
                if (cut <= 0) cut = n
                out.add(rest.substring(0, cut).trimEnd())
                rest = rest.substring(cut).trimStart()
            }
        }
        return out
    }
}

actual val SystemFileSystem: okio.FileSystem = okio.FileSystem.SYSTEM

actual val IoDispatcher: kotlinx.coroutines.CoroutineDispatcher = kotlinx.coroutines.Dispatchers.IO

actual fun onDataPersisted(data: dk.husmappen.core.AppData) {
    // Android læser data.json selv, når det daglige job kører.
}
