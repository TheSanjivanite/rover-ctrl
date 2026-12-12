package com.rover.ctrl.controller

/** Uppercase = pressed, lowercase = released. Each is sent as ONE ASCII byte, no newline. */
enum class Direction(val press: Char, val release: Char, val label: String) {
    FORWARD('F', 'f', "FWD"),
    BACKWARD('B', 'b', "REV"),
    LEFT('L', 'l', "LEFT"),
    RIGHT('R', 'r', "RIGHT")
}

object Protocol {
    const val STOP = 'S'
    const val TEST = 'T'
}
