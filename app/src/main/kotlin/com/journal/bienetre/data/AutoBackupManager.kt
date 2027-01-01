package com.journal.bienetre.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import com.journal.bienetre.model.AutoBackupLogic
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.notifications.DailyReminderReceiver
import java.time.LocalDate
import java.time.ZonedDateTime

data class AutoBackupStatus(
  val enabled: Boolean = false,
  val folderUri: String? = null,
  val folderLabel: String? = null,
  val lastBackupEpochMs: Long = 0L,
  val lastStatusMessage: String? = null,
)

/**
 * H2: Manages weekly automatic CSV backup to a user-selected Storage Access Framework (SAF) folder.
 * Always backs up real user data (REAL_DB_NAME), never demo data.
 */
object AutoBackupManager {
  const val PREFS_NAME = "journal_prefs"
  private const val KEY_ENABLED = "auto_backup_enabled"
  private const val KEY_TREE_URI = "auto_backup_tree_uri"
  private const val KEY_FOLDER_LABEL = "auto_backup_folder_label"
  private const val KEY_LAST_EPOCH_MS = "auto_backup_last_epoch_ms"
  private const val KEY_LAST_STATUS = "auto_backup_last_status"

  const val ACTION_WEEKLY_BACKUP_ALARM = "com.journal.bienetre.action.WEEKLY_BACKUP_ALARM"
  private const val REQ_WEEKLY_BACKUP = 4020

  fun getStatus(context: Context): AutoBackupStatus {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return AutoBackupStatus(
      enabled = prefs.getBoolean(KEY_ENABLED, false),
      folderUri = prefs.getString(KEY_TREE_URI, null),
      folderLabel = prefs.getString(KEY_FOLDER_LABEL, null),
      lastBackupEpochMs = prefs.getLong(KEY_LAST_EPOCH_MS, 0L),
      lastStatusMessage = prefs.getString(KEY_LAST_STATUS, null),
    )
  }

  fun setEnabled(context: Context, enabled: Boolean) {
    val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
  }

  fun saveFolderTreeUri(context: Context, uri: Uri) {
    val appCtx = context.applicationContext
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    runCatching { appCtx.contentResolver.takePersistableUriPermission(uri, flags) }

    val label = extractReadableFolderLabel(uri)
    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
      .putString(KEY_TREE_URI, uri.toString())
      .putString(KEY_FOLDER_LABEL, label)
      .putBoolean(KEY_ENABLED, true)
      .apply()
  }

  private fun extractReadableFolderLabel(uri: Uri): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull().orEmpty()
    if (docId.isNotBlank()) {
      val segment = docId.substringAfterLast(':').substringAfterLast('/').trim()
      if (segment.isNotBlank()) return segment
      if (docId.endsWith(':')) return "Stockage principal"
    }
    return uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Dossier choisi" } ?: "Dossier choisi"
  }

  fun performBackupNow(
    context: Context,
    delimiter: CsvDelimiter,
    includeMetadata: Boolean,
  ): Result<String> {
    val appCtx = context.applicationContext
    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val treeUriStr = prefs.getString(KEY_TREE_URI, null)
    if (treeUriStr.isNullOrBlank()) {
      val err = "Aucun dossier de sauvegarde sélectionné"
      prefs.edit().putString(KEY_LAST_STATUS, err).apply()
      return Result.failure(IllegalStateException(err))
    }

    val treeUri = Uri.parse(treeUriStr)
    val resolver = appCtx.contentResolver
    val hasPermission =
      resolver.persistedUriPermissions.any { perm ->
        perm.uri == treeUri && perm.isWritePermission
      }
    if (!hasPermission) {
      val err = "Accès au dossier expiré — veuillez le re-sélectionner"
      prefs.edit().putString(KEY_LAST_STATUS, err).apply()
      return Result.failure(SecurityException(err))
    }

    return runCatching {
      val realDb = JournalDatabaseHelper(appCtx, JournalDatabaseHelper.REAL_DB_NAME)
      val criteria = realDb.getAllCriteria()
      val entries = realDb.getAllEntries()
      val csvContent = CsvExporter.generateCsv(criteria, entries, delimiter.char, includeMetadata)

      val fileName = AutoBackupLogic.buildWeeklyBackupFileName(LocalDate.now())
      val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
      val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
      val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)

      var existingFileUri: Uri? = null
      resolver.query(
        childrenUri,
        arrayOf(
          DocumentsContract.Document.COLUMN_DOCUMENT_ID,
          DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        ),
        null,
        null,
        null,
      )?.use { cursor ->
        while (cursor.moveToNext()) {
          val docId = cursor.getString(0)
          val name = cursor.getString(1)
          if (name == fileName) {
            existingFileUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            break
          }
        }
      }

      val targetDocUri =
        existingFileUri
          ?: DocumentsContract.createDocument(resolver, parentDocUri, "text/csv", fileName)
          ?: error("Impossible de créer le fichier dans le dossier choisi")

      resolver.openOutputStream(targetDocUri, "wt")?.use { out ->
        out.write(csvContent.toByteArray(Charsets.UTF_8))
      } ?: error("Impossible d'écrire dans le fichier de sauvegarde")

      val now = System.currentTimeMillis()
      prefs.edit()
        .putLong(KEY_LAST_EPOCH_MS, now)
        .putString(KEY_LAST_STATUS, "Sauvegardé ($fileName)")
        .apply()
      fileName
    }.onFailure { err ->
      val msg = "Échec : ${err.localizedMessage ?: "erreur d'écriture"}"
      prefs.edit().putString(KEY_LAST_STATUS, msg).apply()
    }
  }

  fun runCatchUpIfDue(
    context: Context,
    delimiter: CsvDelimiter,
    includeMetadata: Boolean,
  ): Boolean {
    val status = getStatus(context)
    if (!status.enabled || status.folderUri.isNullOrBlank()) return false
    val now = System.currentTimeMillis()
    if (!AutoBackupLogic.isBackupDueForCatchUp(status.lastBackupEpochMs, now)) return false
    return performBackupNow(context, delimiter, includeMetadata).isSuccess
  }

  fun syncSchedule(context: Context) {
    val appCtx = context.applicationContext
    val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val status = getStatus(appCtx)

    val intent =
      Intent(appCtx, DailyReminderReceiver::class.java).apply {
        action = ACTION_WEEKLY_BACKUP_ALARM
      }

    if (!status.enabled || status.folderUri.isNullOrBlank()) {
      PendingIntent.getBroadcast(
        appCtx,
        REQ_WEEKLY_BACKUP,
        intent,
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
      )?.let { alarmManager.cancel(it) }
      return
    }

    val nextTrigger = AutoBackupLogic.computeNextWeeklyBackupTime(ZonedDateTime.now())
    val pi =
      PendingIntent.getBroadcast(
        appCtx,
        REQ_WEEKLY_BACKUP,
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
}
