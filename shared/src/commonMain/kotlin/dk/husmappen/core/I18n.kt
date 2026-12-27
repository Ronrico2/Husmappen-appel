package dk.husmappen.core


/** Et sprog appen kan vises på. [name] står på sit eget sprog. */
data class Language(val code: String, val name: String, val tag: String)

/**
 * Oversættelse. Danske tekster i koden er nøglerne. Hvert andet sprog har en tabel,
 * der slår den danske tekst op og giver teksten på det valgte sprog. Mangler en tekst,
 * vises den danske, så appen aldrig står uden tekst.
 *
 * Pladsholdere skrives {0}, {1} … og udfyldes af [tr].
 */
object T {
    /** Danske nøgler til tekster der ikke står som bogstavelige tekster i koden. */
    const val BASE = "da"

    val languages: List<Language> = listOf(
        Language("da", "Dansk", "da"),
        Language("en", "English (US)", "en-US"),
        Language("de", "Deutsch", "de"),
        Language("fr", "Français", "fr"),
        Language("es", "Español", "es"),
        Language("it", "Italiano", "it"),
        Language("pt", "Português", "pt-PT"),
        Language("nl", "Nederlands", "nl"),
        Language("sv", "Svenska", "sv"),
        Language("fi", "Suomi", "fi"),
        Language("pl", "Polski", "pl"),
        Language("cs", "Čeština", "cs"),
        Language("sk", "Slovenčina", "sk"),
        Language("sl", "Slovenščina", "sl"),
        Language("hr", "Hrvatski", "hr"),
        Language("hu", "Magyar", "hu"),
        Language("ro", "Română", "ro"),
        Language("bg", "Български", "bg"),
        Language("el", "Ελληνικά", "el"),
        Language("et", "Eesti", "et"),
        Language("lv", "Latviešu", "lv"),
        Language("lt", "Lietuvių", "lt"),
        Language("mt", "Malti", "mt"),
        Language("ga", "Gaeilge", "ga"),
    )

    var code: String = BASE
        private set

    private var table: Map<String, String> = emptyMap()

    fun isKnown(code: String): Boolean = languages.any { it.code == code }

    /** Vælger sprog. [json] er sprogets tabel som JSON, eller null for dansk. */
    fun use(code: String, json: String?) {
        val c = if (isKnown(code)) code else BASE
        table = if (c == BASE || json == null) emptyMap() else parseTable(json)
        this.code = c
    }

    fun parseTable(json: String): Map<String, String> {
        val obj = Json.parse(json).asObj()
        val out = HashMap<String, String>(obj.size)
        for ((k, v) in obj) if (v is String) out[k] = v
        return out
    }

    fun languageTag(): String = languages.firstOrNull { it.code == code }?.tag ?: "da"

    /** Finder det sprog der passer bedst til telefonens sprog, ellers engelsk. */
    fun bestFor(deviceTag: String): String {
        val lang = deviceTag.substringBefore('-').substringBefore('_').lowercase()
        return when {
            lang == "nb" || lang == "nn" || lang == "no" -> "da"
            isKnown(lang) -> lang
            else -> "en"
        }
    }

    fun lookup(key: String): String = table[key] ?: key

    fun tr(key: String, vararg args: Any?): String {
        val text = if (table.isEmpty()) key else (table[key] ?: key)
        if (args.isEmpty()) return text
        var out = text
        for (i in args.indices) out = out.replace("{$i}", args[i].toString())
        return out
    }
}

/** Kort vej til oversættelse. */
fun tr(key: String, vararg args: Any?): String = T.tr(key, *args)
