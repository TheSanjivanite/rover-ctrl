package com.rover.ctrl.controller

import com.rover.ctrl.bluetooth.BluetoothRoverClient
import com.rover.ctrl.bluetooth.ConnState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

data class ControlState(
    val conn: ConnState = ConnState.DISCONNECTED,
    val held: Set<Direction> = emptySet(),
    val testRunning: Boolean = false,
    val stopped: Boolean = false
) { val ready get() = conn == ConnState.CONNECTED }

/** Owns the logical button state. Call from the main thread only. */
class RoverController(private val client: BluetoothRoverClient, scope: CoroutineScope) {
    private val _state = MutableStateFlow(ControlState())
    val state: StateFlow<ControlState> = _state.asStateFlow()

    init {
        // Any link change wipes local state (held buttons, test flag). Reconnect starts clean;
        // the client queues 'S' first on every successful connect.
        scope.launch { client.state.collect { _state.value = ControlState(conn = it) } }
    }

    /** @return true only if this call newly pressed the direction. */
    fun press(d: Direction): Boolean {
        val s = _state.value
        if (!s.ready || s.testRunning || d in s.held) return false
        if (!client.send(d.press)) return false
        _state.value = s.copy(held = s.held + d, stopped = false)
        return true
    }

    fun release(d: Direction) {
        val s = _state.value
        if (d !in s.held) return
        _state.value = s.copy(held = s.held - d)
        client.send(d.release)
    }

    fun stop() {
        val s = _state.value
        _state.value = s.copy(held = emptySet(), testRunning = false, stopped = s.ready)
        if (s.ready) client.send(Protocol.STOP)
    }

    fun toggleTest() {
        val s = _state.value
        if (!s.ready) return
        if (s.testRunning) {
            client.send(Protocol.TEST)       // firmware toggles the test off
            _state.value = s.copy(testRunning = false)
        } else {
            s.held.forEach { client.send(it.release) }
            client.send(Protocol.TEST)
            _state.value = s.copy(held = emptySet(), testRunning = true, stopped = false)
        }
    }
}
