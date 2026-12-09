package my.silentmode.pentana.core

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import my.silentmode.pentana.core.push.AndroidPushEnvironment
import my.silentmode.pentana.core.push.PendingPush
import my.silentmode.pentana.core.push.PushPrefs
import my.silentmode.pentana.core.push.PushRegistrar
import my.silentmode.pentana.core.push.signedInForPush
import my.silentmode.pentana.shared.ActivitiesRepository
import my.silentmode.pentana.shared.ApiClient
import my.silentmode.pentana.shared.AppUpdateRepository
import my.silentmode.pentana.shared.AuthRepository
import my.silentmode.pentana.shared.BillsRepository
import my.silentmode.pentana.shared.DashboardRepository
import my.silentmode.pentana.shared.DeviceTokensRepository
import my.silentmode.pentana.shared.LunchRepository
import my.silentmode.pentana.shared.NotificationsRepository
import my.silentmode.pentana.shared.SupportRepository
import my.silentmode.pentana.shared.presentation.SessionManager

/** Manual DI graph - built once in [my.silentmode.pentana.App]. Holds the repos the UI uses. */
class AppContainer(context: Context) {
    private val client = ApiClient(AppConfig.BASE_URL, PrefsTokenStore(context.applicationContext), engine = null)

    val auth = AuthRepository(client)
    val dashboard = DashboardRepository(client)
    val bills = BillsRepository(client)
    val lunch = LunchRepository(client)
    val activities = ActivitiesRepository(client)
    val notifications = NotificationsRepository(client)
    val support = SupportRepository(client)
    val appUpdates = AppUpdateRepository(client)
    val updateCheckSchedule = UpdateCheckSchedule(context)

    /** App-scoped session state machine - shared by SessionViewModel and LoginViewModel. */
    val sessionManager = SessionManager(auth, notifications)

    val deviceTokens = DeviceTokensRepository(client)
    val pushPrefs = PushPrefs(context)

    /** The support ticket a tapped push points at, until the main screen opens or drops it. */
    val pendingPush = PendingPush()

    /** Lives as long as the process; for work no screen owns, such as a refreshed push token. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val pushEnvironment = AndroidPushEnvironment(context.applicationContext)

    val pushRegistrar = PushRegistrar(
        env = pushEnvironment,
        deviceTokens = deviceTokens,
        signedIn = {
            val session = sessionManager.state.value
            signedInForPush(session.user != null, session.bootstrapping, auth.isLoggedIn())
        },
        currentUser = { sessionManager.state.value.user },
        log = { message, cause -> Log.w("Push", message, cause) },
    )
}
