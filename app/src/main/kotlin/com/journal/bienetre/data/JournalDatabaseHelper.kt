package com.journal.bienetre.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.DraftJsonCodec
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode

class JournalDatabaseHelper(
  context: Context,
  dbName: String = REAL_DB_NAME,
) : SQLiteOpenHelper(context, dbName, null, DB_VERSION) {

  override fun onConfigure(db: SQLiteDatabase) {
    super.onConfigure(db)
    db.setForeignKeyConstraintsEnabled(true)
  }

  override fun onCreate(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE criteria (
        id TEXT PRIMARY KEY,
        label TEXT NOT NULL,
        category TEXT NOT NULL,
        low_label TEXT NOT NULL,
        high_label TEXT NOT NULL,
        tracking_mode TEXT NOT NULL,
        sort_order INTEGER NOT NULL,
        is_custom INTEGER NOT NULL DEFAULT 0,
        value_type TEXT NOT NULL DEFAULT 'SCALE_5',
        unit TEXT NOT NULL DEFAULT '',
        causal_role TEXT NOT NULL DEFAULT 'LEVER',
        question_prompt TEXT NOT NULL DEFAULT ''
      )
      """.trimIndent()
    )

    db.execSQL(
      """
      CREATE TABLE daily_entries (
        date TEXT PRIMARY KEY,
        comment TEXT NOT NULL DEFAULT '',
        updated_at INTEGER NOT NULL,
        submitted_at INTEGER NOT NULL DEFAULT 0,
        active_duration_ms INTEGER NOT NULL DEFAULT 0,
        interaction_count INTEGER NOT NULL DEFAULT 0,
        edit_count INTEGER NOT NULL DEFAULT 0,
        retrospective_delay_h REAL NOT NULL DEFAULT 0.0,
        submit_minutes_of_day INTEGER NOT NULL DEFAULT -1,
        order_counterbalanced INTEGER NOT NULL DEFAULT 0,
        passive_sensor_count INTEGER NOT NULL DEFAULT 0,
        entry_mode TEXT NOT NULL DEFAULT 'full',
        is_atypical INTEGER NOT NULL DEFAULT 0
      )
      """.trimIndent()
    )

    db.execSQL(
      """
      CREATE TABLE daily_values (
        date TEXT NOT NULL,
        criterion_id TEXT NOT NULL,
        raw_value TEXT NOT NULL,
        PRIMARY KEY (date, criterion_id),
        FOREIGN KEY (date) REFERENCES daily_entries(date) ON DELETE CASCADE
      )
      """.trimIndent()
    )

    db.execSQL(
      """
      CREATE TABLE n_of_1_experiments (
        id TEXT PRIMARY KEY,
        title TEXT NOT NULL,
        lever_criterion_id TEXT NOT NULL,
        target_criterion_id TEXT NOT NULL,
        control_label_a TEXT NOT NULL,
        intervention_label_b TEXT NOT NULL,
        intervention_raw_value_b TEXT NOT NULL,
        control_raw_value_a TEXT NOT NULL DEFAULT '',
        outcome_lag_days INTEGER NOT NULL DEFAULT 0,
        start_date TEXT NOT NULL,
        duration_days INTEGER NOT NULL DEFAULT 14,
        schedule_ab TEXT NOT NULL,
        manual_adherence TEXT NOT NULL DEFAULT '',
        status TEXT NOT NULL DEFAULT 'ACTIVE',
        created_at INTEGER NOT NULL
      )
      """.trimIndent()
    )

    db.execSQL(
      """
      CREATE TABLE drafts (
        date TEXT PRIMARY KEY,
        json TEXT NOT NULL,
        updated_at INTEGER NOT NULL
      )
      """.trimIndent()
    )

    db.execSQL(
      """
      CREATE TABLE milestones (
        date TEXT PRIMARY KEY,
        title TEXT NOT NULL,
        created_at INTEGER NOT NULL
      )
      """.trimIndent()
    )

    db.beginTransaction()
    try {
      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = false)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (oldVersion < 2) {
      db.execSQL("ALTER TABLE criteria ADD COLUMN value_type TEXT NOT NULL DEFAULT 'SCALE_5'")
      db.execSQL("ALTER TABLE criteria ADD COLUMN unit TEXT NOT NULL DEFAULT ''")
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS daily_values (
          date TEXT NOT NULL,
          criterion_id TEXT NOT NULL,
          raw_value TEXT NOT NULL,
          PRIMARY KEY (date, criterion_id),
          FOREIGN KEY (date) REFERENCES daily_entries(date) ON DELETE CASCADE
        )
        """.trimIndent()
      )
      db.execSQL(
        """
        INSERT OR REPLACE INTO daily_values (date, criterion_id, raw_value)
        SELECT date, criterion_id, CAST(score AS TEXT) FROM daily_scores
        """.trimIndent()
      )
      db.execSQL("DROP TABLE IF EXISTS daily_scores")

      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = true)
      }
    }
    if (oldVersion < 3) {
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN submitted_at INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN active_duration_ms INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN interaction_count INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN edit_count INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN retrospective_delay_h REAL NOT NULL DEFAULT 0.0")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN submit_minutes_of_day INTEGER NOT NULL DEFAULT -1")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN order_counterbalanced INTEGER NOT NULL DEFAULT 0")
    }
    if (oldVersion < 4) {
      db.execSQL("ALTER TABLE criteria ADD COLUMN causal_role TEXT NOT NULL DEFAULT 'LEVER'")
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN passive_sensor_count INTEGER NOT NULL DEFAULT 0")
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS n_of_1_experiments (
          id TEXT PRIMARY KEY,
          title TEXT NOT NULL,
          lever_criterion_id TEXT NOT NULL,
          target_criterion_id TEXT NOT NULL,
          control_label_a TEXT NOT NULL,
          intervention_label_b TEXT NOT NULL,
          intervention_raw_value_b TEXT NOT NULL,
          control_raw_value_a TEXT NOT NULL DEFAULT '',
          outcome_lag_days INTEGER NOT NULL DEFAULT 0,
          start_date TEXT NOT NULL,
          duration_days INTEGER NOT NULL DEFAULT 14,
          schedule_ab TEXT NOT NULL,
          manual_adherence TEXT NOT NULL DEFAULT '',
          status TEXT NOT NULL DEFAULT 'ACTIVE',
          created_at INTEGER NOT NULL
        )
        """.trimIndent()
      )
      for (criterion in DefaultCriteriaCatalog.all) {
        val roleValues = ContentValues().apply { put("causal_role", criterion.causalRole.name) }
        db.update("criteria", roleValues, "id = ?", arrayOf(criterion.id))
        insertCriterion(db, criterion, conflictIgnore = true)
      }
      // Infer causal role for existing custom criteria created before v4
      db.rawQuery(
        "SELECT id, label, category, value_type FROM criteria WHERE is_custom = 1",
        null,
      ).use { cursor ->
        while (cursor.moveToNext()) {
          val id = cursor.getString(0)
          val label = cursor.getString(1)
          val cat = cursor.getString(2)
          val vt =
            runCatching { CriterionValueType.valueOf(cursor.getString(3)) }
              .getOrDefault(CriterionValueType.SCALE_5)
          val inferred = CausalRole.inferDefault(id, label, cat, vt)
          val cv = ContentValues().apply { put("causal_role", inferred.name) }
          db.update("criteria", cv, "id = ?", arrayOf(id))
        }
      }
    }
    if (oldVersion < 5) {
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS drafts (
          date TEXT PRIMARY KEY,
          json TEXT NOT NULL,
          updated_at INTEGER NOT NULL
        )
        """.trimIndent()
      )
    }
    if (oldVersion < 6) {
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN entry_mode TEXT NOT NULL DEFAULT 'full'")
    }
    if (oldVersion < 7) {
      db.execSQL("ALTER TABLE criteria ADD COLUMN question_prompt TEXT NOT NULL DEFAULT ''")
      val usedCriterionIds = mutableSetOf<String>()
      db.rawQuery("SELECT DISTINCT criterion_id FROM daily_values", null).use { cursor ->
        while (cursor.moveToNext()) {
          usedCriterionIds.add(cursor.getString(0))
        }
      }
      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = true)
        val cv =
          ContentValues().apply {
            put("label", criterion.label)
            put("low_label", criterion.lowLabel)
            put("high_label", criterion.highLabel)
            put("question_prompt", criterion.questionPrompt)
            // Never change value_type/unit if the user already has historical data on this criterion
            if (criterion.id !in usedCriterionIds) {
              put("value_type", criterion.valueType.name)
              put("unit", criterion.unit)
            }
          }
        db.update("criteria", cv, "id = ? AND is_custom = 0", arrayOf(criterion.id))
      }
    }
    if (oldVersion < 8) {
      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = true)
      }
    }
    if (oldVersion < 9) {
      db.execSQL("ALTER TABLE daily_entries ADD COLUMN is_atypical INTEGER NOT NULL DEFAULT 0")
    }
    if (oldVersion < 10) {
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS milestones (
          date TEXT PRIMARY KEY,
          title TEXT NOT NULL,
          created_at INTEGER NOT NULL
        )
        """.trimIndent()
      )
    }
    if (oldVersion < 11) {
      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = true)
      }
    }
  }

  private fun insertCriterion(
    db: SQLiteDatabase,
    criterion: Criterion,
    conflictIgnore: Boolean,
  ) {
    val values =
      ContentValues().apply {
        put("id", criterion.id)
        put("label", criterion.label)
        put("category", criterion.category)
        put("low_label", criterion.lowLabel)
        put("high_label", criterion.highLabel)
        put("tracking_mode", criterion.trackingMode.name)
        put("sort_order", criterion.sortOrder)
        put("is_custom", if (criterion.isCustom) 1 else 0)
        put("value_type", criterion.valueType.name)
        put("unit", criterion.unit)
        put("causal_role", criterion.causalRole.name)
        put("question_prompt", criterion.questionPrompt)
      }
    if (conflictIgnore) {
      db.insertWithOnConflict("criteria", null, values, SQLiteDatabase.CONFLICT_IGNORE)
    } else {
      db.insertOrThrow("criteria", null, values)
    }
  }

  fun getAllCriteria(): List<Criterion> {
    val db = readableDatabase
    val list = mutableListOf<Criterion>()
    db.rawQuery(
      """
      SELECT id, label, category, low_label, high_label, tracking_mode, sort_order, is_custom, value_type, unit, causal_role, question_prompt
      FROM criteria
      ORDER BY sort_order ASC, label ASC
      """.trimIndent(),
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        val mode =
          runCatching { TrackingMode.valueOf(cursor.getString(5)) }.getOrDefault(TrackingMode.NONE)
        val valueType =
          runCatching { CriterionValueType.valueOf(cursor.getString(8)) }
            .getOrDefault(CriterionValueType.SCALE_5)
        val causalRole =
          runCatching { CausalRole.valueOf(cursor.getString(10)) }
            .getOrElse {
              CausalRole.inferDefault(
                id = cursor.getString(0),
                label = cursor.getString(1),
                category = cursor.getString(2),
                valueType = valueType,
              )
            }
        list.add(
          Criterion(
            id = cursor.getString(0),
            label = cursor.getString(1),
            category = cursor.getString(2),
            lowLabel = cursor.getString(3),
            highLabel = cursor.getString(4),
            trackingMode = mode,
            sortOrder = cursor.getInt(6),
            isCustom = cursor.getInt(7) == 1,
            valueType = valueType,
            unit = cursor.getString(9) ?: "",
            causalRole = causalRole,
            questionPrompt = cursor.getString(11) ?: "",
          )
        )
      }
    }
    return list
  }

  fun updateTrackingMode(criterionId: String, mode: TrackingMode) {
    val db = writableDatabase
    val values = ContentValues().apply { put("tracking_mode", mode.name) }
    db.update("criteria", values, "id = ?", arrayOf(criterionId))
  }

  fun updateTrackingModesBatch(modesById: Map<String, TrackingMode>) {
    if (modesById.isEmpty()) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      for ((criterionId, mode) in modesById) {
        val values = ContentValues().apply { put("tracking_mode", mode.name) }
        db.update("criteria", values, "id = ?", arrayOf(criterionId))
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun updateCausalRole(criterionId: String, role: CausalRole) {
    val db = writableDatabase
    val values = ContentValues().apply { put("causal_role", role.name) }
    db.update("criteria", values, "id = ?", arrayOf(criterionId))
  }

  fun updateCriteriaSortOrder(orderedIds: List<String>) {
    if (orderedIds.isEmpty()) return
    val db = writableDatabase
    db.beginTransaction()
    try {
      orderedIds.forEachIndexed { index, id ->
        val values = ContentValues().apply { put("sort_order", index + 1) }
        db.update("criteria", values, "id = ?", arrayOf(id))
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun addCustomCriterion(
    label: String,
    category: String,
    lowLabel: String,
    highLabel: String,
    trackingMode: TrackingMode,
    valueType: CriterionValueType = CriterionValueType.SCALE_5,
    unit: String = "",
    causalRole: CausalRole = CausalRole.inferDefault("", label, category, valueType),
    questionPrompt: String = "",
  ): Criterion {
    val db = writableDatabase
    val existing = getAllCriteria()
    val existingIds = existing.map { it.id }.toSet()
    val id = CsvExporter.slugifyCriterionId(label, existingIds)
    val nextSortOrder = (existing.maxOfOrNull { it.sortOrder } ?: 0) + 1
    val criterion =
      Criterion(
        id = id,
        label = label.trim(),
        category = category,
        lowLabel = lowLabel.trim().ifEmpty { "Très faible" },
        highLabel = highLabel.trim().ifEmpty { "Excellent" },
        trackingMode = trackingMode,
        sortOrder = nextSortOrder,
        isCustom = true,
        valueType = valueType,
        unit = unit.trim(),
        causalRole = causalRole,
        questionPrompt = questionPrompt.trim(),
      )
    insertCriterion(db, criterion, conflictIgnore = false)
    return criterion
  }

  fun deleteCustomCriterion(criterionId: String) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("daily_values", "criterion_id = ?", arrayOf(criterionId))
      db.delete("criteria", "id = ? AND is_custom = 1", arrayOf(criterionId))
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun restoreCustomCriterion(criterion: Criterion, valuesByDate: Map<String, String>) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      insertCriterion(db, criterion.copy(isCustom = true), conflictIgnore = true)
      for ((date, rawValue) in valuesByDate) {
        val trimmed = rawValue.trim()
        if (trimmed.isNotEmpty()) {
          db.execSQL(
            """
            INSERT OR REPLACE INTO daily_values (date, criterion_id, raw_value)
            SELECT ?, ?, ? WHERE EXISTS (SELECT 1 FROM daily_entries WHERE date = ?)
            """.trimIndent(),
            arrayOf(date, criterion.id, trimmed, date),
          )
        }
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun getAllEntries(): List<DailyEntry> {
    val db = readableDatabase
    val valuesByDate = mutableMapOf<String, MutableMap<String, String>>()

    db.rawQuery("SELECT date, criterion_id, raw_value FROM daily_values", null).use { cursor ->
      while (cursor.moveToNext()) {
        val date = cursor.getString(0)
        val criterionId = cursor.getString(1)
        val rawValue = cursor.getString(2)
        valuesByDate.getOrPut(date) { mutableMapOf() }[criterionId] = rawValue
      }
    }

    val entries = mutableListOf<DailyEntry>()
    db.rawQuery(
      """
      SELECT date, comment, updated_at, submitted_at, active_duration_ms, interaction_count,
             edit_count, retrospective_delay_h, submit_minutes_of_day, order_counterbalanced,
             passive_sensor_count, entry_mode, is_atypical
      FROM daily_entries
      ORDER BY date DESC
      """.trimIndent(),
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        val date = cursor.getString(0)
        val comment = cursor.getString(1)
        val updatedAt = cursor.getLong(2)
        val metadata =
          EntryMetadata(
            submittedAtEpochMs = cursor.getLong(3),
            activeDurationMs = cursor.getLong(4),
            interactionCount = cursor.getInt(5),
            editCount = cursor.getInt(6),
            retrospectiveDelayHours = cursor.getDouble(7),
            submitMinutesOfDay = cursor.getInt(8),
            orderCounterbalanced = cursor.getInt(9) == 1,
            passiveSensorCount = cursor.getInt(10),
            entryMode = EntryMode.fromWire(cursor.getString(11)),
            isAtypical = cursor.getInt(12) == 1,
          )
        entries.add(
          DailyEntry(
            date = date,
            values = valuesByDate[date]?.toMap() ?: emptyMap(),
            comment = comment,
            updatedAt = updatedAt,
            metadata = metadata,
          )
        )
      }
    }
    return entries
  }

  fun saveDailyEntry(entry: DailyEntry) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      insertEntryInTx(db, entry)
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun replaceAllEntries(
    entries: List<DailyEntry>,
    trackingModesToUpdate: Map<String, TrackingMode> = emptyMap(),
  ) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("daily_values", null, null)
      db.delete("daily_entries", null, null)
      for ((criterionId, mode) in trackingModesToUpdate) {
        val values = ContentValues().apply { put("tracking_mode", mode.name) }
        db.update("criteria", values, "id = ?", arrayOf(criterionId))
      }
      for (entry in entries) {
        insertEntryInTx(db, entry)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun clearAllEntries() {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("daily_values", null, null)
      db.delete("daily_entries", null, null)
      db.delete("drafts", null, null)
      db.delete("milestones", null, null)
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun getAllDrafts(): Map<String, EntryDraft> {
    val db = readableDatabase
    val drafts = mutableMapOf<String, EntryDraft>()
    db.rawQuery("SELECT date, json, updated_at FROM drafts", null).use { cursor ->
      while (cursor.moveToNext()) {
        val date = cursor.getString(0)
        val json = cursor.getString(1)
        val updatedAt = cursor.getLong(2)
        val decoded = DraftJsonCodec.decode(date, json, updatedAt)
        if (decoded != null) {
          drafts[date] = decoded
        }
      }
    }
    return drafts
  }

  fun saveDraft(draft: EntryDraft) {
    val db = writableDatabase
    val cv =
      ContentValues().apply {
        put("date", draft.date)
        put("json", DraftJsonCodec.encode(draft))
        put("updated_at", draft.updatedAt)
      }
    db.insertWithOnConflict("drafts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun deleteDraft(date: String) {
    val db = writableDatabase
    db.delete("drafts", "date = ?", arrayOf(date))
  }

  fun clearAllDrafts() {
    val db = writableDatabase
    db.delete("drafts", null, null)
  }

  fun restoreEntriesAndDrafts(
    entries: List<DailyEntry>,
    drafts: Collection<EntryDraft> = emptyList(),
  ) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      for (entry in entries) {
        insertEntryInTx(db, entry)
      }
      for (draft in drafts) {
        val cv =
          ContentValues().apply {
            put("date", draft.date)
            put("json", DraftJsonCodec.encode(draft))
            put("updated_at", draft.updatedAt)
          }
        db.insertWithOnConflict("drafts", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun resetAndLoadDemoDataset(
    entries: List<DailyEntry>,
    trackingModesToUpdate: Map<String, TrackingMode>,
    demoExperiments: List<NOf1Experiment>,
    demoMilestones: List<LifeMilestone> = emptyList(),
  ) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("drafts", null, null)
      db.delete("daily_values", null, null)
      db.delete("daily_entries", null, null)
      db.delete("n_of_1_experiments", null, null)
      db.delete("milestones", null, null)
      db.delete("criteria", null, null)
      for (criterion in DefaultCriteriaCatalog.all) {
        insertCriterion(db, criterion, conflictIgnore = false)
      }
      for ((criterionId, mode) in trackingModesToUpdate) {
        val values = ContentValues().apply { put("tracking_mode", mode.name) }
        db.update("criteria", values, "id = ?", arrayOf(criterionId))
      }
      for (entry in entries) {
        insertEntryInTx(db, entry)
      }
      for (exp in demoExperiments) {
        val cv =
          ContentValues().apply {
            put("id", exp.id)
            put("title", exp.title)
            put("lever_criterion_id", exp.leverCriterionId)
            put("target_criterion_id", exp.targetCriterionId)
            put("control_label_a", exp.controlLabelA)
            put("intervention_label_b", exp.interventionLabelB)
            put("intervention_raw_value_b", exp.interventionRawValueB)
            put("control_raw_value_a", exp.controlRawValueA)
            put("outcome_lag_days", exp.outcomeLagDays)
            put("start_date", exp.startDate)
            put("duration_days", exp.durationDays)
            put("schedule_ab", exp.scheduleAB)
            put("manual_adherence", formatAdherenceMap(exp.manualAdherenceByDate))
            put("status", exp.status.name)
            put("created_at", exp.createdAt)
          }
        db.insertWithOnConflict("n_of_1_experiments", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
      }
      for (ms in demoMilestones) {
        val cv =
          ContentValues().apply {
            put("date", ms.date)
            put("title", ms.title.trim())
            put("created_at", ms.createdAt)
          }
        db.insertWithOnConflict("milestones", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  private fun insertEntryInTx(db: SQLiteDatabase, entry: DailyEntry) {
    val meta = entry.metadata
    val entryValues =
      ContentValues().apply {
        put("date", entry.date)
        put("comment", entry.comment.trim())
        put("updated_at", entry.updatedAt)
        put("submitted_at", meta.submittedAtEpochMs)
        put("active_duration_ms", meta.activeDurationMs)
        put("interaction_count", meta.interactionCount)
        put("edit_count", meta.editCount)
        put("retrospective_delay_h", meta.retrospectiveDelayHours)
        put("submit_minutes_of_day", meta.submitMinutesOfDay)
        put("order_counterbalanced", if (meta.orderCounterbalanced) 1 else 0)
        put("passive_sensor_count", meta.passiveSensorCount)
        put("entry_mode", meta.entryMode.wireValue)
        put("is_atypical", if (meta.isAtypical) 1 else 0)
      }
    db.insertWithOnConflict("daily_entries", null, entryValues, SQLiteDatabase.CONFLICT_REPLACE)

    db.delete("daily_values", "date = ?", arrayOf(entry.date))
    for ((criterionId, rawValue) in entry.values) {
      val trimmed = rawValue.trim()
      if (trimmed.isNotEmpty()) {
        val cellValues =
          ContentValues().apply {
            put("date", entry.date)
            put("criterion_id", criterionId)
            put("raw_value", trimmed)
          }
        db.insertOrThrow("daily_values", null, cellValues)
      }
    }
  }

  fun deleteDailyEntry(date: String) {
    val db = writableDatabase
    db.delete("daily_entries", "date = ?", arrayOf(date))
  }

  fun hasEntryForDate(dateIso: String): Boolean {
    val db = readableDatabase
    db.rawQuery(
      "SELECT 1 FROM daily_entries WHERE date = ? LIMIT 1",
      arrayOf(dateIso),
    ).use { cursor ->
      return cursor.moveToFirst()
    }
  }

  fun getAllExperiments(): List<NOf1Experiment> {
    val db = readableDatabase
    val list = mutableListOf<NOf1Experiment>()
    db.rawQuery(
      """
      SELECT id, title, lever_criterion_id, target_criterion_id, control_label_a,
             intervention_label_b, intervention_raw_value_b, control_raw_value_a,
             outcome_lag_days, start_date, duration_days, schedule_ab, manual_adherence,
             status, created_at
      FROM n_of_1_experiments
      ORDER BY created_at DESC
      """.trimIndent(),
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        val status =
          runCatching { ExperimentStatus.valueOf(cursor.getString(13)) }
            .getOrDefault(ExperimentStatus.ACTIVE)
        list.add(
          NOf1Experiment(
            id = cursor.getString(0),
            title = cursor.getString(1),
            leverCriterionId = cursor.getString(2),
            targetCriterionId = cursor.getString(3),
            controlLabelA = cursor.getString(4),
            interventionLabelB = cursor.getString(5),
            interventionRawValueB = cursor.getString(6),
            controlRawValueA = cursor.getString(7) ?: "",
            outcomeLagDays = cursor.getInt(8),
            startDate = cursor.getString(9),
            durationDays = cursor.getInt(10),
            scheduleAB = cursor.getString(11),
            manualAdherenceByDate = parseAdherenceMap(cursor.getString(12) ?: ""),
            status = status,
            createdAt = cursor.getLong(14),
          )
        )
      }
    }
    return list
  }

  fun saveExperiment(exp: NOf1Experiment) {
    val db = writableDatabase
    val cv =
      ContentValues().apply {
        put("id", exp.id)
        put("title", exp.title)
        put("lever_criterion_id", exp.leverCriterionId)
        put("target_criterion_id", exp.targetCriterionId)
        put("control_label_a", exp.controlLabelA)
        put("intervention_label_b", exp.interventionLabelB)
        put("intervention_raw_value_b", exp.interventionRawValueB)
        put("control_raw_value_a", exp.controlRawValueA)
        put("outcome_lag_days", exp.outcomeLagDays)
        put("start_date", exp.startDate)
        put("duration_days", exp.durationDays)
        put("schedule_ab", exp.scheduleAB)
        put("manual_adherence", formatAdherenceMap(exp.manualAdherenceByDate))
        put("status", exp.status.name)
        put("created_at", exp.createdAt)
      }
    db.insertWithOnConflict("n_of_1_experiments", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun deleteExperiment(id: String) {
    val db = writableDatabase
    db.delete("n_of_1_experiments", "id = ?", arrayOf(id))
  }

  fun replaceAllExperiments(list: List<NOf1Experiment>) {
    val db = writableDatabase
    db.beginTransaction()
    try {
      db.delete("n_of_1_experiments", null, null)
      for (exp in list) {
        val cv =
          ContentValues().apply {
            put("id", exp.id)
            put("title", exp.title)
            put("lever_criterion_id", exp.leverCriterionId)
            put("target_criterion_id", exp.targetCriterionId)
            put("control_label_a", exp.controlLabelA)
            put("intervention_label_b", exp.interventionLabelB)
            put("intervention_raw_value_b", exp.interventionRawValueB)
            put("control_raw_value_a", exp.controlRawValueA)
            put("outcome_lag_days", exp.outcomeLagDays)
            put("start_date", exp.startDate)
            put("duration_days", exp.durationDays)
            put("schedule_ab", exp.scheduleAB)
            put("manual_adherence", formatAdherenceMap(exp.manualAdherenceByDate))
            put("status", exp.status.name)
            put("created_at", exp.createdAt)
          }
        db.insertWithOnConflict("n_of_1_experiments", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
      }
      db.setTransactionSuccessful()
    } finally {
      db.endTransaction()
    }
  }

  fun getAllMilestones(): List<LifeMilestone> {
    val db = readableDatabase
    val list = mutableListOf<LifeMilestone>()
    db.rawQuery(
      "SELECT date, title, created_at FROM milestones ORDER BY date DESC",
      null,
    ).use { cursor ->
      while (cursor.moveToNext()) {
        list.add(
          LifeMilestone(
            date = cursor.getString(0),
            title = cursor.getString(1),
            createdAt = cursor.getLong(2),
          )
        )
      }
    }
    return list
  }

  fun saveMilestone(milestone: LifeMilestone) {
    val cleanTitle = milestone.title.trim()
    if (cleanTitle.isEmpty()) return
    val db = writableDatabase
    val cv =
      ContentValues().apply {
        put("date", milestone.date)
        put("title", cleanTitle)
        put("created_at", milestone.createdAt)
      }
    db.insertWithOnConflict("milestones", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
  }

  fun deleteMilestone(date: String) {
    val db = writableDatabase
    db.delete("milestones", "date = ?", arrayOf(date))
  }

  private fun formatAdherenceMap(map: Map<String, Boolean>): String =
    map.entries
      .sortedBy { it.key }
      .joinToString(",") { (date, adhered) -> "$date:${if (adhered) "1" else "0"}" }

  private fun parseAdherenceMap(raw: String): Map<String, Boolean> {
    if (raw.isBlank()) return emptyMap()
    val result = mutableMapOf<String, Boolean>()
    for (token in raw.split(',')) {
      val idx = token.indexOf(':')
      if (idx > 0 && idx < token.length - 1) {
        val date = token.substring(0, idx).trim()
        val flag = token.substring(idx + 1).trim() == "1"
        if (date.isNotEmpty()) result[date] = flag
      }
    }
    return result
  }

  companion object {
    const val REAL_DB_NAME = "journal_bien_etre.db"
    const val DEMO_DB_NAME = "journal_bien_etre_demo.db"
    private const val DB_VERSION = 11
  }
}
