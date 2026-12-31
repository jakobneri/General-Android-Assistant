package com.n3ri.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import com.n3ri.assistant.car.UnlockActivity
import com.n3ri.assistant.wake.WakeWordService

object Notices {
    const val LISTENING = 1
    private const val CAR = 2
    private const val WAKE_OFF = 3
    private const val QUIET = "quiet"
    private const val URGENT = "urgent"

    fun listening(context: Context, text: String): Notification {
        channels(context)
        val stop = PendingIntent.getService(
            context, 0, Intent(context, WakeWordService::class.java).setAction(WakeWordService.ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(context, QUIET)
            .setSmallIcon(R.drawable.ic_notice)
            .setContentTitle(context.getString(R.string.notice_listening))
            .setContentText(text)
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, context.getString(R.string.stop), stop).build())
            .build()
    }

    /** Android's page for the listening notice only. The service goes on when the owner turns the notice off. */
    fun listeningSettings(context: Context): Intent {
        channels(context)
        return Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, QUIET)
    }

    fun askUnlock(context: Context) {
        val open = PendingIntent.getActivity(
            context, 1, Intent(context, UnlockActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        post(context, CAR, R.string.notice_car_title, context.getString(R.string.notice_car_text), open)
    }

    fun carProblem(context: Context, text: String) =
        post(context, CAR, R.string.notice_car_problem, text, openApp(context))

    fun clearCar(context: Context) = manager(context).cancel(CAR)

    /** Android does not let an app open the microphone from the background after a restart. */
    fun wakeOff(context: Context) =
        post(context, WAKE_OFF, R.string.notice_wake_off, context.getString(R.string.notice_wake_off_text), openApp(context))

    fun clearWakeOff(context: Context) = manager(context).cancel(WAKE_OFF)

    private fun post(context: Context, id: Int, title: Int, text: String, intent: PendingIntent) {
        channels(context)
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        manager(context).notify(
            id,
            Notification.Builder(context, URGENT)
                .setSmallIcon(R.drawable.ic_notice)
                .setContentTitle(context.getString(title))
                .setContentText(text)
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(intent)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build(),
        )
    }

    private fun openApp(context: Context) = PendingIntent.getActivity(
        context, 2, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE,
    )

    private fun channels(context: Context) = manager(context).createNotificationChannels(
        listOf(
            NotificationChannel(QUIET, context.getString(R.string.channel_quiet), NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(URGENT, context.getString(R.string.channel_urgent), NotificationManager.IMPORTANCE_HIGH),
        ),
    )

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
}
