package com.journal.bienetre.data

import android.content.Context
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode
import java.io.File
import java.time.LocalDate

class JournalRepository(context: Context) {
  private val appContext = context.applicationContext
  private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  private val realDbHelper = JournalDatabaseHelper(appContext, JournalDatabaseHelper.REAL_DB_NAME)
  private val demoDbHelper by lazy {
    JournalDatabaseHelper(appContext, JournalDatabaseHelper.DEMO_DB_NAME)
  }

  var isDemoMode: Boolean = prefs.getBoolean(KEY_DEMO_MODE, false)
    private set

  private val activeDb: JournalDatabaseHelper
    get() = if (isDemoMode) demoDbHelper else realDbHelper

  private val internalCsvFile: File
    get() = File(appContext.filesDir, if (isDemoMode) DEMO_INTERNAL_CSV_NAME else INTERNAL_CSV_NAME)

  fun getAllCriteria(): List<Criterion> = activeDb.getAllCriteria()

  fun getAllEntries(): List<DailyEntry> = activeDb.getAllEntries()

  fun getAllDrafts(): Map<String, EntryDraft> = activeDb.getAllDrafts()

  fun saveDraft(draft: EntryDraft) {
    activeDb.saveDraft(draft)
  }

  fun deleteDraft(date: String) {
    activeDb.deleteDraft(date)
  }

  fun saveDailyEntry(
    entry: DailyEntry,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.saveDailyEntry(entry)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun restoreDailyEntries(
    entries: List<DailyEntry>,
    drafts: Collection<EntryDraft> = emptyList(),
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.restoreEntriesAndDrafts(entries, drafts)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun deleteDailyEntry(
    date: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.deleteDailyEntry(date)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun updateTrackingMode(
    criterionId: String,
    mode: TrackingMode,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.updateTrackingMode(criterionId, mode)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun updateTrackingModesBatch(
    modesById: Map<String, TrackingMode>,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.updateTrackingModesBatch(modesById)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun updateCausalRole(criterionId: String, role: CausalRole) {
    activeDb.updateCausalRole(criterionId, role)
  }

  fun updateCriteriaSortOrder(orderedIds: List<String>) {
    activeDb.updateCriteriaSortOrder(orderedIds)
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
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ): Criterion {
    val created =
      activeDb.addCustomCriterion(
        label = label,
        category = category,
        lowLabel = lowLabel,
        highLabel = highLabel,
        trackingMode = trackingMode,
        valueType = valueType,
        unit = unit,
        causalRole = causalRole,
        questionPrompt = questionPrompt,
      )
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
    return created
  }

  fun deleteCustomCriterion(
    criterionId: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.deleteCustomCriterion(criterionId)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun restoreCustomCriterion(
    criterion: Criterion,
    valuesByDate: Map<String, String>,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.restoreCustomCriterion(criterion, valuesByDate)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun importCsv(
    csvContent: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ): Int {
    val criteria = activeDb.getAllCriteria()
    val parsed = CsvExporter.parseCsv(csvContent, criteria)
    if (parsed.isEmpty()) return 0
    for (entry in parsed) {
      activeDb.saveDailyEntry(entry)
    }
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
    return parsed.size
  }

  fun activateDemoMode(
    entries: List<DailyEntry>,
    trackingModesToUpdate: Map<String, TrackingMode>,
    demoExperiments: List<NOf1Experiment> = emptyList(),
    demoMilestones: List<LifeMilestone> = emptyList(),
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    isDemoMode = true
    prefs.edit().putBoolean(KEY_DEMO_MODE, true).apply()
    demoDbHelper.resetAndLoadDemoDataset(entries, trackingModesToUpdate, demoExperiments, demoMilestones)
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun deactivateDemoMode(
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    isDemoMode = false
    prefs.edit().putBoolean(KEY_DEMO_MODE, false).apply()
    demoDbHelper.clearAllEntries()
    demoDbHelper.replaceAllExperiments(emptyList())
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun getAllExperiments(): List<NOf1Experiment> = activeDb.getAllExperiments()

  fun saveExperiment(experiment: NOf1Experiment) {
    activeDb.saveExperiment(experiment)
  }

  fun deleteExperiment(id: String) {
    activeDb.deleteExperiment(id)
  }

  fun getAllMilestones(): List<LifeMilestone> = activeDb.getAllMilestones()

  fun saveMilestone(milestone: LifeMilestone) {
    activeDb.saveMilestone(milestone)
  }

  fun deleteMilestone(date: String) {
    activeDb.deleteMilestone(date)
  }

  fun clearAllEntries(
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
    syncCsvNow: Boolean = false,
  ) {
    activeDb.clearAllEntries()
    if (syncCsvNow) syncInternalCsv(delimiter, includeMetadata)
  }

  fun buildCsvContent(delimiter: CsvDelimiter, includeMetadata: Boolean = false): String {
    val criteria = activeDb.getAllCriteria()
    val entries = activeDb.getAllEntries()
    return CsvExporter.generateCsv(criteria, entries, delimiter.char, includeMetadata)
  }

  fun syncInternalCsv(
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    val csv = buildCsvContent(delimiter, includeMetadata)
    internalCsvFile.writeText(csv, Charsets.UTF_8)
  }

  fun prepareShareFile(delimiter: CsvDelimiter, includeMetadata: Boolean = false): File {
    val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
    val prefix = if (isDemoMode) "journal_bien_etre_demo" else "journal_bien_etre"
    val target = File(exportDir, "${prefix}_${LocalDate.now()}.csv")
    val csv = buildCsvContent(delimiter, includeMetadata)
    target.writeText(csv, Charsets.UTF_8)
    return target
  }

  companion object {
    const val INTERNAL_CSV_NAME = "journal_bien_etre.csv"
    const val DEMO_INTERNAL_CSV_NAME = "journal_bien_etre_demo.csv"
    private const val PREFS_NAME = "journal_prefs"
    private const val KEY_DEMO_MODE = "demo_mode_active"
  }
}
