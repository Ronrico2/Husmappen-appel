package dk.husmappen.platform

import dk.husmappen.data.AutoBackup
import dk.husmappen.data.SecretStore
import dk.husmappen.data.Store
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.NoRouteToHostException
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

private class AndroidMailTransport(private val host: String, port: Int, ssl: Boolean, private val timeoutMs: Int) : MailTransport {
    private var socket: Socket = Socket()
    private lateinit var input: InputStream
    private lateinit var out: OutputStream

    init {
        wrap {
            socket.connect(InetSocketAddress(host, port), timeoutMs)
            socket.soTimeout = timeoutMs
            if (ssl) socket = tls(socket, host)
            input = BufferedInputStream(socket.getInputStream())
            out = BufferedOutputStream(socket.getOutputStream())
        }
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

    private inline fun <T> wrap(block: () -> T): T = try {
        block()
    } catch (e: MailTransportException) {
        throw e
    } catch (e: UnknownHostException) {
        throw MailTransportException(MailTransportException.Kind.HOST, e.message ?: "")
    } catch (e: ConnectException) {
        throw MailTransportException(MailTransportException.Kind.CONNECT, e.message ?: "")
    } catch (e: NoRouteToHostException) {
        throw MailTransportException(MailTransportException.Kind.CONNECT, e.message ?: "")
    } catch (e: SocketTimeoutException) {
        throw MailTransportException(MailTransportException.Kind.TIMEOUT, e.message ?: "")
    } catch (e: SSLException) {
        throw MailTransportException(MailTransportException.Kind.TLS, e.message ?: "")
    } catch (e: IOException) {
        throw MailTransportException(MailTransportException.Kind.IO, e.message ?: "")
    }

    override fun read(): Int = wrap { input.read() }

    override fun write(data: ByteArray, off: Int, len: Int) = wrap { out.write(data, off, len) }

    override fun flush() = wrap { out.flush() }

    override fun startTls(host: String) = wrap {
        socket = tls(socket, host)
        input = BufferedInputStream(socket.getInputStream())
        out = BufferedOutputStream(socket.getOutputStream())
    }

    override fun close() {
        try {
            socket.close()
        } catch (e: Exception) {
        }
    }
}

actual fun openMailTransport(host: String, port: Int, ssl: Boolean, timeoutMs: Int): MailTransport =
    AndroidMailTransport(host, port, ssl, timeoutMs)

actual object MailSecret {
    actual fun has(): Boolean = SecretStore.has(AndroidPlatform.context)
    actual fun save(secret: String) = SecretStore.save(AndroidPlatform.context, secret)
    actual fun load(): String? = SecretStore.load(AndroidPlatform.context)
    actual fun clear() = SecretStore.clear(AndroidPlatform.context)
}

actual fun rescheduleAutoBackup(store: Store) = AutoBackup.reschedule(AndroidPlatform.context, store)
