package com.journal.bienetre.widget

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.journal.bienetre.MainActivity
import com.journal.bienetre.data.JournalDatabaseHelper
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.Sprint2RegularityLogic
import java.time.LocalDate

/**
 * M3: Quick Settings Tile for launching today's Express Mode from the notification shade.
 */
class JournalQuickSettingsTileService : TileService() {
  override fun onStartListening() {
    super.onStartListening()
    val tile = qsTile ?: return
    val db = JournalDatabaseHelper(applicationContext, JournalDatabaseHelper.REAL_DB_NAME)
    val today = LocalDate.now()
    val entriesByDate = db.getAllEntries().associateBy { it.date }
    val todayFilled = today.toString() in entriesByDate
    val streak = Sprint2RegularityLogic.computeBenevolentStreak(entriesByDate, today)

    tile.label = "Journal"
    tile.subtitle =
      when {
        todayFilled && streak.currentStreakDays > 0 -> "Fait ✓ · 🔥 ${streak.currentStreakDays}j"
        todayFilled -> "Fait ✓"
        streak.currentStreakDays > 0 -> "Remplir (10 s) · 🔥 ${streak.currentStreakDays}j"
        else -> "Remplir (10 s)"
      }
    tile.state = if (todayFilled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
    tile.updateTile()
  }

  override fun onClick() {
    super.onClick()
    val intent =
      Intent(this, MainActivity::class.java).apply {
        action = JournalMoodWidgetProvider.ACTION_OPEN_EXPRESS_TODAY
        flags =
          Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(JournalMoodWidgetProvider.EXTRA_OPEN_EXPRESS_MODE, true)
        putExtra(JournalMoodWidgetProvider.EXTRA_LAUNCH_ENTRY_MODE, EntryMode.EXPRESS.wireValue)
      }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      val pi =
        PendingIntent.getActivity(
          this,
          6201,
          intent,
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
      startActivityAndCollapse(pi)
    } else {
      @Suppress("DEPRECATION")
      startActivityAndCollapse(intent)
    }
  }
}
