package kittoku.mvc.preference

import android.content.SharedPreferences

internal object ReconnectLimit {
    const val KEY = "AUTO_RECONNECT_LIMIT"
    const val DEFAULT = 3
    const val MAX = Int.MAX_VALUE
    const val UNLIMITED = -1

    fun read(prefs: SharedPreferences): Int {
        val value = prefs.getInt(KEY, DEFAULT)
        return if (value == UNLIMITED) value else value.coerceAtLeast(0)
    }
}
