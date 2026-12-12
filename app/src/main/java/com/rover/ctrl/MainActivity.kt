package com.rover.ctrl

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.rover.ctrl.bluetooth.ConnState
import com.rover.ctrl.controller.ControlState
import com.rover.ctrl.controller.Direction
import com.rover.ctrl.ui.ControlSurface
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val vm: RoverViewModel by viewModels()
    private lateinit var prefs: Prefs
    private lateinit var surface: ControlSurface
    private lateinit var tvConn: TextView
    private lateinit var tvDevice: TextView
    private lateinit var tvStatus: TextView
    private lateinit var btnConnect: Button
    private lateinit var imgBt: ImageView
    private var pending: (() -> Unit)? = null

    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) pending?.invoke() else toast("Bluetooth permission is required to connect to the rover")
        pending = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        surface = findViewById(R.id.surface)
        tvConn = findViewById(R.id.tvConn); tvDevice = findViewById(R.id.tvDevice)
        tvStatus = findViewById(R.id.tvStatus); btnConnect = findViewById(R.id.btnConnect)
        imgBt = findViewById(R.id.imgBt)
        val c = vm.controller

        surface.listener = object : ControlSurface.Listener {
            override fun onPress(d: Direction) = c.press(d)
            override fun onRelease(d: Direction) = c.release(d)
            override fun onStop() = c.stop()
            override fun onTest() = c.toggleTest()
        }
        findViewById<android.view.View>(R.id.deviceBox).setOnClickListener { showPicker() }
        findViewById<android.view.View>(R.id.btnSettings).setOnClickListener { showSettings() }
        btnConnect.setOnClickListener {
            if (vm.client.state.value == ConnState.CONNECTED) vm.client.disconnect() else connectSaved()
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { c.state.collect { render(it) } }
        }
    }

    override fun onResume() { super.onResume(); surface.haptics = prefs.haptics }

    /** Backgrounded: drop all held state locally and attempt an S while the link is still up. */
    override fun onPause() { vm.controller.stop(); super.onPause() }

    private fun render(s: ControlState) {
        surface.render(s.held, s.ready, s.testRunning)
        val (txt, col) = when (s.conn) {
            ConnState.CONNECTED -> "CONNECTED" to 0xFF2ED89A.toInt()
            ConnState.CONNECTING -> "CONNECTING…" to 0xFF36A8FF.toInt()
            ConnState.FAILED -> "CONNECTION FAILED" to 0xFFFF4141.toInt()
            ConnState.LOST -> "CONNECTION LOST" to 0xFFFF4141.toInt()
            ConnState.DISCONNECTED -> "DISCONNECTED" to 0xFF9AA5B5.toInt()
        }
        tvConn.text = txt; tvConn.setTextColor(col)
        tvDevice.text = prefs.deviceName?.let { "$it · ${prefs.deviceMac}" } ?: "Tap to choose a paired device"
        btnConnect.text = when (s.conn) {
            ConnState.CONNECTED -> "DISCONNECT"
            ConnState.CONNECTING -> "CONNECTING"
            ConnState.FAILED, ConnState.LOST -> "RECONNECT"
            else -> "CONNECT"
        }
        btnConnect.isEnabled = s.conn != ConnState.CONNECTING
        val state = when {
            s.conn == ConnState.LOST -> "CONNECTION LOST — reconnect before driving"
            !s.ready -> "NOT CONNECTED"
            s.testRunning -> "TEST RUNNING"
            s.held.isNotEmpty() -> "MOVING"
            s.stopped -> "STOPPED"
            else -> "READY"
        }
        val cmds = if (s.held.isEmpty()) "—" else s.held.joinToString("+") { it.press.toString() }
        tvStatus.text = "CMD: $cmds   |   BT: ${txt.lowercase().replaceFirstChar { it.uppercase() }}   |   $state"
        tvStatus.setTextColor(if (s.conn == ConnState.LOST) 0xFFFF4141.toInt() else 0xFF9AA5B5.toInt())
    }

    // ---------- Bluetooth permission + device selection ----------
    private fun withBtPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT < 31 ||
            checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) action()
        else { pending = action; permLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    }

    private fun adapter(): BluetoothAdapter? = getSystemService(BluetoothManager::class.java)?.adapter

    @SuppressLint("MissingPermission")
    private fun connectSaved() = withBtPermission {
        val ad = adapter()
        if (ad == null || !ad.isEnabled) { toast("Turn Bluetooth on first"); return@withBtPermission }
        val dev = ad.bondedDevices.firstOrNull { it.address == prefs.deviceMac }
        if (dev == null) showPicker() else vm.client.connect(dev, ad)
    }

    @SuppressLint("MissingPermission")
    private fun showPicker() = withBtPermission {
        val ad = adapter()
        if (ad == null || !ad.isEnabled) { toast("Turn Bluetooth on first"); return@withBtPermission }
        val devices = ad.bondedDevices.toList()
        if (devices.isEmpty()) { toast("No paired devices. Pair the HC-05 in Android Bluetooth settings first."); return@withBtPermission }
        AlertDialog.Builder(this).setTitle("Paired devices")
            .setItems(devices.map { "${it.name ?: "Unknown"}\n${it.address}" }.toTypedArray()) { _, i ->
                prefs.deviceName = devices[i].name; prefs.deviceMac = devices[i].address
                render(vm.controller.state.value)
                vm.client.connect(devices[i], ad)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun showSettings() {
        val v = LayoutInflater.from(this).inflate(R.layout.dialog_settings, null)
        val sw = v.findViewById<Switch>(R.id.swHaptics); sw.isChecked = prefs.haptics
        sw.setOnCheckedChangeListener { _, on -> prefs.haptics = on; surface.haptics = on }
        v.findViewById<Button>(R.id.btnChoose).setOnClickListener { showPicker() }
        v.findViewById<Button>(R.id.btnReconnect).setOnClickListener { connectSaved() }
        val ver = packageManager.getPackageInfo(packageName, 0).versionName
        v.findViewById<TextView>(R.id.tvInfo).text =
            "Layout: landscape. Left: FWD / REV. Right: LEFT / RIGHT. Centre: STOP and T TEST.\n" +
            "Protocol: F/f B/b L/l R/r, S = stop, T = test (9600 baud on the HC-05 side).\n" +
            "Version $ver"
        AlertDialog.Builder(this).setTitle("Settings").setView(v).setPositiveButton("Close", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
