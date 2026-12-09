package my.silentmode.pentana.feature.profile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/** Tells members of phones that stop swiped-away apps how to let PENTANA run in the background. Requests no permission. */
@Composable
fun BatteryTipDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Keep notices arriving") },
        text = {
            Text(
                "This phone can stop PENTANA when it is closed, so lunch and activity notices may arrive late or not at all. " +
                    "In settings, allow PENTANA to run in the background: set Battery to \"No restrictions\" and turn on Autostart if your phone has it.",
            )
        },
        confirmButton = {
            TextButton(onClick = {
                openAppSettings(context)
                onDismiss()
            }) { Text("Open settings") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}

private fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    // Only an Activity context may start an activity without a new task.
    if (context.findActivity() == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // A phone without that screen: the tip is dismissed anyway.
    }
}

private fun Context.findActivity(): android.app.Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is android.app.Activity) return current
        current = current.baseContext
    }
    return null
}
