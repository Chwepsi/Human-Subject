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
import com.journal.bienetre.model.MorningCaptureLogic
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.WidgetCaptureMode
import com.journal.bienetre.notifications.DailyReminderManager
import java.time.LocalDate
import java.time.LocalTime

/**
 * Adaptive home screen widget (M3 + Lot 3 #10):
 * - Before 11:00, if subjective sleep quality (`sommeil`) is tracked and today's entry is not
 *   yet saved, proposes a 1-tap morning sleep capture directly into today's draft (zero Peak-End
 *   bias from evening mood).
 * - Otherwise / after 17:00, proposes 1-tap satisfaction ("Comment s'est passée ta journée ?")
 *   and launches Express Mode.
 */
class JournalMoodWidgetProvider : AppWidgetProvider() {
  override fun onReceive(context: Context, intent: Intent) {
    val action = intent.action
    if (action != null && action.startsWith(ACTION_WIDGET_MORNING_SLEEP_PREFIX)) {
      val score =
        intent.getIntExtra(EXTRA_WIDGET_MORNING_SLEEP_SCORE, -1).takeIf { it in 1..5 }
          ?: action.removePrefix(ACTION_WIDGET_MORNING_SLEEP_PREFIX).toIntOrNull()?.takeIf { it in 1..5 }
      if (score != null) {
        val appCtx = context.applicationContext
        val db = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
        val todayIso = LocalDate.now().toString()
        val existingDraft = db.getAllDrafts()[todayIso]
        val updatedDraft =
          MorningCaptureLogic.mergeMorningSleepIntoDraft(
            dateIso = todayIso,
            score = score,
            existingDraft = existingDraft,
          )
        db.saveDraft(updatedDraft)
        DailyReminderManager.dismissMorningNotification(appCtx)
        DailyReminderManager.syncMorningSchedule(appCtx)
        refreshAllWidgets(appCtx)
      }
      return
    }
    super.onReceive(context, intent)
  }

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
    const val ACTION_WIDGET_MORNING_SLEEP_PREFIX = "com.journal.bienetre.action.WIDGET_MORNING_SLEEP_"
    const val EXTRA_OPEN_EXPRESS_MODE = "open_express_mode"
    const val EXTRA_WIDGET_SATISFACTION_SCORE = "widget_satisfaction_score"
    const val EXTRA_WIDGET_MORNING_SLEEP_SCORE = "widget_morning_sleep_score"
    const val EXTRA_LAUNCH_ENTRY_MODE = "launch_entry_mode"

    private const val REQ_HEADER = 6100
    private const val REQ_MORNING_SLEEP_BASE = 6200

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
      val criteria = db.getAllCriteria()
      val entriesByDate = db.getAllEntries().associateBy { it.date }
      val draftsByDate = db.getAllDrafts()
      val today = LocalDate.now()
      val todayIso = today.toString()
      val todayEntry = entriesByDate[todayIso]
      val todayDraft = draftsByDate[todayIso]
      val streak = Sprint2RegularityLogic.computeBenevolentStreak(entriesByDate, today)

      val widgetState =
        MorningCaptureLogic.resolveAdaptiveWidgetState(
          hourOfDay = LocalTime.now().hour,
          criteria = criteria,
          todayEntry = todayEntry,
          todayDraft = todayDraft,
        )
      views.setTextViewText(R.id.widget_title, widgetState.titleText)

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

      val isMorningSleepMode =
        widgetState.mode == WidgetCaptureMode.MORNING_SLEEP ||
          widgetState.mode == WidgetCaptureMode.MORNING_SLEEP_RECORDED

      for ((score, viewId) in buttonIds) {
        val pi =
          if (isMorningSleepMode) {
            val broadcastIntent =
              Intent(context, JournalMoodWidgetProvider::class.java).apply {
                action = "$ACTION_WIDGET_MORNING_SLEEP_PREFIX$score"
                putExtra(EXTRA_WIDGET_MORNING_SLEEP_SCORE, score)
              }
            PendingIntent.getBroadcast(
              context,
              REQ_MORNING_SLEEP_BASE + score,
              broadcastIntent,
              PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
          } else {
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
            PendingIntent.getActivity(
              context,
              REQ_HEADER + score,
              intent,
              PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
          }
        views.setOnClickPendingIntent(viewId, pi)
      }

      appWidgetManager.updateAppWidget(appWidgetId, views)
    }
  }
}
