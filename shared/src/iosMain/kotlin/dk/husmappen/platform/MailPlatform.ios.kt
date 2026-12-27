@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package dk.husmappen.platform

import dk.husmappen.core.nowMillis
import dk.husmappen.data.AutoBackupCore
import dk.husmappen.data.Store
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.cinterop.UByteVar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFReadStreamClose
import platform.CoreFoundation.CFReadStreamGetError
import platform.CoreFoundation.CFReadStreamGetStatus
import platform.CoreFoundation.CFReadStreamHasBytesAvailable
import platform.CoreFoundation.CFReadStreamOpen
import platform.CoreFoundation.CFReadStreamRead
import platform.CoreFoundation.CFReadStreamRef
import platform.CoreFoundation.CFReadStreamRefVar
import platform.CoreFoundation.CFReadStreamSetProperty
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStreamCreatePairWithSocketToHost
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFWriteStreamClose
import platform.CoreFoundation.CFWriteStreamGetError
import platform.CoreFoundation.CFWriteStreamGetStatus
import platform.CoreFoundation.CFWriteStreamOpen
import platform.CoreFoundation.CFWriteStreamRef
import platform.CoreFoundation.CFWriteStreamRefVar
import platform.CoreFoundation.CFWriteStreamSetProperty
import platform.CoreFoundation.CFWriteStreamWrite
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStreamPropertySocketSecurityLevel
import platform.CoreFoundation.kCFStreamSocketSecurityLevelNegotiatedSSL
import platform.CoreFoundation.kCFStreamStatusAtEnd
import platform.CoreFoundation.kCFStreamStatusClosed
import platform.CoreFoundation.kCFStreamStatusError
import platform.CoreFoundation.kCFStreamStatusOpen
import platform.CoreFoundation.kCFStreamStatusOpening
import platform.CoreFoundation.kCFStreamStatusNotOpen
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlock
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.usleep

/**
 * SMTP-forbindelse på iPhone via CFStream. Krypteringen (SSL/TLS og STARTTLS) klares af systemet,
 * som også kontrollerer serverens certifikat.
 */
private class IosMailTransport(host: String, port: Int, ssl: Boolean, private val timeoutMs: Int) : MailTransport {
    private var rs: CFReadStreamRef? = null
    private var ws: CFWriteStreamRef? = null
    private val inBuf = ByteArray(8192)
    private var inPos = 0
    private var inLen = 0
    private val outBuf = ByteArray(32 * 1024)
    private var outLen = 0
    private var firstReadBlocking = ssl

    init {
        memScoped {
            val r = alloc<CFReadStreamRefVar>()
            val w = alloc<CFWriteStreamRefVar>()
            val h = CFStringCreateWithCString(kCFAllocatorDefault, host, kCFStringEncodingUTF8)
            CFStreamCreatePairWithSocketToHost(kCFAllocatorDefault, h, port.convert(), r.ptr, w.ptr)
            if (h != null) CFRelease(h)
            rs = r.value
            ws = w.value
        }
        if (rs == null || ws == null) throw MailTransportException(MailTransportException.Kind.CONNECT, "kunne ikke oprette forbindelse")
        if (ssl) enableTls()
        CFReadStreamOpen(rs)
        CFWriteStreamOpen(ws)
        waitOpen()
    }

    private fun enableTls() {
        CFReadStreamSetProperty(rs, kCFStreamPropertySocketSecurityLevel, kCFStreamSocketSecurityLevelNegotiatedSSL)
        CFWriteStreamSetProperty(ws, kCFStreamPropertySocketSecurityLevel, kCFStreamSocketSecurityLevelNegotiatedSSL)
    }

    private fun waitOpen() {
        val deadline = nowMillis() + timeoutMs
        while (true) {
            val st = CFWriteStreamGetStatus(ws)
            if (st == kCFStreamStatusOpen) return
            if (st == kCFStreamStatusError || st == kCFStreamStatusClosed) throw failure(opening = true)
            if (nowMillis() > deadline) throw MailTransportException(MailTransportException.Kind.TIMEOUT, "")
            usleep(20_000u)
        }
    }

    private fun failure(opening: Boolean): MailTransportException {
        var domain = 0L
        var code = 0L
        val e = CFReadStreamGetError(rs).useContents { domain = this.domain.toLong(); code = this.error.toLong(); }
        val e2 = if (code == 0L) CFWriteStreamGetError(ws).useContents { domain = this.domain.toLong(); code = this.error.toLong(); } else e
        val text = "kode $code"
        return when {
            code in -9899L..-9800L -> MailTransportException(MailTransportException.Kind.TLS, text)
            opening && domain == 1L && code == 60L -> MailTransportException(MailTransportException.Kind.TIMEOUT, text)
            opening && domain == 1L -> MailTransportException(MailTransportException.Kind.CONNECT, text)
            opening -> MailTransportException(MailTransportException.Kind.HOST, text)
            domain == 1L && code == 60L -> MailTransportException(MailTransportException.Kind.TIMEOUT, text)
            else -> MailTransportException(MailTransportException.Kind.IO, text)
        }.also { e2.hashCode() }
    }

    private fun fill() {
        val deadline = nowMillis() + timeoutMs
        while (true) {
            val ready = firstReadBlocking || CFReadStreamHasBytesAvailable(rs)
            if (ready) {
                firstReadBlocking = false
                val n = inBuf.usePinned { CFReadStreamRead(rs, it.addressOf(0).reinterpret<UByteVar>(), inBuf.size.convert()) }
                if (n > 0L) {
                    inPos = 0
                    inLen = n.toInt()
                    return
                }
                if (n < 0L) throw failure(opening = false)
                throw MailTransportException(MailTransportException.Kind.IO, "serveren lukkede forbindelsen")
            }
            val st = CFReadStreamGetStatus(rs)
            if (st == kCFStreamStatusError) throw failure(opening = false)
            if (st == kCFStreamStatusAtEnd || st == kCFStreamStatusClosed || st == kCFStreamStatusNotOpen) {
                throw MailTransportException(MailTransportException.Kind.IO, "serveren lukkede forbindelsen")
            }
            if (nowMillis() > deadline) throw MailTransportException(MailTransportException.Kind.TIMEOUT, "")
            usleep(20_000u)
        }
    }

    override fun read(): Int {
        if (inPos >= inLen) fill()
        return inBuf[inPos++].toInt() and 0xFF
    }

    override fun write(data: ByteArray, off: Int, len: Int) {
        var o = off
        var left = len
        while (left > 0) {
            if (outLen == outBuf.size) flush()
            val n = minOf(left, outBuf.size - outLen)
            data.copyInto(outBuf, outLen, o, o + n)
            outLen += n
            o += n
            left -= n
        }
    }

    override fun flush() {
        var sent = 0
        while (sent < outLen) {
            val n = outBuf.usePinned { CFWriteStreamWrite(ws, it.addressOf(sent).reinterpret<UByteVar>(), (outLen - sent).convert()) }
            if (n <= 0L) {
                outLen = 0
                throw failure(opening = false)
            }
            sent += n.toInt()
        }
        outLen = 0
    }

    override fun startTls(host: String) {
        flush()
        enableTls()
        // Svaret efter opgraderingen læses med et blokerende kald, der kører selve håndtrykket.
        inPos = 0
        inLen = 0
    }

    override fun close() {
        rs?.let { CFReadStreamClose(it); CFRelease(it) }
        ws?.let { CFWriteStreamClose(it); CFRelease(it) }
        rs = null
        ws = null
    }
}

actual fun openMailTransport(host: String, port: Int, ssl: Boolean, timeoutMs: Int): MailTransport =
    IosMailTransport(host, port, ssl, timeoutMs)

/** Adgangskoden ligger i iPhonens Nøglering, kun på denne enhed. */
actual object MailSecret {
    private const val SERVICE = "dk.husmappen.mail"
    private const val ACCOUNT = "smtp"

    private fun query(extra: (platform.CoreFoundation.CFMutableDictionaryRef) -> Unit = {}): platform.CoreFoundation.CFMutableDictionaryRef {
        val q = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)!!
        CFDictionaryAddValue(q, kSecClass, kSecClassGenericPassword)
        CFDictionaryAddValue(q, kSecAttrService, CFBridgingRetain(SERVICE))
        CFDictionaryAddValue(q, kSecAttrAccount, CFBridgingRetain(ACCOUNT))
        extra(q)
        return q
    }

    actual fun has(): Boolean = load() != null

    actual fun save(secret: String) {
        clear()
        if (secret.isEmpty()) return
        val data = NSString.create(string = secret).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val q = query {
            CFDictionaryAddValue(it, kSecValueData, CFBridgingRetain(data))
            CFDictionaryAddValue(it, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlock)
        }
        SecItemAdd(q, null)
        CFRelease(q)
    }

    actual fun load(): String? {
        val q = query {
            CFDictionaryAddValue(it, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(it, kSecMatchLimit, kSecMatchLimitOne)
        }
        return memScoped {
            val result = alloc<platform.CoreFoundation.CFTypeRefVar>()
            val status = SecItemCopyMatching(q, result.ptr)
            CFRelease(q)
            if (status != errSecSuccess) return@memScoped null
            val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
            NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
        }
    }

    actual fun clear() {
        val q = query()
        SecItemDelete(q)
        CFRelease(q)
    }
}

private var sending = false

/** Sender sikkerhedskopien på mail, hvis tidsplanen siger det er tid. Kaldes ved start og når appen åbnes. */
object IosAutoBackup {
    fun check(store: Store) {
        if (sending || !AutoBackupCore.isDue(store)) return
        sending = true
        CoroutineScope(IoDispatcher).launch {
            try {
                AutoBackupCore.sendNow(store)
            } finally {
                sending = false
            }
        }
    }
}

actual fun rescheduleAutoBackup(store: Store) = IosAutoBackup.check(store)
