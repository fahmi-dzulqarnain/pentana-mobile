package my.silentmode.pentana.core.push

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.util.Log
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import my.silentmode.pentana.BuildConfig

data class FirebaseValues(val projectId: String, val applicationId: String, val apiKey: String, val senderId: String)

/** Null when any value is blank: the build has no Firebase config and push stays off. */
fun firebaseValuesOrNull(projectId: String, applicationId: String, apiKey: String, senderId: String): FirebaseValues? =
    if (listOf(projectId, applicationId, apiKey, senderId).any { it.isBlank() }) {
        null
    } else {
        FirebaseValues(projectId, applicationId, apiKey, senderId)
    }

const val NOTICES_CHANNEL_ID = "notices"

object Push {
    private const val TAG = "Push"

    /** True once Firebase has been initialised in this process. */
    @Volatile
    var enabled: Boolean = false
        private set

    fun init(app: Application) {
        createChannel(app)

        val values = firebaseValuesOrNull(
            BuildConfig.FIREBASE_PROJECT_ID,
            BuildConfig.FIREBASE_APP_ID,
            BuildConfig.FIREBASE_API_KEY,
            BuildConfig.FIREBASE_SENDER_ID,
        ) ?: return

        // A phone without Google Play services, or a bad value, must never stop the app starting.
        try {
            // The process may already have a default app; initializeApp would throw if it does.
            if (FirebaseApp.getApps(app).isEmpty()) {
                FirebaseApp.initializeApp(
                    app,
                    FirebaseOptions.Builder()
                        .setProjectId(values.projectId)
                        .setApplicationId(values.applicationId)
                        .setApiKey(values.apiKey)
                        .setGcmSenderId(values.senderId)
                        .build(),
                )
            }
            enabled = true
        } catch (t: Throwable) {
            Log.w(TAG, "Firebase could not be initialised; push stays off", t)
        }
    }

    private fun createChannel(app: Application) {
        try {
            val manager = app.getSystemService(NotificationManager::class.java) ?: return
            manager.createNotificationChannel(
                NotificationChannel(NOTICES_CHANNEL_ID, "PENTANA notices", NotificationManager.IMPORTANCE_DEFAULT),
            )
        } catch (t: Throwable) {
            Log.w(TAG, "Notification channel could not be created", t)
        }
    }
}
