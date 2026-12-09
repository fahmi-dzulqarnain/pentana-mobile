package my.silentmode.pentana.core.push

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import my.silentmode.pentana.shared.presentation.supportTicketId

/**
 * A support ticket from a tapped push, held until the main screen can open it. Plain Kotlin so it
 * runs in JVM tests. A ticket must never open in a later or different session: whoever consumes
 * it, signed in or not, empties it.
 */
class PendingPush {
    private val _ticketId = MutableStateFlow<Long?>(null)
    val ticketId: StateFlow<Long?> = _ticketId

    /** Holds the ticket the push points at; any other push leaves what is held untouched. */
    fun onPushOpened(data: Map<String, String>) {
        val id = supportTicketId(data) ?: return
        _ticketId.value = id
    }

    /** The ticket to open now, or null. Always clears what was pending. */
    fun consume(signedIn: Boolean, isAdmin: Boolean): Long? {
        val id = _ticketId.value
        _ticketId.value = null
        // Admins use the web panel, so a member's thread is never opened for them.
        return if (signedIn && !isAdmin) id else null
    }

    /** On sign-out. */
    fun clear() {
        _ticketId.value = null
    }
}
