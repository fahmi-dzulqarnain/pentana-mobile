package my.silentmode.pentana.core.push

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SignedInForPushTest {
    @Test
    fun aLoadedMemberIsSignedIn() {
        assertTrue(signedInForPush(userLoaded = true, bootstrapping = false, sessionTokenStored = true))
    }

    @Test
    fun beforeBootstrapAStoredSessionTokenCounts() {
        // A process started only for the messaging service never bootstraps the session.
        assertTrue(signedInForPush(userLoaded = false, bootstrapping = true, sessionTokenStored = true))
    }

    @Test
    fun beforeBootstrapWithNoStoredSessionTokenIsSignedOut() {
        assertFalse(signedInForPush(userLoaded = false, bootstrapping = true, sessionTokenStored = false))
    }

    @Test
    fun afterBootstrapOnlyALoadedMemberCounts() {
        // Signed out (or the token was found stale) while a token is still stored.
        assertFalse(signedInForPush(userLoaded = false, bootstrapping = false, sessionTokenStored = true))
    }
}
