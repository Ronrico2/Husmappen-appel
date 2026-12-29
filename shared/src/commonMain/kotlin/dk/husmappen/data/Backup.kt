package dk.husmappen.data

import dk.husmappen.core.Serialization
import dk.husmappen.core.todayDate
import dk.husmappen.core.tr
import dk.husmappen.platform.PlatformUri
import dk.husmappen.platform.cacheDirPath
import dk.husmappen.platform.copyPickedTo
import dk.husmappen.platform.SystemFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.buffer

/** Sikkerhedskopi som én ZIP-fil: data.json og mappen attachments. */
object Backup {

    private val fs get() = SystemFileSystem

    /** Samler en ZIP i den midlertidige mappe og returnerer stien. */
    fun export(store: Store, selection: List<String> = listOf(dk.husmappen.core.ALL_HOUSES)): Path {
        store.flush()
        val dir = cacheDirPath().toPath() / "exports"
        fs.createDirectories(dir)
        for (f in fs.list(dir)) fs.delete(f)
        val out = dir / "husmappen-${todayDate()}.zip"
        fs.write(out) {
            val zip = Zip.Writer(this)
            val shown = dk.husmappen.core.Houses.view(store.data, selection)
            zip.add("data.json", Serialization.toJson(shown, pretty = true).encodeToByteArray())
            val names = dk.husmappen.core.Houses.allItems(shown).flatMap { it.attachments }.map { it.file }.toSet()
            for (name in names) {
                val f = store.attachDir / name
                if (!fs.exists(f)) continue
                zip.add("attachments/$name", fs.read(f) { readByteArray() })
            }
            zip.finish()
        }
        return out
    }

    /** Returnerer en fejltekst, eller null hvis alt gik godt. */
    fun restore(store: Store, uri: PlatformUri): String? {
        val tmp = cacheDirPath().toPath() / "restore"
        try {
            if (fs.exists(tmp)) fs.deleteRecursively(tmp)
            fs.createDirectories(tmp)
            val zipFile = tmp / "backup.zip"
            if (!copyPickedTo(uri, zipFile.toString())) return tr("Filen kunne ikke åbnes.")
            val reader = Zip.Reader(fs.read(zipFile) { readByteArray() })
            val tmpAttach = tmp / "attachments"
            fs.createDirectories(tmpAttach)
            var json: String? = null
            for (e in reader.entries) {
                if (reader.isDirectory(e)) continue
                if (e.name == "data.json") {
                    json = reader.read(e).decodeToString()
                } else if (e.name.startsWith("attachments/")) {
                    // Kun selve filnavnet bruges, så ingen kan skrive uden for mappen.
                    val base = e.name.substringAfterLast('/').substringAfterLast('\\')
                    if (base.isNotBlank() && base != "." && base != "..") {
                        fs.write(tmpAttach / base) { write(reader.read(e)) }
                    }
                }
            }
            val text = json ?: return tr("Det ligner ikke en sikkerhedskopi fra Husmappen.")
            val parsed = Serialization.fromJson(text)
            store.replaceAll(parsed, tmpAttach)
            return null
        } catch (e: Exception) {
            return tr("Sikkerhedskopien kunne ikke læses.")
        } finally {
            try { fs.deleteRecursively(tmp) } catch (e: Exception) { }
        }
    }
}
