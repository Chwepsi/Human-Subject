package com.journal.bienetre.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.journal.bienetre.MainActivity
import com.journal.bienetre.R
import com.journal.bienetre.data.AutoBackupManager
import com.journal.bienetre.data.JournalDatabaseHelper
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.MorningCaptureLogic
import com.journal.bienetre.model.SmartReminderEstimate
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.widget.JournalMoodWidgetProvider
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * M1: Manages daily smart reminder notifications scheduled via AlarmManager.
 * Fires only when today's real entry is still unfilled, defaulting to the circular median of the
 * last 14 submission times (or 21:30 when no history exists).
 */
object DailyReminderManager {
  const val PREFS_NAME = "journal_prefs"
  const val KEY_REMINDER_ENABLED = "daily_reminder_enabled"
  const val KEY_REMINDER_MANUAL_MINUTES = "daily_reminder_manual_minutes"
  const val KEY_MORNING_SLEEP_ENABLED = "morning_sleep_reminder_enabled"
  const val KEY_MORNING_SLEEP_MINUTES = "morning_sleep_reminder_minutes"

  const val CHANNEL_ID = "daily_journal_reminder"
  const val CHANNEL_ID_MORNING = "morning_sleep_reminder"
  const val NOTIFICATION_ID = 2001
  const val NOTIFICATION_ID_MORNING = 2002

  const val ACTION_DAILY_ALARM = "com.journal.bienetre.action.DAILY_REMINDER_ALARM"
  const val ACTION_SNOOZE_ALARM = "com.journal.bienetre.action.DAILY_REMINDER_SNOOZE_ALARM"
  const val ACTION_SNOOZE_CLICKED = "com.journal.bienetre.action.DAILY_REMINDER_SNOOZE_CLICKED"
  const val ACTION_MORNING_SLEEP_ALARM = "com.journal.bienetre.action.MORNING_SLEEP_REMINDER_ALARM"
  const val ACTION_MORNING_SLEEP_RATE_PREFIX = "com.journal.bienetre.action.MORNING_SLEEP_RATE_"

  const val EXTRA_OPEN_TODAY_FROM_REMINDER = "open_today_from_reminder"
  const val EXTRA_MORNING_SLEEP_SCORE = "morning_sleep_score"

  private const val REQ_DAILY_ALARM = 4001
  private const val REQ_SNOOZE_ALARM = 4002
  private const val REQ_OPEN_APP = 4003
  private const val REQ_SNOOZE_ACTION = 4004
  private const val REQ_MORNING_ALARM = 4101
  private const val REQ_MORNING_OPEN = 4102
  private const val REQ_MORNING_RATE_BASE = 4110
  private const val ONE_HOUR_MS = 60L * 60L * 1000L

  fun isReminderEnabled(context: Context): Boolean {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_REMINDER_ENABLED, false)
  }

  fun setReminderEnabled(context: Context, enabled: Boolean) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_REMINDER_ENABLED, enabled).apply()
  }

  fun getManualReminderMinutes(context: Context): Int? {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getInt(KEY_REMINDER_MANUAL_MINUTES, -1)
    return raw.takeIf { it in 0..1439 }
  }

  fun setManualReminderMinutes(context: Context, minutesOfDay: Int?) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val stored = minutesOfDay?.coerceIn(0, 1439) ?: -1
    prefs.edit().putInt(KEY_REMINDER_MANUAL_MINUTES, stored).apply()
  }

  fun isMorningSleepReminderEnabled(context: Context): Boolean {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getBoolean(KEY_MORNING_SLEEP_ENABLED, false)
  }

  fun setMorningSleepReminderEnabled(context: Context, enabled: Boolean) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_MORNING_SLEEP_ENABLED, enabled).apply()
  }

  fun getMorningSleepReminderMinutes(context: Context): Int {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val raw =
      prefs.getInt(
        KEY_MORNING_SLEEP_MINUTES,
        MorningCaptureLogic.DEFAULT_MORNING_REMINDER_MINUTES,
      )
    return raw.coerceIn(0, 1439)
  }

  fun setMorningSleepReminderMinutes(context: Context, minutesOfDay: Int) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putInt(KEY_MORNING_SLEEP_MINUTES, minutesOfDay.coerceIn(0, 1439)).apply()
  }

  fun hasNotificationPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
      context,
      Manifest.permission.POST_NOTIFICATIONS,
    ) == PackageManager.PERMISSION_GRANTED
  }

  fun ensureNotificationChannel(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    val existing = nm.getNotificationChannel(CHANNEL_ID)
    if (existing != null) return
    val channel =
      NotificationChannel(
        CHANNEL_ID,
        "Rappel quotidien",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Rappel bienveillant lorsque votre journée n'est pas encore remplie"
      }
    nm.createNotificationChannel(channel)
  }

  fun syncSchedule(context: Context, entries: List<DailyEntry>? = null) {
    val appCtx = context.applicationContext
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

    if (!isReminderEnabled(appCtx) || !hasNotificationPermission(appCtx)) {
      cancelAllAlarms(appCtx, alarmManager)
      return
    }

    val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
    val resolvedEntries = entries ?: realDb.getAllEntries()
    val smartEstimate: SmartReminderEstimate =
      Sprint2RegularityLogic.computeSmartReminderTime(resolvedEntries)
    val targetMinutes = getManualReminderMinutes(appCtx) ?: smartEstimate.minutesOfDay

    val today = LocalDate.now()
    val todayFilled =
      if (entries != null) entries.any { it.date == today.toString() }
      else realDb.hasEntryForDate(today.toString())

    val now = ZonedDateTime.now(ZoneId.systemDefault())
    val hour = (targetMinutes / 60).coerceIn(0, 23)
    val minute = (targetMinutes % 60).coerceIn(0, 59)
    val todayTarget = today.atTime(hour, minute).atZone(now.zone)
    val nextTrigger =
      if (!todayFilled && todayTarget.isAfter(now.plusSeconds(5))) {
        todayTarget
      } else {
        today.plusDays(1).atTime(hour, minute).atZone(now.zone)
      }

    val intent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_DAILY_ALARM
      }
    val pi =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_DAILY_ALARM,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    scheduleAlarmAt(alarmManager, nextTrigger.toInstant().toEpochMilli(), pi)
  }

  fun onTodayEntrySaved(context: Context, entries: List<DailyEntry>? = null) {
    val appCtx = context.applicationContext
    NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID)
    NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID_MORNING)
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
    if (alarmManager != null) {
      cancelSnoozeAlarm(appCtx, alarmManager)
    }
    syncSchedule(appCtx, entries)
    syncMorningSchedule(appCtx)
  }

  fun dismissNotification(context: Context) {
    NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID)
  }

  fun dismissMorningNotification(context: Context) {
    NotificationManagerCompat.from(context.applicationContext).cancel(NOTIFICATION_ID_MORNING)
  }

  fun ensureMorningNotificationChannel(context: Context) {
    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
    if (nm.getNotificationChannel(CHANNEL_ID_MORNING) != null) return
    val channel =
      NotificationChannel(
        CHANNEL_ID_MORNING,
        "Micro-rappel matinal (sommeil)",
        NotificationManager.IMPORTANCE_DEFAULT,
      ).apply {
        description = "Notation en 1 tap de la qualité du sommeil au réveil dans le brouillon du jour"
      }
    nm.createNotificationChannel(channel)
  }

  fun syncMorningSchedule(context: Context) {
    val appCtx = context.applicationContext
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

    if (!isMorningSleepReminderEnabled(appCtx) || !hasNotificationPermission(appCtx)) {
      cancelMorningAlarm(appCtx, alarmManager)
      return
    }

    val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
    val today = LocalDate.now()
    val todayIso = today.toString()
    val todayEntry = realDb.getAllEntries().firstOrNull { it.date == todayIso }
    val todayDraft = realDb.getAllDrafts()[todayIso]
    val needsToday =
      todayEntry == null &&
        todayDraft?.values?.get("sommeil")?.toIntOrNull()?.takeIf { it in 1..5 } == null

    val targetMinutes = getMorningSleepReminderMinutes(appCtx)
    val now = ZonedDateTime.now(ZoneId.systemDefault())
    val hour = (targetMinutes / 60).coerceIn(0, 23)
    val minute = (targetMinutes % 60).coerceIn(0, 59)
    val todayTarget = today.atTime(hour, minute).atZone(now.zone)
    val nextTrigger =
      if (needsToday && todayTarget.isAfter(now.plusSeconds(5))) {
        todayTarget
      } else {
        today.plusDays(1).atTime(hour, minute).atZone(now.zone)
      }

    val intent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_MORNING_SLEEP_ALARM
      }
    val pi =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_MORNING_ALARM,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    scheduleAlarmAt(alarmManager, nextTrigger.toInstant().toEpochMilli(), pi)
  }

  fun showMorningSleepNotification(
    context: Context,
    forcePreview: Boolean = false,
  ): Boolean {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return false

    val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
    val todayIso = LocalDate.now().toString()
    if (!forcePreview) {
      val criteria = realDb.getAllCriteria()
      val todayEntry = realDb.getAllEntries().firstOrNull { it.date == todayIso }
      val todayDraft = realDb.getAllDrafts()[todayIso]
      if (!MorningCaptureLogic.shouldTriggerMorningSleepReminder(criteria, todayEntry, todayDraft)) {
        return false
      }
    }

    ensureMorningNotificationChannel(appCtx)

    val openIntent =
      Intent(appCtx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_TODAY_FROM_REMINDER, true)
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        appCtx,
        REQ_MORNING_OPEN,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val remoteViews = RemoteViews(appCtx.packageName, R.layout.notification_morning_sleep)
    val rateButtons =
      listOf(
        1 to R.id.notif_sleep_btn_1,
        2 to R.id.notif_sleep_btn_2,
        3 to R.id.notif_sleep_btn_3,
        4 to R.id.notif_sleep_btn_4,
        5 to R.id.notif_sleep_btn_5,
      )
    for ((score, viewId) in rateButtons) {
      val rateIntent =
        Intent(appCtx, DailyReminderReceiver::class.java).apply {
          action = "$ACTION_MORNING_SLEEP_RATE_PREFIX$score"
          putExtra(EXTRA_MORNING_SLEEP_SCORE, score)
        }
      val ratePi =
        PendingIntent.getBroadcast(
          appCtx,
          REQ_MORNING_RATE_BASE + score,
          rateIntent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      remoteViews.setOnClickPendingIntent(viewId, ratePi)
    }

    val notification =
      NotificationCompat.Builder(appCtx, CHANNEL_ID_MORNING)
        .setSmallIcon(R.drawable.ic_notification_journal)
        .setContentTitle("Au réveil : sommeil réparateur ?")
        .setContentText("Notez de 1 à 5 directement dans le brouillon du jour.")
        .setStyle(NotificationCompat.DecoratedCustomViewStyle())
        .setCustomContentView(remoteViews)
        .setCustomBigContentView(remoteViews)
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setAutoCancel(true)
        .setContentIntent(openPendingIntent)
        .build()

    return runCatching {
      NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID_MORNING, notification)
      true
    }.getOrDefault(false)
  }

  fun recordMorningSleepScoreInline(context: Context, score: Int) {
    if (score !in 1..5) return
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
    dismissMorningNotification(appCtx)
    syncMorningSchedule(appCtx)
    JournalMoodWidgetProvider.refreshAllWidgets(appCtx)
  }

  private fun cancelMorningAlarm(context: Context, alarmManager: AlarmManager) {
    val morningIntent =
      Intent(context, DailyReminderReceiver::class.java).apply { action = ACTION_MORNING_SLEEP_ALARM }
    PendingIntent.getBroadcast(
      context,
      REQ_MORNING_ALARM,
      morningIntent,
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )?.let { alarmManager.cancel(it) }
  }

  fun scheduleSnoozeOneHour(context: Context) {
    val appCtx = context.applicationContext
    NotificationManagerCompat.from(appCtx).cancel(NOTIFICATION_ID)
    if (!isReminderEnabled(appCtx) || !hasNotificationPermission(appCtx)) return
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val intent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_SNOOZE_ALARM
      }
    val pi =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_SNOOZE_ALARM,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
    scheduleAlarmAt(alarmManager, System.currentTimeMillis() + ONE_HOUR_MS, pi)
  }

  fun showReminderNotificationIfUnfilled(
    context: Context,
    forcePreview: Boolean = false,
  ): Boolean {
    val appCtx = context.applicationContext
    if (!hasNotificationPermission(appCtx)) return false

    val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
    val todayIso = LocalDate.now().toString()
    if (!forcePreview && realDb.hasEntryForDate(todayIso)) {
      return false
    }

    ensureNotificationChannel(appCtx)
    val entries = realDb.getAllEntries()
    val streak =
      Sprint2RegularityLogic.computeBenevolentStreak(entries.associateBy { it.date })

    val openIntent =
      Intent(appCtx, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(EXTRA_OPEN_TODAY_FROM_REMINDER, true)
        putExtra(JournalMoodWidgetProvider.EXTRA_OPEN_EXPRESS_MODE, true)
      }
    val openPendingIntent =
      PendingIntent.getActivity(
        appCtx,
        REQ_OPEN_APP,
        openIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val snoozeIntent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_SNOOZE_CLICKED
      }
    val snoozePendingIntent =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_SNOOZE_ACTION,
        snoozeIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    val bodyText =
      if (streak.currentStreakDays > 0) {
        "Prenez 10 s pour noter votre journée · 🔥 Série en cours : ${streak.currentStreakDays} jour(s)"
      } else {
        "Prenez 10 s pour noter votre journée et suivre vos leviers de bien-être."
      }

    val notification =
      NotificationCompat.Builder(appCtx, CHANNEL_ID)
        .setSmallIcon(R.drawable.ic_notification_journal)
        .setContentTitle("Votre bilan du jour vous attend")
        .setContentText(bodyText)
        .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        .setCategory(NotificationCompat.CATEGORY_REMINDER)
        .setAutoCancel(true)
        .setContentIntent(openPendingIntent)
        .addAction(0, "Remplir (10 s)", openPendingIntent)
        .addAction(0, "Plus tard", snoozePendingIntent)
        .build()

    return runCatching {
      NotificationManagerCompat.from(appCtx).notify(NOTIFICATION_ID, notification)
      true
    }.getOrDefault(false)
  }

  fun formatMinutesClock(minutesOfDay: Int): String {
    val norm = ((minutesOfDay % 1440) + 1440) % 1440
    return String.format(Locale.ROOT, "%02dh%02d", norm / 60, norm % 60)
  }

  private fun scheduleAlarmAt(
    alarmManager: AlarmManager,
    triggerAtMillis: Long,
    pendingIntent: PendingIntent,
  ) {
    val canExact =
      Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
    if (canExact) {
      val exactResult = runCatching {
        alarmManager.setExactAndAllowWhileIdle(
          AlarmManager.RTC_WAKEUP,
          triggerAtMillis,
          pendingIntent,
        )
      }
      if (exactResult.isSuccess) return
    }
    runCatching {
      alarmManager.setAndAllowWhileIdle(
        AlarmManager.RTC_WAKEUP,
        triggerAtMillis,
        pendingIntent,
      )
    }
  }

  private fun cancelAllAlarms(context: Context, alarmManager: AlarmManager) {
    val dailyIntent =
      Intent(context, DailyReminderReceiver::class.java).apply { action = ACTION_DAILY_ALARM }
    PendingIntent.getBroadcast(
      context,
      REQ_DAILY_ALARM,
      dailyIntent,
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )?.let { alarmManager.cancel(it) }
    cancelSnoozeAlarm(context, alarmManager)
  }

  private fun cancelSnoozeAlarm(context: Context, alarmManager: AlarmManager) {
    val snoozeIntent =
      Intent(context, DailyReminderReceiver::class.java).apply { action = ACTION_SNOOZE_ALARM }
    PendingIntent.getBroadcast(
      context,
      REQ_SNOOZE_ALARM,
      snoozeIntent,
      PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    )?.let { alarmManager.cancel(it) }
  }
}

class DailyReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    val action = intent?.action ?: return
    when (action) {
      DailyReminderManager.ACTION_DAILY_ALARM -> {
        if (DailyReminderManager.isReminderEnabled(context)) {
          DailyReminderManager.showReminderNotificationIfUnfilled(context)
          DailyReminderManager.syncSchedule(context)
        }
      }
      DailyReminderManager.ACTION_SNOOZE_CLICKED -> {
        DailyReminderManager.scheduleSnoozeOneHour(context)
      }
      DailyReminderManager.ACTION_SNOOZE_ALARM -> {
        if (DailyReminderManager.isReminderEnabled(context)) {
          DailyReminderManager.showReminderNotificationIfUnfilled(context)
        }
      }
      DailyReminderManager.ACTION_MORNING_SLEEP_ALARM -> {
        if (DailyReminderManager.isMorningSleepReminderEnabled(context)) {
          DailyReminderManager.showMorningSleepNotification(context)
          DailyReminderManager.syncMorningSchedule(context)
        }
      }
      WeeklyDigestManager.ACTION_WEEKLY_DIGEST_ALARM -> {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
          try {
            WeeklyDigestManager.showWeeklyDigestNotification(context)
            WeeklyDigestManager.syncSchedule(context)
          } finally {
            pendingResult.finish()
          }
        }
      }
      AutoBackupManager.ACTION_WEEKLY_BACKUP_ALARM -> {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
          try {
            val prefs =
              context.applicationContext.getSharedPreferences(
                DailyReminderManager.PREFS_NAME,
                Context.MODE_PRIVATE,
              )
            val delimiter =
              prefs.getString("csv_delimiter", null)?.let {
                runCatching { CsvDelimiter.valueOf(it) }.getOrNull()
              } ?: CsvDelimiter.COMMA
            val includeMeta = prefs.getBoolean("csv_include_metadata", false)
            if (AutoBackupManager.getStatus(context).enabled) {
              AutoBackupManager.performBackupNow(context, delimiter, includeMeta)
            }
            AutoBackupManager.syncSchedule(context)
          } finally {
            pendingResult.finish()
          }
        }
      }
      Intent.ACTION_BOOT_COMPLETED,
      Intent.ACTION_MY_PACKAGE_REPLACED,
      Intent.ACTION_TIME_CHANGED,
      Intent.ACTION_TIMEZONE_CHANGED -> {
        DailyReminderManager.syncSchedule(context)
        DailyReminderManager.syncMorningSchedule(context)
        WeeklyDigestManager.syncSchedule(context)
        AutoBackupManager.syncSchedule(context)
        JournalMoodWidgetProvider.refreshAllWidgets(context)
      }
      else -> {
        if (action.startsWith(DailyReminderManager.ACTION_MORNING_SLEEP_RATE_PREFIX)) {
          val score =
            intent.getIntExtra(DailyReminderManager.EXTRA_MORNING_SLEEP_SCORE, -1)
              .takeIf { it in 1..5 }
              ?: action.removePrefix(DailyReminderManager.ACTION_MORNING_SLEEP_RATE_PREFIX)
                .toIntOrNull()
                ?.takeIf { it in 1..5 }
          if (score != null) {
            DailyReminderManager.recordMorningSleepScoreInline(context, score)
          }
        }
      }
    }
  }
}
