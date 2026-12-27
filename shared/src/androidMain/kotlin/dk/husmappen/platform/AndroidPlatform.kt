package dk.husmappen.platform

import android.app.Activity
import android.content.Context
import dk.husmappen.data.Store
import java.lang.ref.WeakReference

/** Det Android-delen af appen har brug for at kunne nå: appens Context, lageret og den åbne skærm. */
object AndroidPlatform {
    lateinit var context: Context
    lateinit var store: Store

    val isReady: Boolean get() = this::context.isInitialized && this::store.isInitialized

    private var activityRef: WeakReference<Activity>? = null
    var activity: Activity?
        get() = activityRef?.get()
        set(value) {
            activityRef = if (value == null) null else WeakReference(value)
        }

    const val FILE_AUTHORITY_SUFFIX = ".files"
}
