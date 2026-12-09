package my.silentmode.pentana.core.push

import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import my.silentmode.pentana.App
import my.silentmode.pentana.MainActivity
import my.silentmode.pentana.R

class PentanaMessagingService : FirebaseMessagingService() {
    /** A new or rotated token: tell the server, if a member is signed in and notifications are on. */
    // Deprecated in firebase-messaging 26 but still the hook the library calls for a new token
    // (checked in the 26.0.2 bytecode), and it works on older versions too.
    @Suppress("OVERRIDE_DEPRECATION")
    override fun onNewToken(token: String) {
        // The service can start in a bare process; never crash if the app graph is not there.
        val container = (application as? App)?.containerOrNull() ?: return
        container.applicationScope.launch { container.pushRegistrar.sync() }
    }

    /**
     * Called only while the app is in the foreground: in the background Android shows the push
     * itself from its notification block. Show it here too, and refresh the bell badge.
     */
    override fun onMessageReceived(message: RemoteMessage) {
        val container = (application as? App)?.containerOrNull() ?: return
        show(message, AndroidPushEnvironment(applicationContext).notificationsAllowed())
        container.applicationScope.launch {
            try {
                container.sessionManager.refreshBadge() // a no-op when signed out
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun show(message: RemoteMessage, allowed: Boolean) {
        val notification = message.notification ?: return
        if (notification.title == null && notification.body == null) return
        // Android 13+ throws SecurityException from notify() without POST_NOTIFICATIONS.
        if (!allowed) return

        // A distinct id and request code per notification, so two pushes neither replace each
        // other nor share one PendingIntent's extras.
        val id = nextId.incrementAndGet()
        val open = Intent(this, MainActivity::class.java).apply {
            // Deliver to the running singleTop activity (onNewIntent) instead of stacking another.
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            message.data.forEach { (key, value) -> putExtra(key, value) }
        }
        val tap = PendingIntent.getActivity(this, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val built = NotificationCompat.Builder(this, NOTICES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pentana)
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(id, built)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post: nothing to show.
        }
    }

    private companion object {
        val nextId = AtomicInteger(0)
    }
}
