package dk.husmappen.data

import dk.husmappen.core.T
import dk.husmappen.platform.readBundledI18n

/** Henter sprogets tabel og gør den til det aktive sprog. */
object I18nLoader {
    fun apply(code: String) {
        if (code.isBlank() || code == T.BASE) {
            T.use(T.BASE, null)
            return
        }
        val json = try {
            readBundledI18n(code)
        } catch (e: Exception) {
            null
        }
        T.use(if (json == null) T.BASE else code, json)
    }
}
