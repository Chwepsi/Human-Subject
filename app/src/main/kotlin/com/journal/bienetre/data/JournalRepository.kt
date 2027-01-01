package com.journal.bienetre.data

import android.content.Context
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode
import java.io.File
import java.time.LocalDate

class JournalRepository(context: Context) {
  private val appContext = context.applicationContext
  private val dbHelper = JournalDatabaseHelper(appContext)

  private val internalCsvFile: File
    get() = File(appContext.filesDir, INTERNAL_CSV_NAME)

  fun getAllCriteria(): List<Criterion> = dbHelper.getAllCriteria()

  fun getAllEntries(): List<DailyEntry> = dbHelper.getAllEntries()

  fun saveDailyEntry(
    entry: DailyEntry,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.saveDailyEntry(entry)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun deleteDailyEntry(
    date: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.deleteDailyEntry(date)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun updateTrackingMode(
    criterionId: String,
    mode: TrackingMode,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.updateTrackingMode(criterionId, mode)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun updateCausalRole(criterionId: String, role: CausalRole) {
    dbHelper.updateCausalRole(criterionId, role)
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
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ): Criterion {
    val created =
      dbHelper.addCustomCriterion(
        label = label,
        category = category,
        lowLabel = lowLabel,
        highLabel = highLabel,
        trackingMode = trackingMode,
        valueType = valueType,
        unit = unit,
        causalRole = causalRole,
      )
    syncInternalCsv(delimiter, includeMetadata)
    return created
  }

  fun deleteCustomCriterion(
    criterionId: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.deleteCustomCriterion(criterionId)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun restoreCustomCriterion(
    criterion: Criterion,
    valuesByDate: Map<String, String>,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.restoreCustomCriterion(criterion, valuesByDate)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun importCsv(
    csvContent: String,
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ): Int {
    val criteria = dbHelper.getAllCriteria()
    val parsed = CsvExporter.parseCsv(csvContent, criteria)
    if (parsed.isEmpty()) return 0
    for (entry in parsed) {
      dbHelper.saveDailyEntry(entry)
    }
    syncInternalCsv(delimiter, includeMetadata)
    return parsed.size
  }

  fun loadDemoEntries(
    entries: List<DailyEntry>,
    trackingModesToUpdate: Map<String, TrackingMode>,
    demoExperiments: List<NOf1Experiment> = emptyList(),
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.replaceAllEntries(entries, trackingModesToUpdate)
    dbHelper.replaceAllExperiments(demoExperiments)
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun getAllExperiments(): List<NOf1Experiment> = dbHelper.getAllExperiments()

  fun saveExperiment(experiment: NOf1Experiment) {
    dbHelper.saveExperiment(experiment)
  }

  fun deleteExperiment(id: String) {
    dbHelper.deleteExperiment(id)
  }

  fun clearAllEntries(
    delimiter: CsvDelimiter = CsvDelimiter.COMMA,
    includeMetadata: Boolean = false,
  ) {
    dbHelper.clearAllEntries()
    syncInternalCsv(delimiter, includeMetadata)
  }

  fun buildCsvContent(delimiter: CsvDelimiter, includeMetadata: Boolean = false): String {
    val criteria = dbHelper.getAllCriteria()
    val entries = dbHelper.getAllEntries()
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
    val target = File(exportDir, "journal_bien_etre_${LocalDate.now()}.csv")
    val csv = buildCsvContent(delimiter, includeMetadata)
    target.writeText(csv, Charsets.UTF_8)
    return target
  }

  companion object {
    const val INTERNAL_CSV_NAME = "journal_bien_etre.csv"
  }
}
