package kittoku.mvc.nativecore

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NativeStartupFailureTest {
    @Test fun typedStartupMarkersAreRecognizedIndependentlyOfLogging() {
        for (stage in NativeStartupStage.entries - NativeStartupStage.UNKNOWN) {
            assertEquals(stage, nativeStartupStage("SoftEther android_start_failed stage=${stage.marker}"))
        }
    }

    @Test fun genericExitAndUnrecognizedOutputDoNotImplyARetryableFailure() {
        assertNull(nativeStartupStage("TAP client exited with code 78"))
        assertNull(nativeStartupStage("SoftEther managed_session_failed code=78"))
        assertNull(nativeStartupStage("SoftEther android_start_failed stage="))
        assertNull(nativeStartupStage("SoftEther android_start_failed stage=not_known"))
        assertNull(nativeStartupStage("SoftEther android_start_failed stage=daemon_busy_extra"))
    }
}
