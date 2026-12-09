package my.silentmode.pentana.core.push

import com.google.firebase.messaging.FirebaseMessagingService
import kotlinx.coroutines.launch
import my.silentmode.pentana.App

class PentanaMessagingService : FirebaseMessagingService() {
    /** A new or rotated token: tell the server, if a member is signed in and notifications are on. */
    override fun onNewToken(token: String) {
        // The service can start in a bare process; never crash if the app graph is not there.
        val container = (application as? App)?.containerOrNull() ?: return
        container.applicationScope.launch { container.pushRegistrar.sync() }
    }
}
