package com.journal.bienetre.data

import com.journal.bienetre.model.CorrelationResult
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

object CsvExporter {
  private val nonAlphaNumRegex = Regex("[^a-z0-9]+")
  private val combiningMarksRegex = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val reservedIds = setOf("date", "commentaire")

  /** Generates a unique, accent-free snake_case CSV column ID for a custom criterion. */
  fun slugifyCriterionId(name: String, existingIds: Set<String>): String {
    val decomposed = Normalizer.normalize(name.trim(), Normalizer.Form.NFD)
    val ascii = combiningMarksRegex.replace(decomposed, "").lowercase()
    val rawSlug = nonAlphaNumRegex.replace(ascii, "_").trim('_')
    val base =
      when {
        rawSlug.isEmpty() -> "critere"
        rawSlug in reservedIds -> "critere_$rawSlug"
        else -> rawSlug
      }

    if (base !in existingIds) return base
    var suffix = 2
    while ("${base}_$suffix" in existingIds) {
      suffix++
    }
    return "${base}_$suffix"
  }

  /**
   * Returns CSV columns in stable sort order: every currently tracked criterion plus any criterion
   * that already has recorded values in historical entries so past data is never dropped.
   */
  fun activeCsvColumns(criteria: List<Criterion>, entries: List<DailyEntry>): List<Criterion> {
    val valuedIds = entries.flatMap { it.values.keys }.toSet()
    return criteria
      .filter { it.trackingMode != TrackingMode.NONE || it.id in valuedIds }
      .sortedWith(compareBy<Criterion> { it.sortOrder }.thenBy { it.id })
  }

  fun escapeCsvField(value: String, delimiter: Char): String {
    val needsQuotes =
      value.contains(delimiter) ||
        value.contains('"') ||
        value.contains('\n') ||
        value.contains('\r')
    if (!needsQuotes) return value
    return "\"" + value.replace("\"", "\"\"") + "\""
  }

  private val metaColumns =
    listOf(
      "meta_delai_retro_h",
      "meta_heure_saisie",
      "meta_duree_saisie_s",
      "meta_interactions",
      "meta_modifications",
      "meta_ordre_contrebalance",
      "meta_capteurs_passifs",
      "meta_mode_saisie",
      "meta_journee_atypique",
    )

  fun generateCsv(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    delimiter: Char = ',',
    includeMetadata: Boolean = false,
  ): String {
    val columns = activeCsvColumns(criteria, entries)
    val sortedEntries = entries.sortedBy { it.date }
    val sb = StringBuilder()

    val header = buildList {
      add("date")
      columns.forEach { add(it.id) }
      add("commentaire")
      if (includeMetadata) addAll(metaColumns)
    }
    sb.append(header.joinToString(delimiter.toString()) { escapeCsvField(it, delimiter) })
    sb.append('\n')

    for (entry in sortedEntries) {
      val row = buildList {
        add(entry.date)
        columns.forEach { criterion ->
          val raw = entry.values[criterion.id] ?: ""
          val cell =
            if (ValueFormatters.isUnknownMarker(raw)) {
              if (includeMetadata) "NA" else ""
            } else {
              raw
            }
          add(cell)
        }
        add(entry.comment)
        if (includeMetadata) {
          val m = entry.metadata
          if (m.submittedAtEpochMs > 0L || m.isAtypical) {
            if (m.submittedAtEpochMs > 0L) {
              add(String.format(Locale.ROOT, "%.1f", m.retrospectiveDelayHours))
              add(
                if (m.submitMinutesOfDay in 0..1439) ValueFormatters.minutesToHhMm(m.submitMinutesOfDay)
                else ""
              )
              add(((m.activeDurationMs / 100.0).roundToInt() / 10.0).toString())
              add(m.interactionCount.toString())
              add(m.editCount.toString())
              add(if (m.orderCounterbalanced) "1" else "0")
              add(m.passiveSensorCount.toString())
              add(m.entryMode.wireValue)
            } else {
              repeat(metaColumns.size - 1) { add("") }
            }
            add(if (m.isAtypical) "1" else "0")
          } else {
            repeat(metaColumns.size) { add("") }
          }
        }
      }
      sb.append(row.joinToString(delimiter.toString()) { escapeCsvField(it, delimiter) })
      sb.append('\n')
    }
    return sb.toString()
  }

  /**
   * Parses an exported CSV (auto-detecting ',' vs ';') into [DailyEntry] items mapped against
   * [existingCriteria]. Supports quoted multiline fields per RFC-4180.
   */
  fun parseCsv(csvContent: String, existingCriteria: List<Criterion>): List<DailyEntry> {
    val cleaned = csvContent.removePrefix("\uFEFF")
    if (cleaned.isBlank()) return emptyList()

    val firstLine = cleaned.lineSequence().firstOrNull { it.isNotBlank() } ?: return emptyList()
    val delimiter = if (countDelimiterOutsideQuotes(firstLine, ';') > countDelimiterOutsideQuotes(firstLine, ',')) ';' else ','
    val rows = parseCsvRows(cleaned, delimiter)
    if (rows.size < 2) return emptyList()

    val header = rows.first().map { it.trim() }
    val dateIdx = header.indexOf("date")
    if (dateIdx < 0) return emptyList()
    val commentIdx = header.indexOf("commentaire")
    val metaDelayIdx = header.indexOf("meta_delai_retro_h")
    val metaTimeIdx = header.indexOf("meta_heure_saisie")
    val metaDurIdx = header.indexOf("meta_duree_saisie_s")
    val metaInterIdx = header.indexOf("meta_interactions")
    val metaEditIdx = header.indexOf("meta_modifications")
    val metaOrderIdx = header.indexOf("meta_ordre_contrebalance")
    val metaPassiveIdx = header.indexOf("meta_capteurs_passifs")
    val metaModeIdx = header.indexOf("meta_mode_saisie")
    val metaAtypicalIdx = header.indexOf("meta_journee_atypique")
    val criteriaById = existingCriteria.associateBy { it.id }

    val entries = mutableListOf<DailyEntry>()
    for (rowIdx in 1 until rows.size) {
      val row = rows[rowIdx]
      val rawDate = row.getOrNull(dateIdx)?.trim() ?: continue
      val parsedDate = runCatching { LocalDate.parse(rawDate) }.getOrNull() ?: continue

      val values = mutableMapOf<String, String>()
      for (colIdx in header.indices) {
        if (colIdx == dateIdx || colIdx == commentIdx || header[colIdx] in metaColumns) continue
        val colId = header[colIdx]
        val criterion = criteriaById[colId] ?: continue
        val rawCell = row.getOrNull(colIdx)?.trim().orEmpty()
        if (rawCell.isEmpty()) continue
        if (rawCell.equals("NA", ignoreCase = true) || ValueFormatters.isUnknownMarker(rawCell)) {
          if (SurveyScienceCatalog.specFor(criterion).allowUnknownSkip) {
            values[colId] = ValueFormatters.UNKNOWN_VALUE_MARKER
          }
          continue
        }
        val normalized = ValueFormatters.normalizeRawValue(criterion.valueType, rawCell)
        if (normalized != null) {
          values[colId] = normalized
        }
      }

      val comment = if (commentIdx >= 0) row.getOrNull(commentIdx)?.trim().orEmpty() else ""
      val parsedDelay =
        if (metaDelayIdx >= 0) row.getOrNull(metaDelayIdx)?.trim()?.toDoubleOrNull() else null
      val parsedMins =
        if (metaTimeIdx >= 0) row.getOrNull(metaTimeIdx)?.trim()?.let { ValueFormatters.hhMmToMinutes(it) }
        else null
      val parsedDurMs =
        if (metaDurIdx >= 0) row.getOrNull(metaDurIdx)?.trim()?.toDoubleOrNull()?.let { (it * 1000.0).roundToInt().toLong() }
        else null
      val parsedInter =
        if (metaInterIdx >= 0) row.getOrNull(metaInterIdx)?.trim()?.toIntOrNull() else null
      val parsedEdits =
        if (metaEditIdx >= 0) row.getOrNull(metaEditIdx)?.trim()?.toIntOrNull() else null
      val parsedOrder =
        if (metaOrderIdx >= 0) row.getOrNull(metaOrderIdx)?.trim() == "1" else false
      val parsedPassive =
        if (metaPassiveIdx >= 0) row.getOrNull(metaPassiveIdx)?.trim()?.toIntOrNull() else null
      val parsedEntryMode =
        if (metaModeIdx >= 0) row.getOrNull(metaModeIdx)?.trim()?.takeIf { it.isNotEmpty() }?.let { EntryMode.fromWire(it) }
        else null
      val parsedAtypical =
        if (metaAtypicalIdx >= 0) row.getOrNull(metaAtypicalIdx)?.trim() == "1" else false

      val hasMeta = parsedDelay != null || parsedMins != null || parsedDurMs != null || parsedEntryMode != null
      val metadata =
        if (hasMeta || parsedAtypical) {
          EntryMetadata(
            submittedAtEpochMs = if (hasMeta) System.currentTimeMillis() else 0L,
            activeDurationMs = parsedDurMs ?: 0L,
            interactionCount = parsedInter ?: 0,
            editCount = parsedEdits ?: 0,
            retrospectiveDelayHours = parsedDelay ?: 0.0,
            submitMinutesOfDay = parsedMins ?: -1,
            orderCounterbalanced = parsedOrder,
            passiveSensorCount = parsedPassive ?: 0,
            entryMode = parsedEntryMode ?: EntryMode.FULL,
            isAtypical = parsedAtypical,
          )
        } else {
          EntryMetadata()
        }

      entries.add(
        DailyEntry(
          date = parsedDate.toString(),
          values = values,
          comment = comment,
          metadata = metadata,
        )
      )
    }
    return entries
  }

  private fun countDelimiterOutsideQuotes(line: String, delimiter: Char): Int {
    var count = 0
    var inQuotes = false
    for (ch in line) {
      if (ch == '"') inQuotes = !inQuotes
      else if (ch == delimiter && !inQuotes) count++
    }
    return count
  }

  private fun parseCsvRows(content: String, delimiter: Char): List<List<String>> {
    val rows = mutableListOf<List<String>>()
    var currentRow = mutableListOf<String>()
    val currentField = StringBuilder()
    var inQuotes = false
    var i = 0

    while (i < content.length) {
      val ch = content[i]
      if (inQuotes) {
        if (ch == '"') {
          if (i + 1 < content.length && content[i + 1] == '"') {
            currentField.append('"')
            i++
          } else {
            inQuotes = false
          }
        } else {
          currentField.append(ch)
        }
      } else {
        when (ch) {
          '"' -> inQuotes = true
          delimiter -> {
            currentRow.add(currentField.toString())
            currentField.setLength(0)
          }
          '\r' -> {
            if (i + 1 < content.length && content[i + 1] == '\n') i++
            currentRow.add(currentField.toString())
            currentField.setLength(0)
            if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
            currentRow = mutableListOf()
          }
          '\n' -> {
            currentRow.add(currentField.toString())
            currentField.setLength(0)
            if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
            currentRow = mutableListOf()
          }
          else -> currentField.append(ch)
        }
      }
      i++
    }

    if (currentField.isNotEmpty() || currentRow.isNotEmpty()) {
      currentRow.add(currentField.toString())
      if (currentRow.any { it.isNotEmpty() }) rows.add(currentRow)
    }
    return rows
  }

  /**
   * Computes Pearson correlation coefficients for every pair of active quantitative/boolean
   * criteria sharing at least [minSharedDays] recorded days with non-zero variance.
   * TIME_OF_DAY criteria are unwrapped around their circular mean prior to correlation.
   */
  fun computeCorrelations(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    minSharedDays: Int = 7,
  ): List<CorrelationResult> {
    val columns =
      activeCsvColumns(criteria, entries).filter { it.valueType.isQuantitative }

    // Precompute numeric series (applying circular unwrapping for TIME_OF_DAY)
    val numericByCriterionId = mutableMapOf<String, Map<String, Double>>()
    for (criterion in columns) {
      val rawByDate =
        entries.mapNotNull { entry ->
          val raw = entry.values[criterion.id] ?: return@mapNotNull null
          val num = ValueFormatters.toScalarOrMinutes(criterion.valueType, raw) ?: return@mapNotNull null
          entry.date to num
        }
      if (criterion.valueType == CriterionValueType.TIME_OF_DAY) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(rawByDate.map { it.second })
        numericByCriterionId[criterion.id] = rawByDate.associate { it.first to mapper(it.second) }
      } else {
        numericByCriterionId[criterion.id] = rawByDate.toMap()
      }
    }

    val results = mutableListOf<CorrelationResult>()
    for (i in columns.indices) {
      for (j in (i + 1) until columns.size) {
        val critA = columns[i]
        val critB = columns[j]
        val mapA = numericByCriterionId[critA.id] ?: continue
        val mapB = numericByCriterionId[critB.id] ?: continue

        val pairs =
          mapA.entries.mapNotNull { (date, a) ->
            val b = mapB[date] ?: return@mapNotNull null
            a to b
          }
        if (pairs.size < minSharedDays) continue

        val n = pairs.size.toDouble()
        val meanA = pairs.sumOf { it.first } / n
        val meanB = pairs.sumOf { it.second } / n

        var num = 0.0
        var sumSqA = 0.0
        var sumSqB = 0.0
        for ((a, b) in pairs) {
          val da = a - meanA
          val db = b - meanB
          num += da * db
          sumSqA += da * da
          sumSqB += db * db
        }

        val denom = sqrt(sumSqA * sumSqB)
        if (denom <= 1e-9) continue

        val r = (num / denom).coerceIn(-1.0, 1.0)
        results.add(
          CorrelationResult(
            criterionA = critA,
            criterionB = critB,
            coefficient = r,
            sharedDays = pairs.size,
          )
        )
      }
    }

    return results.sortedByDescending {
      abs(it.coefficient) * (it.sharedDays.toDouble() / (it.sharedDays + 6.0))
    }
  }
}
