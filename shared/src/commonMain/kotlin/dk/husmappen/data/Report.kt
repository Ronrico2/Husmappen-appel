package dk.husmappen.data

import dk.husmappen.core.AppData
import dk.husmappen.core.DATE_MAX
import dk.husmappen.core.Dates
import dk.husmappen.core.Logic
import dk.husmappen.core.tr
import dk.husmappen.platform.PdfOp
import dk.husmappen.platform.PdfStyle
import dk.husmappen.platform.cacheDirPath
import dk.husmappen.platform.writePdf
import kotlinx.datetime.LocalDate
import dk.husmappen.platform.SystemFileSystem
import okio.Path
import okio.Path.Companion.toPath

/** Samler hele husets dokumentation i én PDF, fx til forsikring, salg eller håndværkere. */
object Report {

    fun create(data: AppData, today: LocalDate): Path {
        val fs = SystemFileSystem
        val dir = cacheDirPath().toPath() / "exports"
        fs.createDirectories(dir)
        for (f in fs.list(dir)) fs.delete(f)
        val out = dir / "husmappen-rapport-${today}.pdf"
        run {
            val w = Writer()
            val house = data.settings.houseName.ifBlank { tr("Mit hus") }
            w.text(house, w.h1)
            if (data.settings.address.isNotBlank()) w.text(data.settings.address, w.small, gap = 4f)
            w.text(tr("Husmappen · udskrevet {0}", Dates.format(today)), w.small, gap = 14f)

            val rooms = Logic.allRooms(data) + ""
            var any = false
            for (room in rooms) {
                val items = data.items.filter { it.room == room }.sortedBy { it.title.lowercase() }
                if (items.isEmpty()) continue
                any = true
                w.space(10f)
                w.text(room.ifBlank { tr("Uden rum") }.let { tr(it) }, w.h2, gap = 6f)
                for (item in items) {
                    w.text("${item.title}  ·  ${item.type.label}", w.bold, gap = 2f)
                    val meta = ArrayList<String>()
                    if (item.supplier.isNotBlank()) meta.add(item.supplier)
                    if (item.model.isNotBlank()) meta.add(tr("Model {0}", item.model))
                    item.purchased?.let { meta.add(tr("Købt {0}", Dates.format(it))) }
                    val label = item.type.expiryLabel
                    if (item.expires != null && label != null) meta.add("$label ${Dates.format(item.expires)}")
                    if (meta.isNotEmpty()) w.text(meta.joinToString("  ·  "), w.body, indent = 10f, gap = 2f)
                    for (kv in item.values) w.text("${kv.key}: ${kv.value}", w.body, indent = 10f, gap = 1f)
                    if (item.notes.isNotBlank()) w.text(item.notes, w.body, indent = 10f, gap = 2f)
                    if (item.attachments.isNotEmpty()) {
                        w.text(tr("Bilag: {0}", item.attachments.joinToString(", ") { it.name }), w.small, indent = 10f, gap = 2f)
                    }
                    w.space(7f)
                }
            }
            if (!any) w.text(tr("Der er ingen poster i mappen endnu."), w.body)

            val tasks = data.tasks.filter { !it.done }.sortedWith(compareBy({ it.due ?: DATE_MAX }, { it.title.lowercase() }))
            if (tasks.isNotEmpty()) {
                w.space(14f)
                w.text(tr("Vedligeholdelse"), w.h2, gap = 6f)
                for (t in tasks) {
                    val parts = ArrayList<String>()
                    if (t.room.isNotBlank()) parts.add(tr(t.room))
                    parts.add(Dates.intervalText(t.intervalMonths))
                    t.due?.let { parts.add(tr("næste {0}", Dates.format(it))) }
                    w.text(t.title, w.bold, gap = 1f)
                    w.text(parts.joinToString("  ·  "), w.body, indent = 10f, gap = 1f)
                    t.history.lastOrNull()?.let { w.text(tr("Sidst udført {0}", Dates.format(it.date)), w.small, indent = 10f, gap = 1f) }
                    w.space(5f)
                }
            }
            writePdf(w.ops, tr("Husmappen · side {0}", "{0}"), out.toString())
        }
        return out
    }

    /** Samler tekstlinjerne. Selve siderne tegnes af telefonens egen PDF-motor. */
    private class Writer {
        val ops = ArrayList<PdfOp>()
        val h1 = PdfStyle.H1
        val h2 = PdfStyle.H2
        val bold = PdfStyle.BOLD
        val body = PdfStyle.BODY
        val small = PdfStyle.SMALL

        fun finish() {}

        fun space(h: Float) {
            ops.add(PdfOp.Space(h))
        }

        fun text(s: String, style: PdfStyle, indent: Float = 0f, gap: Float = 4f) {
            ops.add(PdfOp.Text(s, style, indent, gap))
        }
    }
}
