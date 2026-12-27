package dk.husmappen

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dk.husmappen.platform.AndroidPlatform
import dk.husmappen.core.Attachment
import dk.husmappen.data.Store
import dk.husmappen.ui.HusRoot

class MainActivity : ComponentActivity() {

    /** Lader telefonens egne tekster (datovælger, dialoger) følge det sprog brugeren valgte i appen. */
    override fun attachBaseContext(base: android.content.Context) {
        val code = try {
            (base.applicationContext as? HusApp)?.store?.data?.settings?.language ?: ""
        } catch (e: Exception) {
            ""
        }
        val tag = dk.husmappen.core.T.languages.firstOrNull { it.code == code }?.tag
        if (tag == null) {
            super.attachBaseContext(base)
        } else {
            val cfg = android.content.res.Configuration(base.resources.configuration)
            cfg.setLocale(java.util.Locale.forLanguageTag(tag))
            super.attachBaseContext(base.createConfigurationContext(cfg))
        }
    }

    private val store: Store get() = (application as HusApp).store

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidPlatform.activity = this
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)
        setContent { HusRoot(store) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    /** Tager imod PDF'er og billeder der deles til Husmappen fra andre apps. */
    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND -> listOfNotNull(streamExtra(intent))
            Intent.ACTION_SEND_MULTIPLE -> streamListExtra(intent)
            else -> emptyList()
        }
        if (uris.isEmpty()) return
        val fallbackMime = intent.type
        Thread {
            val imported = ArrayList<Attachment>()
            for (u in uris) store.importAttachment(dk.husmappen.platform.PlatformUri(u), fallbackMime)?.let { imported.add(it) }
            runOnUiThread { if (imported.isNotEmpty()) store.incoming = imported }
        }.start()
    }

    private fun streamExtra(intent: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

    private fun streamListExtra(intent: Intent): List<Uri> {
        val list: ArrayList<Uri>? = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        return list?.toList() ?: emptyList()
    }
}
