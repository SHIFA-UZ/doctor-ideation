package shifa.doctor.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import platform.UIKit.UIApplication
import platform.UIKit.registerForRemoteNotifications
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.concurrent.AtomicReference

@Composable
actual fun AskPushPermission() {
    LaunchedEffect(Unit) {
        UNUserNotificationCenter.currentNotificationCenter().requestAuthorizationWithOptions(
            UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
        ) { granted, _ ->
            // APNs hands its token to AppDelegate, which gives Firebase what it needs for the FCM token.
            if (granted) {
                dispatch_async(dispatch_get_main_queue()) {
                    UIApplication.sharedApplication.registerForRemoteNotifications()
                }
            }
        }
    }
}

// iOS answers asynchronously: each read asks again and returns the last answer (the Settings row re-reads every second).
private val lastPermission = AtomicReference<String?>(null)

actual fun browserNotificationPermission(): String? {
    UNUserNotificationCenter.currentNotificationCenter().getNotificationSettingsWithCompletionHandler { settings ->
        val status = settings?.authorizationStatus
        val allowed =
            status == UNAuthorizationStatusAuthorized ||
                status == UNAuthorizationStatusProvisional ||
                status == UNAuthorizationStatusEphemeral
        // Not asked yet is not blocked: null keeps the row on "Manage in system settings".
        lastPermission.value =
            when {
                allowed -> "granted"
                status == UNAuthorizationStatusNotDetermined -> null
                else -> "denied"
            }
    }
    return lastPermission.value
}

// The app's own page in Settings is where its notifications are.
actual fun openNotificationSettings() = openAppSettings()

actual fun askBrowserNotifications(done: (String) -> Unit) = Unit
