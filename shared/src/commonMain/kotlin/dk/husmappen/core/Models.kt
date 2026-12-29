package dk.husmappen.core

import kotlinx.datetime.LocalDate

/** Hvilken slags post der er tale om. */
enum class ItemType(private val labelKey: String, private val pluralKey: String) {
    DOKUMENT("Dokument", "Dokumenter"),
    UDSTYR("Udstyr", "Udstyr"),
    VAERDIER("Faste værdier", "Faste værdier");

    val label: String get() = tr(labelKey)
    val plural: String get() = tr(pluralKey)

    /** Tekst foran udløbsdatoen, eller null hvis typen ikke har en. */
    val expiryLabel: String?
        get() = when (this) {
            DOKUMENT -> tr("Gyldig til")
            UDSTYR -> tr("Garanti til")
            VAERDIER -> null
        }

    companion object {
        fun fromName(name: String?): ItemType = values().firstOrNull { it.name == name } ?: DOKUMENT
    }
}

data class Attachment(
    val id: String,
    /** Navnet brugeren ser. */
    val name: String,
    /** Filnavnet inde i appens egen mappe. */
    val file: String,
    val mime: String,
) {
    val isImage: Boolean get() = mime.startsWith("image/")
    val isPdf: Boolean get() = mime == "application/pdf"
}

data class KeyValue(val key: String, val value: String)

data class Item(
    val id: String,
    val type: ItemType,
    val title: String,
    val room: String = "",
    val notes: String = "",
    val supplier: String = "",
    val model: String = "",
    val purchased: LocalDate? = null,
    val expires: LocalDate? = null,
    val values: List<KeyValue> = emptyList(),
    val attachments: List<Attachment> = emptyList(),
    val created: Long = 0L,
    val updated: Long = 0L,
)

data class HistoryEntry(val date: LocalDate, val note: String = "")

data class Task(
    val id: String,
    val title: String,
    val room: String = "",
    /** 0 = engangsopgave, ellers antal måneder mellem gentagelser. */
    val intervalMonths: Int = 0,
    val due: LocalDate? = null,
    val notes: String = "",
    val done: Boolean = false,
    val history: List<HistoryEntry> = emptyList(),
    val created: Long = 0L,
    val updated: Long = 0L,
)

data class Settings(
    val houseName: String = "",
    /** Husets adresse. Vises øverst på forsiden. */
    val address: String = "",
    val rooms: List<String> = DefaultRooms,
    val reminders: Boolean = false,
    val onboarded: Boolean = false,
    /** 0 = Neon (mørk, standard), 1 = lys, 2 = følg systemet. */
    val theme: Int = 0,
    val dynamicColor: Boolean = false,
    /** Animationer (tæl-op, indskydende lister, glød). */
    val animations: Boolean = true,
    /** Tidspunkt (millisekunder) for sidste sikkerhedskopi, 0 = aldrig. */
    val lastBackup: Long = 0L,
    /** Automatisk sikkerhedskopi på mail, se [BackupSchedule]. 0 = fra. */
    val autoBackup: Int = 0,
    val mailTo: String = "",
    val smtpHost: String = "",
    val smtpPort: Int = 465,
    /** 0 = SSL/TLS, 1 = STARTTLS. */
    val smtpSecurity: Int = 0,
    val smtpUser: String = "",
    val lastAutoBackup: Long = 0L,
    val autoBackupError: String = "",
    val autoBackupErrorAt: Long = 0L,
    /** Tidspunkt for sidste synkronisering med en anden telefon, 0 = aldrig. */
    val lastSync: Long = 0L,
    /** Valgt sprog (kode fra T.languages). Tom betyder at brugeren endnu ikke har valgt. */
    val language: String = "",
    /** Giv også besked om opgaver i de andre huse. */
    val notifyOtherHouses: Boolean = false,
    /** Huse der sendes på mail ([ALL_HOUSES] = alle). */
    val mailHouses: List<String> = listOf(ALL_HOUSES),
    /** Huse der deles via Bluetooth ([ALL_HOUSES] = alle). */
    val syncHouses: List<String> = listOf(ALL_HOUSES),
)

/** Mærke for en slettet post eller opgave, så sletningen kan følge med ved synkronisering. */
data class Tombstone(val id: String, val at: Long)

/**
 * Et hus der ikke er det aktive. Det aktive hus ligger i [AppData] selv (items, tasks og husfelterne i settings),
 * så alle skærme arbejder på det valgte hus uden at kende til de andre.
 */
data class House(
    val id: String,
    val name: String = "",
    val address: String = "",
    val rooms: List<String> = DefaultRooms,
    val items: List<Item> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val deleted: List<Tombstone> = emptyList(),
)

data class AppData(
    val settings: Settings = Settings(),
    val items: List<Item> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val deleted: List<Tombstone> = emptyList(),
    /** Id på det aktive hus. */
    val houseId: String = FIRST_HOUSE_ID,
    /** De øvrige huse. */
    val others: List<House> = emptyList(),
    /** Rækkefølgen huse vises i. Tom = det aktive først. */
    val houseOrder: List<String> = emptyList(),
)

/** Det første hus har altid dette id, så telefoner der synkroniserer fra før flere huse fandtes, passer sammen. */
const val FIRST_HOUSE_ID = "hus-1"

/** Markør i et valg af huse: alle huse. */
const val ALL_HOUSES = "*"

fun newId(): String = randomUuid()

const val WHOLE_HOUSE = "Hele huset"

val DefaultRooms: List<String> = listOf(
    WHOLE_HOUSE, "Stue", "Køkken", "Entré", "Bryggers", "Badeværelse", "Gæste-wc",
    "Soveværelse", "Børneværelse", "Kontor", "Teknikrum", "Depot", "Kælder", "Loft", "Have", "Carport/garage",
)
