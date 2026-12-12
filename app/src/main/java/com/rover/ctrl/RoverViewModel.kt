package com.rover.ctrl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.rover.ctrl.bluetooth.BluetoothRoverClient
import com.rover.ctrl.controller.RoverController

class RoverViewModel : ViewModel() {
    val client = BluetoothRoverClient(viewModelScope)
    val controller = RoverController(client, viewModelScope)
    override fun onCleared() { client.closeResources() }
}
