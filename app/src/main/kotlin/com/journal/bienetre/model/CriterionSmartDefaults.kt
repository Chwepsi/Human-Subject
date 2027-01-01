package com.journal.bienetre.model

import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.roundToInt

data class TimeDurationSmartDefault(
  val defaultMinutes: Int,
  val yesterdayMinutes: Int?,
  val hasHistory: Boolean,
)

data class PassiveValueSuggestion(
  val criterionId: String,
  val rawValue: String,
  val source: String,
)

data class PassiveMergePlan(
  val autoFilledValues: Map<String, String>,
  val autoFilledBadges: Map<String, String>,
  val conflicts: Map<String, PassiveValueSuggestion>,
  val untrackedProposals: Map<String, PassiveValueSuggestion>,
)

/**
 * Pure helpers for smart time/duration defaults (C1/C2) and non-destructive passive sensor merging
 * (A6).
 */
object CriterionSmartDefaults {
  private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")

  fun computeForCriterion(
    criterion: Criterion,
    selectedDate: LocalDate,
    entriesByDate: Map<String, DailyEntry>,
  ): TimeDurationSmartDefault {
    val maxRange = if (criterion.valueType == CriterionValueType.TIME_OF_DAY) 1439 else 1440
    val selectedIso = selectedDate.toString()
    val yesterdayIso = selectedDate.minusDays(1).toString()

    val yesterdayMinutes =
      entriesByDate[yesterdayIso]
        ?.values
        ?.get(criterion.id)
        ?.let { ValueFormatters.hhMmToMinutes(it) }
        ?.takeIf { it in 0..maxRange }

    val recentHistoryMinutes =
      entriesByDate.entries
        .asSequence()
        .filter { it.key != selectedIso }
        .sortedByDescending { it.key }
        .mapNotNull { (_, entry) ->
          entry.values[criterion.id]
            ?.let { ValueFormatters.hhMmToMinutes(it) }
            ?.takeIf { it in 0..maxRange }
        }
        .take(14)
        .toList()

    val hasHistory = recentHistoryMinutes.isNotEmpty()
    val defaultMinutes =
      when {
        yesterdayMinutes != null -> yesterdayMinutes
        hasHistory && criterion.valueType == CriterionValueType.TIME_OF_DAY -> {
          val (_, mapper) =
            ValueFormatters.unwrapCircularTimeHours(recentHistoryMinutes.map { it.toDouble() })
          val unwrappedSorted = recentHistoryMinutes.map { mapper(it.toDouble()) }.sorted()
          val medianHours = medianOfSorted(unwrappedSorted)
          ((medianHours * 60.0).roundToInt() % 1440 + 1440) % 1440
        }
        hasHistory -> {
          val sorted = recentHistoryMinutes.map { it.toDouble() }.sorted()
          medianOfSorted(sorted).roundToInt().coerceIn(0, maxRange)
        }
        else -> fallbackMinutesForCriterion(criterion)
      }

    return TimeDurationSmartDefault(
      defaultMinutes = defaultMinutes,
      yesterdayMinutes = yesterdayMinutes,
      hasHistory = hasHistory,
    )
  }

  fun clampDurationPickerSelection(hours: Int, minutes: Int): Pair<Int, Int> {
    val clampedHours = hours.coerceIn(0, 24)
    val clampedMinutes = if (clampedHours == 24) 0 else minutes.coerceIn(0, 55)
    return clampedHours to clampedMinutes
  }

  fun planPassiveMerge(
    criteria: List<Criterion>,
    currentDraft: Map<String, String>,
    suggestedValues: Map<String, String>,
    sourcesById: Map<String, String>,
    declinedUntrackedIds: Set<String>,
  ): PassiveMergePlan {
    val criteriaById = criteria.associateBy { it.id }
    val autoFilledValues = mutableMapOf<String, String>()
    val autoFilledBadges = mutableMapOf<String, String>()
    val conflicts = mutableMapOf<String, PassiveValueSuggestion>()
    val untrackedProposals = mutableMapOf<String, PassiveValueSuggestion>()

    for ((id, suggestedRaw) in suggestedValues) {
      val crit = criteriaById[id] ?: continue
      // Scientific safeguard (M8): never auto-fill subjective 1..5 ratings
      if (crit.valueType == CriterionValueType.SCALE_5) continue
      val source = sourcesById[id] ?: "Auto"

      if (crit.trackingMode == TrackingMode.NONE) {
        if (id !in declinedUntrackedIds) {
          untrackedProposals[id] =
            PassiveValueSuggestion(criterionId = id, rawValue = suggestedRaw, source = source)
        }
        continue
      }

      val existingRaw = currentDraft[id]?.trim().orEmpty()
      if (existingRaw.isEmpty() || ValueFormatters.isUnknownMarker(existingRaw)) {
        autoFilledValues[id] = suggestedRaw
        autoFilledBadges[id] = source
      } else {
        val normExisting = ValueFormatters.normalizeRawValue(crit.valueType, existingRaw)
        val normSuggested = ValueFormatters.normalizeRawValue(crit.valueType, suggestedRaw)
        if (normExisting != null && normSuggested != null && normExisting == normSuggested) {
          autoFilledBadges[id] = source
        } else {
          conflicts[id] =
            PassiveValueSuggestion(criterionId = id, rawValue = suggestedRaw, source = source)
        }
      }
    }

    return PassiveMergePlan(
      autoFilledValues = autoFilledValues,
      autoFilledBadges = autoFilledBadges,
      conflicts = conflicts,
      untrackedProposals = untrackedProposals,
    )
  }

  private fun fallbackMinutesForCriterion(criterion: Criterion): Int {
    val normId = normalizeAscii(criterion.id)
    val normLabel = normalizeAscii(criterion.label)
    return when (criterion.valueType) {
      CriterionValueType.TIME_OF_DAY ->
        when {
          normId == "heure_lever" ||
            normLabel.contains("lever") ||
            normLabel.contains("reveil") -> 7 * 60
          normId == "heure_coucher" || normLabel.contains("coucher") -> 23 * 60
          normLabel.contains("matin") -> 8 * 60
          normLabel.contains("midi") || normLabel.contains("dejeuner") -> 12 * 60 + 30
          normLabel.contains("diner") || normLabel.contains("soir") -> 20 * 60
          else -> 21 * 60
        }
      CriterionValueType.DURATION ->
        when {
          normId == "duree_sommeil" || normLabel.contains("sommeil") -> 7 * 60 + 30
          normId == "duree_sport" || normLabel.contains("sport") || normLabel.contains("physique") -> 45
          normId == "temps_ecran" || normLabel.contains("ecran") -> 2 * 60 + 30
          normId == "ensoleillement" || normLabel.contains("soleil") -> 4 * 60
          normId == "plein_air" || normLabel.contains("dehors") || normLabel.contains("nature") -> 30
          normId == "loisirs" || normLabel.contains("loisir") -> 60
          else -> 60
        }
      else -> 0
    }
  }

  private fun medianOfSorted(sorted: List<Double>): Double {
    if (sorted.isEmpty()) return 0.0
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
  }

  private fun normalizeAscii(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
  }
}
