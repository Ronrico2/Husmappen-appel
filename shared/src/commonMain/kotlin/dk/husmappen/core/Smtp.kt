@file:OptIn(kotlin.io.encoding.ExperimentalEncodingApi::class)

package dk.husmappen.core

import dk.husmappen.platform.MailTransport
import dk.husmappen.platform.MailTransportException
import dk.husmappen.platform.SystemFileSystem
import dk.husmappen.platform.openMailTransport
import kotlin.io.encoding.Base64
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import okio.Path
import okio.buffer
import okio.use

/** Hvordan forbindelsen til mailserveren krypteres. */
enum class SmtpSecurity(val code: Int, val label: String) {
    /** Krypteret fra start, normalt port 465. */
    SSL(0, "SSL/TLS"),

    /** Starter ukrypteret og skifter til kryptering, normalt port 587. */
    STARTTLS(1, "STARTTLS"),

    /** Ingen kryptering. Kun til prøver mod en server på samme maskine. */
    NONE(2, "Ingen");

    companion object {
        fun fromCode(code: Int): SmtpSecurity = values().firstOrNull { it.code == code } ?: SSL
    }
}

data class SmtpConfig(
    val host: String,
    val port: Int,
    val security: SmtpSecurity,
    val user: String,
    val password: String,
    /** Afsenderadresse. Tom betyder at brugernavnet bruges. */
    val from: String = "",
)

class MailAttachment(val name: String, val mime: String, val path: Path)

class SmtpException(message: String) : Exception(message)

/**
 * Lille SMTP-klient til at sende én mail med en vedhæftet fil.
 * Selve forbindelsen (og krypteringen) leveres af platformen, se [MailTransport].
 */
object Smtp {

    const val MAX_ATTACHMENT_BYTES: Long = 20L * 1024 * 1024

    fun send(
        cfg: SmtpConfig,
        to: String,
        subject: String,
        body: String,
        attachment: MailAttachment? = null,
        timeoutMs: Int = 30_000,
    ) {
        if (cfg.host.isBlank()) throw SmtpException(tr("Mailserver mangler."))
        if (!to.contains('@')) throw SmtpException(tr("Modtagerens mailadresse er ikke gyldig."))
        val sender = cfg.from.ifBlank { cfg.user }
        if (!sender.contains('@')) throw SmtpException(tr("Afsenderens mailadresse mangler. Skriv din mailadresse som brugernavn."))
        if (attachment != null) {
            val size = SystemFileSystem.metadata(attachment.path).size ?: 0L
            if (size > MAX_ATTACHMENT_BYTES) {
                val mb = size / (1024 * 1024)
                throw SmtpException(tr("Sikkerhedskopien er på {0} MB og for stor til at sende på mail (grænsen er {1} MB).", mb, MAX_ATTACHMENT_BYTES / (1024 * 1024)))
            }
        }
        var conn: Conn? = null
        try {
            conn = Conn(openMailTransport(cfg.host, cfg.port, cfg.security == SmtpSecurity.SSL, timeoutMs))
            conn.expect(conn.read(), 220)
            var ehlo = conn.command("EHLO husmappen")
            conn.expect(ehlo, 250)
            if (cfg.security == SmtpSecurity.STARTTLS) {
                if (ehlo.lines.none { it.uppercase().startsWith("STARTTLS") }) {
                    throw SmtpException(tr("Serveren understøtter ikke STARTTLS. Prøv SSL/TLS på port 465."))
                }
                conn.expect(conn.command("STARTTLS"), 220)
                conn.transport.startTls(cfg.host)
                ehlo = conn.command("EHLO husmappen")
                conn.expect(ehlo, 250)
            }
            if (cfg.user.isNotBlank()) authenticate(conn, ehlo, cfg)
            conn.expect(conn.command("MAIL FROM:<$sender>"), 250)
            val rcpt = conn.command("RCPT TO:<$to>")
            conn.expect(rcpt, 250, 251)
            conn.expect(conn.command("DATA"), 354)
            writeMessage(conn.transport, sender, to, subject, body, attachment)
            conn.transport.write("\r\n.\r\n".encodeToByteArray())
            conn.transport.flush()
            conn.expect(conn.read(), 250)
            try {
                conn.command("QUIT")
            } catch (e: Exception) {
                // Mailen er sendt. Ingen grund til at fejle her.
            }
        } catch (e: SmtpException) {
            throw e
        } catch (e: MailTransportException) {
            throw SmtpException(
                when (e.kind) {
                    MailTransportException.Kind.HOST -> tr("Kunne ikke finde serveren {0}. Tjek servernavnet og din internetforbindelse.", cfg.host)
                    MailTransportException.Kind.CONNECT -> tr("Kunne ikke forbinde til {0} på port {1}.", cfg.host, cfg.port)
                    MailTransportException.Kind.TIMEOUT -> tr("Mailserveren svarede ikke i tide.")
                    MailTransportException.Kind.TLS -> tr("Den krypterede forbindelse til {0} kunne ikke oprettes ({1}). Tjek port og krypteringstype.", cfg.host, e.message ?: "certifikat")
                    MailTransportException.Kind.IO -> tr("Forbindelsen til mailserveren blev afbrudt ({0}).", e.message ?: "ukendt fejl")
                },
            )
        } finally {
            conn?.close()
        }
    }

    private fun authenticate(conn: Conn, ehlo: Reply, cfg: SmtpConfig) {
        val mechs = ehlo.lines
            .map { it.uppercase() }
            .firstOrNull { it.startsWith("AUTH ") || it.startsWith("AUTH=") }
            ?.substring(5)?.split(' ', '=')?.filter { it.isNotBlank() } ?: emptyList()
        val user = cfg.user.encodeToByteArray()
        val pass = cfg.password.encodeToByteArray()
        val reply: Reply
        if ("PLAIN" in mechs || mechs.isEmpty()) {
            val token = byteArrayOf(0) + user + byteArrayOf(0) + pass
            reply = conn.command("AUTH PLAIN " + Base64.encode(token))
        } else if ("LOGIN" in mechs) {
            conn.expect(conn.command("AUTH LOGIN"), 334)
            conn.expect(conn.command(Base64.encode(user)), 334)
            reply = conn.command(Base64.encode(pass))
        } else {
            throw SmtpException(tr("Serveren kræver en loginmetode, som Husmappen ikke kan ({0}).", mechs.joinToString(", ")))
        }
        if (reply.code != 235) {
            if (reply.code in listOf(535, 534, 530, 454, 538)) {
                throw SmtpException(tr("Mailserveren afviste brugernavn eller adgangskode. Brug en app-adgangskode, hvis din mailudbyder kræver det."))
            }
            throw SmtpException(tr("Login mislykkedes: {0}", reply.text))
        }
    }

    // ------------------------------------------------------------------ selve beskeden

    private fun encodedWord(s: String): String =
        if (s.all { it.code in 32..126 }) s
        else "=?UTF-8?B?" + Base64.encode(s.encodeToByteArray()) + "?="

    private fun crlf(out: MailTransport, line: String = "") {
        out.write((line + "\r\n").encodeToByteArray())
    }

    /** Base64 i linjer på 76 tegn, hver afsluttet med CRLF. */
    private fun writeBase64(out: MailTransport, bytes: ByteArray, len: Int) {
        var i = 0
        while (i < len) {
            val end = minOf(i + 57, len)
            crlf(out, Base64.encode(bytes, i, end))
            i = end
        }
    }

    private fun rfc1123Now(): String {
        val t = Clock.System.now().toLocalDateTime(TimeZone.UTC)
        val days = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        fun two(n: Int) = n.toString().padStart(2, '0')
        return "${days[t.dayOfWeek.ordinal]}, ${t.dayOfMonth} ${months[t.monthNumber - 1]} ${t.year} ${two(t.hour)}:${two(t.minute)}:${two(t.second)} +0000"
    }

    private fun writeMessage(out: MailTransport, from: String, to: String, subject: String, body: String, att: MailAttachment?) {
        val boundary = "----=_husmappen_" + randomUuid().replace("-", "")
        val bodyBytes = body.encodeToByteArray()
        crlf(out, "From: <$from>")
        crlf(out, "To: <$to>")
        crlf(out, "Subject: " + encodedWord(subject))
        crlf(out, "Date: " + rfc1123Now())
        crlf(out, "Message-ID: <" + randomUuid() + "@husmappen.local>")
        crlf(out, "MIME-Version: 1.0")
        if (att == null) {
            crlf(out, "Content-Type: text/plain; charset=UTF-8")
            crlf(out, "Content-Transfer-Encoding: base64")
            crlf(out)
            writeBase64(out, bodyBytes, bodyBytes.size)
            return
        }
        crlf(out, "Content-Type: multipart/mixed; boundary=\"$boundary\"")
        crlf(out)
        crlf(out, "--$boundary")
        crlf(out, "Content-Type: text/plain; charset=UTF-8")
        crlf(out, "Content-Transfer-Encoding: base64")
        crlf(out)
        writeBase64(out, bodyBytes, bodyBytes.size)
        crlf(out, "--$boundary")
        val safeName = att.name.filter { it.code in 32..126 && it != '"' && it != '\\' }.ifBlank { "fil" }
        crlf(out, "Content-Type: ${att.mime}; name=\"$safeName\"")
        crlf(out, "Content-Transfer-Encoding: base64")
        crlf(out, "Content-Disposition: attachment; filename=\"$safeName\"")
        crlf(out)
        // Base64 indeholder aldrig punktum, så ingen linje kan starte med ".".
        SystemFileSystem.source(att.path).buffer().use { src ->
            val chunk = ByteArray(57 * 256)
            while (true) {
                var n = 0
                while (n < chunk.size) {
                    val r = src.read(chunk, n, chunk.size - n)
                    if (r < 0) break
                    n += r
                }
                if (n == 0) break
                writeBase64(out, chunk, n)
                if (n < chunk.size) break
            }
        }
        crlf(out, "--$boundary--")
    }

    // ------------------------------------------------------------------ forbindelsen

    private class Reply(val code: Int, val lines: List<String>) {
        val text: String get() = lines.joinToString(" ")
    }

    private class Conn(val transport: MailTransport) {
        private fun readLine(): String {
            val bytes = ArrayList<Byte>()
            while (true) {
                val b = transport.read()
                if (b < 0) throw MailTransportException(MailTransportException.Kind.IO, "serveren lukkede forbindelsen")
                if (b == '\n'.code) break
                if (b != '\r'.code) bytes.add(b.toByte())
                if (bytes.size > 2000) throw MailTransportException(MailTransportException.Kind.IO, "for lang svarlinje")
            }
            return bytes.toByteArray().decodeToString()
        }

        fun read(): Reply {
            val lines = ArrayList<String>()
            while (true) {
                val line = readLine()
                if (line.length < 3) throw MailTransportException(MailTransportException.Kind.IO, "uventet svar fra serveren")
                lines.add(if (line.length > 4) line.substring(4) else "")
                if (line.length == 3 || line[3] != '-') {
                    val code = line.substring(0, 3).toIntOrNull()
                        ?: throw MailTransportException(MailTransportException.Kind.IO, "uventet svar fra serveren")
                    return Reply(code, lines)
                }
            }
        }

        fun command(line: String): Reply {
            transport.write((line + "\r\n").encodeToByteArray())
            transport.flush()
            return read()
        }

        fun expect(r: Reply, vararg ok: Int) {
            if (r.code !in ok) throw SmtpException(tr("Mailserveren svarede {0}: {1}", r.code, r.text))
        }

        fun close() {
            try {
                transport.close()
            } catch (e: Exception) {
            }
        }
    }
}
