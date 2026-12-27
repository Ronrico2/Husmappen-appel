package dk.husmappen.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream

/** Retning set fra den telefon der starter synkroniseringen. */
enum class SyncMode(private val labelKey: String) {
    PUSH("Send mine data til den anden"),
    PULL("Hent den andens data til mig"),
    BOTH("Begge veje");

    val label: String get() = tr(labelKey)

    /** Starteren sender sine data. */
    val sends: Boolean get() = this != PULL

    /** Starteren modtager den andens data. */
    val receives: Boolean get() = this != PUSH
}

/** Det en telefon stiller til rådighed for synkroniseringen. */
interface SyncHost {
    val deviceName: String

    /** Det der kan deles: poster, opgaver, rum og sletninger. */
    fun snapshot(): AppData

    /** Fletter den andens data ind og fortæller, hvad der ændrede sig. */
    fun mergeRemote(remote: AppData): MergeStats

    /** Bilag som posterne peger på, men som mangler som fil her. */
    fun missingAttachments(): List<Attachment>

    fun attachmentSize(id: String): Long?
    fun openAttachment(id: String): InputStream?

    /** Gemmer et modtaget bilag. [input] giver nøjagtigt filens bytes. */
    fun saveAttachment(id: String, input: InputStream)

    /** Kun den der lytter: spørg brugeren om lov. */
    fun confirm(peerName: String, mode: SyncMode): Boolean

    fun progress(text: String)
}

class SyncRejected(message: String = tr("Den anden telefon afviste synkroniseringen.")) : Exception(message)
class SyncException(message: String) : Exception(message)

data class SyncReport(
    val mode: SyncMode,
    val peerName: String,
    /** Hvad der ændrede sig på denne telefon. */
    val stats: MergeStats,
    /** Hvad der ændrede sig på den anden telefon (kendt når begge er færdige). */
    val peerStats: MergeStats,
    val attachmentsReceived: Int,
    val attachmentsSent: Int,
)

/**
 * Selve samtalen mellem to telefoner, uafhængig af Bluetooth. Kører over to strømme,
 * så den kan afprøves uden telefoner.
 *
 * Starteren vælger retning. Den der lytter skal sige ja. Derefter sendes data som JSON,
 * og bilag som mangler hos modtageren, sendes bagefter.
 */
object SyncSession {

    private const val HELLO = 1
    private const val ACCEPT = 2
    private const val REJECT = 3
    private const val SNAPSHOT = 4
    private const val NEED = 5
    private const val FILE = 6
    private const val END = 7
    private const val BYE = 8
    private const val PROTOCOL = 1
    private const val MAX_FRAME = 64 * 1024 * 1024

    private class Wire(input: InputStream, output: OutputStream) {
        val din = DataInputStream(BufferedInputStream(input))
        val dout = DataOutputStream(BufferedOutputStream(output))

        fun send(type: Int, payload: ByteArray = ByteArray(0)) {
            dout.writeByte(type)
            dout.writeInt(payload.size)
            dout.write(payload)
            dout.flush()
        }

        fun sendJson(type: Int, map: Map<String, Any?>) = send(type, Json.stringify(map).toByteArray(Charsets.UTF_8))

        fun read(): Pair<Int, ByteArray> {
            val type = din.readUnsignedByte()
            val len = din.readInt()
            if (len < 0 || len > MAX_FRAME) throw SyncException(tr("Ugyldig besked fra den anden telefon."))
            val bytes = ByteArray(len)
            din.readFully(bytes)
            return type to bytes
        }

        fun expect(type: Int): ByteArray {
            val (t, payload) = read()
            if (t == REJECT && type != REJECT) throw SyncRejected()
            if (t != type) throw SyncException(tr("Uventet svar fra den anden telefon."))
            return payload
        }

        fun json(payload: ByteArray): Map<String, Any?> = Json.parse(payload.toString(Charsets.UTF_8)).asObj()
    }

    private class Bounded(private val src: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            if (left <= 0) return -1
            val b = src.read()
            if (b >= 0) left--
            return b
        }

        override fun read(buf: ByteArray, off: Int, len: Int): Int {
            if (left <= 0) return -1
            val n = src.read(buf, off, minOf(len.toLong(), left).toInt())
            if (n > 0) left -= n
            return n
        }

        fun drain() {
            val sink = ByteArray(8192)
            while (left > 0) {
                val n = src.read(sink, 0, minOf(sink.size.toLong(), left).toInt())
                if (n < 0) throw SyncException(tr("Forbindelsen blev afbrudt."))
                left -= n
            }
        }
    }

    private fun statsMap(s: MergeStats): Map<String, Any?> = linkedMapOf(
        "ia" to s.itemsAdded, "iu" to s.itemsUpdated, "ta" to s.tasksAdded, "tu" to s.tasksUpdated,
        "dm" to s.duplicatesMerged, "rm" to s.removed,
    )

    private fun statsFrom(m: Map<String, Any?>): MergeStats = MergeStats(
        m.int("ia"), m.int("iu"), m.int("ta"), m.int("tu"), m.int("dm"), m.int("rm"),
    )

    private fun sendNeed(wire: Wire, host: SyncHost): Set<String> {
        val ids = host.missingAttachments().map { it.id }.distinct()
        wire.sendJson(NEED, mapOf("ids" to ids))
        return ids.toSet()
    }

    private fun readNeed(wire: Wire): List<String> =
        wire.json(wire.expect(NEED))["ids"].asList().mapNotNull { it as? String }

    private fun sendFiles(wire: Wire, host: SyncHost, ids: List<String>): Int {
        var sent = 0
        for (id in ids) {
            val size = host.attachmentSize(id)
            val input = if (size == null) null else host.openAttachment(id)
            if (size == null || input == null) {
                wire.sendJson(FILE, mapOf("id" to id, "size" to -1))
                continue
            }
            host.progress(tr("Sender bilag {0} af {1}…", sent + 1, ids.size))
            wire.sendJson(FILE, mapOf("id" to id, "size" to size))
            input.use { src ->
                var left = size
                val buf = ByteArray(8192)
                while (left > 0) {
                    val n = src.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                    if (n < 0) throw SyncException(tr("Bilaget kunne ikke læses til ende."))
                    wire.dout.write(buf, 0, n)
                    left -= n
                }
            }
            wire.dout.flush()
            sent++
        }
        wire.send(END)
        return sent
    }

    private fun receiveFiles(wire: Wire, host: SyncHost, requested: Set<String>): Int {
        var got = 0
        while (true) {
            val (t, payload) = wire.read()
            if (t == END) return got
            if (t != FILE) throw SyncException(tr("Uventet svar fra den anden telefon."))
            val h = wire.json(payload)
            val id = h.str("id")
            val size = h.long("size", -1)
            if (size < 0) continue
            val bounded = Bounded(wire.din, size)
            if (id in requested) {
                host.progress(tr("Modtager bilag {0}…", got + 1))
                host.saveAttachment(id, bounded)
                got++
            }
            bounded.drain()
        }
    }

    private fun snapshotBytes(host: SyncHost): ByteArray =
        Serialization.toJson(Sync.shareable(host.snapshot())).toByteArray(Charsets.UTF_8)

    private fun parseSnapshot(payload: ByteArray): AppData = try {
        Serialization.fromJson(payload.toString(Charsets.UTF_8))
    } catch (e: Exception) {
        throw SyncException(tr("Dataene fra den anden telefon kunne ikke læses."))
    }

    // ------------------------------------------------------------------ starteren

    fun runInitiator(host: SyncHost, mode: SyncMode, input: InputStream, output: OutputStream): SyncReport {
        val wire = Wire(input, output)
        host.progress(tr("Spørger den anden telefon…"))
        wire.sendJson(HELLO, mapOf("app" to "husmappen", "v" to PROTOCOL, "mode" to mode.name, "name" to host.deviceName))
        val (t, payload) = wire.read()
        if (t == REJECT) throw SyncRejected()
        if (t != ACCEPT) throw SyncException(tr("Den anden telefon svarer ikke som Husmappen."))
        val peerName = wire.json(payload).str("name", tr("Den anden telefon"))

        var stats = MergeStats()
        var sent = 0
        var got = 0
        if (mode.sends) {
            host.progress(tr("Sender data…"))
            wire.send(SNAPSHOT, snapshotBytes(host))
            sent += sendFiles(wire, host, readNeed(wire))
        }
        if (mode.receives) {
            host.progress(tr("Henter data…"))
            val remote = parseSnapshot(wire.expect(SNAPSHOT))
            stats = host.mergeRemote(remote)
            got += receiveFiles(wire, host, sendNeed(wire, host))
        }
        wire.sendJson(BYE, mapOf("stats" to statsMap(stats)))
        val bye = wire.json(wire.expect(BYE))
        return SyncReport(mode, peerName, stats, statsFrom(bye["stats"].asObj()), got, sent)
    }

    // ------------------------------------------------------------------ den der lytter

    fun runAcceptor(host: SyncHost, input: InputStream, output: OutputStream): SyncReport {
        val wire = Wire(input, output)
        val hello = wire.json(wire.expect(HELLO))
        if (hello.str("app") != "husmappen" || hello.int("v") != PROTOCOL) {
            wire.sendJson(REJECT, mapOf("reason" to tr("Ukendt version")))
            throw SyncException(tr("Den anden telefon bruger en anden version af Husmappen."))
        }
        val mode = try {
            SyncMode.valueOf(hello.str("mode"))
        } catch (e: Exception) {
            throw SyncException(tr("Ukendt synkroniseringstype."))
        }
        val peerName = hello.str("name", tr("En anden telefon"))
        if (!host.confirm(peerName, mode)) {
            wire.sendJson(REJECT, mapOf("reason" to tr("Afvist")))
            throw SyncRejected(tr("Du afviste synkroniseringen."))
        }
        wire.sendJson(ACCEPT, mapOf("name" to host.deviceName))

        var stats = MergeStats()
        var sent = 0
        var got = 0
        if (mode.sends) {
            host.progress(tr("Modtager data fra {0}…", peerName))
            val remote = parseSnapshot(wire.expect(SNAPSHOT))
            stats = host.mergeRemote(remote)
            got += receiveFiles(wire, host, sendNeed(wire, host))
        }
        if (mode.receives) {
            host.progress(tr("Sender data til {0}…", peerName))
            wire.send(SNAPSHOT, snapshotBytes(host))
            sent += sendFiles(wire, host, readNeed(wire))
        }
        val bye = wire.json(wire.expect(BYE))
        wire.sendJson(BYE, mapOf("stats" to statsMap(stats)))
        return SyncReport(mode, peerName, stats, statsFrom(bye["stats"].asObj()), got, sent)
    }
}
