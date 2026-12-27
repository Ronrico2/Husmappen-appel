@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dk.husmappen.platform

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dk.husmappen.core.nowMillis
import dk.husmappen.core.tr
import dk.husmappen.data.Store
import dk.husmappen.ui.Nav
import dk.husmappen.ui.OverlayPage
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import okio.Path.Companion.toPath
import platform.Foundation.NSData
import platform.Foundation.NSURL
import platform.Foundation.writeToFile
import platform.UIKit.UIAccessibilityIsReduceMotionEnabled
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIImagePickerController
import platform.UIKit.UIImagePickerControllerDelegateProtocol
import platform.UIKit.UIImagePickerControllerOriginalImage
import platform.UIKit.UIImagePickerControllerSourceType
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.darwin.NSObject

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    // iPhone har ingen tilbage-knap. Skærmene har selv en pil øverst.
}

// ------------------------------------------------------------------ filvælger

private class PickerDelegate(private val onDone: (List<NSURL>) -> Unit) : NSObject(), UIDocumentPickerDelegateProtocol {
    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
        keepDelegate = null
        onDone(didPickDocumentsAtURLs.filterIsInstance<NSURL>())
    }

    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
        keepDelegate = null
    }
}

private var keepDelegate: NSObject? = null

@Suppress("DEPRECATION")
private fun presentDocumentPicker(types: List<String>, multiple: Boolean, onDone: (List<NSURL>) -> Unit) {
    val host = topViewController() ?: return
    val picker = UIDocumentPickerViewController(documentTypes = types, inMode = platform.UIKit.UIDocumentPickerMode.UIDocumentPickerModeImport)
    picker.allowsMultipleSelection = multiple
    val delegate = PickerDelegate(onDone)
    keepDelegate = delegate
    picker.delegate = delegate
    host.presentViewController(picker, animated = true, completion = null)
}

@Composable
actual fun rememberFilePicker(onPicked: (List<PlatformUri>) -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onPicked)
    return remember {
        {
            presentDocumentPicker(listOf("public.data"), true) { urls -> latest.value(urls.map { PlatformUri(it) }) }
        }
    }
}

@Composable
actual fun rememberRestorePicker(onPicked: (PlatformUri) -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onPicked)
    return remember {
        {
            presentDocumentPicker(listOf("public.zip-archive", "public.data"), false) { urls ->
                urls.firstOrNull()?.let { latest.value(PlatformUri(it)) }
            }
        }
    }
}

// ------------------------------------------------------------------ kamera

private class CameraDelegate(
    private val targetPath: String,
    private val onDone: (String?) -> Unit,
) : NSObject(), UIImagePickerControllerDelegateProtocol, UINavigationControllerDelegateProtocol {
    override fun imagePickerController(picker: UIImagePickerController, didFinishPickingMediaWithInfo: Map<Any?, *>) {
        val image = didFinishPickingMediaWithInfo[UIImagePickerControllerOriginalImage] as? UIImage
        val data = image?.let { UIImageJPEGRepresentation(it, 0.9) }
        val ok = data != null && data.writeToFile(targetPath, true)
        keepCamera = null
        picker.dismissViewControllerAnimated(true, completion = null)
        onDone(if (ok) targetPath else null)
    }

    override fun imagePickerControllerDidCancel(picker: UIImagePickerController) {
        keepCamera = null
        picker.dismissViewControllerAnimated(true, completion = null)
        onDone(null)
    }
}

private var keepCamera: NSObject? = null

@Composable
actual fun rememberCameraCapture(onResult: (String?) -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onResult)
    return remember {
        {
            val host = topViewController()
            if (host != null) {
                val dir = cacheDirPath().toPath() / "camera"
                SystemFileSystem.createDirectories(dir)
                val path = (dir / "foto-${nowMillis()}.jpg").toString()
                val picker = UIImagePickerController()
                val cameraAvailable = UIImagePickerController.isSourceTypeAvailable(
                    UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera,
                )
                picker.sourceType = if (cameraAvailable) {
                    UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypeCamera
                } else {
                    UIImagePickerControllerSourceType.UIImagePickerControllerSourceTypePhotoLibrary
                }
                val delegate = CameraDelegate(path) { latest.value(it) }
                keepCamera = delegate
                picker.delegate = delegate
                host.presentViewController(picker, animated = true, completion = null)
            }
        }
    }
}

// ------------------------------------------------------------------ andet

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val latest = rememberUpdatedState(onResult)
    return remember { { IosReminders.requestPermissionIfNeeded { granted -> latest.value(granted) } } }
}

actual fun supportsDynamicColor(): Boolean = false

@Composable
actual fun platformDynamicColorScheme(dark: Boolean): ColorScheme? = null

@Composable
actual fun PlatformSystemBars(darkBackground: Boolean) {
    // Statuslinjen følger skærmens farver af sig selv.
}

@Composable
actual fun platformAnimationsEnabled(): Boolean = !UIAccessibilityIsReduceMotionEnabled()

@Composable
private fun NotOnIphone(nav: Nav, title: String, text: String) {
    OverlayPage(title = title, onBack = { nav.pop() }) {
        Text(text)
    }
}

@Composable
actual fun AutoBackupScreenPlatform(store: Store, nav: Nav) {
    NotOnIphone(nav, tr("Automatisk sikkerhedskopi på mail"), tr("Findes endnu ikke på iPhone. Brug «Send sikkerhedskopi» under Mere i stedet."))
}

@Composable
actual fun SyncScreenPlatform(store: Store, nav: Nav) {
    NotOnIphone(nav, tr("Synkroniser med anden telefon"), tr("Findes endnu ikke på iPhone. Brug en sikkerhedskopi til at flytte data mellem telefoner."))
}

actual val hasMailBackup: Boolean = false

actual val hasBluetoothSync: Boolean = false
