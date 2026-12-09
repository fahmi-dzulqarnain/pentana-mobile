package my.silentmode.pentana.core.push

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BatteryTipTest {
    @Test
    fun flagsTheBrandsThatStopBackgroundApps() {
        listOf("Xiaomi", "REDMI", "poco", "OPPO", "vivo", " realme ").forEach { assertTrue(needsBatteryTip(it), it) }
    }

    @Test
    fun leavesOtherBrandsAlone() {
        listOf("samsung", "Google", "", "HUAWEI").forEach { assertFalse(needsBatteryTip(it), it) }
    }

    @Test
    fun showsOnceWhenPushIsWorking() = assertTrue(shouldShowBatteryTip("Xiaomi", true, true, alreadyShown = false))

    @Test
    fun neverShowsTwiceByItself() = assertFalse(shouldShowBatteryTip("Xiaomi", true, true, alreadyShown = true))

    @Test
    fun doesNotShowWhenNotificationsAreOff() = assertFalse(shouldShowBatteryTip("Xiaomi", true, false, false))

    @Test
    fun doesNotShowWithoutPush() = assertFalse(shouldShowBatteryTip("Xiaomi", false, true, false))

    @Test
    fun doesNotShowOnOtherBrands() = assertFalse(shouldShowBatteryTip("samsung", true, true, false))
}
