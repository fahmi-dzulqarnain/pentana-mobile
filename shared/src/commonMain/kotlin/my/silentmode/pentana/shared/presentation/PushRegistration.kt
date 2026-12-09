package my.silentmode.pentana.shared.presentation

enum class PushAction { Register, Unregister, None }

/** What to do with this phone's push token right now. Sign-out is handled by the caller. */
fun pushAction(signedIn: Boolean, notificationsAllowed: Boolean, token: String?): PushAction = when {
    !signedIn || token == null -> PushAction.None
    notificationsAllowed -> PushAction.Register
    else -> PushAction.Unregister
}

/** Re-confirm an unchanged token only this often; a changed token always registers. */
const val PUSH_RECONFIRM_AFTER_MILLIS: Long = 12 * 60 * 60 * 1000L

fun shouldRegisterNow(
    token: String,
    lastRegisteredToken: String?,
    lastRegisteredAtMillis: Long?,
    nowMillis: Long,
): Boolean {
    if (token != lastRegisteredToken || lastRegisteredAtMillis == null) return true
    return nowMillis - lastRegisteredAtMillis >= PUSH_RECONFIRM_AFTER_MILLIS
}

/** The support ticket a push points at, from its data map; null for every other push. */
fun supportTicketId(data: Map<String, String>): Long? = data["ticket_id"]?.trim()?.toLongOrNull()
