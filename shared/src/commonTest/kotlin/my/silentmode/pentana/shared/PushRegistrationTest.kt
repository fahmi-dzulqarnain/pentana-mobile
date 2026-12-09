package my.silentmode.pentana.shared

import my.silentmode.pentana.shared.presentation.PUSH_RECONFIRM_AFTER_MILLIS
import my.silentmode.pentana.shared.presentation.PushAction
import my.silentmode.pentana.shared.presentation.pushAction
import my.silentmode.pentana.shared.presentation.shouldRegisterNow
import my.silentmode.pentana.shared.presentation.supportTicketId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PushRegistrationTest {

    @Test
    fun registersWhenSignedInAndAllowed() = assertEquals(PushAction.Register, pushAction(true, true, "t"))

    @Test
    fun unregistersWhenNotificationsAreOff() = assertEquals(PushAction.Unregister, pushAction(true, false, "t"))

    @Test
    fun doesNothingWithoutAToken() = assertEquals(PushAction.None, pushAction(true, true, null))

    @Test
    fun doesNothingWhenSignedOut() {
        assertEquals(PushAction.None, pushAction(false, true, "t"))
        assertEquals(PushAction.None, pushAction(false, false, "t"))
    }

    @Test
    fun aNewTokenRegistersImmediately() = assertTrue(shouldRegisterNow("b", "a", 1_000L, 2_000L))

    @Test
    fun aFirstTokenRegisters() = assertTrue(shouldRegisterNow("a", null, null, 0L))

    @Test
    fun anUnchangedTokenWaitsTwelveHours() {
        val t0 = 1_000_000L
        assertFalse(shouldRegisterNow("a", "a", t0, t0 + PUSH_RECONFIRM_AFTER_MILLIS - 1))
        assertTrue(shouldRegisterNow("a", "a", t0, t0 + PUSH_RECONFIRM_AFTER_MILLIS))
    }

    @Test
    fun readsTheTicketId() = assertEquals(42L, supportTicketId(mapOf("ticket_id" to " 42 ")))

    @Test
    fun ignoresPushesWithoutATicket() = assertNull(supportTicketId(mapOf("other" to "1")))

    @Test
    fun ignoresANonNumericTicket() {
        assertNull(supportTicketId(mapOf("ticket_id" to "true")))
        assertNull(supportTicketId(mapOf("ticket_id" to "")))
        assertNull(supportTicketId(mapOf("ticket_id" to "   ")))
        assertNull(supportTicketId(mapOf("ticket_id" to "4.5")))
    }
}
