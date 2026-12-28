package com.ptichka.client.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

sealed interface SessionInstallEvent {
    data object PendingUserAction : SessionInstallEvent
    data object Succeeded : SessionInstallEvent
    data class Failed(val message: String) : SessionInstallEvent
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmIntent != null) {
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(confirmIntent) }
                }
                _events.tryEmit(SessionInstallEvent.PendingUserAction)
            }

            PackageInstaller.STATUS_SUCCESS -> {
                _events.tryEmit(SessionInstallEvent.Succeeded)
            }

            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?: "Install failed (status $status)"
                _events.tryEmit(SessionInstallEvent.Failed(msg))
            }
        }
    }

    companion object {
        const val ACTION_INSTALL_SESSION_RESULT = "com.ptichka.client.ACTION_INSTALL_SESSION_RESULT"

        private val _events = MutableSharedFlow<SessionInstallEvent>(extraBufferCapacity = 8)
        val events: SharedFlow<SessionInstallEvent> = _events.asSharedFlow()
    }
}
