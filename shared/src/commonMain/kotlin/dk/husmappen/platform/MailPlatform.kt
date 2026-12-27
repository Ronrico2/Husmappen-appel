package dk.husmappen.platform

import dk.husmappen.data.Store

/** Fejl fra selve netværksforbindelsen til mailserveren. */
class MailTransportException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { HOST, CONNECT, TIMEOUT, TLS, IO }
}

/** En forbindelse til en mailserver. Hver platform leverer sin egen, så SMTP-delen kan være fælles. */
interface MailTransport {
    /** Næste byte, eller kaster [MailTransportException]. */
    fun read(): Int
    fun write(data: ByteArray, off: Int = 0, len: Int = data.size)
    fun flush()
    /** Skifter en åben, ukrypteret forbindelse til kryptering (STARTTLS). */
    fun startTls(host: String)
    fun close()
}

expect fun openMailTransport(host: String, port: Int, ssl: Boolean, timeoutMs: Int): MailTransport

/** Mailens adgangskode. Android: Keystore. iPhone: Nøglering. Ligger aldrig i sikkerhedskopien. */
expect object MailSecret {
    fun has(): Boolean
    fun save(secret: String)
    fun load(): String?
    fun clear()
}

/** Kaldes når indstillinger for automatisk sikkerhedskopi er ændret, og ved start. */
expect fun rescheduleAutoBackup(store: Store)
