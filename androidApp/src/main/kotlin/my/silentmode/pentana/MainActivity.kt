package my.silentmode.pentana

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // Only on a fresh launch: after a rotation the same intent is still here, and handing it
        // over again would reopen a thread the member has already closed. Not from Recents either:
        // after a cold start from a tapped push the task keeps that push's extras.
        val fromRecents = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromRecents) handlePushIntent(intent)
        setContent { PentanaApp() }
    }

    // The activity is singleTop: a tapped push while the app is open arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handlePushIntent(intent)
    }

    /**
     * A push tapped in the tray starts the app with the message's data keys as extras. Only string
     * extras are taken: the system adds others (such as google.sent_time) that are not ours.
     */
    // Bundle.get(String) is the only untyped read; deprecated only for its unchecked cast, which `as? String` makes safe.
    @Suppress("DEPRECATION")
    private fun handlePushIntent(intent: Intent?) {
        val extras = intent?.extras ?: return
        val data = buildMap { for (key in extras.keySet()) (extras.get(key) as? String)?.let { put(key, it) } }
        if (data.isEmpty()) return
        (application as? App)?.containerOrNull()?.pendingPush?.onPushOpened(data)
    }
}
