package dk.husmappen.data

import dk.husmappen.platform.inflateRaw
import okio.Buffer
import okio.BufferedSink

/** Minimal ZIP-skriver og -læser, så sikkerhedskopier er ens og kan flyttes mellem Android og iPhone. */
class ZipEntryInfo(val name: String, val method: Int, val compressedSize: Long, val size: Long, val localHeaderOffset: Long)

object Zip {

    private val crcTable = IntArray(256).also { t ->
        for (n in 0 until 256) {
            var c = n
            for (k in 0 until 8) c = if (c and 1 != 0) (c ushr 1) xor 0xEDB88320.toInt() else c ushr 1
            t[n] = c
        }
    }

    fun crc32(data: ByteArray): Int {
        var c = -1
        for (b in data) c = crcTable[(c xor b.toInt()) and 0xFF] xor (c ushr 8)
        return c.inv()
    }

    /** Samler en ZIP uden komprimering (billeder og PDF'er er allerede komprimeret). */
    class Writer(private val sink: BufferedSink) {
        private class Done(val name: ByteArray, val crc: Int, val size: Int, val offset: Long)

        private val done = ArrayList<Done>()
        private var pos = 0L

        private fun le16(v: Int) {
            sink.writeByte(v and 0xFF)
            sink.writeByte((v ushr 8) and 0xFF)
            pos += 2
        }

        private fun le32(v: Int) {
            le16(v and 0xFFFF)
            le16((v ushr 16) and 0xFFFF)
        }

        fun add(name: String, data: ByteArray) {
            val nameBytes = name.encodeToByteArray()
            val crc = crc32(data)
            val offset = pos
            le32(0x04034b50)
            le16(20)
            le16(0x0800) // filnavne er UTF-8
            le16(0)
            le16(0)
            le16(0x21) // 1980-01-01
            le32(crc)
            le32(data.size)
            le32(data.size)
            le16(nameBytes.size)
            le16(0)
            sink.write(nameBytes)
            pos += nameBytes.size
            sink.write(data)
            pos += data.size
            done.add(Done(nameBytes, crc, data.size, offset))
        }

        fun finish() {
            val dirStart = pos
            for (d in done) {
                le32(0x02014b50)
                le16(20)
                le16(20)
                le16(0x0800)
                le16(0)
                le16(0)
                le16(0x21)
                le32(d.crc)
                le32(d.size)
                le32(d.size)
                le16(d.name.size)
                le16(0)
                le16(0)
                le16(0)
                le16(0)
                le32(0)
                le32(d.offset.toInt())
                sink.write(d.name)
                pos += d.name.size
            }
            val dirSize = pos - dirStart
            le32(0x06054b50)
            le16(0)
            le16(0)
            le16(done.size)
            le16(done.size)
            le32(dirSize.toInt())
            le32(dirStart.toInt())
            le16(0)
            sink.flush()
        }
    }

    /** Læser en ZIP ud fra den centrale fortegnelse, så den også kan læse filer lavet af Android (med datadeskriptorer). */
    class Reader(private val bytes: ByteArray) {
        val entries: List<ZipEntryInfo>

        private fun u16(p: Int) = (bytes[p].toInt() and 0xFF) or ((bytes[p + 1].toInt() and 0xFF) shl 8)
        private fun u32(p: Int): Long = (u16(p).toLong()) or (u16(p + 2).toLong() shl 16)

        init {
            var eocd = -1
            var p = bytes.size - 22
            val limit = maxOf(0, bytes.size - 22 - 65535)
            while (p >= limit) {
                if (u32(p) == 0x06054b50L) {
                    eocd = p
                    break
                }
                p--
            }
            if (eocd < 0) throw IllegalArgumentException("Ikke en ZIP-fil")
            val count = u16(eocd + 10)
            var q = u32(eocd + 16).toInt()
            val list = ArrayList<ZipEntryInfo>(count)
            for (i in 0 until count) {
                if (u32(q) != 0x02014b50L) throw IllegalArgumentException("Ødelagt ZIP-fil")
                val method = u16(q + 10)
                val csize = u32(q + 20)
                val size = u32(q + 24)
                val nameLen = u16(q + 28)
                val extraLen = u16(q + 30)
                val commentLen = u16(q + 32)
                val offset = u32(q + 42)
                val name = bytes.decodeToString(q + 46, q + 46 + nameLen)
                list.add(ZipEntryInfo(name, method, csize, size, offset))
                q += 46 + nameLen + extraLen + commentLen
            }
            entries = list
        }

        fun isDirectory(e: ZipEntryInfo) = e.name.endsWith("/")

        fun read(e: ZipEntryInfo): ByteArray {
            val h = e.localHeaderOffset.toInt()
            if (u32(h) != 0x04034b50L) throw IllegalArgumentException("Ødelagt ZIP-fil")
            val start = h + 30 + u16(h + 26) + u16(h + 28)
            return when (e.method) {
                0 -> bytes.copyOfRange(start, start + e.size.toInt())
                8 -> inflateRaw(bytes, start, e.compressedSize.toInt(), e.size.toInt())
                else -> throw IllegalArgumentException("Ukendt komprimering")
            }
        }
    }
}
