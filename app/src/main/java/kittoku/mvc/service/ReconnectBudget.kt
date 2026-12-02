package kittoku.mvc.service

import kittoku.mvc.nativecore.ManagedSessionLostException
import kittoku.mvc.nativecore.NativeSessionFailure
import kittoku.mvc.nativecore.NativeStartupFailure
import kittoku.mvc.preference.ReconnectLimit
import java.io.EOFException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

internal fun NativeSessionFailure.isTransportFailure(): Boolean =
    !peerClosed && code in NATIVE_TRANSPORT_FAILURES

private val NATIVE_TRANSPORT_FAILURES = setOf(1, 3, 13) // Connection failure, disconnect, and timeout.

internal fun canReconnectAfter(causes: List<Throwable>, networkChanged: Boolean, recoveryContext: Boolean): Boolean {
    if (causes.isEmpty() || causes.any { it is CertificateException || it is SSLException }) return false
    val nativeFailure = causes.filterIsInstance<NativeSessionFailure>().firstOrNull()
    if (nativeFailure != null) return nativeFailure.isTransportFailure() && (networkChanged || recoveryContext)
    val startupFailure = causes.filterIsInstance<NativeStartupFailure>().firstOrNull()
    if (startupFailure != null) return startupFailure.stage.canRetry
    return networkChanged || causes.any { it is ManagedSessionLostException } ||
        recoveryContext && causes.any {
            it is SocketException || it is SocketTimeoutException || it is UnknownHostException || it is EOFException
        }
}

internal data class ReconnectPlan(val reason: String, val sessionEndedAt: Long, val networkChanged: Boolean) {
    fun remainingDelayMillis(now: Long, intervalSeconds: Int): Long =
        (sessionEndedAt + intervalSeconds * 1_000L - now).coerceAtLeast(0)
}

/** Counts attempts for one user connection request, across both underlay changes and session loss. */
internal class ReconnectBudget {
    var attempts: Long = 0
        private set
    private var readySince: Long? = null
    private var wasReady = false

    val hasRecoveryContext: Boolean get() = wasReady || attempts > 0

    fun reset() {
        attempts = 0
        readySince = null
        wasReady = false
    }

    fun observeInterface(ready: Boolean, now: Long) {
        if (ready) {
            wasReady = true
            if (readySince == null) readySince = now
        } else sessionEnded(now)
    }

    fun sessionEnded(now: Long) {
        val since = readySince
        if (since != null && now - since >= STABLE_CONNECTION_MILLIS) attempts = 0
        readySince = null
    }

    fun nextAttempt(limit: Int): Long? =
        (attempts + 1).takeIf { limit == ReconnectLimit.UNLIMITED || it <= limit }

    fun takeAttempt(limit: Int): Long? = nextAttempt(limit)?.also { attempts = it }

    private companion object {
        const val STABLE_CONNECTION_MILLIS = 10_000L
    }
}
