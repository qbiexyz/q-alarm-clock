package xyz.qbie.qalarm

import android.media.AudioDeviceInfo.*
import org.junit.Assert.*
import org.junit.Test

class ProbeTest {
    @Test fun countdownRoundsUpAndKeepsThePendingStateUntilClaim() {
        assertEquals(-1, secondsLeft(0, 1))
        assertEquals(60, secondsLeft(100_000, 40_000))
        assertEquals(1, secondsLeft(100_000, 99_999))
        assertEquals(0, secondsLeft(100_000, 100_001))
    }

    @Test fun rejectStaleOrTimeShiftedAlarms() {
        assertFalse(withinWindow(0, 0))
        assertTrue(withinWindow(100_000, 40_000))
        assertTrue(withinWindow(100_000, 100_050))
        assertFalse(withinWindow(100_000, 39_999))
        assertFalse(withinWindow(100_000, 130_001))
    }

    @Test fun headphonesAndEarpieceAreNotExternalPlayback() {
        assertFalse(speaker(TYPE_BUILTIN_EARPIECE))
        assertFalse(speaker(TYPE_BLE_HEADSET))
        assertFalse(speaker(TYPE_BLUETOOTH_A2DP))
        assertTrue(speaker(TYPE_BUILTIN_SPEAKER))
        assertTrue(speaker(TYPE_BUILTIN_SPEAKER_SAFE))
    }

    @Test fun retryIsBoundedEvenWhenOutputIsUnknown() {
        val check = RouteCheck()
        val headset = listOf(TYPE_BLUETOOTH_A2DP)
        assertEquals(ActionStep.OBSERVE, check.observe(0, emptyList()))
        assertEquals(ActionStep.OBSERVE, check.observe(999, headset))
        assertEquals(ActionStep.RETRY, check.observe(1000, headset))
        assertEquals(ActionStep.DEFAULT, check.observe(2000, headset))
        assertEquals(ActionStep.WARN, check.observe(3000, emptyList()))
        assertEquals(ActionStep.WARN, check.observe(9000, headset))
    }

    @Test fun dualRouteStopsRetriesAndDisconnectionRestartsGracePeriod() {
        val check = RouteCheck()
        val both = listOf(TYPE_BLE_HEADSET, TYPE_BUILTIN_SPEAKER_SAFE)
        check.observe(0, emptyList())
        assertEquals(ActionStep.OBSERVE, check.observe(1200, both))
        assertEquals(ActionStep.OBSERVE, check.observe(1600, emptyList()))
        assertEquals(ActionStep.RETRY, check.observe(2600, emptyList()))
        assertEquals(ActionStep.OBSERVE, check.observe(4700, both))
    }

    @Test fun routeReadoutDoesNotInventSpeaker() {
        assertEquals("未取得輸出", routes(emptyList()))
        assertEquals("藍牙音訊", routes(listOf(TYPE_BLUETOOTH_SCO, TYPE_BLUETOOTH_A2DP)))
        assertEquals("手機喇叭、USB 音訊", routes(listOf(TYPE_BUILTIN_SPEAKER, TYPE_USB_HEADSET)))
    }

    @Test fun testSignalHasPausesAndHeadroom() {
        val pcm = pulse()
        assertEquals(2 * SAMPLE_RATE, pcm.size)
        assertTrue(pcm.max() > 20_000)
        assertTrue(pcm.min() >= -24_000 && pcm.max() <= 24_000)
        assertTrue(pcm.drop(SAMPLE_RATE).all { it.toInt() == 0 })
    }
}
