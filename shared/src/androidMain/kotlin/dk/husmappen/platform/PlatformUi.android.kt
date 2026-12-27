package dk.husmappen.platform

import android.Manifest
import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import dk.husmappen.data.Store
import dk.husmappen.ui.AutoBackupScreen
import dk.husmappen.ui.Nav
import dk.husmappen.ui.SyncScreen
import java.io.File

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) {
    BackHandler(enabled = enabled, onBack = onBack)
}

@Composable
actual fun rememberFilePicker(onPicked: (List<PlatformUri>) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> onPicked(uris.map { PlatformUri(it) }) }
    return { launcher.launch(arrayOf("*/*")) }
}

@Composable
actual fun rememberCameraCapture(onResult: (String?) -> Unit): () -> Unit {
    val target = remember { arrayOfNulls<String>(1) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val path = target[0]
        target[0] = null
        onResult(if (ok) path else null)
    }
    val context = LocalContext.current
    return {
        val dir = File(context.cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "foto-${System.currentTimeMillis()}.jpg")
        target[0] = file.absolutePath
        launcher.launch(FileProvider.getUriForFile(context, context.packageName + AndroidPlatform.FILE_AUTHORITY_SUFFIX, file))
    }
}

@Composable
actual fun rememberRestorePicker(onPicked: (PlatformUri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) onPicked(PlatformUri(uri))
    }
    return { launcher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }
}

@Composable
actual fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> onResult(granted) }
    return {
        if (Build.VERSION.SDK_INT >= 33) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else onResult(true)
    }
}

actual fun supportsDynamicColor(): Boolean = Build.VERSION.SDK_INT >= 31

@Composable
actual fun platformDynamicColorScheme(dark: Boolean): ColorScheme? {
    if (Build.VERSION.SDK_INT < 31) return null
    val context = LocalContext.current
    return if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
}

@Composable
actual fun PlatformSystemBars(darkBackground: Boolean) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkBackground
                controller.isAppearanceLightNavigationBars = !darkBackground
            }
        }
    }
}

/** Er animationer slået til hos telefonen (Udviklerindstilling/Tilgængelighed "fjern animationer")? */
@Composable
actual fun platformAnimationsEnabled(): Boolean {
    val context = LocalContext.current
    return try {
        android.provider.Settings.Global.getFloat(
            context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) > 0f
    } catch (e: Exception) {
        true
    }
}

@Composable
actual fun AutoBackupScreenPlatform(store: Store, nav: Nav) = AutoBackupScreen(store, nav)

@Composable
actual fun SyncScreenPlatform(store: Store, nav: Nav) = SyncScreen(store, nav)

actual val hasMailBackup: Boolean = true

actual val hasBluetoothSync: Boolean = true
