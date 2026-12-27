package dk.husmappen.core

import kotlinx.datetime.LocalDate

data class SuggestedTask(
    val key: String,
    val title: String,
    val room: String,
    val intervalMonths: Int,
    /** Måned (1-12) opgaven helst hører til, fx oktober for tagrender. */
    val anchorMonth: Int?,
    val note: String,
    val preselected: Boolean,
)

data class ValueTemplate(val title: String, val room: String, val keys: List<String>)

object Suggestions {

    val tasks: List<SuggestedTask> = listOf(
        SuggestedTask("filter", "Skift eller rens ventilationsfilter", "Teknikrum", 6, null,
            "Følg producentens anvisning for filtertype og hvor ofte.", true),
        SuggestedTask("roeg", "Test røgalarmer", WHOLE_HOUSE, 6, null,
            "Tryk på testknappen på hver alarm, og skift batteri ved behov.", true),
        SuggestedTask("hfi", "Test fejlstrømsrelæ (HFI/HPFI)", "Teknikrum", 6, null,
            "Tryk på testknappen. Relæet skal slå fra. Slå det til igen bagefter.", true),
        SuggestedTask("tagrender", "Rens tagrender og nedløb", WHOLE_HOUSE, 12, 10,
            "Fjern blade og snavs, og kig efter utætheder.", true),
        SuggestedTask("tag", "Tjek tag og skorsten", WHOLE_HOUSE, 12, 4,
            "Kig efter løse eller knuste tagsten og slidte inddækninger.", true),
        SuggestedTask("sokkel", "Tjek sokkel og facade for revner og fugt", WHOLE_HOUSE, 12, 3,
            "Se efter revner, afskallet puds og fugtskjolder.", true),
        SuggestedTask("laekage", "Tjek for utætheder under vaske og ved vaskemaskine", "Bryggers", 6, null,
            "Mærk efter fugt ved slanger, haner og afløb.", true),
        SuggestedTask("varme", "Eftersyn af varmeanlæg", "Teknikrum", 12, 9,
            "Tjek tryk, udluftning og om anlægget skal serviceres.", true),
        SuggestedTask("afloeb", "Rens riste og afløb i bad og køkken", WHOLE_HOUSE, 6, null,
            "Fjern hår og fedt, så vandet løber frit.", false),
        SuggestedTask("emhaette", "Rens emhættefilter", "Køkken", 3, null, "", false),
        SuggestedTask("trae", "Vedligehold udvendigt træværk og maling", "Have", 12, 5,
            "Se efter afskalning og råd, og mal efter behov.", false),
        SuggestedTask("slukker", "Tjek brandslukker og brandtæppe", "Køkken", 12, null,
            "Kontrollér datoen og at manometeret står i det grønne felt.", false),
        SuggestedTask("forsikring", "Gennemgå husforsikring og abonnementer", WHOLE_HOUSE, 12, 1,
            "Sammenlign priser og dækning, før de fornyes.", false),
    )

    val valueTemplates: List<ValueTemplate> = listOf(
        ValueTemplate("Gulvvarme – indregulering", "Teknikrum",
            listOf("Kreds 1", "Kreds 2", "Kreds 3", "Kreds 4", "Fremløbstemperatur", "Tryk (bar)")),
        ValueTemplate("Ventilation – filter", "Teknikrum",
            listOf("Filtertype", "Størrelse", "Antal", "Skiftes senest", "Indstilling")),
        ValueTemplate("Varmepumpe eller varmeanlæg", "Teknikrum",
            listOf("Mærke og model", "Driftstryk (bar)", "Fremløb (°C)", "Sidst serviceret", "Servicefirma")),
        ValueTemplate("El-tavle", "Teknikrum",
            listOf("Gruppe 1", "Gruppe 2", "Gruppe 3", "Gruppe 4", "Gruppe 5", "Gruppe 6")),
        ValueTemplate("Maling og farver", WHOLE_HOUSE,
            listOf("Farvekode", "Producent", "Glans", "Brugt på")),
        ValueTemplate("Vandinstallation", "Teknikrum",
            listOf("Hovedhane (placering)", "Vandtryk (bar)", "Vandmåler nr.", "Afspærringsventiler")),
    )

    /** Første frist. Årlige opgaver lægges i deres måned, de øvrige spredes over de næste uger. */
    fun firstDue(s: SuggestedTask, today: LocalDate, index: Int): LocalDate {
        val anchor = s.anchorMonth
        if (anchor != null) {
            var d = LocalDate(today.year, anchor, 15)
            if (d.isBefore(today)) d = d.plusYears(1)
            return d
        }
        return today.plusDays(14L + (index * 5L) % 42L)
    }

    fun toTask(s: SuggestedTask, today: LocalDate, index: Int, now: Long): Task = Task(
        id = newId(),
        title = tr(s.title),
        room = s.room,
        intervalMonths = s.intervalMonths,
        due = firstDue(s, today, index),
        notes = tr(s.note),
        created = now,
    )
}
