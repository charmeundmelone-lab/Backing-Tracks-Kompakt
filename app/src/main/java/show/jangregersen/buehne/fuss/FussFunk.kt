package show.jangregersen.buehne.fuss

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

/**
 * Fußschalter M-Vave Chocolate Plus über Bluetooth-MIDI (30.12., Jans Auftrag). Kein Koppeln, keine
 * Einstellung: Beim ersten Mal sucht TrikTrak ihn, merkt sich seine Adresse (`files/fussschalter.txt`)
 * und verbindet sich ab dann von selbst, sobald er an ist. Fällt er aus und kommt wieder, auch.
 *
 * Verbunden wird nur, solange TrikTrak zu sehen ist oder eine Show läuft (Akku auf beiden Seiten).
 * Alles hier läuft auf dem Haupt-Faden.
 */
@SuppressLint("MissingPermission") // darf() prüft vor jedem Einstieg
class FussFunk(private val app: Context, ordner: File, private val paket: (ByteArray) -> Unit) {
    enum class Stand { AUS, SUCHT, VERBUNDEN }

    private val _stand = MutableStateFlow(Stand.AUS)
    val stand: StateFlow<Stand> = _stand.asStateFlow()

    private val merkDatei = File(ordner, "fussschalter.txt")
    private val h = Handler(Looper.getMainLooper())
    private var gewollt = false
    private var gatt: BluetoothGatt? = null
    private var suche: ScanCallback? = null
    private var empfaengerDa = false

    /** Schon einmal ein Fußschalter verbunden gewesen? Sonst meldet TrikTrak nie, dass einer fehlt. */
    val bekannt: Boolean get() = merkDatei.exists()

    private val adapter: BluetoothAdapter?
        get() = (app.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun darf(): Boolean = Build.VERSION.SDK_INT >= 31 && RECHTE.all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    fun wollen(an: Boolean) {
        if (an == gewollt && (an == (_stand.value != Stand.AUS))) return
        gewollt = an
        if (an) starten() else beenden()
    }

    private fun starten() {
        if (!gewollt || !darf()) return
        if (!empfaengerDa) {
            app.registerReceiver(schalter, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
            empfaengerDa = true
        }
        if (adapter?.isEnabled != true || gatt != null) return
        _stand.value = Stand.SUCHT
        val adresse = runCatching { merkDatei.readText().trim() }.getOrNull()?.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }
        if (adresse != null) verbinden(adapter!!.getRemoteDevice(adresse), warten = true)
        suchen()
    }

    private fun beenden() {
        h.removeCallbacksAndMessages(null)
        sucheAus()
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        if (empfaengerDa) { runCatching { app.unregisterReceiver(schalter) }; empfaengerDa = false }
        _stand.value = Stand.AUS
    }

    /** Bluetooth am Mudita aus- und wieder eingeschaltet (z. B. Flugzeugmodus): von vorn beginnen. */
    private val schalter = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    h.removeCallbacksAndMessages(null)
                    suche = null
                    gatt?.let { runCatching { it.close() } }
                    gatt = null
                    _stand.value = Stand.AUS
                }
                BluetoothAdapter.STATE_ON -> h.postDelayed({ starten() }, 500)
            }
        }
    }

    // ── Suchen ───────────────────────────────────────────────────────────────

    /**
     * Ist der Fußschalter schon bekannt, hilft die Suche nur beim schnellen Verbinden und endet nach
     * [SUCHE_MS]; danach wartet Android stromsparend auf ihn. Sonst alle [PAUSE_MS] noch einmal.
     */
    private fun suchen() {
        if (!gewollt || suche != null || _stand.value == Stand.VERBUNDEN) return
        val s = adapter?.takeIf { it.isEnabled }?.bluetoothLeScanner ?: return
        val cb = object : ScanCallback() {
            override fun onScanResult(art: Int, r: ScanResult) { h.post { gefunden(r) } }
            override fun onScanFailed(fehler: Int) { Log.w(TAG, "Suche: Fehler $fehler"); h.post { if (suche === this) suche = null } }
        }
        suche = cb
        runCatching { s.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb) }
            .onFailure { Log.w(TAG, "Suche: ${it.message}"); suche = null; return }
        h.postDelayed({
            sucheAus()
            if (!bekannt) h.postDelayed({ suchen() }, PAUSE_MS)
        }, SUCHE_MS)
    }

    private fun sucheAus() {
        val cb = suche ?: return
        suche = null
        runCatching { adapter?.bluetoothLeScanner?.stopScan(cb) }
    }

    private fun gefunden(r: ScanResult) {
        if (suche == null || _stand.value == Stand.VERBUNDEN) return
        val rec = r.scanRecord ?: return
        if (!istFussschalter(rec.deviceName, rec.serviceUuids?.contains(ParcelUuid(DIENST)) == true)) return
        Log.i(TAG, "Gefunden: ${rec.deviceName} ${r.rssi} dBm")
        sucheAus()
        gatt?.let { runCatching { it.close() } }
        gatt = null
        verbinden(r.device, warten = false)
    }

    // ── Verbinden ────────────────────────────────────────────────────────────

    /** [warten] = Android verbindet, sobald das Gerät auftaucht, auch erst in einer Stunde. */
    private fun verbinden(d: BluetoothDevice, warten: Boolean) {
        gatt = d.connectGatt(app, warten, melder, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, h)
    }

    private val melder = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, neu: Int) {
            if (g !== gatt) return
            if (neu == BluetoothProfile.STATE_CONNECTED) { g.discoverServices(); return }
            if (neu != BluetoothProfile.STATE_DISCONNECTED) return
            Log.i(TAG, "Getrennt, status=$status")
            runCatching { g.close() }
            gatt = null
            if (!gewollt) return
            _stand.value = Stand.SUCHT
            // Kurz Luft lassen, dann wieder warten, bis er auftaucht.
            h.postDelayed({ if (gatt == null) starten() }, NEUVERSUCH_MS)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            val w = g.getService(DIENST)?.getCharacteristic(WERT)
            val k = w?.getDescriptor(MELDEN)
            if (w == null || k == null) { Log.w(TAG, "Kein MIDI-Dienst, status=$status"); g.disconnect(); return }
            g.setCharacteristicNotification(w, true)
            @Suppress("DEPRECATION")
            k.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(k)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, k: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) { Log.w(TAG, "Melden nicht möglich, status=$status"); g.disconnect(); return }
            sucheAus()
            runCatching { merkDatei.writeText(g.device.address) }
            // Kurze Abstände im Funk: Der Knopf wirkt sofort statt nach bis zu 50 ms.
            g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
            Log.i(TAG, "Verbunden")
            _stand.value = Stand.VERBUNDEN
        }

        @Deprecated("Android 12 ruft diese Fassung auf")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, w: BluetoothGattCharacteristic) {
            if (g === gatt && w.uuid == WERT) w.value?.let { paket(it) }
        }
    }

    companion object {
        private const val TAG = "Fussschalter"
        private const val SUCHE_MS = 20_000L
        private const val PAUSE_MS = 25_000L
        private const val NEUVERSUCH_MS = 1_000L
        val DIENST: UUID = UUID.fromString("03b80e5a-ede8-4b33-a751-6ce34ec4c700")
        val WERT: UUID = UUID.fromString("7772e5db-3868-4112-a1a9-f2669d106bf3")
        private val MELDEN: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        val RECHTE: Array<String> = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT) else emptyArray()

        /** Der Chocolate Plus meldet sich als „FootCtrlPlus“, der kleine als „FootCtrl“. Andere MIDI-Geräte (Keyboards) nicht nehmen. */
        fun istFussschalter(name: String?, midi: Boolean): Boolean {
            val n = name?.trim()?.lowercase() ?: return false
            return n.startsWith("footctrl") || (midi && n.contains("chocolate"))
        }
    }
}
