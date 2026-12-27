package dk.husmappen.core

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Base64
import java.util.Locale
import java.util.UUID
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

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

class MailAttachment(val name: String, val mime: String, val file: File)

class SmtpException(message: String) : Exception(message)

/**
 * Lille SMTP-klient til at sende én mail med en vedhæftet fil.
 * Bruger kun Java's egen netværks- og krypteringsklasser, så appen ikke har brug for ekstra biblioteker.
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
        if (attachment != null && attachment.file.length() > MAX_ATTACHMENT_BYTES) {
            val mb = attachment.file.length() / (1024 * 1024)
            throw SmtpException(tr("Sikkerhedskopien er på {0} MB og for stor til at sende på mail (grænsen er {1} MB).", mb, MAX_ATTACHMENT_BYTES / (1024 * 1024)))
        }
        var conn: Conn? = null
        try {
            conn = Conn(cfg.host, cfg.port, cfg.security == SmtpSecurity.SSL, timeoutMs)
            conn.expect(conn.read(), 220)
            var ehlo = conn.command("EHLO husmappen")
            conn.expect(ehlo, 250)
            if (cfg.security == SmtpSecurity.STARTTLS) {
                if (ehlo.lines.none { it.uppercase(Locale.ROOT).startsWith("STARTTLS") }) {
                    throw SmtpException(tr("Serveren understøtter ikke STARTTLS. Prøv SSL/TLS på port 465."))
                }
                conn.expect(conn.command("STARTTLS"), 220)
                conn.upgradeToTls(cfg.host)
                ehlo = conn.command("EHLO husmappen")
                conn.expect(ehlo, 250)
            }
            if (cfg.user.isNotBlank()) authenticate(conn, ehlo, cfg)
            conn.expect(conn.command("MAIL FROM:<$sender>"), 250)
            val rcpt = conn.command("RCPT TO:<$to>")
            conn.expect(rcpt, 250, 251)
            conn.expect(conn.command("DATA"), 354)
            writeMessage(conn.out, sender, to, subject, body, attachment)
            conn.out.write("\r\n.\r\n".toByteArray(Charsets.US_ASCII))
            conn.out.flush()
            conn.expect(conn.read(), 250)
            try {
                conn.command("QUIT")
            } catch (e: Exception) {
                // Mailen er sendt. Ingen grund til at fejle her.
            }
        } catch (e: SmtpException) {
            throw e
        } catch (e: UnknownHostException) {
            throw SmtpException(tr("Kunne ikke finde serveren {0}. Tjek servernavnet og din internetforbindelse.", cfg.host))
        } catch (e: ConnectException) {
            throw SmtpException(tr("Kunne ikke forbinde til {0} på port {1}.", cfg.host, cfg.port))
        } catch (e: NoRouteToHostException) {
            throw SmtpException(tr("Ingen forbindelse til internettet."))
        } catch (e: SocketTimeoutException) {
            throw SmtpException(tr("Mailserveren svarede ikke i tide."))
        } catch (e: SSLException) {
            throw SmtpException(tr("Den krypterede forbindelse til {0} kunne ikke oprettes ({1}). Tjek port og krypteringstype.", cfg.host, e.message ?: "certifikat"))
        } catch (e: IOException) {
            throw SmtpException(tr("Forbindelsen til mailserveren blev afbrudt ({0}).", e.message ?: "ukendt fejl"))
        } finally {
            conn?.close()
        }
    }

    private fun authenticate(conn: Conn, ehlo: Reply, cfg: SmtpConfig) {
        val mechs = ehlo.lines
            .map { it.uppercase(Locale.ROOT) }
            .firstOrNull { it.startsWith("AUTH ") || it.startsWith("AUTH=") }
            ?.substring(5)?.split(' ', '=')?.filter { it.isNotBlank() } ?: emptyList()
        val b64 = Base64.getEncoder()
        val user = cfg.user.toByteArray(Charsets.UTF_8)
        val pass = cfg.password.toByteArray(Charsets.UTF_8)
        val reply: Reply
        if ("PLAIN" in mechs || mechs.isEmpty()) {
            val token = ByteArrayOutputStream().apply { write(0); write(user); write(0); write(pass) }.toByteArray()
            reply = conn.command("AUTH PLAIN " + b64.encodeToString(token))
        } else if ("LOGIN" in mechs) {
            conn.expect(conn.command("AUTH LOGIN"), 334)
            conn.expect(conn.command(b64.encodeToString(user)), 334)
            reply = conn.command(b64.encodeToString(pass))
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

    private class NoClose(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) {
            out.write(b, off, len)
        }

        override fun close() {
            out.flush()
        }
    }

    private fun encodedWord(s: String): String =
        if (s.all { it.code in 32..126 }) s
        else "=?UTF-8?B?" + Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8)) + "?="

    private fun crlf(out: OutputStream, line: String = "") {
        out.write(line.toByteArray(Charsets.UTF_8))
        out.write(13)
        out.write(10)
    }

    private fun writeMessage(out: OutputStream, from: String, to: String, subject: String, body: String, att: MailAttachment?) {
        val boundary = "----=_husmappen_" + UUID.randomUUID().toString().replace("-", "")
        val mime = Base64.getMimeEncoder(76, byteArrayOf(13, 10))
        crlf(out, "From: <$from>")
        crlf(out, "To: <$to>")
        crlf(out, "Subject: " + encodedWord(subject))
        crlf(out, "Date: " + DateTimeFormatter.RFC_1123_DATE_TIME.format(ZonedDateTime.now()))
        crlf(out, "Message-ID: <" + UUID.randomUUID() + "@husmappen.local>")
        crlf(out, "MIME-Version: 1.0")
        if (att == null) {
            crlf(out, "Content-Type: text/plain; charset=UTF-8")
            crlf(out, "Content-Transfer-Encoding: base64")
            crlf(out)
            out.write(mime.encode(body.toByteArray(Charsets.UTF_8)))
            crlf(out)
            return
        }
        crlf(out, "Content-Type: multipart/mixed; boundary=\"$boundary\"")
        crlf(out)
        crlf(out, "--$boundary")
        crlf(out, "Content-Type: text/plain; charset=UTF-8")
        crlf(out, "Content-Transfer-Encoding: base64")
        crlf(out)
        out.write(mime.encode(body.toByteArray(Charsets.UTF_8)))
        crlf(out)
        crlf(out, "--$boundary")
        val safeName = att.name.filter { it.code in 32..126 && it != '"' && it != '\\' }.ifBlank { "fil" }
        crlf(out, "Content-Type: ${att.mime}; name=\"$safeName\"")
        crlf(out, "Content-Transfer-Encoding: base64")
        crlf(out, "Content-Disposition: attachment; filename=\"$safeName\"")
        crlf(out)
        // Base64 indeholder aldrig punktum, så ingen linje kan starte med ".".
        mime.wrap(NoClose(out)).use { enc -> att.file.inputStream().use { it.copyTo(enc, 16 * 1024) } }
        crlf(out)
        crlf(out, "--$boundary--")
    }

    // ------------------------------------------------------------------ forbindelsen

    private class Reply(val code: Int, val lines: List<String>) {
        val text: String get() = lines.joinToString(" ")
    }

    private class Conn(host: String, port: Int, ssl: Boolean, private val timeoutMs: Int) {
        private var socket: Socket = Socket()
        private var input: InputStream
        var out: OutputStream
            private set

        init {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            if (ssl) socket = tls(socket, host)
            input = BufferedInputStream(socket.getInputStream())
            out = BufferedOutputStream(socket.getOutputStream())
        }

        private fun tls(base: Socket, host: String): SSLSocket {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val s = factory.createSocket(base, host, base.port, true) as SSLSocket
            val params = s.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            s.sslParameters = params
            s.soTimeout = timeoutMs
            s.startHandshake()
            return s
        }

        fun upgradeToTls(host: String) {
            socket = tls(socket, host)
            input = BufferedInputStream(socket.getInputStream())
            out = BufferedOutputStream(socket.getOutputStream())
        }

        private fun readLine(): String {
            val sb = StringBuilder()
            while (true) {
                val b = input.read()
                if (b < 0) throw IOException("serveren lukkede forbindelsen")
                if (b == '\n'.code) break
                if (b != '\r'.code) sb.append(b.toChar())
                if (sb.length > 2000) throw IOException("for lang svarlinje")
            }
            return sb.toString()
        }

        fun read(): Reply {
            val lines = ArrayList<String>()
            while (true) {
                val line = readLine()
                if (line.length < 3) throw IOException("uventet svar fra serveren")
                lines.add(if (line.length > 4) line.substring(4) else "")
                if (line.length == 3 || line[3] != '-') {
                    val code = line.substring(0, 3).toIntOrNull() ?: throw IOException("uventet svar fra serveren")
                    return Reply(code, lines)
                }
            }
        }

        fun command(line: String): Reply {
            out.write((line + "\r\n").toByteArray(Charsets.UTF_8))
            out.flush()
            return read()
        }

        fun expect(r: Reply, vararg ok: Int) {
            if (r.code !in ok) throw SmtpException(tr("Mailserveren svarede {0}: {1}", r.code, r.text))
        }

        fun close() {
            try {
                socket.close()
            } catch (e: Exception) {
            }
        }
    }
}
