@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dk.husmappen.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import dk.husmappen.core.AppData
import dk.husmappen.notify.ReminderPlan
import dk.husmappen.core.todayDate
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import okio.FileSystem
import org.jetbrains.skia.Image
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSBundle
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSData
import platform.Foundation.NSDateComponents
import platform.Foundation.NSFileManager
import platform.Foundation.NSThread
import platform.Foundation.NSURL
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.dataWithContentsOfURL
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.writeToFile
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsImageRenderer
import platform.UIKit.UIGraphicsPDFRenderer
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.NSStringDrawingUsesLineFragmentOrigin
import platform.UIKit.drawInRect
import platform.UIKit.boundingRectWithSize
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_sync
import platform.posix.memcpy
import platform.zlib.Z_FINISH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

/** iPhone: en fil-adresse (NSURL) valgt af brugeren. */
actual class PlatformUri(val url: NSURL)

actual val SystemFileSystem: FileSystem = FileSystem.SYSTEM

actual val IoDispatcher: CoroutineDispatcher = Dispatchers.Default

private fun directory(kind: platform.Foundation.NSSearchPathDirectory): String {
    val fm = NSFileManager.defaultManager
    val url = fm.URLForDirectory(kind, platform.Foundation.NSUserDomainMask, null, true, null)
    return url?.path ?: error("Mappen findes ikke")
}

actual fun filesDirPath(): String = directory(NSApplicationSupportDirectory)

actual fun cacheDirPath(): String = directory(NSCachesDirectory)

// ------------------------------------------------------------------ påmindelser

actual fun scheduleReminders() {
    // Påmindelserne lægges om, hver gang data gemmes eller appen åbnes (se IosApp).
    IosReminders.requestPermissionIfNeeded()
}

actual fun cancelReminders() {
    UNUserNotificationCenter.currentNotificationCenter().removeAllPendingNotificationRequests()
}

actual fun hasNotificationPermission(): Boolean = IosReminders.authorized

actual fun onDataPersisted(data: AppData) {
    IosReminders.reschedule(data)
}

object IosReminders {
    var authorized: Boolean = false

    fun requestPermissionIfNeeded(onResult: (Boolean) -> Unit = {}) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        // alert (1) + sound (2) + badge (4)
        center.requestAuthorizationWithOptions(1UL or 2UL or 4UL) { granted, _ ->
            authorized = granted
            dispatch_async(dispatch_get_main_queue()) { onResult(granted) }
        }
    }

    fun refreshAuthorization() {
        UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
            // 2 = authorized, 3 = provisional, 4 = ephemeral
            val status = settings?.authorizationStatus ?: 0L
            authorized = status == 2L || status == 3L || status == 4L
        }
    }

    fun reschedule(data: AppData) {
        val center = UNUserNotificationCenter.currentNotificationCenter()
        center.removeAllPendingNotificationRequests()
        if (!data.settings.reminders) return
        // iPhone tillader højst 64 ventende påmindelser, så der planlægges 45 dage frem.
        val plan = ReminderPlan.build(data, todayDate(), 45).take(60)
        for (p in plan) {
            val content = UNMutableNotificationContent()
            content.setTitle("Husmappen")
            content.setBody(p.text)
            content.setSound(UNNotificationSound.defaultSound)
            val comps = NSDateComponents()
            comps.year = p.date.year.toLong()
            comps.month = p.date.monthNumber.toLong()
            comps.day = p.date.dayOfMonth.toLong()
            comps.hour = 8
            comps.minute = 0
            val trigger = UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(comps, repeats = false)
            val request = UNNotificationRequest.requestWithIdentifier("husmappen-${p.date}", content, trigger)
            center.addNotificationRequest(request, withCompletionHandler = null)
        }
    }
}

// ------------------------------------------------------------------ filer

private fun mimeFor(ext: String): String? = when (ext.lowercase()) {
    "pdf" -> "application/pdf"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "heic" -> "image/heic"
    "heif" -> "image/heif"
    "webp" -> "image/webp"
    "tif", "tiff" -> "image/tiff"
    "zip" -> "application/zip"
    "txt" -> "text/plain"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    else -> null
}

actual fun importPicked(uri: PlatformUri, destDir: String, newId: String, fallbackMime: String?): ImportedFile? {
    val url = uri.url
    val scoped = url.startAccessingSecurityScopedResource()
    try {
        val name = url.lastPathComponent ?: "Fil"
        val ext = name.substringAfterLast('.', "").lowercase()
        val mime = mimeFor(ext) ?: fallbackMime ?: "application/octet-stream"
        val fileExt = if (ext.length in 1..5 && ext.all { it.isLetterOrDigit() }) ".$ext" else ""
        val data = NSData.dataWithContentsOfURL(url) ?: return null
        val destName = "$newId$fileExt"
        val ok = data.writeToFile("$destDir/$destName", true)
        return if (ok) ImportedFile(name, destName, mime) else null
    } finally {
        if (scoped) url.stopAccessingSecurityScopedResource()
    }
}

actual fun copyPickedTo(uri: PlatformUri, destPath: String): Boolean {
    val url = uri.url
    val scoped = url.startAccessingSecurityScopedResource()
    try {
        val data = NSData.dataWithContentsOfURL(url) ?: return false
        return data.writeToFile(destPath, true)
    } finally {
        if (scoped) url.stopAccessingSecurityScopedResource()
    }
}

// ------------------------------------------------------------------ visning og deling

/** Øverste skærm, som nye skærme kan lægges oven på. */
internal fun topViewController(): UIViewController? {
    var vc = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) vc = vc.presentedViewController
    return vc
}

private class PreviewDelegate(private val host: UIViewController) : NSObject(), UIDocumentInteractionControllerDelegateProtocol {
    override fun documentInteractionControllerViewControllerForPreview(controller: UIDocumentInteractionController): UIViewController = host
}

private var keepPreview: Pair<UIDocumentInteractionController, PreviewDelegate>? = null

actual fun openFile(path: String, mime: String): Boolean {
    val host = topViewController() ?: return false
    val controller = UIDocumentInteractionController.interactionControllerWithURL(NSURL.fileURLWithPath(path))
    val delegate = PreviewDelegate(host)
    controller.delegate = delegate
    keepPreview = controller to delegate
    return controller.presentPreviewAnimated(true)
}

actual fun shareFile(path: String, mime: String, title: String) {
    val host = topViewController() ?: return
    val sheet = UIActivityViewController(activityItems = listOf(NSURL.fileURLWithPath(path)), applicationActivities = null)
    // På iPad skal delingsarket have et sted at pege på.
    val (cx, cy) = host.view.bounds.useContents { size.width / 2 to size.height / 2 }
    sheet.popoverPresentationController?.sourceView = host.view
    sheet.popoverPresentationController?.sourceRect = CGRectMake(cx, cy, 0.0, 0.0)
    host.presentViewController(sheet, animated = true, completion = null)
}

private fun NSData.toByteArray(): ByteArray {
    val n = length.toInt()
    val out = ByteArray(n)
    if (n > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}

actual fun decodeThumb(path: String): ImageBitmap? {
    return try {
        val image = UIImage.imageWithContentsOfFile(path) ?: return null
        val (w, h) = image.size.useContents { width to height }
        val longest = maxOf(w, h)
        val scale = if (longest > 480.0) 480.0 / longest else 1.0
        val target = CGSizeMake(w * scale, h * scale)
        val renderer = UIGraphicsImageRenderer(size = target)
        val small = renderer.imageWithActions { _ ->
            image.drawInRect(CGRectMake(0.0, 0.0, w * scale, h * scale))
        }
        val data = UIImageJPEGRepresentation(small, 0.85) ?: return null
        Image.makeFromEncoded(data.toByteArray()).toComposeImageBitmap()
    } catch (e: Exception) {
        null
    }
}

// ------------------------------------------------------------------ tråde, sprog, ressourcer

actual fun <T> runOnMainBlocking(block: () -> T): T {
    if (NSThread.isMainThread) return block()
    var result: Result<T>? = null
    dispatch_sync(dispatch_get_main_queue()) {
        result = runCatching { block() }
    }
    return result!!.getOrThrow()
}

actual fun applyPlatformLanguage(tag: String?) {
    // Skærmen tegnes forfra via UiRefresh. iPhones egne dialoger følger telefonens sprog.
}

actual fun recreateForLanguage() {
    // Intet at gøre: UiRefresh tegner skærmen forfra.
}

actual fun readBundledI18n(code: String): String? {
    val path = NSBundle.mainBundle.pathForResource(code, "json", "i18n") ?: return null
    val data = NSData.dataWithContentsOfFile(path) ?: return null
    return data.toByteArray().decodeToString()
}

// ------------------------------------------------------------------ ZIP

actual fun inflateRaw(src: ByteArray, offset: Int, length: Int, expectedSize: Int): ByteArray {
    if (expectedSize == 0) return ByteArray(0)
    val out = ByteArray(expectedSize)
    memScoped {
        val strm = alloc<z_stream>()
        platform.posix.memset(strm.ptr, 0, sizeOf<z_stream>().convert())
        val init = inflateInit2_(strm.ptr, -15, "1.2.12", sizeOf<z_stream>().toInt())
        check(init == Z_OK) { "Kunne ikke starte udpakning" }
        src.usePinned { sp ->
            out.usePinned { op ->
                strm.next_in = sp.addressOf(offset).reinterpret()
                strm.avail_in = length.convert()
                strm.next_out = op.addressOf(0).reinterpret()
                strm.avail_out = expectedSize.convert()
                val r = inflate(strm.ptr, Z_FINISH)
                inflateEnd(strm.ptr)
                check(r == Z_STREAM_END || r == Z_OK) { "Ødelagt data i ZIP-filen" }
            }
        }
    }
    return out
}

// ------------------------------------------------------------------ PDF

actual fun writePdf(ops: List<PdfOp>, footerPattern: String, outPath: String) {
    val pageW = 595.0
    val pageH = 842.0
    val margin = 48.0
    val renderer = UIGraphicsPDFRenderer(bounds = CGRectMake(0.0, 0.0, pageW, pageH))

    fun fontFor(style: PdfStyle): UIFont = when (style) {
        PdfStyle.H1 -> UIFont.boldSystemFontOfSize(24.0)
        PdfStyle.H2 -> UIFont.boldSystemFontOfSize(15.0)
        PdfStyle.BOLD -> UIFont.boldSystemFontOfSize(11.0)
        PdfStyle.BODY -> UIFont.systemFontOfSize(10.5)
        PdfStyle.SMALL -> UIFont.systemFontOfSize(9.0)
    }

    fun colorFor(style: PdfStyle): UIColor = when (style) {
        PdfStyle.H2 -> UIColor(red = 0x2E / 255.0, green = 0x6F / 255.0, blue = 0x62 / 255.0, alpha = 1.0)
        PdfStyle.SMALL -> UIColor(red = 0x5B / 255.0, green = 0x60 / 255.0, blue = 0x5E / 255.0, alpha = 1.0)
        else -> UIColor(red = 0x1B / 255.0, green = 0x1F / 255.0, blue = 0x1E / 255.0, alpha = 1.0)
    }

    val data = renderer.PDFDataWithActions { ctx ->
        var pageNo = 0
        var y = pageH // tvinger en ny side ved første linje
        fun newPage() {
            ctx!!.beginPage()
            pageNo++
            y = margin
            val footer = footerPattern.replace("{0}", pageNo.toString()) as platform.Foundation.NSString
            footer.drawInRect(
                CGRectMake(margin, pageH - 32.0, pageW - 2 * margin, 14.0),
                withAttributes = mapOf<Any?, Any?>(
                    NSFontAttributeName to UIFont.systemFontOfSize(8.0),
                    NSForegroundColorAttributeName to UIColor(red = 0.55, green = 0.56, blue = 0.55, alpha = 1.0),
                ),
            )
        }
        for (op in ops) {
            when (op) {
                is PdfOp.Space -> y += op.height
                is PdfOp.Text -> {
                    val attrs = mapOf<Any?, Any?>(
                        NSFontAttributeName to fontFor(op.style),
                        NSForegroundColorAttributeName to colorFor(op.style),
                    )
                    val width = pageW - 2 * margin - op.indent
                    val text = op.text as platform.Foundation.NSString
                    val box = text.boundingRectWithSize(
                        CGSizeMake(width, 100000.0),
                        options = NSStringDrawingUsesLineFragmentOrigin,
                        attributes = attrs,
                        context = null,
                    )
                    val h = box.useContents { size.height } + 1.0
                    if (pageNo == 0 || y + h > pageH - margin) newPage()
                    text.drawInRect(CGRectMake(margin + op.indent, y, width, h), withAttributes = attrs)
                    y += h + op.gap
                }
            }
        }
        if (pageNo == 0) newPage()
    }
    data.writeToFile(outPath, true)
}
