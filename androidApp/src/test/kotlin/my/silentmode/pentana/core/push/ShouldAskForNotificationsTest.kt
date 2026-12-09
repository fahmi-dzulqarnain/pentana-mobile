package my.silentmode.pentana.core.push

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ShouldAskForNotificationsTest {
    @Test
    fun asksOnApi33WhenEnabledNotGrantedAndNotAskedYet() {
        assertTrue(shouldAskForNotifications(pushEnabled = true, sdkInt = 33, alreadyGranted = false, alreadyAsked = false))
        assertTrue(shouldAskForNotifications(pushEnabled = true, sdkInt = 35, alreadyGranted = false, alreadyAsked = false))
    }

    @Test
    fun neverAsksBelowApi33() {
        assertFalse(shouldAskForNotifications(pushEnabled = true, sdkInt = 32, alreadyGranted = false, alreadyAsked = false))
    }

    @Test
    fun neverAsksWhenAlreadyGranted() {
        assertFalse(shouldAskForNotifications(pushEnabled = true, sdkInt = 34, alreadyGranted = true, alreadyAsked = false))
    }

    @Test
    fun neverAsksWhenPushIsOff() {
        assertFalse(shouldAskForNotifications(pushEnabled = false, sdkInt = 34, alreadyGranted = false, alreadyAsked = false))
    }

    @Test
    fun neverAsksTwice() {
        assertFalse(shouldAskForNotifications(pushEnabled = true, sdkInt = 34, alreadyGranted = false, alreadyAsked = true))
    }
}
