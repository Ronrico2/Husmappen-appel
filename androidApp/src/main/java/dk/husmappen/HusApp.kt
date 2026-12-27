package dk.husmappen

import android.app.Application
import dk.husmappen.data.AutoBackup
import dk.husmappen.data.I18nLoader
import dk.husmappen.platform.AndroidPlatform
import dk.husmappen.data.Store
import dk.husmappen.notify.Reminders

class HusApp : Application() {

    lateinit var store: Store
        private set

    override fun onCreate() {
        super.onCreate()
        AndroidPlatform.context = this
        store = Store()
        AndroidPlatform.store = store
        store.load()
        I18nLoader.apply(store.data.settings.language)
        Reminders.ensureChannel(this)
        if (store.data.settings.reminders) Reminders.schedule(this)
        AutoBackup.reschedule(this, store)
    }
}
