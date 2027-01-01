package com.journal.bienetre.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.journal.bienetre.MainActivity
import com.journal.bienetre.R
import com.journal.bienetre.data.JournalDatabaseHelper
import com.journal.bienetre.model.WeeklyDigestLogic
import java.time.LocalDate
import java.time.ZonedDateTime

/**
 * M11: Weekly Sunday evening summary notification (days filled, best day, key lever).
 */
object WeeklyDigestManager {
  const val PREFS_NAME = "journal_prefs"
  const val KEY_WEEKLY_DIGEST_ENABLED = "weekly_digest_enabled"

  const val CHANNEL_ID = "weekly_journal_digest"
  const val NOTIFICATION_ID = 2002

  const val ACTION_WEEKLY_DIGEST_ALARM = "com.journal.bienetre.action.WEEKLY_DIGEST_ALARM"
  const val EXTRA_OPEN_WEEKLY_DIGEST = "open_weekly_digest"

  private const val REQ_WEEKLY_ALARM = 4010
  private const val REQ_OPEN_DIGEST = 4011

  fun isEnabled(context: Context): Boolean {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_WEEKLY_DIGEST_ENABLED, false)
  }

  fun setEnabled(context: Context, enabled: Boolean) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_WEEKLY_DIGEST_ENABLED, enabled).apply()
  }

  fun ensureChannel(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (nm.getNotificationChannel(CHANNEL_ID) != null) return
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        "Bilan hebdomadaire",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Résumé du dimanche soir : jours remplis, meilleure journée et levier clé"
      }
    nm.createNotificationChannel(channel)
  }

  fun syncSchedule(context: Context) {
    val appCtx = context.applicationContext
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

    val intent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_WEEKLY_DIGEST_ALARM
      }

    if (!isEnabled(appCtx) || !DailyReminderManager.hasNotificationPermission(appCtx)) {
      PendingIntent.getBroadcast(
        appCtx,
        REQ_WEEKLY_ALARM,
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )?.let { alarmManager.cancel(it) }
      return
    }

    val nextTrigger = WeeklyDigestLogic.computeNextSundayEvening(ZonedDateTime.now())
    val pi =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_WEEKLY_ALARM,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    val triggerMs = nextTrigger.toInstant().toEpochMilli()
    val canExact =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    if (canExact) {
      val exactResult = runCatching {
        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
      }
      if (exactResult.isSuccess) return
    }
    runCatching {
      alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMs, pi)
    }
  }

  fun showWeeklyDigestNotification(
    context: Context,
    forcePreview: Boolean = false,
  ): Boolean {
    val appCtx = context.applicationContext
    if (!DailyReminderManager.hasNotificationPermission(appCtx)) return false
    if (!forcePreview && !isEnabled(appCtx)) return false

    val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
    val criteria = realDb.getAllCriteria()
    val entries = realDb.getAllEntries()
    val summary = WeeklyDigestLogic.computeWeeklyDigest(criteria, entries, LocalDate.now())

    ensureChannel(appCtx)

    val openIntent =
      Intent(appCtx, MainActivity::class.java).apply {
        flags =
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_WEEKLY_DIGEST, true)
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        appCtx,
        REQ_OPEN_DIGEST,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val notification =
      NotificationCompat.Builder(appCtx, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification_journal)
        .setContentTitle(summary.notificationTitle)
        .setContentText(summary.notificationBody)
        .setStyle(NotificationCompat.BigTextStyle().bigText(summary.notificationBody))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setAutoCancel(true)
        .setContentIntent(openPendingIntent)
        .build()

    return runCatching {
      NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID, notification)
      true
    }.getOrDefault(false)
  }
}
