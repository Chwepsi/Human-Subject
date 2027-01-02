package com.journal.bienetre.model

import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object ValueFormatters {
  /** Explicit N/A ("Je ne sais pas / Non applicable") sentinel persisted in daily_values to distinguish MCAR skips from MNAR omissions. */
  const val UNKNOWN_VALUE_MARKER = "?"

  private val hhMmRegex = Regex("^(\\d{1,2}):(\\d{2})$")
  private val hhHRegex = Regex("^(\\d{1,2})h(\\d{2})?$", RegexOption.IGNORE_CASE)

  fun isUnknownMarker(raw: String?): Boolean = raw?.trim() == UNKNOWN_VALUE_MARKER

  fun isSatisfiedForDraft(
    type: CriterionValueType,
    raw: String?,
    allowUnknownSkip: Boolean,
  ): Boolean {
    if (raw == null) return false
    if (allowUnknownSkip && isUnknownMarker(raw)) return true
    return isValidValue(type, raw)
  }

  fun isValidValue(type: CriterionValueType, raw: String): Boolean {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == UNKNOWN_VALUE_MARKER) return false
    return when (type) {
      CriterionValueType.SCALE_5 -> trimmed.toIntOrNull()?.let { it in 1..5 } == true
      CriterionValueType.BOOLEAN -> trimmed == "0" || trimmed == "1"
      CriterionValueType.TIME_OF_DAY -> {
        val m = hhMmToMinutes(trimmed)
        m != null && m in 0..1439
      }
      CriterionValueType.DURATION -> {
        val m = hhMmToMinutes(trimmed)
        m != null && m in 0..1440
      }
      CriterionValueType.NUMBER -> {
        val d = trimmed.replace(',', '.').toDoubleOrNull()
        d != null && d.isFinite()
      }
      CriterionValueType.TEXT -> trimmed.isNotEmpty()
    }
  }

  fun normalizeRawValue(type: CriterionValueType, input: String): String? {
    val trimmed = input.trim()
    if (trimmed.isEmpty() || trimmed == UNKNOWN_VALUE_MARKER) return null
    return when (type) {
      CriterionValueType.SCALE_5 -> {
        val n = trimmed.toIntOrNull() ?: return null
        if (n in 1..5) n.toString() else null
      }
      CriterionValueType.BOOLEAN -> {
        when (trimmed.lowercase(Locale.ROOT)) {
          "1", "oui", "true", "vrai" -> "1"
          "0", "non", "false", "faux" -> "0"
          else -> null
        }
      }
      CriterionValueType.TIME_OF_DAY -> {
        val mins = parseFlexibleTimeOrDurationMinutes(trimmed) ?: return null
        if (mins in 0..1439) minutesToHhMm(mins) else null
      }
      CriterionValueType.DURATION -> {
        val mins = parseFlexibleTimeOrDurationMinutes(trimmed) ?: return null
        if (mins in 0..1440) minutesToHhMm(mins) else null
      }
      CriterionValueType.NUMBER -> {
        val d = trimmed.replace(',', '.').toDoubleOrNull() ?: return null
        if (!d.isFinite()) return null
        if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
      }
      CriterionValueType.TEXT -> trimmed
    }
  }

  private fun parseFlexibleTimeOrDurationMinutes(input: String): Int? {
    hhMmRegex.matchEntire(input)?.let { match ->
      val h = match.groupValues[1].toIntOrNull() ?: return null
      val m = match.groupValues[2].toIntOrNull() ?: return null
      if (h in 0..24 && m in 0..59) return h * 60 + m
      return null
    }
    hhHRegex.matchEntire(input)?.let { match ->
      val h = match.groupValues[1].toIntOrNull() ?: return null
      val mStr = match.groupValues[2]
      val m = if (mStr.isEmpty()) 0 else mStr.toIntOrNull() ?: return null
      if (h in 0..24 && m in 0..59) return h * 60 + m
      return null
    }
    if (input.endsWith("min", ignoreCase = true)) {
      val m = input.dropLast(3).trim().toIntOrNull() ?: return null
      if (m in 0..1440) return m
    }
    return null
  }

  fun hhMmToMinutes(raw: String): Int? {
    val match = hhMmRegex.matchEntire(raw.trim()) ?: return null
    val h = match.groupValues[1].toIntOrNull() ?: return null
    val m = match.groupValues[2].toIntOrNull() ?: return null
    if (h !in 0..24 || m !in 0..59) return null
    val total = h * 60 + m
    return if (total in 0..1440) total else null
  }

  fun minutesToHhMm(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(0, 1440)
    val h = clamped / 60
    val m = clamped % 60
    return String.format(Locale.ROOT, "%02d:%02d", h, m)
  }

  fun formatForDisplay(criterion: Criterion, raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return "—"
    if (isUnknownMarker(trimmed)) return "N/A"
    return when (criterion.valueType) {
      CriterionValueType.SCALE_5 -> "$trimmed / 5"
      CriterionValueType.BOOLEAN -> if (trimmed == "1") "Oui" else "Non"
      CriterionValueType.TIME_OF_DAY -> {
        val mins = hhMmToMinutes(trimmed) ?: return trimmed
        val h = (mins / 60) % 24
        val m = mins % 60
        String.format(Locale.ROOT, "%02dh%02d", h, m)
      }
      CriterionValueType.DURATION -> {
        val mins = hhMmToMinutes(trimmed) ?: return trimmed
        formatMinutesAsDuration(mins)
      }
      CriterionValueType.NUMBER -> {
        val d = trimmed.replace(',', '.').toDoubleOrNull()
        val numText =
          if (d == null) trimmed
          else if (d == d.toLong().toDouble()) d.toLong().toString()
          else String.format(Locale.FRANCE, "%.2f", d).trimEnd('0').trimEnd(',')
        if (criterion.unit.isNotBlank()) "$numText ${criterion.unit}" else numText
      }
      CriterionValueType.TEXT -> trimmed
    }
  }

  fun formatMinutesAsDuration(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceAtLeast(0)
    val h = clamped / 60
    val m = clamped % 60
    return when {
      h == 0 -> "$m min"
      m == 0 -> "${h}h"
      else -> String.format(Locale.ROOT, "%dh%02d", h, m)
    }
  }

  /**
   * Returns a numeric representation suitable for non-circular types, or minutes in [0, 1439] for
   * TIME_OF_DAY (which must then be unwrapped via [unwrapCircularTimeHours]).
   */
  fun toScalarOrMinutes(type: CriterionValueType, raw: String): Double? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    return when (type) {
      CriterionValueType.SCALE_5 -> trimmed.toIntOrNull()?.takeIf { it in 1..5 }?.toDouble()
      CriterionValueType.BOOLEAN ->
        when (trimmed) {
          "1" -> 1.0
          "0" -> 0.0
          else -> null
        }
      CriterionValueType.TIME_OF_DAY -> hhMmToMinutes(trimmed)?.takeIf { it in 0..1439 }?.toDouble()
      CriterionValueType.DURATION -> hhMmToMinutes(trimmed)?.div(60.0)
      CriterionValueType.NUMBER -> trimmed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
      CriterionValueType.TEXT -> null
    }
  }

  /**
   * Unwraps 24-hour clock times (in minutes [0, 1439]) onto a continuous hour axis centered around
   * the circular mean so 23:30 and 00:30 are 1.0 hour apart instead of 23.0 hours apart.
   */
  fun unwrapCircularTimeHours(minutesList: List<Double>): Pair<Double, (Double) -> Double> {
    if (minutesList.isEmpty()) return 0.0 to { it / 60.0 }
    var sumSin = 0.0
    var sumCos = 0.0
    for (m in minutesList) {
      val theta = 2.0 * PI * (m / 1440.0)
      sumSin += sin(theta)
      sumCos += cos(theta)
    }
    var meanAngle = atan2(sumSin, sumCos)
    if (meanAngle < 0.0) meanAngle += 2.0 * PI
    val meanHours = (meanAngle / (2.0 * PI)) * 24.0

    val mapper: (Double) -> Double = { minutes ->
      val rawHours = minutes / 60.0
      var diff = rawHours - meanHours
      while (diff > 12.0) diff -= 24.0
      while (diff < -12.0) diff += 24.0
      meanHours + diff
    }
    return meanHours to mapper
  }

  fun formatNumericPrediction(criterion: Criterion, numericValue: Double): String {
    return when (criterion.valueType) {
      CriterionValueType.SCALE_5 -> {
        val clamped = numericValue.coerceIn(1.0, 5.0)
        String.format(Locale.FRANCE, "%.1f / 5", clamped)
      }
      CriterionValueType.BOOLEAN -> {
        val pct = (numericValue.coerceIn(0.0, 1.0) * 100.0).roundToInt()
        if (pct >= 50) "Oui ($pct %)" else "Non (${100 - pct} %)"
      }
      CriterionValueType.TIME_OF_DAY -> {
        val totalMinutes = ((numericValue * 60.0).roundToInt() % 1440 + 1440) % 1440
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        String.format(Locale.ROOT, "%02dh%02d", h, m)
      }
      CriterionValueType.DURATION -> {
        val totalMinutes = (numericValue * 60.0).roundToInt().coerceIn(0, 1440)
        formatMinutesAsDuration(totalMinutes)
      }
      CriterionValueType.NUMBER -> {
        val formatted =
          String.format(Locale.FRANCE, "%.1f", numericValue).trimEnd('0').trimEnd(',')
        if (criterion.unit.isNotBlank()) "$formatted ${criterion.unit}" else formatted
      }
      CriterionValueType.TEXT -> "—"
    }
  }

  /**
   * Computes hours elapsed after the natural end of [entryDate] (04:00 AM of the following day).
   * Entries submitted during [entryDate] or before 04:00 AM the next morning have 0.0 delay.
   */
  fun computeRetrospectiveDelayHours(entryDate: LocalDate, submittedAt: ZonedDateTime): Double {
    val naturalEnd = entryDate.plusDays(1).atTime(4, 0).atZone(submittedAt.zone)
    if (!submittedAt.isAfter(naturalEnd)) return 0.0
    val minutes = Duration.between(naturalEnd, submittedAt).toMinutes().coerceAtLeast(0L)
    return minutes / 60.0
  }
}
