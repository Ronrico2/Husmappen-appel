package dk.husmappen.core

/** Regler for flere huse. Alt her er rene funktioner på [AppData]. */
object Houses {

    /** Det aktive hus som [House]. */
    fun active(d: AppData): House =
        House(d.houseId, d.settings.houseName, d.settings.address, d.settings.rooms, d.items, d.tasks, d.deleted)

    /** Alle huse i den rækkefølge de vises. */
    fun all(d: AppData): List<House> {
        val list = listOf(active(d)) + d.others
        if (d.houseOrder.isEmpty()) return list
        val index = d.houseOrder.withIndex().associate { it.value to it.index }
        return list.sortedBy { index[it.id] ?: Int.MAX_VALUE }
    }

    /** Navnet brugeren ser. */
    fun label(h: House): String = h.name.ifBlank { h.address.ifBlank { tr("Hus uden navn") } }

    /** Et enkelt hus som selvstændige data, med standardindstillinger. Bruges til regler der kun kender ét hus. */
    fun asData(h: House): AppData = AppData(
        settings = Settings(houseName = h.name, address = h.address, rooms = h.rooms),
        items = h.items,
        tasks = h.tasks,
        deleted = h.deleted,
        houseId = h.id,
    )

    /** Sætter [h] ind som aktivt hus. Indstillinger der gælder hele appen røres ikke. */
    private fun activate(base: AppData, h: House, others: List<House>, order: List<String>): AppData = base.copy(
        settings = base.settings.copy(houseName = h.name, address = h.address, rooms = h.rooms),
        items = h.items,
        tasks = h.tasks,
        deleted = h.deleted,
        houseId = h.id,
        others = others,
        houseOrder = order,
    )

    /** Samler en liste huse til data, med [activeId] som det aktive. Rækkefølgen fra [order] bevares. */
    fun compose(base: AppData, houses: List<House>, activeId: String): AppData {
        val act = houses.firstOrNull { it.id == activeId } ?: houses.first()
        val order = (base.houseOrder.ifEmpty { all(base).map { it.id } } + houses.map { it.id }).distinct()
            .filter { id -> houses.any { it.id == id } }
        return activate(base, act, houses.filter { it.id != act.id }, order)
    }

    fun switchTo(d: AppData, id: String): AppData {
        if (id == d.houseId) return d
        val target = d.others.firstOrNull { it.id == id } ?: return d
        val order = d.houseOrder.ifEmpty { all(d).map { it.id } }
        val others = d.others.map { if (it.id == id) active(d) else it }
        return activate(d, target, others, order)
    }

    /** Tilføjer et nyt, tomt hus og gør det aktivt. */
    fun add(d: AppData, name: String, address: String): AppData {
        val h = House(id = newId(), name = name.trim(), address = address.trim())
        val order = d.houseOrder.ifEmpty { all(d).map { it.id } } + h.id
        return activate(d, h, d.others + active(d), order)
    }

    /** Ændrer navn og adresse på et hus, aktivt eller ej. */
    fun edit(d: AppData, id: String, name: String, address: String): AppData =
        if (id == d.houseId) d.copy(settings = d.settings.copy(houseName = name.trim(), address = address.trim()))
        else d.copy(others = d.others.map { if (it.id == id) it.copy(name = name.trim(), address = address.trim()) else it })

    /** Fjerner et hus. Det sidste hus kan ikke fjernes. */
    fun remove(d: AppData, id: String): AppData {
        if (d.others.isEmpty()) return d
        val order = d.houseOrder.filter { it != id }
        val settings = d.settings.copy(
            mailHouses = d.settings.mailHouses.filter { it != id },
            syncHouses = d.settings.syncHouses.filter { it != id },
        )
        val base = d.copy(settings = settings)
        if (id != d.houseId) return base.copy(others = d.others.filter { it.id != id }, houseOrder = order)
        val next = all(d).first { it.id != id }
        return activate(base, next, d.others.filter { it.id != next.id }, order)
    }

    /** De huse et valg ([ALL_HOUSES] eller en liste af id) peger på, i visningsrækkefølge. */
    fun pick(d: AppData, selection: List<String>): List<House> {
        val all = all(d)
        return if (ALL_HOUSES in selection) all else all.filter { it.id in selection }
    }

    /** Data med kun de valgte huse. Bruges til sikkerhedskopi på mail og til Bluetooth. Kræver mindst ét valgt hus. */
    fun view(d: AppData, selection: List<String>): AppData {
        val picked = pick(d, selection)
        if (picked.isEmpty()) return d
        val activeId = if (picked.any { it.id == d.houseId }) d.houseId else picked.first().id
        return compose(d, picked, activeId)
    }

    /** Alle poster i alle huse. */
    fun allItems(d: AppData): List<Item> = d.items + d.others.flatMap { it.items }

    /** Hvor mange ting der venter i et hus, med samme regler som tallet "venter" på forsiden. */
    fun waiting(h: House, today: kotlinx.datetime.LocalDate): Int = Logic.attention(asData(h), today).size
}
