package info.skyblond.nsp.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import info.skyblond.nsp.MainActivity
import info.skyblond.nsp.R

/** Action buttons the foreground notification can show. */
enum class NotificationCommand {
    Disconnect,
    DisableGps
}

/** Strings and actions for one foreground notification state. */
data class NotificationContent(
    val title: String,
    val text: String?,
    val commands: List<NotificationCommand>
)

/** Builds and updates the foreground-service notification. */
object NotificationHelper {
    const val CHANNEL_ID = "camera_connection_channel"
    const val NOTIFICATION_ID = 1
    const val ACTION_DISCONNECT = "info.skyblond.nsp.DISCONNECT"
    const val ACTION_DISABLE_GPS = "info.skyblond.nsp.DISABLE_GPS"

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notification_channel_description)
            }
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    fun build(context: Context, content: NotificationContent): Notification {
        val contentIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setContentTitle(content.title)
            .setContentText(content.text)
            .setSmallIcon(R.drawable.ic_stat_location)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
        content.commands.forEach { command ->
            val action = when (command) {
                NotificationCommand.Disconnect -> ACTION_DISCONNECT
                NotificationCommand.DisableGps -> ACTION_DISABLE_GPS
            }
            val label = when (command) {
                NotificationCommand.Disconnect -> R.string.action_disconnect
                NotificationCommand.DisableGps -> R.string.action_turn_off_gps
            }
            val actionIntent = PendingIntent.getService(
                context,
                command.ordinal,
                Intent(context, CameraConnectionService::class.java).apply {
                    this.action = action
                },
                PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(
                R.drawable.ic_stat_location,
                context.getString(label),
                actionIntent
            )
        }
        return builder.build()
    }

    fun update(context: Context, content: NotificationContent) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, build(context, content))
    }
}
