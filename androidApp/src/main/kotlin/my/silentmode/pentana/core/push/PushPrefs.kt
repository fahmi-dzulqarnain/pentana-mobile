package my.silentmode.pentana.core.push

import android.content.Context

/** Plain SharedPreferences for push state that must survive activity recreation and cold starts. */
const val PUSH_PREFS_FILE = "push"

class PushPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PUSH_PREFS_FILE, Context.MODE_PRIVATE)

    /** Whether this sign-in has already been shown the notification permission prompt. */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean(KEY_NOTIFICATIONS_ASKED, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFICATIONS_ASKED, value).apply()

    /** Sign-out: the next member to sign in on this phone is asked once. */
    fun clearNotificationsAsked() = prefs.edit().remove(KEY_NOTIFICATIONS_ASKED).apply()

    /** Whether the battery tip has been displayed on this phone. About the phone, not the member: sign-out keeps it. */
    var batteryTipShown: Boolean
        get() = prefs.getBoolean(KEY_BATTERY_TIP_SHOWN, false)
        set(value) = prefs.edit().putBoolean(KEY_BATTERY_TIP_SHOWN, value).apply()

    private companion object {
        const val KEY_NOTIFICATIONS_ASKED = "notifications_asked"
        const val KEY_BATTERY_TIP_SHOWN = "battery_tip_shown"
    }
}
