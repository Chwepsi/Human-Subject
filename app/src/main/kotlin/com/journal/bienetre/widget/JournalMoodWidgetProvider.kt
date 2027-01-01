package com.journal.bienetre.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.journal.bienetre.MainActivity
import com.journal.bienetre.R
import com.journal.bienetre.data.JournalDatabaseHelper
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import java.time.LocalDate

/**
 * M3: Home screen widget ("Comment s'est passée ta journée ?" 😞 🙁 😐 🙂 😄)
 * with current streak badge. Tapping an emoji pre-fills today's satisfaction score
 * and launches Express Mode directly at question 2.
 */
class JournalMoodWidgetProvider : AppWidgetProvider() {
  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    for (appWidgetId in appWidgetIds) {
      updateAppWidget(context, appWidgetManager, appWidgetId)
    }
  }

  companion object {
    const val ACTION_OPEN_EXPRESS_TODAY = "com.journal.bienetre.action.OPEN_EXPRESS_TODAY"
    const val EXTRA_OPEN_EXPRESS_MODE = "open_express_mode"
    const val EXTRA_WIDGET_SATISFACTION_SCORE = "widget_satisfaction_score"
    const val EXTRA_LAUNCH_ENTRY_MODE = "launch_entry_mode"

    private const val REQ_HEADER = 6100

    fun refreshAllWidgets(context: Context) {
      val appCtx = context.applicationContext
      val manager = AppWidgetManager.getInstance(appCtx) ?: return
      val component = ComponentName(appCtx, JournalMoodWidgetProvider::class.java)
      val ids = manager.getAppWidgetIds(component)
      if (ids.isEmpty()) return
      for (id in ids) {
        updateAppWidget(appCtx, manager, id)
      }
    }

    private fun updateAppWidget(
      context: Context,
      appWidgetManager: AppWidgetManager,
      appWidgetId: Int,
    ) {
      val views = RemoteViews(context.packageName, R.layout.widget_journal_mood)
      val db = JournalDatabaseHelper(context.applicationContext, JournalDatabaseHelper.REAL_DB_NAME)
      val entriesByDate = db.getAllEntries().associateBy { it.date }
      val today = LocalDate.now()
      val todayEntry = entriesByDate[today.toString()]
      val todaySatisfaction = todayEntry?.values?.get("satisfaction")?.toIntOrNull()?.takeIf { it in 1..5 }
      val streak = Sprint2RegularityLogic.computeBenevolentStreak(entriesByDate, today)

      val titleText =
        if (todaySatisfaction != null) {
          val emoji = Sprint3ZeroFrictionLogic.scaleEmoji(todaySatisfaction)
          "Aujourd'hui : $emoji $todaySatisfaction/5 · Modifier"
        } else {
          "Comment s'est passée ta journée ?"
        }
      views.setTextViewText(R.id.widget_title, titleText)

      if (streak.currentStreakDays > 0) {
        views.setViewVisibility(R.id.widget_streak, View.VISIBLE)
        views.setTextViewText(R.id.widget_streak, "🔥 ${streak.currentStreakDays} j")
      } else {
        views.setViewVisibility(R.id.widget_streak, View.GONE)
      }

      val headerIntent =
        Intent(context, MainActivity::class.java).apply {
          action = ACTION_OPEN_EXPRESS_TODAY
          flags =
            Intent.FLAG_ACTIVITY_NEW_TASK or
              Intent.FLAG_ACTIVITY_CLEAR_TOP or
              Intent.FLAG_ACTIVITY_SINGLE_TOP
          putExtra(EXTRA_OPEN_EXPRESS_MODE, true)
          putExtra(EXTRA_LAUNCH_ENTRY_MODE, EntryMode.WIDGET.wireValue)
        }
      val headerPi =
        PendingIntent.getActivity(
          context,
          REQ_HEADER,
          headerIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      views.setOnClickPendingIntent(R.id.widget_header, headerPi)

      val buttonIds =
        listOf(
          1 to R.id.widget_btn_1,
          2 to R.id.widget_btn_2,
          3 to R.id.widget_btn_3,
          4 to R.id.widget_btn_4,
          5 to R.id.widget_btn_5,
        )

      for ((score, viewId) in buttonIds) {
        val intent =
          Intent(context, MainActivity::class.java).apply {
            // Unique action per button so PendingIntent extras never collide across scores
            action = "com.journal.bienetre.action.WIDGET_SCORE_$score"
            flags =
              Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_EXPRESS_MODE, true)
            putExtra(EXTRA_WIDGET_SATISFACTION_SCORE, score)
            putExtra(EXTRA_LAUNCH_ENTRY_MODE, EntryMode.WIDGET.wireValue)
          }
        val pi =
          PendingIntent.getActivity(
            context,
            REQ_HEADER + score,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
          )
        views.setOnClickPendingIntent(viewId, pi)
      }

      appWidgetManager.updateAppWidget(appWidgetId, views)
    }
  }
}
