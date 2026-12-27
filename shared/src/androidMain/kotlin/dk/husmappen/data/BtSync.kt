package dk.husmappen.data

import dk.husmappen.core.tr

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import dk.husmappen.core.AppData
import dk.husmappen.core.Attachment
import dk.husmappen.core.MergeStats
import dk.husmappen.core.SyncHost
import dk.husmappen.core.SyncMode
import dk.husmappen.core.SyncRejected
import dk.husmappen.core.SyncReport
import dk.husmappen.core.SyncSession
import java.io.IOException
import okio.source
import java.io.InputStream
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.FutureTask

/** En enhed fundet via Bluetooth. */
data class NearbyDevice(val name: String, val address: String, val isPhone: Boolean, val paired: Boolean)

/** Udfald af en synkronisering. */
sealed interface SyncOutcome {
    data class Done(val report: SyncReport) : SyncOutcome
    data class Rejected(val message: String) : SyncOutcome
    data class Failed(val message: String) : SyncOutcome
}

/**
 * Bluetooth-delen af synkroniseringen: finde telefoner i nærheden, vente på forespørgsler
 * og køre samtalen fra [SyncSession] over en klassisk Bluetooth-forbindelse (RFCOMM).
 */
class BtSync(context: Context, private val store: Store) {

    private val ctx: Context = context.applicationContext
    private val adapter: BluetoothAdapter? = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    val available: Boolean get() = adapter != null
    val enabled: Boolean get() = adapter?.isEnabled == true

    companion object {
        val SERVICE_UUID: UUID = UUID.fromString("5f0b7a3e-6c1d-4c64-9a2e-4b1d4e0f7a11")
        private const val SERVICE_NAME = "Husmappen"

        /** Tilladelser appen skal bede om, før den kan søge og forbinde. */
        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= 31) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }

        fun hasPermissions(context: Context): Boolean =
            requiredPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }

    @SuppressLint("MissingPermission")
    private fun deviceName(): String {
        val n = try { adapter?.name } catch (e: SecurityException) { null }
        return n?.takeIf { it.isNotBlank() } ?: Build.MODEL ?: tr("Telefon")
    }

    // ------------------------------------------------------------------ søgning

    /** Handle til en igangværende søgning. */
    inner class Search(private val receiver: BroadcastReceiver) {
        @SuppressLint("MissingPermission")
        fun stop() {
            try { ctx.unregisterReceiver(receiver) } catch (e: Exception) { }
            try { adapter?.cancelDiscovery() } catch (e: SecurityException) { }
        }
    }

    /** Finder telefoner i nærheden. [onFound] kaldes på hovedtråden hver gang en enhed dukker op. */
    @SuppressLint("MissingPermission")
    fun startSearch(onFound: (NearbyDevice) -> Unit, onFinished: () -> Unit): Search? {
        val a = adapter ?: return null
        if (!hasPermissions(ctx)) return null
        fun toNearby(d: BluetoothDevice): NearbyDevice {
            val major = d.bluetoothClass?.majorDeviceClass
            val name = try { d.name } catch (e: SecurityException) { null }
            return NearbyDevice(
                name = name?.takeIf { it.isNotBlank() } ?: d.address,
                address = d.address,
                isPhone = major == BluetoothClass.Device.Major.PHONE || major == BluetoothClass.Device.Major.COMPUTER || major == null,
                paired = d.bondState == BluetoothDevice.BOND_BONDED,
            )
        }
        a.bondedDevices?.forEach { onFound(toNearby(it)) }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) {
                            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                        } else {
                            @Suppress("DEPRECATION") intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                        }
                        if (d != null) onFound(toNearby(d))
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> onFinished()
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(ctx, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        if (a.isDiscovering) a.cancelDiscovery()
        if (!a.startDiscovery()) {
            try { ctx.unregisterReceiver(receiver) } catch (e: Exception) { }
            return null
        }
        return Search(receiver)
    }

    // ------------------------------------------------------------------ værten

    private inner class Host(
        private val progressFn: (String) -> Unit,
        private val confirmFn: ((String, SyncMode) -> Boolean)?,
    ) : SyncHost {
        override val deviceName: String = this@BtSync.deviceName()
        override fun snapshot(): AppData = store.syncSnapshot()
        override fun mergeRemote(remote: AppData): MergeStats = store.mergeRemote(remote)
        override fun missingAttachments(): List<Attachment> = store.missingAttachments()
        override fun attachmentSize(id: String): Long? = store.attachmentFile(id)?.toFile()?.length()
        override fun openAttachment(id: String): InputStream? = store.attachmentFile(id)?.toFile()?.inputStream()
        override fun saveAttachment(id: String, input: InputStream) = store.saveReceivedAttachment(id, input.source())
        override fun confirm(peerName: String, mode: SyncMode): Boolean = confirmFn?.invoke(peerName, mode) ?: true
        override fun progress(text: String) = progressFn(text)
    }

    private fun describe(e: Throwable): String = when (e) {
        is SyncRejected -> e.message ?: tr("Afvist.")
        is IOException -> tr("Forbindelsen blev afbrudt ({0}).", e.message ?: "ukendt")
        else -> e.message ?: e.javaClass.simpleName
    }

    // ------------------------------------------------------------------ starter

    /** Handle til en igangværende forbindelse eller venten. */
    class Job(private val closer: () -> Unit) {
        @Volatile var cancelled = false
            private set
        fun cancel() {
            cancelled = true
            closer()
        }
    }

    /** Forbinder til [address] og kører synkroniseringen. Resultatet leveres på [onResult] fra en baggrundstråd. */
    @SuppressLint("MissingPermission")
    fun connect(address: String, mode: SyncMode, onProgress: (String) -> Unit, onResult: (SyncOutcome) -> Unit): Job {
        var socket: BluetoothSocket? = null
        val job = Job { try { socket?.close() } catch (e: IOException) { } }
        Thread {
            try {
                val a = adapter ?: throw IOException(tr("Bluetooth findes ikke på telefonen"))
                try { a.cancelDiscovery() } catch (e: SecurityException) { }
                val device = a.getRemoteDevice(address)
                onProgress(tr("Forbinder …"))
                val s = device.createInsecureRfcommSocketToServiceRecord(SERVICE_UUID)
                socket = s
                try {
                    s.connect()
                } catch (e: IOException) {
                    throw IOException(tr("Den anden telefon svarer ikke. Tryk «Vent på synkronisering» på den, og prøv igen"))
                }
                val report = SyncSession.runInitiator(Host(onProgress, null), mode, s.inputStream, s.outputStream)
                onResult(SyncOutcome.Done(report))
            } catch (e: SyncRejected) {
                onResult(SyncOutcome.Rejected(e.message ?: tr("Afvist.")))
            } catch (e: Throwable) {
                if (!job.cancelled) onResult(SyncOutcome.Failed(describe(e)))
            } finally {
                try { socket?.close() } catch (e: IOException) { }
            }
        }.also { it.isDaemon = true }.start()
        return job
    }

    // ------------------------------------------------------------------ lytter

    /**
     * Venter på at en anden telefon forbinder. [askUser] kaldes fra en baggrundstråd og skal blokere,
     * til brugeren har svaret ja eller nej.
     */
    @SuppressLint("MissingPermission")
    fun listen(
        onProgress: (String) -> Unit,
        askUser: (peerName: String, mode: SyncMode) -> Boolean,
        onResult: (SyncOutcome) -> Unit,
    ): Job {
        var server: BluetoothServerSocket? = null
        var socket: BluetoothSocket? = null
        val job = Job {
            try { server?.close() } catch (e: IOException) { }
            try { socket?.close() } catch (e: IOException) { }
        }
        Thread {
            try {
                val a = adapter ?: throw IOException(tr("Bluetooth findes ikke på telefonen"))
                server = a.listenUsingInsecureRfcommWithServiceRecord(SERVICE_NAME, SERVICE_UUID)
                onProgress(tr("Venter på en anden telefon …"))
                val s = server!!.accept()
                socket = s
                try { server?.close() } catch (e: IOException) { }
                onProgress(tr("Forbundet"))
                val report = SyncSession.runAcceptor(Host(onProgress, askUser), s.inputStream, s.outputStream)
                onResult(SyncOutcome.Done(report))
            } catch (e: SyncRejected) {
                onResult(SyncOutcome.Rejected(e.message ?: tr("Afvist.")))
            } catch (e: Throwable) {
                if (!job.cancelled) onResult(SyncOutcome.Failed(describe(e)))
            } finally {
                try { server?.close() } catch (e: IOException) { }
                try { socket?.close() } catch (e: IOException) { }
            }
        }.also { it.isDaemon = true }.start()
        return job
    }
}
