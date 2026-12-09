package my.silentmode.pentana.ui.session

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import my.silentmode.pentana.core.push.PendingPush
import my.silentmode.pentana.core.push.PushPrefs
import my.silentmode.pentana.core.push.PushRegistrar
import my.silentmode.pentana.shared.presentation.SessionManager

/**
 * Thin launcher over the app-scoped [SessionManager]. Deliberately does NOT clear() the manager
 * in onCleared() - the manager outlives any ViewModel (it is owned by AppContainer).
 */
class SessionViewModel(
    private val sessionManager: SessionManager,
    private val pushRegistrar: PushRegistrar,
    private val pushPrefs: PushPrefs,
    private val pendingPush: PendingPush,
    /** Lives as long as the process: sign-out must finish even if the activity is finished meanwhile. */
    private val applicationScope: CoroutineScope,
): ViewModel() {
    val state = sessionManager.state

    fun bootstrap() { viewModelScope.launch { sessionManager.bootstrap() } }
    /** Withdraws this phone's push token while the session is still valid, then signs out. */
    fun logout() {
        applicationScope.launch {
            // Never throws; bounded so a hung token fetch or DELETE cannot hold sign-out up.
            withTimeoutOrNull(SIGN_OUT_PUSH_TIMEOUT_MILLIS) { pushRegistrar.unregisterForSignOut() }
            pushPrefs.clearNotificationsAsked() // the next member to sign in is asked once
            pendingPush.clear() // a tapped push must not open a thread in the next session
            sessionManager.logout()
        }
    }
    /** Null on success, else a user-facing error message. */
    suspend fun updateNickname(nickname: String?): String? = sessionManager.updateNickname(nickname)
    fun markNotificationsRead() { viewModelScope.launch { sessionManager.markAllRead() } }

    private companion object {
        const val SIGN_OUT_PUSH_TIMEOUT_MILLIS = 5_000L
    }
}
