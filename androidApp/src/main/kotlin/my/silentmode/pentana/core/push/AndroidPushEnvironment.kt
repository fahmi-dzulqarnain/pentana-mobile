package my.silentmode.pentana.core.push

import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.core.app.NotificationManagerCompat
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

class AndroidPushEnvironment(private val context: Context) : PushEnvironment {
    override val enabled: Boolean get() = Push.enabled

    override fun notificationsAllowed(): Boolean {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
        val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(NOTICES_CHANNEL_ID)
        // A missing channel is treated as allowed: Push.init creates it.
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    override suspend fun currentToken(): String? {
        if (!Push.enabled) return null
        return try {
            // Do not set the manifest meta-data firebase_messaging_installation_id_enabled to true
            // while the app still uses getToken() / onNewToken: getToken() then throws.
            FirebaseMessaging.getInstance().token.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    // Monotonic: the registrar's 12-hour state lives in memory only, and a wall clock set backwards
    // would stop re-confirmation for the life of the process.
    override fun nowMillis(): Long = SystemClock.elapsedRealtime()
}
