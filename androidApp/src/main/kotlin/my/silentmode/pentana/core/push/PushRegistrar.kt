package my.silentmode.pentana.core.push

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import my.silentmode.pentana.shared.DeviceTokensRepository
import my.silentmode.pentana.shared.presentation.PushAction
import my.silentmode.pentana.shared.presentation.pushAction
import my.silentmode.pentana.shared.presentation.shouldRegisterNow

/** The Android facts the registrar needs, so tests can fake them. */
interface PushEnvironment {
    val enabled: Boolean                      // Push.enabled
    fun notificationsAllowed(): Boolean       // app-level on AND the "notices" channel not blocked
    suspend fun currentToken(): String?       // FirebaseMessaging token, null on any failure
    fun nowMillis(): Long
}

/**
 * Keeps the server's idea of this phone in line with the phone: a token is registered only while a
 * member is signed in and notifications would actually show, and withdrawn otherwise. The server
 * stops emailing a member whose Android token it believes works, so a token must never stay
 * registered when the phone would stay silent.
 *
 * Plain Kotlin on purpose (no Android imports) so it runs in JVM unit tests. State is in memory
 * only: a new process simply registers again.
 */
class PushRegistrar(
    private val env: PushEnvironment,
    private val deviceTokens: DeviceTokensRepository,
    private val signedIn: () -> Boolean,
    private val log: (message: String, cause: Throwable) -> Unit = { _, _ -> },
) {
    // sync() is called from resume, sign-in and token refresh, often close together. One at a time,
    // so two overlapping calls cannot POST the same token twice or interleave a register with an unregister.
    private val lock = Mutex()
    private var lastRegisteredToken: String? = null
    private var lastRegisteredAtMillis: Long? = null

    // True once the current token has been withdrawn while notifications are off, so later syncs
    // do not repeat the DELETE. Reset by any register and by sign-out.
    private var withdrawnWhileOff = false

    /** Bring the server in line with this phone. Safe to call often; never throws. */
    suspend fun sync() {
        if (!env.enabled) return
        lock.withLock {
            try {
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

    /** Called before the session token is dropped. Never throws. */
    suspend fun unregisterForSignOut() {
        lock.withLock {
            val token = lastRegisteredToken
            // The session is ending, so there is no later retry: forget everything either way.
            lastRegisteredToken = null
            lastRegisteredAtMillis = null
            withdrawnWhileOff = false
            if (token == null) return
            try {
                deviceTokens.unregister(token)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                log("Push token could not be withdrawn at sign-out", e)
            }
        }
    }

    private suspend fun register(token: String) {
        if (!shouldRegisterNow(token, lastRegisteredToken, lastRegisteredAtMillis, env.nowMillis())) return
        deviceTokens.register(token, PLATFORM)
        lastRegisteredToken = token
        lastRegisteredAtMillis = env.nowMillis()
        withdrawnWhileOff = false
    }

    private suspend fun unregister(token: String) {
        val last = lastRegisteredToken
        if (last != null && last != token) {
            deviceTokens.unregister(last)
            lastRegisteredToken = null
            lastRegisteredAtMillis = null
        }
        // Nothing known to be registered, but the server may hold this token from an earlier
        // process: withdraw it once, not on every later sync.
        if (last == token || !withdrawnWhileOff) {
            deviceTokens.unregister(token)
            lastRegisteredToken = null
            lastRegisteredAtMillis = null
            withdrawnWhileOff = true
        }
    }

    private companion object {
        const val PLATFORM = "android"
    }
}
