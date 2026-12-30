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
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.UUID

/**
 * Fußschalter M-Vave Chocolate Plus über Bluetooth (30.12., Jans Auftrag). Beim ersten Mal sucht
 * TrikTrak ihn. Er muss einmal gekoppelt werden (am Gerät gesehen: sonst trennt er sich nach 30 s wieder),
 * und zwar in den Bluetooth-Einstellungen: Fragt TrikTrak selbst danach, landet die Frage auf dem Mudita als
 * Mitteilung, die man nicht sieht. Danach verbindet er sich von selbst, sobald er an ist, auch nach einem Ausfall.
 *
 * Die Tritte kommen als Tastendrücke ([tasteVonCode]), Android hält dafür selbst eine Verbindung zu ihm als
 * Tastatur. „Verbunden“ heißt darum: Android führt ihn gerade als Tastatur. Die eigene Verbindung hier misst
 * den Empfang, hält die Abstände im Funk kurz und nimmt weiter MIDI an, falls doch einmal welches kommt.
 *
 * Verbunden wird nur, solange TrikTrak zu sehen ist oder eine Show läuft (Akku auf beiden Seiten).
 * Alles hier läuft auf dem Haupt-Faden.
 */
@SuppressLint("MissingPermission") // darf() prüft vor jedem Einstieg
class FussFunk(private val app: Context, ordner: File, private val paket: (ByteArray) -> Unit) {
    /** [OHNE_TASTER] = Funk steht, aber Android führt ihn nicht als Tastatur: Tritte kämen nicht an. */
    enum class Stand { AUS, SUCHT, KOPPELN, OHNE_TASTER, VERBUNDEN }

    private val _stand = MutableStateFlow(Stand.AUS)
    val stand: StateFlow<Stand> = _stand.asStateFlow()

    /** Empfang in dBm, alle [SIGNAL_MS] neu, null = nicht verbunden. Unter [SCHWACH] reißt die Verbindung leicht ab. */
    private val _signal = MutableStateFlow<Int?>(null)
    val signal: StateFlow<Int?> = _signal.asStateFlow()

    private val merkDatei = File(ordner, "fussschalter.txt")
    private val h = Handler(Looper.getMainLooper())
    private var gewollt = false
    private var gatt: BluetoothGatt? = null
    /** Die eigene Verbindung [gatt] steht. */
    private var funk = false
    /** Bis dahin (elapsedRealtime) verbindet TrikTrak direkt und immer wieder, siehe [eilig]. */
    private var eiligBis = 0L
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
        if (an) { eilig(); starten() } else beenden()
    }

    /** Die Seite „Fußschalter“ ist offen: gleich noch einmal versuchen, falls er gerade erst eingeschaltet wurde. */
    fun nochmal() {
        if (!gewollt || _stand.value != Stand.SUCHT || funk) return
        val warEilig = eiligBis > SystemClock.elapsedRealtime()
        eilig()
        if (gatt == null) { if (!bekannt) suchen(); return }
        if (warEilig) return
        gatt?.let { runCatching { it.close() } }
        gatt = null
        starten()
    }

    /** Die nächste Minute mit voller Kraft verbinden statt stromsparend. */
    private fun eilig() { eiligBis = SystemClock.elapsedRealtime() + EILIG_MS }

    private fun starten() {
        if (!gewollt || !darf()) return
        if (!empfaengerDa) {
            app.registerReceiver(schalter, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED).apply { addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED) })
            eingaben?.registerInputDeviceListener(tastaturen, h)
            empfaengerDa = true
        }
        if (adapter?.isEnabled != true || gatt != null) return
        _stand.value = Stand.SUCHT
        stellen()
        val adresse = runCatching { merkDatei.readText().trim() }.getOrNull()?.takeIf { BluetoothAdapter.checkBluetoothAddress(it) }
        // Gekoppelt sendet er sich nicht mehr aus (Android hält ihn als Tastatur), die Suche fände ihn also nie.
        // Ist die Kopplung gelöscht, wie beim ersten Mal suchen.
        val d = adresse?.let { adapter!!.getRemoteDevice(it) }?.takeIf { it.bondState == BluetoothDevice.BOND_BONDED }
            ?: adapter!!.bondedDevices.firstOrNull { istFussschalter(it.name, false) }
        if (d == null) { merkDatei.delete(); suchen(); return }
        // Gekoppelt: nicht suchen. Android sperrt nach fünf Suchen in 30 s still („scanning too frequently“),
        // nach einem Abriss am 30.12. stand TrikTrak dadurch 16 s ohne Versuch da.
        runCatching { merkDatei.writeText(d.address) }
        verbinden(d, warten = SystemClock.elapsedRealtime() >= eiligBis)
    }

    private fun beenden() {
        h.removeCallbacksAndMessages(null)
        sucheAus()
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null
        funk = false
        if (empfaengerDa) {
            runCatching { app.unregisterReceiver(schalter) }
            eingaben?.unregisterInputDeviceListener(tastaturen)
            empfaengerDa = false
        }
        _stand.value = Stand.AUS
    }

    // ── Als Tastatur ─────────────────────────────────────────────────────────

    private val eingaben: InputManager? get() = app.getSystemService(InputManager::class.java)

    private val tastaturen = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(id: Int) = stellen()
        override fun onInputDeviceRemoved(id: Int) = stellen()
        override fun onInputDeviceChanged(id: Int) = stellen()
    }

    private fun tastaturDa() = InputDevice.getDeviceIds().any { istFussschalter(InputDevice.getDevice(it)?.name, false) }

    private fun stellen() {
        if (!gewollt || adapter?.isEnabled != true) return
        val neu = when {
            tastaturDa() -> Stand.VERBUNDEN
            funk -> Stand.OHNE_TASTER
            _stand.value == Stand.KOPPELN -> Stand.KOPPELN
            else -> Stand.SUCHT
        }
        if (neu == _stand.value) return
        Log.i(TAG, "Stand: $neu")
        _stand.value = neu
    }

    /** Bluetooth am Mudita aus- und wieder eingeschaltet (z. B. Flugzeugmodus): von vorn beginnen. */
    private val schalter = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == BluetoothDevice.ACTION_BOND_STATE_CHANGED) { gekoppelt(i); return }
            when (i.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    h.removeCallbacksAndMessages(null)
                    suche = null
                    gatt?.let { runCatching { it.close() } }
                    gatt = null
                    funk = false
                    _signal.value = null
                    _stand.value = Stand.AUS
                }
                BluetoothAdapter.STATE_ON -> h.postDelayed({ eilig(); starten() }, 500)
            }
        }
    }

    private fun gekoppelt(i: Intent) {
        @Suppress("DEPRECATION") val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE)
        if (d == null || !istFussschalter(d.name, false)) return
        val neu = i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
        Log.i(TAG, "Koppeln: $neu")
        when (neu) {
            BluetoothDevice.BOND_BONDED -> h.postDelayed({ eilig(); starten() }, 500)
            BluetoothDevice.BOND_NONE -> if (gatt?.device?.address == d.address) {
                gatt?.let { runCatching { it.disconnect(); it.close() } }
                gatt = null
                funk = false
                h.postDelayed({ starten() }, NEUVERSUCH_MS)
            }
        }
    }

    private fun fertig(g: BluetoothGatt) {
        Log.i(TAG, "Funk steht")
        sucheAus()
        // Kurze Abstände im Funk: Der Knopf wirkt sofort statt nach bis zu 50 ms.
        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        funk = true
        // Die Tastatur meldet Android oft erst einen Moment später. Bis dahin nicht „Taster fehlen“ zeigen.
        h.postDelayed({ if (g === gatt) stellen() }, TASTATUR_MS)
        signalMessen()
    }

    private fun signalMessen() {
        val g = gatt?.takeIf { funk } ?: return
        g.readRemoteRssi()
        h.postDelayed({ if (g === gatt) signalMessen() }, SIGNAL_MS)
    }

    // ── Suchen ───────────────────────────────────────────────────────────────

    /**
     * Nur solange kein Fußschalter gekoppelt ist: [SUCHE_MS] lang suchen, alle [PAUSE_MS] noch einmal.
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
        val gekoppelt = r.device.bondState == BluetoothDevice.BOND_BONDED
        if (!gekoppelt && _stand.value == Stand.KOPPELN) return
        Log.i(TAG, "Gefunden: ${rec.deviceName} ${r.rssi} dBm, gekoppelt=$gekoppelt")
        if (!gekoppelt) {
            // Nicht verbinden: Sonst verschwindet er aus der Liste, in der Jan ihn gleich antippen soll.
            _stand.value = Stand.KOPPELN
            return
        }
        sucheAus()
        gatt?.let { runCatching { it.close() } }
        gatt = null
        verbinden(r.device, warten = false)
    }

    // ── Verbinden ────────────────────────────────────────────────────────────

    /** [warten] = Android verbindet, sobald das Gerät auftaucht, auch erst in einer Stunde. */
    private fun verbinden(d: BluetoothDevice, warten: Boolean) {
        _signal.value = null
        gatt = d.connectGatt(app, warten, melder, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, h)
    }

    private val melder = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, neu: Int) {
            if (g !== gatt) return
            if (neu == BluetoothProfile.STATE_CONNECTED) { g.discoverServices(); return }
            if (neu != BluetoothProfile.STATE_DISCONNECTED) return
            Log.i(TAG, "Getrennt, status=$status")
            _signal.value = null
            runCatching { g.close() }
            gatt = null
            if (funk) eilig()
            funk = false
            if (!gewollt) return
            stellen()
            // Kurz Luft lassen, dann der nächste Versuch.
            val luft = if (SystemClock.elapsedRealtime() < eiligBis) EILIG_PAUSE_MS else NEUVERSUCH_MS
            h.postDelayed({ if (gatt == null) starten() }, luft)
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            if (g !== gatt || status != BluetoothGatt.GATT_SUCCESS) return
            Log.i(TAG, "Signal $rssi dBm")
            _signal.value = rssi
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) { Log.w(TAG, "Dienste: status=$status"); g.disconnect(); return }
            val w = g.getService(DIENST)?.getCharacteristic(WERT)
            val k = w?.getDescriptor(MELDEN)
            // Ohne MIDI geht es auch, die Tritte kommen als Tasten.
            if (w == null || k == null) { Log.w(TAG, "Kein MIDI-Dienst"); fertig(g); return }
            g.setCharacteristicNotification(w, true)
            @Suppress("DEPRECATION")
            k.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(k)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, k: BluetoothGattDescriptor, status: Int) {
            if (g !== gatt) return
            if (status != BluetoothGatt.GATT_SUCCESS) Log.w(TAG, "MIDI anmelden: status=$status")
            fertig(g)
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
        private const val EILIG_MS = 60_000L
        private const val EILIG_PAUSE_MS = 300L
        private const val TASTATUR_MS = 5_000L
        private const val SIGNAL_MS = 5_000L
        const val SCHWACH = -82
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
