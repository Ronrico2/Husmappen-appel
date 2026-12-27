package dk.husmappen.platform

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

/** Tilbage-knap eller kantsvirp. */
@Composable
expect fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Returnerer en funktion der åbner filvælgeren (PDF og billeder). */
@Composable
expect fun rememberFilePicker(onPicked: (List<PlatformUri>) -> Unit): () -> Unit

/** Returnerer en funktion der åbner kameraet. Resultatet er stien til et JPEG-billede, eller null. */
@Composable
expect fun rememberCameraCapture(onResult: (String?) -> Unit): () -> Unit

/** Returnerer en funktion der åbner vælgeren til en sikkerhedskopi (ZIP). */
@Composable
expect fun rememberRestorePicker(onPicked: (PlatformUri) -> Unit): () -> Unit

/** Returnerer en funktion der beder om lov til at vise påmindelser. [onResult] får svaret. */
@Composable
expect fun rememberNotificationPermissionRequest(onResult: (Boolean) -> Unit): () -> Unit

/** Sandt hvis telefonen kan give appen farver fra baggrunden (Material You). */
expect fun supportsDynamicColor(): Boolean

@Composable
expect fun platformDynamicColorScheme(dark: Boolean): ColorScheme?

/** Sætter statuslinjens ikoner til lyse eller mørke. */
@Composable
expect fun PlatformSystemBars(darkBackground: Boolean)

/** Sandt hvis telefonens egne animationer er slået til. */
@Composable
expect fun platformAnimationsEnabled(): Boolean

/** Sikkerhedskopi på mail. Findes kun på Android. */
@Composable
expect fun AutoBackupScreenPlatform(store: dk.husmappen.data.Store, nav: dk.husmappen.ui.Nav)

/** Synkronisering mellem telefoner over Bluetooth. Findes kun på Android. */
@Composable
expect fun SyncScreenPlatform(store: dk.husmappen.data.Store, nav: dk.husmappen.ui.Nav)

/** Sandt hvis mailbackup findes på denne platform. */
expect val hasMailBackup: Boolean

/** Sandt hvis Bluetooth-sync findes på denne platform. */
expect val hasBluetoothSync: Boolean

/** Genstarter skærmen så sproget slår igennem (Android). */
expect fun recreateForLanguage()
