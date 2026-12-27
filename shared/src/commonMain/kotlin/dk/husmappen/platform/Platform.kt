package dk.husmappen.platform

import androidx.compose.ui.graphics.ImageBitmap

/** En fil valgt af brugeren (Android: Uri, iPhone: NSURL). */
expect class PlatformUri

/** Resultat af at kopiere en valgt fil ind i appens mappe. */
class ImportedFile(val displayName: String, val storedName: String, val mime: String)

/** Appens private mappe til data.json og bilag. */
expect fun filesDirPath(): String

/** Midlertidig mappe til eksporter og gendannelse. */
expect fun cacheDirPath(): String

/** Planlægger det daglige tjek af påmindelser. */
expect fun scheduleReminders()

expect fun cancelReminders()

expect fun hasNotificationPermission(): Boolean

/** Kopierer den valgte fil ind i [destDir] som <newId>.<endelse>. Kaldes fra en baggrundstråd. */
expect fun importPicked(uri: PlatformUri, destDir: String, newId: String, fallbackMime: String?): ImportedFile?

/** Kopierer den valgte fil til [destPath]. Bruges til at gendanne en sikkerhedskopi. */
expect fun copyPickedTo(uri: PlatformUri, destPath: String): Boolean

/** Åbner en fil i en anden app. Returnerer false hvis ingen app kan åbne den. */
expect fun openFile(path: String, mime: String): Boolean

/** Åbner del-dialogen for en fil. */
expect fun shareFile(path: String, mime: String, title: String)

/** Lille forhåndsvisning af et billede, eller null hvis filen ikke er et billede. */
expect fun decodeThumb(path: String): ImageBitmap?

/** Kører [block] på hovedtråden og venter på resultatet. */
expect fun <T> runOnMainBlocking(block: () -> T): T

/** Gør sproget aktivt i selve telefonen (fx datovælgerens tekster). */
expect fun applyPlatformLanguage(tag: String?)

/** Skriver en PDF. */
expect fun writePdf(ops: List<PdfOp>, footerPattern: String, outPath: String)

enum class PdfStyle { H1, H2, BOLD, BODY, SMALL }

sealed interface PdfOp {
    class Text(val text: String, val style: PdfStyle, val indent: Float = 0f, val gap: Float = 4f) : PdfOp
    class Space(val height: Float) : PdfOp
}

/** Pakker bytes ud fra rå deflate-data (ZIP-format). */
expect fun inflateRaw(src: ByteArray, offset: Int, length: Int, expectedSize: Int): ByteArray

/** Læser sprogets tabel (i18n/<kode>.json) fra det der er pakket med i appen. */
expect fun readBundledI18n(code: String): String?

/** Filsystemet på telefonen. */
expect val SystemFileSystem: okio.FileSystem

/** Baggrundstråde til filarbejde. */
expect val IoDispatcher: kotlinx.coroutines.CoroutineDispatcher

/** Kaldes efter hver gemning. På iPhone lægges påmindelserne om her; på Android sker det i en baggrundsjob. */
expect fun onDataPersisted(data: dk.husmappen.core.AppData)
