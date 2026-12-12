package com.rover.ctrl

import android.content.Context

class Prefs(ctx: Context) {
    private val p = ctx.getSharedPreferences("rover", Context.MODE_PRIVATE)
    var haptics: Boolean
        get() = p.getBoolean("haptics", true)
        set(v) { p.edit().putBoolean("haptics", v).apply() }
    var deviceMac: String?
        get() = p.getString("mac", null)
        set(v) { p.edit().putString("mac", v).apply() }
    var deviceName: String?
        get() = p.getString("name", null)
        set(v) { p.edit().putString("name", v).apply() }
}
