package kittoku.mvc.preference

import android.content.SharedPreferences

internal object ReconnectInterval {
    const val KEY = "AUTO_RECONNECT_INTERVAL_SECONDS"
    const val MIN_SECONDS = 1
    const val MAX_SECONDS = 60
    const val DEFAULT_SECONDS = 2

    fun read(prefs: SharedPreferences): Int =
        prefs.getInt(KEY, DEFAULT_SECONDS).coerceIn(MIN_SECONDS, MAX_SECONDS)
}
