package com.rover.ctrl.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import com.rover.ctrl.controller.Protocol
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import java.io.IOException
import java.util.UUID

enum class ConnState { DISCONNECTED, CONNECTING, CONNECTED, FAILED, LOST }

/**
 * Bluetooth Classic SPP client. All I/O runs off the main thread.
 * Writes go through a single-consumer queue, so bytes can never interleave.
 */
class BluetoothRoverClient(private val scope: CoroutineScope) {
    companion object { val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB") }

    private val _state = MutableStateFlow(ConnState.DISCONNECTED)
    val state: StateFlow<ConnState> = _state.asStateFlow()

    private val lock = Any()
    private var socket: BluetoothSocket? = null
    private var queue: Channel<Char>? = null
    private var writerJob: Job? = null
    @Volatile private var intentional = false

    /** True only means "queued". A failed link is reported via [state] becoming LOST. */
    fun send(c: Char): Boolean {
        if (_state.value != ConnState.CONNECTED) return false
        return queue?.trySend(c)?.isSuccess == true
    }

    @SuppressLint("MissingPermission")
    fun connect(device: BluetoothDevice, adapter: BluetoothAdapter?) {
        synchronized(lock) {
            if (_state.value == ConnState.CONNECTING || _state.value == ConnState.CONNECTED) return
            _state.value = ConnState.CONNECTING
        }
        intentional = false
        scope.launch(Dispatchers.IO) {
            try {
                adapter?.cancelDiscovery()
                val s = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket = s
                s.connect()
                val out = s.outputStream
                val inp = s.inputStream
                val q = Channel<Char>(Channel.UNLIMITED)
                q.trySend(Protocol.STOP)          // clears stale Arduino state BEFORE any driving command
                queue = q
                _state.value = ConnState.CONNECTED
                writerJob = launch {
                    try { for (c in q) { out.write(c.code); out.flush() } }
                    catch (e: IOException) { onLost() }
                }
                launch {   // read loop only exists to notice remote drop-outs
                    try { val buf = ByteArray(64); while (inp.read(buf) >= 0) { /* ignore data */ } }
                    catch (e: IOException) { }
                    onLost()
                }
            } catch (e: Exception) {   // IOException or SecurityException
                closeResources()
                _state.value = if (intentional) ConnState.DISCONNECTED else ConnState.FAILED
            }
        }
    }

    /** User-initiated disconnect: tries to flush an S first while the link is still up. */
    fun disconnect() {
        scope.launch(Dispatchers.IO) {
            intentional = true
            val q = queue
            if (_state.value == ConnState.CONNECTED && q != null) {
                q.trySend(Protocol.STOP); q.close()
                withTimeoutOrNull(600) { writerJob?.join() }
            }
            closeResources()
            _state.value = ConnState.DISCONNECTED
        }
    }

    private fun onLost() {
        if (intentional) return
        synchronized(lock) {
            if (_state.value != ConnState.CONNECTED) return
            _state.value = ConnState.LOST
        }
        closeResources()
    }

    fun closeResources() {
        queue?.close(); queue = null
        try { socket?.close() } catch (_: IOException) { }
        socket = null
    }
}
