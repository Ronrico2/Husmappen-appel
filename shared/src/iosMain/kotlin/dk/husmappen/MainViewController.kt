package dk.husmappen

import androidx.compose.ui.window.ComposeUIViewController
import dk.husmappen.data.I18nLoader
import dk.husmappen.data.Store
import dk.husmappen.platform.IosAutoBackup
import dk.husmappen.platform.IosReminders
import dk.husmappen.ui.HusRoot
import platform.UIKit.UIViewController

private var store: Store? = null

/** Starter appen første gang og returnerer hovedskærmen. Kaldes fra iOS-delen (SwiftUI). */
fun MainViewController(): UIViewController {
    val s = store ?: Store().also {
        it.load()
        I18nLoader.apply(it.data.settings.language)
        IosReminders.refreshAuthorization()
        IosReminders.reschedule(it.data)
        IosAutoBackup.check(it)
        store = it
    }
    return ComposeUIViewController { HusRoot(s) }
}

/** Kaldes når appen kommer frem igen. Sender sikkerhedskopi på mail, hvis det er tid. */
fun onAppActive() {
    store?.let { IosAutoBackup.check(it) }
}
