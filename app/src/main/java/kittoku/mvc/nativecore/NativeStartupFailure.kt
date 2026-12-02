package kittoku.mvc.nativecore

import android.content.Context
import androidx.annotation.StringRes
import kittoku.mvc.R

internal enum class NativeStartupStage(
    val marker: String,
    @get:StringRes val reason: Int,
    val canRetry: Boolean = false,
) {
    DAEMON_BUSY("daemon_busy", R.string.native_startup_daemon_busy, canRetry = true),
    RUNTIME_DIRECTORY("runtime_directory", R.string.native_startup_runtime_directory),
    MANAGEMENT_SECRET("management_secret", R.string.native_startup_management_secret),
    REMOTE_PASSWORD_HASH("remote_password_hash", R.string.native_startup_remote_password_hash),
    UNDERLAY_UNAVAILABLE("underlay_unavailable", R.string.native_startup_underlay_unavailable, canRetry = true),
    UNDERLAY_BINDING("underlay_binding", R.string.native_startup_underlay_binding),
    OWNER_MONITOR("owner_monitor", R.string.native_startup_owner_monitor),
    ROOTLESS_CONFIGURATION("rootless_configuration", R.string.native_startup_rootless_configuration),
    FRAME_CHANNEL("frame_channel", R.string.native_startup_frame_channel),
    UNKNOWN("", R.string.native_startup_unknown),
}

internal class NativeStartupFailure(val stage: NativeStartupStage, message: String) : IllegalStateException(message)

internal const val NATIVE_STARTUP_EXIT_CODE = 78
private const val STARTUP_FAILURE_PREFIX = "SoftEther android_start_failed stage="

internal fun nativeStartupStage(line: String): NativeStartupStage? {
    if (!line.startsWith(STARTUP_FAILURE_PREFIX)) return null
    val marker = line.substring(STARTUP_FAILURE_PREFIX.length)
    return NativeStartupStage.entries.firstOrNull { it != NativeStartupStage.UNKNOWN && it.marker == marker }
}

internal fun NativeStartupStage.tapFailure(context: Context): NativeStartupFailure =
    NativeStartupFailure(this, context.getString(R.string.native_startup_failed, "TAP",
        context.getString(reason), NATIVE_STARTUP_EXIT_CODE))
