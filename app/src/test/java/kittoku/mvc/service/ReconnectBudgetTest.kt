package kittoku.mvc.service

import kittoku.mvc.nativecore.ManagedSessionLostException
import kittoku.mvc.nativecore.NativeSessionFailure
import kittoku.mvc.nativecore.NativeStartupFailure
import kittoku.mvc.nativecore.NativeStartupStage
import kittoku.mvc.preference.ReconnectLimit
import java.io.IOException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectBudgetTest {
    @Test fun eachLaunchedRetryCountsAndZeroDisablesRetries() {
        val budget = ReconnectBudget()
        assertFalse(budget.hasRecoveryContext)
        assertNull(budget.takeAttempt(0))
        assertEquals(1L, budget.nextAttempt(3))
        assertEquals(0L, budget.attempts)
        for (attempt in 1L..3L) assertEquals(attempt, budget.takeAttempt(3))
        assertTrue(budget.hasRecoveryContext)
        assertNull(budget.takeAttempt(3))
        assertNull(budget.nextAttempt(2))
        budget.reset()
        assertEquals(1L, budget.nextAttempt(3))
        assertFalse(budget.hasRecoveryContext)
    }

    @Test fun unlimitedRetriesContinuePastTheOldCapAndRespectLaterChanges() {
        val budget = ReconnectBudget()
        for (attempt in 1L..12L) assertEquals(attempt, budget.takeAttempt(ReconnectLimit.UNLIMITED))
        assertNull(budget.nextAttempt(0))
        assertNull(budget.nextAttempt(12))
        assertEquals(13L, budget.nextAttempt(20))
        assertEquals(13L, budget.nextAttempt(ReconnectLimit.UNLIMITED))
    }

    @Test fun configuredIntervalMeasuresFromTheEndOfThePreviousAttempt() {
        for (networkChanged in listOf(false, true)) {
            val plan = ReconnectPlan("connection lost", 20_000L, networkChanged)
            assertEquals(1_000L, plan.remainingDelayMillis(20_000L, 1))
            assertEquals(30_000L, plan.remainingDelayMillis(50_000L, 60))
            assertEquals(0L, plan.remainingDelayMillis(50_000L, 10))
            assertEquals(0L, plan.remainingDelayMillis(80_000L, 60))
        }
    }

    @Test fun briefReadinessDoesNotResetTheBudget() {
        val budget = ReconnectBudget()
        budget.takeAttempt(3)
        budget.observeInterface(ready = true, now = 5_000L)
        budget.observeInterface(ready = false, now = 14_999L)
        budget.sessionEnded(16_000L)
        assertEquals(2L, budget.nextAttempt(3))
        budget.observeInterface(ready = true, now = 20_000L)
        budget.observeInterface(ready = true, now = 25_000L)
        budget.sessionEnded(30_000L)
        assertEquals(1L, budget.nextAttempt(3))
        assertTrue(budget.hasRecoveryContext)
    }

    @Test fun transientDropAndHandoverCanRetry() {
        assertTrue(canReconnectAfter(listOf(ManagedSessionLostException("account lost")), false, false))
        assertTrue(canReconnectAfter(listOf(IOException("network changed")), true, false))
        assertTrue(canReconnectAfter(listOf(NativeSessionFailure(13)), false, true))
        assertTrue(canReconnectAfter(listOf(SocketTimeoutException()), false, true))
        assertFalse(canReconnectAfter(listOf(NativeSessionFailure(1)), false, false))
        assertFalse(canReconnectAfter(listOf(IOException("local setup failed")), false, true))
    }

    @Test fun onlyTransientStartupFailuresUseTheReconnectBudget() {
        for (stage in NativeStartupStage.entries) {
            val failure = NativeStartupFailure(stage, stage.name)
            val retryable = stage == NativeStartupStage.DAEMON_BUSY || stage == NativeStartupStage.UNDERLAY_UNAVAILABLE
            assertEquals(stage.name, retryable, canReconnectAfter(listOf(failure), false, false))
            assertEquals(stage.name, retryable, canReconnectAfter(listOf(failure), true, true))
        }
    }

    @Test fun explicitTerminationAndTrustFailuresRemainTerminalDuringHandover() {
        assertFalse(canReconnectAfter(emptyList(), true, true))
        assertFalse(canReconnectAfter(listOf(NativeSessionFailure(9)), true, true))
        assertFalse(canReconnectAfter(listOf(NativeSessionFailure(11)), true, true))
        assertFalse(canReconnectAfter(listOf(NativeSessionFailure(3, peerClosed = true)), true, true))
        assertFalse(canReconnectAfter(listOf(SSLHandshakeException("trust failed")), true, true))
    }
}
