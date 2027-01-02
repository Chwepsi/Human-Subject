package com.journal.bienetre.model

import com.journal.bienetre.analytics.ReliabilityTier
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.IsoFields
import kotlin.math.roundToInt

data class BenevolentStreakSummary(
  val currentStreakDays: Int = 0,
  val bestStreakDays: Int = 0,
  val jokerUsedThisWeek: Boolean = false,
  val jokerDatesInCurrentStreak: Set<LocalDate> = emptySet(),
  val isTodayFilled: Boolean = false,
  val totalFilledDays: Int = 0,
)

data class SmartReminderEstimate(
  val minutesOfDay: Int = 21 * 60 + 30,
  val sampleCount: Int = 0,
  val isFromHistory: Boolean = false,
)

data class AnalysisMilestoneProgress(
  val sampleSize: Int,
  val targetCount: Int,
  val remainingDays: Int,
  val progressFraction: Float,
  val currentTier: ReliabilityTier,
  val nextTier: ReliabilityTier?,
  val headlineFr: String,
  val subtitleFr: String,
)

data class CatchUpBannerState(
  val missingDates: List<LocalDate>,
  val targetDate: LocalDate,
  val recommendShortMode: Boolean,
  val headlineFr: String,
  val actionLabelFr: String,
  val recallBiasNoteFr: String?,
)

data class CalendarDayCellState(
  val date: LocalDate,
  val satisfactionScore: Int?,
  val hasEntry: Boolean,
  val hasDraft: Boolean,
  val isMissingPast: Boolean,
  val isJokerBridged: Boolean,
  val isToday: Boolean,
  val isFuture: Boolean,
  val displayColorLevel: Int? = satisfactionScore,
  val booleanValue: Boolean? = null,
  val formattedValue: String? = null,
)

data class PersonalQuintileScale(
  val criterionId: String,
  val valueType: CriterionValueType,
  val cutoffs: List<Double>, // 4 ascending cutoffs partitioning into 5 quintiles (1..5)
  val minDisplay: String,
  val maxDisplay: String,
  val circularMapper: ((Double) -> Double)? = null,
) {
  fun levelForRawValue(raw: String): Int? {
    val scalar = ValueFormatters.toScalarOrMinutes(valueType, raw) ?: return null
    val v = circularMapper?.invoke(scalar) ?: scalar
    var bucket = 1
    for (c in cutoffs) {
      if (v > c) bucket++
    }
    return bucket.coerceIn(1, 5)
  }
}

data class SaveClosureSnapshot(
  val dateIso: String,
  val completionSeconds: Int,
  val streakDays: Int,
  val outcomeLabel: String,
  val todayScoreDisplay: String?,
  val historicalMeanDisplay: String?,
  val insightText: String,
  val isSoberMode: Boolean = false,
)

/**
 * Pure Kotlin domain logic for Sprint 2 — Régularité (M1, M4, M5, M6, M7, D2).
 */
object Sprint2RegularityLogic {
  private data class IsoWeekKey(val weekYear: Int, val weekOfYear: Int)

  private fun isoWeekKey(date: LocalDate): IsoWeekKey =
    IsoWeekKey(
      weekYear = date.get(IsoFields.WEEK_BASED_YEAR),
      weekOfYear = date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
    )

  /**
   * M4: Computes a benevolent streak allowing 1 missed day ("joker") per ISO week
   * without breaking the chain. Today (if unfilled) does not break the streak or consume a joker.
   */
  fun computeBenevolentStreak(
    entriesByDate: Map<String, DailyEntry>,
    today: LocalDate = LocalDate.now(),
  ): BenevolentStreakSummary {
    val filledDates =
      entriesByDate.keys
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        .filter { !it.isAfter(today) }
        .toSet()

    if (filledDates.isEmpty()) {
      return BenevolentStreakSummary()
    }

    val earliestFilled = filledDates.min()
    val isTodayFilled = today in filledDates

    val currentRun =
      traceBenevolentChainBackward(
        startDate = today,
        earliestDate = earliestFilled,
        filledDates = filledDates,
        includeStartIfUnfilled = true,
      )

    val jokerUsedThisWeek =
      currentRun.jokerDates.any { isoWeekKey(it) == isoWeekKey(today) }

    var bestStreak = currentRun.filledCount
    for (anchor in filledDates) {
      val run =
        traceBenevolentChainBackward(
          startDate = anchor,
          earliestDate = earliestFilled,
          filledDates = filledDates,
          includeStartIfUnfilled = false,
        )
      if (run.filledCount > bestStreak) {
        bestStreak = run.filledCount
      }
    }

    return BenevolentStreakSummary(
      currentStreakDays = currentRun.filledCount,
      bestStreakDays = bestStreak,
      jokerUsedThisWeek = jokerUsedThisWeek,
      jokerDatesInCurrentStreak = currentRun.jokerDates,
      isTodayFilled = isTodayFilled,
      totalFilledDays = filledDates.size,
    )
  }

  private data class ChainTraceResult(
    val filledCount: Int,
    val jokerDates: Set<LocalDate>,
  )

  private fun traceBenevolentChainBackward(
    startDate: LocalDate,
    earliestDate: LocalDate,
    filledDates: Set<LocalDate>,
    includeStartIfUnfilled: Boolean,
  ): ChainTraceResult {
    var confirmedCount = 0
    val confirmedJokersByWeek = HashMap<IsoWeekKey, LocalDate>()
    val tentativeJokersByWeek = HashMap<IsoWeekKey, LocalDate>()

    if (startDate in filledDates) {
      confirmedCount = 1
    } else if (!includeStartIfUnfilled) {
      return ChainTraceResult(0, emptySet())
    }

    var cursor = startDate.minusDays(1)
    while (!cursor.isBefore(earliestDate)) {
      if (cursor in filledDates) {
        confirmedCount++
        if (tentativeJokersByWeek.isNotEmpty()) {
          confirmedJokersByWeek.putAll(tentativeJokersByWeek)
          tentativeJokersByWeek.clear()
        }
      } else {
        val wk = isoWeekKey(cursor)
        if (wk in confirmedJokersByWeek || wk in tentativeJokersByWeek) {
          break
        }
        tentativeJokersByWeek[wk] = cursor
      }
      cursor = cursor.minusDays(1)
    }

    return ChainTraceResult(
      filledCount = confirmedCount,
      jokerDates = confirmedJokersByWeek.values.toSet(),
    )
  }

  /**
   * M1: Estimates the user's habitual submission time as the circular median of `submitMinutesOfDay`
   * across the 14 most recent entries with valid paradata, falling back to 21:30.
   */
  fun computeSmartReminderTime(entries: Collection<DailyEntry>): SmartReminderEstimate {
    val recentMinutes =
      entries
        .asSequence()
        .filter { it.metadata.submitMinutesOfDay in 0..1439 }
        .sortedByDescending { it.date }
        .take(14)
        .map { it.metadata.submitMinutesOfDay.toDouble() }
        .toList()

    if (recentMinutes.isEmpty()) {
      return SmartReminderEstimate(
        minutesOfDay = 21 * 60 + 30,
        sampleCount = 0,
        isFromHistory = false,
      )
    }

    val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(recentMinutes)
    val unwrappedSorted = recentMinutes.map { mapper(it) }.sorted()
    val mid = unwrappedSorted.size / 2
    val medianHours =
      if (unwrappedSorted.size % 2 == 1) unwrappedSorted[mid]
      else (unwrappedSorted[mid - 1] + unwrappedSorted[mid]) / 2.0
    val medianMinutes = (((medianHours * 60.0).roundToInt() % 1440) + 1440) % 1440

    return SmartReminderEstimate(
      minutesOfDay = medianMinutes,
      sampleCount = recentMinutes.size,
      isFromHistory = true,
    )
  }

  /**
   * M6: Computes progress toward the next ReliabilityTier milestone (7 / 20 / 50 days).
   */
  fun computeAnalysisMilestone(
    sampleSize: Int,
    targetLabel: String = "vos premiers leviers",
  ): AnalysisMilestoneProgress {
    val safeCount = sampleSize.coerceAtLeast(0)
    return when {
      safeCount < 7 -> {
        val remaining = 7 - safeCount
        val dayWord = if (remaining == 1) "journée" else "journées"
        AnalysisMilestoneProgress(
          sampleSize = safeCount,
          targetCount = 7,
          remainingDays = remaining,
          progressFraction = (safeCount / 7f).coerceIn(0f, 1f),
          currentTier = ReliabilityTier.INSUFFICIENT,
          nextTier = ReliabilityTier.EXPLORATORY,
          headlineFr = "Encore $remaining $dayWord pour découvrir vos premiers leviers",
          subtitleFr = "$safeCount / 7 journées renseignées",
        )
      }
      safeCount < 20 -> {
        val remaining = 20 - safeCount
        val dayWord = if (remaining == 1) "journée" else "journées"
        AnalysisMilestoneProgress(
          sampleSize = safeCount,
          targetCount = 20,
          remainingDays = remaining,
          progressFraction = (safeCount / 20f).coerceIn(0f, 1f),
          currentTier = ReliabilityTier.EXPLORATORY,
          nextTier = ReliabilityTier.MODERATE,
          headlineFr = "Encore $remaining $dayWord pour passer en fiabilité Modérée",
          subtitleFr = "$safeCount / 20 journées · Premiers leviers actifs ($targetLabel)",
        )
      }
      safeCount < 50 -> {
        val remaining = 50 - safeCount
        val dayWord = if (remaining == 1) "journée" else "journées"
        AnalysisMilestoneProgress(
          sampleSize = safeCount,
          targetCount = 50,
          remainingDays = remaining,
          progressFraction = (safeCount / 50f).coerceIn(0f, 1f),
          currentTier = ReliabilityTier.MODERATE,
          nextTier = ReliabilityTier.HIGH,
          headlineFr = "Encore $remaining $dayWord pour atteindre le modèle Solide",
          subtitleFr = "$safeCount / 50 journées · Fiabilité modérée active",
        )
      }
      else -> {
        AnalysisMilestoneProgress(
          sampleSize = safeCount,
          targetCount = 50,
          remainingDays = 0,
          progressFraction = 1f,
          currentTier = ReliabilityTier.HIGH,
          nextTier = null,
          headlineFr = "Modèle haute fiabilité actif ($safeCount journées)",
          subtitleFr = "Tous les paliers d'analyse sont débloqués",
        )
      }
    }
  }

  /**
   * M7: Computes guided catch-up banner state when recent days after the user's first historical
   * entry are unfilled.
   */
  fun computeCatchUpGuidance(
    entriesByDate: Map<String, DailyEntry>,
    today: LocalDate = LocalDate.now(),
    lookbackDays: Int = 7,
  ): CatchUpBannerState? {
    val earliestPastEntry =
      entriesByDate.keys
        .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
        .filter { it.isBefore(today) }
        .minOrNull() ?: return null

    val windowStart = maxOf(earliestPastEntry.plusDays(1), today.minusDays(lookbackDays.toLong()))
    val windowEnd = today.minusDays(1)
    if (windowStart.isAfter(windowEnd)) return null

    val missingDates = mutableListOf<LocalDate>()
    var d = windowStart
    while (!d.isAfter(windowEnd)) {
      if (d.toString() !in entriesByDate) {
        missingDates.add(d)
      }
      d = d.plusDays(1)
    }
    if (missingDates.isEmpty()) return null

    val yesterday = today.minusDays(1)
    val dayBeforeYesterday = today.minusDays(2)
    val targetDate = if (yesterday in missingDates) yesterday else missingDates.last()

    return if (missingDates.size <= 2) {
      val headline =
        when {
          missingDates.size == 1 && missingDates.first() == yesterday ->
            "Hier n'est pas rempli"
          missingDates.size == 2 && yesterday in missingDates && dayBeforeYesterday in missingDates ->
            "Hier et avant-hier ne sont pas remplis"
          missingDates.size == 1 -> "1 jour récent n'est pas rempli"
          else -> "2 jours récents ne sont pas remplis"
        }
      CatchUpBannerState(
        missingDates = missingDates,
        targetDate = targetDate,
        recommendShortMode = false,
        headlineFr = headline,
        actionLabelFr = "Remplir en 20 s",
        recallBiasNoteFr = null,
      )
    } else {
      CatchUpBannerState(
        missingDates = missingDates,
        targetDate = targetDate,
        recommendShortMode = true,
        headlineFr = "${missingDates.size} jours récents non remplis",
        actionLabelFr = "Version courte (nécessaires seulement)",
        recallBiasNoteFr =
          "Au-delà de 2 jours, la mémoire lisse les ressentis (biais de rappel) : seuls les critères nécessaires sont proposés.",
      )
    }
  }

  /**
   * Lot 2 #9: Returns true when closure feedback must remain sober and neutral
   * (low score <= 2/5 on a subjective scale, or active N-of-1 experiment to prevent Hawthorne bias).
   */
  fun shouldUseSoberClosure(
    outcomeCriterion: Criterion?,
    rawOutcomeValue: String?,
    hasActiveExperiment: Boolean,
  ): Boolean {
    if (hasActiveExperiment) return true
    if (outcomeCriterion?.valueType == CriterionValueType.SCALE_5) {
      val score = rawOutcomeValue?.toIntOrNull()
      if (score != null && score <= 2) return true
    }
    return false
  }

  /**
   * Lot 2 #6: Computes personal quintile thresholds (5 levels) for continuous criteria
   * (DURATION, NUMBER, TIME_OF_DAY) so calendar cells reflect the user's own distribution.
   */
  fun computePersonalQuintiles(
    criterion: Criterion,
    entriesByDate: Map<String, DailyEntry>,
  ): PersonalQuintileScale? {
    if (
      criterion.valueType != CriterionValueType.DURATION &&
        criterion.valueType != CriterionValueType.NUMBER &&
        criterion.valueType != CriterionValueType.TIME_OF_DAY
    ) {
      return null
    }
    val rawScalars =
      entriesByDate.values.mapNotNull { entry ->
        val raw = entry.values[criterion.id] ?: return@mapNotNull null
        ValueFormatters.toScalarOrMinutes(criterion.valueType, raw)
      }
    if (rawScalars.isEmpty()) return null

    val circularMapper: ((Double) -> Double)? =
      if (criterion.valueType == CriterionValueType.TIME_OF_DAY) {
        ValueFormatters.unwrapCircularTimeHours(rawScalars).second
      } else {
        null
      }
    val sorted = rawScalars.map { circularMapper?.invoke(it) ?: it }.sorted()
    val minVal = sorted.first()
    val maxVal = sorted.last()

    fun quantile(q: Double): Double {
      if (sorted.size == 1) return sorted[0]
      val pos = q * (sorted.size - 1)
      val lo = pos.toInt().coerceIn(0, sorted.lastIndex)
      val hi = (lo + 1).coerceIn(0, sorted.lastIndex)
      val frac = pos - lo
      return sorted[lo] * (1.0 - frac) + sorted[hi] * frac
    }

    val cutoffs = listOf(quantile(0.20), quantile(0.40), quantile(0.60), quantile(0.80))
    return PersonalQuintileScale(
      criterionId = criterion.id,
      valueType = criterion.valueType,
      cutoffs = cutoffs,
      minDisplay = ValueFormatters.formatNumericPrediction(criterion, minVal),
      maxDisplay = ValueFormatters.formatNumericPrediction(criterion, maxVal),
      circularMapper = circularMapper,
    )
  }

  /**
   * Resolves (colorLevel 1..5, booleanValue, formattedValue) for any entry and selected criterion.
   */
  fun resolveCalendarCellVisual(
    entry: DailyEntry?,
    outcomeCriterionId: String,
    selectedCriterion: Criterion?,
    quintiles: PersonalQuintileScale?,
  ): Triple<Int?, Boolean?, String?> {
    if (entry == null) return Triple(null, null, null)
    val critId = selectedCriterion?.id ?: outcomeCriterionId
    val raw = entry.values[critId] ?: return Triple(null, null, null)
    if (ValueFormatters.isUnknownMarker(raw)) return Triple(null, null, "N/A")

    val valueType = selectedCriterion?.valueType ?: CriterionValueType.SCALE_5
    val formatted =
      if (selectedCriterion != null) ValueFormatters.formatForDisplay(selectedCriterion, raw)
      else raw

    return when (valueType) {
      CriterionValueType.SCALE_5 -> {
        val score = raw.toIntOrNull()?.takeIf { it in 1..5 }
        Triple(score, null, formatted)
      }
      CriterionValueType.BOOLEAN -> {
        val b =
          when (raw.trim()) {
            "1" -> true
            "0" -> false
            else -> null
          }
        Triple(null, b, formatted)
      }
      CriterionValueType.DURATION,
      CriterionValueType.NUMBER,
      CriterionValueType.TIME_OF_DAY -> {
        val lvl = quintiles?.levelForRawValue(raw)
        Triple(lvl, null, formatted)
      }
      CriterionValueType.TEXT -> Triple(null, null, formatted)
    }
  }

  /**
   * D2 & M4 & Lot 2 #6: Builds Monday-aligned calendar cells for [yearMonth], padding leading slots with null.
   */
  fun buildMonthCalendarCells(
    yearMonth: YearMonth,
    entriesByDate: Map<String, DailyEntry>,
    draftsByDate: Map<String, EntryDraft>,
    jokerDates: Set<LocalDate> = emptySet(),
    today: LocalDate = LocalDate.now(),
    outcomeCriterionId: String = "satisfaction",
    selectedCriterion: Criterion? = null,
    quintiles: PersonalQuintileScale? = null,
  ): List<CalendarDayCellState?> {
    val firstDay = yearMonth.atDay(1)
    val leadingEmptyCount = (firstDay.dayOfWeek.value - DayOfWeek.MONDAY.value).coerceIn(0, 6)
    val cells = ArrayList<CalendarDayCellState?>(leadingEmptyCount + yearMonth.lengthOfMonth())
    repeat(leadingEmptyCount) { cells.add(null) }

    val effectiveQuintiles =
      quintiles
        ?: selectedCriterion?.let { computePersonalQuintiles(it, entriesByDate) }

    for (day in 1..yearMonth.lengthOfMonth()) {
      val date = yearMonth.atDay(day)
      val iso = date.toString()
      val entry = entriesByDate[iso]
      val hasEntry = entry != null
      val hasDraft = iso in draftsByDate
      val (colorLevel, boolVal, formatted) =
        resolveCalendarCellVisual(
          entry = entry,
          outcomeCriterionId = outcomeCriterionId,
          selectedCriterion = selectedCriterion,
          quintiles = effectiveQuintiles,
        )
      val isFuture = date.isAfter(today)
      cells.add(
        CalendarDayCellState(
          date = date,
          satisfactionScore =
            if (selectedCriterion == null || selectedCriterion.valueType == CriterionValueType.SCALE_5) {
              colorLevel
            } else {
              null
            },
          hasEntry = hasEntry,
          hasDraft = hasDraft,
          isMissingPast = date.isBefore(today) && !hasEntry,
          isJokerBridged = date in jokerDates,
          isToday = date == today,
          isFuture = isFuture,
          displayColorLevel = colorLevel,
          booleanValue = boolVal,
          formattedValue = formatted,
        )
      )
    }
    return cells
  }
}
