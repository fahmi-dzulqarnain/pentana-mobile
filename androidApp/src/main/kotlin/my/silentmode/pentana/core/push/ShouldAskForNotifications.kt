package my.silentmode.pentana.core.push

/** Android 13 (API 33) introduced the runtime notification permission. */
private const val FIRST_SDK_WITH_PERMISSION = 33

/** Ask at most once per sign-in, and only where there is something to ask. */
fun shouldAskForNotifications(pushEnabled: Boolean, sdkInt: Int, alreadyGranted: Boolean, alreadyAsked: Boolean): Boolean =
    pushEnabled && sdkInt >= FIRST_SDK_WITH_PERMISSION && !alreadyGranted && !alreadyAsked
