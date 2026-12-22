package uz.applock.premium.service

import android.app.AppOpsManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uz.applock.premium.App
import uz.applock.premium.LockActivity

object Permissions {
    @Suppress("DEPRECATION")
    fun usage(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        return ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }
}

/** Watches which app is in the foreground and shows the lock screen over locked ones. */
class MonitorService : Service() {
    private val scope: CoroutineScope = MainScope()
    private var running = false
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            (application as App).container.decider.reset()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("monitor", "Ilova himoyasi", NotificationManager.IMPORTANCE_LOW)
        )
        ContextCompat.registerReceiver(
            this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = Notification.Builder(this, "monitor")
            .setContentTitle("AppLock Premium")
            .setContentText("Ilovalar himoyalangan")
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, notification)
        }
        if (!running) {
            running = true
            scope.launch(Dispatchers.Default) { watch() }
        }
        return START_STICKY
    }

    private suspend fun watch() {
        val container = (application as App).container
        val usage = getSystemService(UsageStatsManager::class.java)
        val power = getSystemService(PowerManager::class.java)
        var since = System.currentTimeMillis()
        while (true) {
            if (power.isInteractive) {
                val now = System.currentTimeMillis()
                val events = usage.queryEvents(since, now)
                val event = UsageEvents.Event()
                var show: String? = null
                while (events.hasNextEvent()) {
                    events.getNextEvent(event)
                    // value 1 is ACTIVITY_RESUMED (MOVE_TO_FOREGROUND on older versions)
                    if (event.eventType == 1) {
                        val pkg = event.packageName
                        show = if (container.decider.onForeground(pkg, container.lockedApps.packages.value)) pkg
                        else if (pkg == packageName) show else null
                        since = event.timeStamp + 1
                    }
                }
                if (show != null && Settings.canDrawOverlays(this)) {
                    startActivity(
                        Intent(this, LockActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            .putExtra(LockActivity.EXTRA_PACKAGE, show)
                    )
                }
                // Events can be written late, so never skip more than a few seconds back.
                since = maxOf(since, now - 3_000)
            }
            delay(350)
        }
    }

    override fun onDestroy() {
        unregisterReceiver(screenOff)
        scope.cancel()
        super.onDestroy()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val container = (context.applicationContext as App).container
        if (container.lockedApps.packages.value.isNotEmpty() && Permissions.usage(context)) {
            ContextCompat.startForegroundService(context, Intent(context, MonitorService::class.java))
        }
    }
}
