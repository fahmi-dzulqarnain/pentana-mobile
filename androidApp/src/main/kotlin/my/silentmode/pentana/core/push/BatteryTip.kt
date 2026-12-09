package my.silentmode.pentana.core.push

private val BRANDS_THAT_STOP_BACKGROUND_APPS = setOf("xiaomi", "redmi", "poco", "oppo", "vivo", "realme")

/** Brands whose battery managers stop a swiped-away sideloaded app. */
fun needsBatteryTip(manufacturer: String): Boolean = manufacturer.trim().lowercase() in BRANDS_THAT_STOP_BACKGROUND_APPS

/** Show the tip automatically only once, and only when it can help. */
fun shouldShowBatteryTip(manufacturer: String, pushEnabled: Boolean, notificationsAllowed: Boolean, alreadyShown: Boolean): Boolean =
    pushEnabled && notificationsAllowed && !alreadyShown && needsBatteryTip(manufacturer)
