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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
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
        // Runs the sync to the end here, on the service's worker thread (never the main thread),
        // so the process cannot be dropped mid-POST once this returns. In a process with no UI the
        // session is never bootstrapped; the registrar then goes by the stored session token.
        // Bounded, so a hung network cannot hold the service's thread.
        try {
            runBlocking { withTimeoutOrNull(10_000) { container.pushRegistrar.sync() } }
        } catch (_: Exception) {
            // sync() never throws; this only keeps a surprise from crashing a background process.
        }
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
        val builder = NotificationCompat.Builder(this, NOTICES_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_pentana)
            .setContentTitle(notification.title)
            .setContentText(notification.body)
            .setAutoCancel(true)
            .setContentIntent(tap)
        // Expandable, so a long body is not cut to one line (as Android shows it in the background).
        notification.body?.let { body -> builder.setStyle(NotificationCompat.BigTextStyle().bigText(body)) }
        val built = builder.build()
        try {
            NotificationManagerCompat.from(this).notify(id, built)
        } catch (_: SecurityException) {
            // Permission revoked between the check and the post: nothing to show.
        }
    }

    private companion object {
        // Seeded from the clock, so a new process does not reuse the ids (and replace the
        // notifications, with their tap extras) of an earlier process still in the tray.
        val nextId = AtomicInteger((System.currentTimeMillis() and 0x7FFFFFFF).toInt())
    }
}
