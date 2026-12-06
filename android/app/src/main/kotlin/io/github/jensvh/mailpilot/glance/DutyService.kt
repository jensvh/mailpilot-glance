package io.github.jensvh.mailpilot.glance

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.github.jensvh.mailpilot.glance.support.Log

/**
 * Keeps the app running while on duty, with the screen off and the phone in a pocket: Android's stand-in for the
 * iPhone's background audio and Bluetooth modes. One quiet notification, "On duty", that opens the app. It does no
 * work itself; `OnDuty` does, on the main thread, while this keeps the process alive.
 */
class DutyService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, "On duty", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shown while Glance keeps the link with MailPilot and the glasses."
                    setShowBadge(false)
                }
            )
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_duty)
            .setContentTitle("On duty")
            .setContentText("Cards come to the glasses and are read out.")
            .setContentIntent(open)
            .setOngoing(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .build()
        // The microphone type only when it may be used: Android refuses it otherwise.
        val mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val bluetooth = checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        var types = 0
        if (mic) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        if (bluetooth) types = types or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
        runCatching {
            if (types == 0) startForeground(ID, notification) else startForeground(ID, notification, types)
        }.onFailure {
            Log.say("on duty: the service couldn't start (${it.message})")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Swiped away from the recent apps: let go of the glasses and the headset link at once. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        (application as? GlanceApp)?.duty?.shutdownNow()
        stopSelf()
    }

    companion object {
        private const val CHANNEL = "duty"
        private const val ID = 1

        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, DutyService::class.java)) }
                .onFailure { Log.say("on duty: the service couldn't start (${it.message})") }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DutyService::class.java))
        }
    }
}
