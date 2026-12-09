package my.silentmode.pentana.core.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PendingPushTest {
    @Test
    fun aSupportPushIsHeldUntilConsumed() {
        val pending = PendingPush()
        pending.onPushOpened(mapOf("ticket_id" to "7"))
        assertEquals(7L, pending.ticketId.value)
        assertEquals(7L, pending.consume(signedIn = true, isAdmin = false))
        assertNull(pending.ticketId.value)
    }

    @Test
    fun anotherPushHoldsNothing() {
        val pending = PendingPush()
        pending.onPushOpened(emptyMap())
        assertNull(pending.ticketId.value)
        pending.onPushOpened(mapOf("type" to "bill", "ticket_id" to "not-a-number"))
        assertNull(pending.ticketId.value)
    }

    @Test
    fun anAdminNeverOpensAMemberThread() {
        val pending = PendingPush()
        pending.onPushOpened(mapOf("ticket_id" to "7"))
        assertNull(pending.consume(signedIn = true, isAdmin = true))
        assertNull(pending.ticketId.value)
    }

    @Test
    fun aSignedOutTapIsDroppedOnSignIn() {
        val pending = PendingPush()
        pending.onPushOpened(mapOf("ticket_id" to "7"))
        pending.clear()
        assertNull(pending.consume(signedIn = true, isAdmin = false))
    }

    @Test
    fun aTapWhileSignedOutIsNotConsumedEarly() {
        val pending = PendingPush()
        pending.onPushOpened(mapOf("ticket_id" to "7"))
        assertNull(pending.consume(signedIn = false, isAdmin = false))
        assertNull(pending.ticketId.value)
        // Signing in afterwards must not open it.
        assertNull(pending.consume(signedIn = true, isAdmin = false))
    }
}
