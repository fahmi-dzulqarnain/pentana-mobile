package my.silentmode.pentana.core.push

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.silentmode.pentana.shared.DeviceTokensRepository
import my.silentmode.pentana.shared.model.UserDto
import my.silentmode.pentana.shared.presentation.PushAction
import my.silentmode.pentana.shared.presentation.pushAction
import my.silentmode.pentana.shared.presentation.shouldRegisterNow

/** The Android facts the registrar needs, so tests can fake them. */
interface PushEnvironment {
    val enabled: Boolean                      // Push.enabled
    fun notificationsAllowed(): Boolean       // app-level on AND the "notices" channel not blocked
    suspend fun currentToken(): String?       // FirebaseMessaging token, null on any failure
    fun nowMillis(): Long                     // a monotonic clock; only compared within one process
}

/**
 * Whether the registrar may treat a member as signed in. Normally that is a loaded member. A process
 * started only for the messaging service (a token rotated in the background) never bootstraps the
 * session, so until bootstrap has run a stored session token counts too; a stale one just makes the
 * POST fail with 401. Bootstrap is not run from the service because it signs the member out when
 * `/me` fails for any reason, which would turn a network hiccup into a sign-out.
 */
fun signedInForPush(userLoaded: Boolean, bootstrapping: Boolean, sessionTokenStored: Boolean): Boolean =
    userLoaded || (bootstrapping && sessionTokenStored)

/**
 * Keeps the server's idea of this phone in line with the phone: a token is registered only while a
 * member is signed in and notifications would actually show, and withdrawn otherwise. The server
 * stops emailing a member whose Android token it believes works, so a token must never stay
 * registered when the phone would stay silent, nor stay with a member who is no longer signed in.
 *
 * [currentUser] is the member SessionManager holds. Every sign-in yields a new object, even for the
 * same member, which is how the session being signed out is told apart from the next one.
 *
 * Plain Kotlin on purpose (no Android imports) so it runs in JVM unit tests. State is in memory
 * only: a new process simply registers again.
 */
class PushRegistrar(
    private val env: PushEnvironment,
    private val deviceTokens: DeviceTokensRepository,
    private val signedIn: () -> Boolean,
    private val currentUser: () -> UserDto?,
    private val log: (message: String, cause: Throwable) -> Unit = { _, _ -> },
) {
    // sync() is called from resume, sign-in and token refresh, often close together. One at a time,
    // so two overlapping calls cannot POST the same token twice or interleave a register with an unregister.
    private val lock = Mutex()
    private var lastRegisteredToken: String? = null
    private var lastRegisteredAtMillis: Long? = null
    // The member the token was last registered for (null: before the session loaded). A different
    // member is always registered, whatever the 12-hour rule says: a session can end without
    // sign-out (a failed bootstrap), and the next member must not inherit the previous one's row.
    private var lastRegisteredForUserId: Long? = null

    // True once the current token has been withdrawn while notifications are off, so later syncs
    // do not repeat the DELETE. Reset by any register and by sign-out.
    private var withdrawnWhileOff = false

    // The session being signed out. Until SessionManager.logout() has replaced it, that member still
    // looks signed in, so sync() does nothing while currentUser() is still this very object. Set
    // before the lock is taken, so a sync already queued behind the withdrawal sees it; cleared by
    // the first sync that finds another session or none, so no "sign-out finished" call is needed.
    @Volatile private var endingSession: UserDto? = null

    /** Bring the server in line with this phone. Safe to call often; never throws. */
    suspend fun sync() {
        if (!env.enabled) return
        lock.withLock {
            try {
                val ending = endingSession
                if (ending != null) {
                    if (currentUser() === ending) return
                    endingSession = null
                }
                val token = env.currentToken()
                when (pushAction(signedIn(), env.notificationsAllowed(), token)) {
                    PushAction.Register -> register(token!!)
                    PushAction.Unregister -> unregister(token!!)
                    PushAction.None -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The next sync retries; nothing is remembered as done.
                log("Push sync failed", e)
            }
        }
    }

    /**
     * Called before the session token is dropped. Withdraws the token this process registered and
     * the phone's current one: an earlier process, or a POST here whose reply was lost, may have
     * left it on the server. Never throws.
     */
    suspend fun unregisterForSignOut() {
        endingSession = currentUser()
        lock.withLock {
            val remembered = lastRegisteredToken
            // The session is ending, so there is no later retry: forget everything either way.
            forgetRegistration()
            withdrawnWhileOff = false
            if (!env.enabled) return
            val current = env.currentToken() // null on any failure
            for (token in listOfNotNull(remembered, current).distinct()) {
                try {
                    deviceTokens.unregister(token)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    log("Push token could not be withdrawn at sign-out", e)
                }
            }
        }
    }

    private suspend fun register(token: String) {
        val member = currentUser()?.id
        val sameMember = member == lastRegisteredForUserId
        if (sameMember && !shouldRegisterNow(token, lastRegisteredToken, lastRegisteredAtMillis, env.nowMillis())) return
        deviceTokens.register(token, PLATFORM)
        lastRegisteredToken = token
        lastRegisteredAtMillis = env.nowMillis()
        lastRegisteredForUserId = member
        withdrawnWhileOff = false
    }

    private suspend fun unregister(token: String) {
        val last = lastRegisteredToken
        if (last != null && last != token) {
            deviceTokens.unregister(last)
            forgetRegistration()
        }
        // Nothing known to be registered, but the server may hold this token from an earlier
        // process: withdraw it once, not on every later sync.
        if (last == token || !withdrawnWhileOff) {
            deviceTokens.unregister(token)
            forgetRegistration()
            withdrawnWhileOff = true
        }
    }

    private fun forgetRegistration() {
        lastRegisteredToken = null
        lastRegisteredAtMillis = null
        lastRegisteredForUserId = null
    }

    private companion object {
        const val PLATFORM = "android"
    }
}
