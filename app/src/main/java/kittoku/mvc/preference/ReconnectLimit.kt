package kittoku.mvc.preference

import android.content.SharedPreferences

internal object ReconnectLimit {
    const val KEY = "AUTO_RECONNECT_LIMIT"
    const val DEFAULT = 3
    const val MAX = 10

    fun read(prefs: SharedPreferences): Int = prefs.getInt(KEY, DEFAULT).coerceIn(0, MAX)
}
