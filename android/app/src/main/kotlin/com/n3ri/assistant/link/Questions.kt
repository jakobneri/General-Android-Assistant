package com.n3ri.assistant.link

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import com.n3ri.assistant.MainActivity
import com.n3ri.assistant.R

class Question(val id: String, val title: String, val text: String, internal val answer: (Boolean) -> Unit)

internal fun fitsNotice(text: String) = text.length <= 300 && text.lines().size <= 6

/** Yes-or-no questions to the owner. They show in the app and as a notification. A lock screen needs an unlock first. */
object Questions {
    private const val CHANNEL = "questions"
    private const val TAG = "question"
    private val main = Handler(Looper.getMainLooper())
    val open = mutableStateListOf<Question>()

    fun ask(context: Context, question: Question, limitMs: Long) = main.post {
        open += question
        notify(context, question, limitMs)
        main.postDelayed({ if (open.remove(question)) manager(context).cancel(TAG, question.id.hashCode()) }, limitMs)
    }

    /** Main thread only. */
    fun answer(context: Context, id: String, yes: Boolean) {
        val question = open.find { it.id == id } ?: return
        open.remove(question)
        manager(context).cancel(TAG, id.hashCode())
        question.answer(yes)
    }

    private fun notify(context: Context, question: Question, limitMs: Long) {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        manager(context).createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.channel_questions), NotificationManager.IMPORTANCE_HIGH),
        )
        val app = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Android cuts a long text, and nobody should say yes to a text that is not visible.
        val whole = fitsNotice(question.text)
        manager(context).notify(
            TAG, question.id.hashCode(),
            Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_notice)
                .setContentTitle(question.title)
                .setContentText(if (whole) question.text else context.getString(R.string.question_long))
                .apply { if (whole) setStyle(Notification.BigTextStyle().bigText(question.text)) }
                .setContentIntent(app)
                .setTimeoutAfter(limitMs)
                .apply { if (whole) addAction(action(context, question.id, true)) }
                .addAction(action(context, question.id, false))
                .build(),
        )
    }

    private fun action(context: Context, id: String, yes: Boolean): Notification.Action {
        val intent = Intent(context, Receiver::class.java).putExtra("id", id).putExtra("yes", yes)
        val pending = PendingIntent.getBroadcast(
            context, id.hashCode() * 2 + if (yes) 1 else 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Action.Builder(null, context.getString(if (yes) R.string.allow else R.string.refuse), pending)
            .setAuthenticationRequired(true)
            .build()
    }

    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)

    class Receiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) =
            answer(context, intent.getStringExtra("id").orEmpty(), intent.getBooleanExtra("yes", false))
    }
}
