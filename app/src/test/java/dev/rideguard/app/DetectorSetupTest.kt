package dev.rideguard.app

import org.junit.Assert.assertEquals
import org.junit.Test

class DetectorSetupTest {
    @Test
    fun olderAndroidGoesDirectlyToAccessibility() {
        for (sdk in 26..32) {
            assertEquals(SetupStep.ACCESSIBILITY, setupStep(DetectorConnection.DISABLED, sdk, false))
        }
    }

    @Test
    fun restrictedSettingsAreReviewedFirstButNeverRequiredToExist() {
        for (sdk in 33..36) {
            assertEquals(SetupStep.RESTRICTIONS, setupStep(DetectorConnection.DISABLED, sdk, false))
            assertEquals(SetupStep.ACCESSIBILITY, setupStep(DetectorConnection.DISABLED, sdk, true))
        }
    }

    @Test
    fun onlyDetectorResponseCompletesSetup() {
        for (reviewed in listOf(true, false)) {
            assertEquals(SetupStep.CHECK, setupStep(DetectorConnection.CHECKING, 33, reviewed))
            assertEquals(SetupStep.RETRY, setupStep(DetectorConnection.UNRESPONSIVE, 33, reviewed))
            assertEquals(SetupStep.READY, setupStep(DetectorConnection.CONNECTED, 33, reviewed))
        }
    }
}
