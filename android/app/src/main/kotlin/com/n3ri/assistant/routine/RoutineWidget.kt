package com.n3ri.assistant.routine

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import com.n3ri.assistant.MainActivity
import com.n3ri.assistant.R
import com.n3ri.assistant.ui.FIELD_COLORS
import com.n3ri.assistant.ui.isEvening
import com.n3ri.assistant.ui.textOn
import java.time.LocalTime

/** Color fields on the home screen, one for each routine that the owner chose. Android updates it each 30 minutes. */
class RoutineWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = ids.forEach { manager.updateAppWidget(it, views(context)) }

    companion object {
        private const val MAX_FIELDS = 6

        fun update(context: Context) =
            AppWidgetManager.getInstance(context).updateAppWidget(ComponentName(context, RoutineWidget::class.java), views(context))

        private fun views(context: Context): RemoteViews {
            val widget = RemoteViews(context.packageName, R.layout.widget)
            widget.removeAllViews(R.id.fields)
            val evening = isEvening(LocalTime.now())
            val shown = Routines.of(context).all.filter { it.inWidget }.take(MAX_FIELDS)
            shown.forEachIndexed { index, routine ->
                widget.addView(R.id.fields, field(context, index, evening, routine.name, Routines.start(context, routine)))
            }
            if (shown.isEmpty()) {
                val open = PendingIntent.getActivity(context, 4, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
                widget.addView(R.id.fields, field(context, 0, evening, context.getString(R.string.widget_empty), open))
            }
            return widget
        }

        private fun field(context: Context, index: Int, evening: Boolean, text: String, tap: PendingIntent): RemoteViews {
            val color = FIELD_COLORS[index % FIELD_COLORS.size].let { if (evening) it.evening else it.day }
            return RemoteViews(context.packageName, R.layout.widget_field).apply {
                setTextViewText(R.id.field, text)
                setTextColor(R.id.field, textOn(color).toArgb())
                setInt(R.id.field, "setBackgroundColor", color.toArgb())
                setOnClickPendingIntent(R.id.field, tap)
            }
        }
    }
}
