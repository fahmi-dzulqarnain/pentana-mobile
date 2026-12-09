package my.silentmode.pentana

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import my.silentmode.pentana.core.initials
import my.silentmode.pentana.core.push.Push
import my.silentmode.pentana.core.push.shouldAskForNotifications
import my.silentmode.pentana.core.push.shouldShowBatteryTip
import my.silentmode.pentana.feature.profile.BatteryTipDialog
import my.silentmode.pentana.feature.activities.ActivitiesScreen
import my.silentmode.pentana.feature.activities.ActivityDetailScreen
import my.silentmode.pentana.feature.bills.BillsScreen
import my.silentmode.pentana.feature.home.HomeScreen
import my.silentmode.pentana.feature.home.HomeViewModel
import my.silentmode.pentana.feature.login.LoginScreen
import my.silentmode.pentana.feature.lunch.LunchScreen
import my.silentmode.pentana.feature.notifications.NotificationsSheet
import my.silentmode.pentana.feature.profile.ProfileSheet
import my.silentmode.pentana.feature.support.SupportListScreen
import my.silentmode.pentana.feature.support.SupportThreadScreen
import my.silentmode.pentana.shared.model.UserDto
import my.silentmode.pentana.shared.model.avatarName
import my.silentmode.pentana.shared.model.greetingName
import my.silentmode.pentana.ui.appContainer
import my.silentmode.pentana.ui.appViewModel
import my.silentmode.pentana.ui.components.LoadingState
import my.silentmode.pentana.ui.components.NavDest
import my.silentmode.pentana.ui.components.PentNavBar
import my.silentmode.pentana.ui.components.PentTopBar
import my.silentmode.pentana.ui.session.SessionScope
import my.silentmode.pentana.ui.session.SessionViewModel
import my.silentmode.pentana.ui.session.sessionScopeKey
import my.silentmode.pentana.ui.theme.PentanaTheme
import my.silentmode.pentana.ui.update.UpdateDialog
import my.silentmode.pentana.ui.update.UpdateViewModel

@Composable
fun PentanaApp() {
    PentanaTheme {
        val session = appViewModel { SessionViewModel(it.sessionManager, it.pushRegistrar, it.pushPrefs, it.pendingPush, it.applicationScope) }
        val sessionState by session.state.collectAsStateWithLifecycle()

        // A support push tapped while signed out must not open a thread after the next sign-in.
        // Not while bootstrapping: a cold start from a tapped push begins there, and the member's
        // session is still loading.
        val pendingPush = appContainer().pendingPush
        val pendingTicket by pendingPush.ticketId.collectAsStateWithLifecycle()
        val signedOut = !sessionState.bootstrapping && sessionState.user == null
        LaunchedEffect(pendingTicket, signedOut) {
            if (pendingTicket != null && signedOut) pendingPush.consume(signedIn = false, isAdmin = false)
        }

        LaunchedEffect(Unit) { session.bootstrap() }

        // Every screen ViewModel (Home, Bills, … and the login form) lives in a store scoped to
        // the signed-in member, cleared on sign-out or account switch: nothing of one member's
        // data, nor the typed password, survives into the next session.
        SessionScope(sessionScopeKey(sessionState.user)) {
            when {
                sessionState.bootstrapping -> Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) { LoadingState() }
                sessionState.user == null -> LoginScreen()
                else -> MainScaffold(session, sessionState.user!!, sessionState.unread)
            }
        }

        // Also shown on the login screen: a build that cannot sign in still needs to reach the fix.
        val updates = appViewModel { UpdateViewModel(it.appUpdates, it.updateCheckSchedule, BuildConfig.VERSION_CODE) }
        val availableUpdate by updates.availableUpdate.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) { updates.checkIfDue() }
        availableUpdate?.let { release -> UpdateDialog(release, onDismiss = updates::dismiss) }
    }
}

private fun NavDest.barTitle(): String? = if (this == NavDest.Home) null else label

@Composable
private fun MainScaffold(session: SessionViewModel, user: UserDto, unread: Int) {
    var active by rememberSaveable { mutableStateOf(NavDest.Home) }
    var showProfile by rememberSaveable { mutableStateOf(false) }
    var showNotifications by rememberSaveable { mutableStateOf(false) }
    // Ask the committee takes over the screen: null = tabs, else the list or one ticket's thread.
    var supportOpen by rememberSaveable { mutableStateOf(false) }
    var supportTicket by rememberSaveable { mutableStateOf<Long?>(null) }
    // A thread Home opened directly has no list underneath: back returns to Home.
    var supportThreadOnly by rememberSaveable { mutableStateOf(false) }
    // An activity's detail screen takes over the screen like a support thread; back returns to the list.
    var openActivity by rememberSaveable { mutableStateOf<Long?>(null) }
    val home = appViewModel { HomeViewModel(it.dashboard) }

    // Notifications: ask once per sign-in (Android 13+), then keep the server's token in line.
    // Declared before the early returns below so they run whichever screen is showing.
    val context = LocalContext.current
    val container = appContainer()
    val pushRegistrar = container.pushRegistrar
    val pushPrefs = container.pushPrefs
    val scope = rememberCoroutineScope()
    // The battery tip's dialog is owned here, so the Profile row can open it with the sheet open or closed.
    // Saved, so a rotation keeps it up; "already shown" in SharedPreferences stops it coming back.
    var showBatteryTip by rememberSaveable { mutableStateOf(false) }
    // Called once the permission step has settled. Not marked shown here: only when it is displayed
    // (below), and a denial leaves it for a later start, once notifications are on.
    fun considerBatteryTip() {
        if (shouldShowBatteryTip(Build.MANUFACTURER, Push.enabled, container.pushEnvironment.notificationsAllowed(), pushPrefs.batteryTipShown)) {
            showBatteryTip = true
        }
    }
    LaunchedEffect(showBatteryTip) { if (showBatteryTip) pushPrefs.batteryTipShown = true }
    // Whatever the member answers, sync: a denial makes notificationsAllowed() false, which unregisters.
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        scope.launch { pushRegistrar.sync() }
        considerBatteryTip()
    }
    LaunchedEffect(user.id) {
        if (!Push.enabled) return@LaunchedEffect
        // This effect restarts on every activity recreation (rotation, cold start), so "once per
        // sign-in" is kept in SharedPreferences, not in composition state.
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (shouldAskForNotifications(Push.enabled, Build.VERSION.SDK_INT, granted, pushPrefs.notificationsAsked)) {
            // Marked first, so a rotation while the dialog is showing cannot launch a second request.
            pushPrefs.notificationsAsked = true
            askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            pushRegistrar.sync()
            // No prompt was needed. (While a prompt from before a rotation is still open the
            // permission is not granted yet, so notificationsAllowed() is false and this stays quiet.)
            considerBatteryTip()
        }
    }
    if (showBatteryTip) BatteryTipDialog(onDismiss = { showBatteryTip = false })
    // Back from system settings (notifications switched off or on) and the 14-day confirmation.
    // The bell badge is refreshed on every resume, with or without push: it is cheap and keeps the
    // count right after a push that arrived while the app was away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { container.sessionManager.refreshBadge() }
        if (Push.enabled) scope.launch { pushRegistrar.sync() }
    }

    // A tapped support push (cold start, or onNewIntent over any tab or sheet). Consumed once; only
    // a member (not an admin) gets the thread. Declared before the early returns below so it runs
    // whichever screen is showing. It replaces a list or another ticket's thread that is already
    // open; the same ticket's thread is refreshed where it is.
    val pendingTicket by container.pendingPush.ticketId.collectAsStateWithLifecycle()
    // Bumped by a push for the thread already open: it refetches in place, keeping the typed draft.
    var threadRefreshRequests by remember { mutableIntStateOf(0) }
    LaunchedEffect(pendingTicket) {
        if (pendingTicket == null) return@LaunchedEffect
        val id = container.pendingPush.consume(signedIn = true, isAdmin = user.isAdmin) ?: return@LaunchedEffect
        if (supportOpen && supportTicket == id) {
            threadRefreshRequests++
            return@LaunchedEffect
        }
        // A sheet left open would reappear over the screen the member backs out to.
        showProfile = false
        showNotifications = false
        supportThreadOnly = true
        supportTicket = id
        supportOpen = true
    }

    if (supportOpen) {
        val ticket = supportTicket
        if (ticket != null) {
            // Keyed by ticket: a push can swap the open thread for another, and a fresh composition
            // keeps the draft, resolve confirmation and PDF error of one ticket out of the next.
            key(ticket) {
                SupportThreadScreen(
                    ticketId = ticket,
                    refreshRequests = threadRefreshRequests,
                    onBack = {
                        supportTicket = null
                        if (supportThreadOnly) {
                            // Replying changes Home's "Committee replied" to-do; refetch on the way back.
                            supportThreadOnly = false
                            supportOpen = false
                            home.refresh()
                        }
                    },
                )
            }
        } else {
            SupportListScreen(
                // Replying there changes the Home card's waiting-reply count. Same session-scoped
                // ViewModel HomeScreen uses (appViewModel keys by class).
                onBack = { supportOpen = false; home.refresh() },
                onOpenTicket = { supportTicket = it },
            )
        }
        return
    }

    openActivity?.let { activityId ->
        ActivityDetailScreen(activityId = activityId, onBack = { openActivity = null })
        return
    }

    Scaffold(
        topBar = {
            PentTopBar(
                title = active.barTitle(),
                unread = unread,
                avatarInitials = initials(user.avatarName),
                onAvatar = { showProfile = true },
                onBell = { showNotifications = true },
            )
        },
        bottomBar = { PentNavBar(active = active, onSelect = { active = it }) },
        containerColor = MaterialTheme.colorScheme.surface,
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad), contentAlignment = Alignment.Center) {
            when (active) {
                NavDest.Home -> HomeScreen(
                    userName = user.greetingName,
                    isAdmin = user.isAdmin,
                    onSwitchTab = { active = it },
                    onOpenSupport = { id ->
                        supportTicket = id
                        supportThreadOnly = id != null
                        supportOpen = true
                    },
                )
                NavDest.Bills -> BillsScreen()
                NavDest.Lunch -> LunchScreen()
                NavDest.Activities -> ActivitiesScreen(onOpenActivity = { openActivity = it })
            }
        }
    }

    if (showProfile) {
        ProfileSheet(
            user = user,
            onSaveNickname = session::updateNickname,
            onSignOut = { showProfile = false; session.logout() },
            onDismiss = { showProfile = false },
            onNotificationHelp = { showBatteryTip = true },
        )
    }
    if (showNotifications) {
        NotificationsSheet(
            onMarkAllRead = session::markNotificationsRead,
            onDismiss = { showNotifications = false },
            onOpenSupportTicket = { id ->
                showNotifications = false
                supportThreadOnly = false
                supportTicket = id
                supportOpen = true
            },
        )
    }
}
