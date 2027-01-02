package com.journal.bienetre.model

import com.journal.bienetre.analytics.ResidualSurpriseReport
import com.journal.bienetre.data.CsvExporter
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class DatasetDerivedState(
  val sortedEntriesDesc: List<DailyEntry> = emptyList(),
  val activeCsvColumns: List<Criterion> = emptyList(),
  val correlations: List<CorrelationResult> = emptyList(),
  val analyzableTargets: List<Criterion> = emptyList(),
  val textSuggestionsByCriterion: Map<String, List<String>> = emptyMap(),
)

data class OrderedCriteriaLists(
  val required: List<Criterion> = emptyList(),
  val optionalVisible: List<Criterion> = emptyList(),
  val optionalHidden: List<Criterion> = emptyList(),
  val allOptional: List<Criterion> = emptyList(),
)

/**
 * G3: Pure calculators for derived UI state fields so Compose recomposition and keystrokes
 * never re-scan the whole history or re-compute correlations.
 */
object DerivedUiStateCalculator {
  const val PLANNED_MISSINGNESS_MIN_OPTIONAL = 4
  const val PLANNED_MISSINGNESS_DAILY_COUNT = 2

  fun computeOrderedLists(
    criteria: List<Criterion>,
    selectedDate: LocalDate,
    antiBiasEnabled: Boolean,
    frozenOrderIds: List<String>,
    plannedMissingnessEnabled: Boolean = false,
    passiveOrFilledOptionalIds: Set<String> = emptySet(),
  ): Pair<List<Criterion>, List<Criterion>> {
    val bundle =
      computeOrderedListsWithRotation(
        criteria = criteria,
        selectedDate = selectedDate,
        antiBiasEnabled = antiBiasEnabled,
        frozenOrderIds = frozenOrderIds,
        plannedMissingnessEnabled = plannedMissingnessEnabled,
        passiveOrFilledOptionalIds = passiveOrFilledOptionalIds,
      )
    return bundle.required to bundle.optionalVisible
  }

  /**
   * Lot 2 #5: Planned Missingness Design (MCAR by construction).
   * When enabled and at least 4 optional criteria are tracked, selects 2 optional criteria per day
   * deterministically via a shuffled cyclic traversal so every optional criterion gets balanced
   * coverage over 14 days, while always keeping optional criteria already filled by passive
   * sensors or user input visible.
   */
  fun computeOrderedListsWithRotation(
    criteria: List<Criterion>,
    selectedDate: LocalDate,
    antiBiasEnabled: Boolean,
    frozenOrderIds: List<String>,
    plannedMissingnessEnabled: Boolean = false,
    passiveOrFilledOptionalIds: Set<String> = emptySet(),
  ): OrderedCriteriaLists {
    val req =
      DailyFormFlowLogic.computeOrderedCriteria(
        list = criteria.filter { it.trackingMode == TrackingMode.REQUIRED },
        date = selectedDate,
        antiBiasEnabled = antiBiasEnabled,
        frozenOrderIds = frozenOrderIds,
      )
    val allOpt =
      DailyFormFlowLogic.computeOrderedCriteria(
        list = criteria.filter { it.trackingMode == TrackingMode.OPTIONAL },
        date = selectedDate,
        antiBiasEnabled = antiBiasEnabled,
        frozenOrderIds = frozenOrderIds,
      )

    if (!plannedMissingnessEnabled || allOpt.size < PLANNED_MISSINGNESS_MIN_OPTIONAL) {
      return OrderedCriteriaLists(
        required = req,
        optionalVisible = allOpt,
        optionalHidden = emptyList(),
        allOptional = allOpt,
      )
    }

    val canonicalOptIds =
      criteria
        .filter { it.trackingMode == TrackingMode.OPTIONAL }
        .sortedWith(compareBy<Criterion>({ it.sortOrder }, { it.id }))
        .map { it.id }

    val pickedIds =
      selectPlannedMissingnessIdsForDate(
        canonicalOptionalIds = canonicalOptIds,
        date = selectedDate,
        dailyCount = PLANNED_MISSINGNESS_DAILY_COUNT,
      )
    val visibleSet = pickedIds + passiveOrFilledOptionalIds
    val (visibleOpt, hiddenOpt) = allOpt.partition { it.id in visibleSet }
    return OrderedCriteriaLists(
      required = req,
      optionalVisible = visibleOpt,
      optionalHidden = hiddenOpt,
      allOptional = allOpt,
    )
  }

  /**
   * Deterministic shuffled cyclic traversal over [canonicalOptionalIds] indexed by
   * [date.toEpochDay]. Because a single deterministic shuffled order is traversed cyclically,
   * ANY contiguous window of M picks visits each criterion once, guaranteeing balanced MCAR
   * coverage over any 14-day window (exact equality whenever 28 is divisible by M, and max
   * difference <= 1 for any M >= 4) with 2 strictly distinct picks each day.
   */
  fun selectPlannedMissingnessIdsForDate(
    canonicalOptionalIds: List<String>,
    date: LocalDate,
    dailyCount: Int = PLANNED_MISSINGNESS_DAILY_COUNT,
  ): Set<String> {
    val m = canonicalOptionalIds.size
    if (m <= dailyCount) return canonicalOptionalIds.toSet()

    var stableSeed = 1469598103934665603L
    for (id in canonicalOptionalIds) {
      for (ch in id) {
        stableSeed = (stableSeed xor ch.code.toLong()) * 1099511628211L
      }
      stableSeed = (stableSeed xor 0xFFL) * 1099511628211L
    }
    val shuffledOrder = canonicalOptionalIds.shuffled(kotlin.random.Random(stableSeed))

    val dayIndex = Math.floorMod(date.toEpochDay(), m.toLong())
    val daySlotBase = Math.floorMod(dayIndex * dailyCount.toLong(), m.toLong()).toInt()
    val selected = LinkedHashSet<String>(dailyCount)
    for (offset in 0 until dailyCount) {
      selected.add(shuffledOrder[(daySlotBase + offset) % m])
    }
    return selected
  }

  fun computeDatasetDerived(
    criteria: List<Criterion>,
    entriesByDate: Map<String, DailyEntry>,
  ): DatasetDerivedState {
    val entriesList = entriesByDate.values.toList()
    val sortedDesc = entriesList.sortedByDescending { it.date }
    val activeCols = CsvExporter.activeCsvColumns(criteria, entriesList)
    val correlations =
      CsvExporter.computeCorrelations(criteria, entriesList)
    val analyzableTargets =
      criteria.filter { crit ->
        crit.valueType.isQuantitative &&
          (crit.trackingMode != TrackingMode.NONE ||
            entriesList.any {
              val raw = it.values[crit.id]
              !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
            })
      }
    val textCriteria = criteria.filter { it.valueType == CriterionValueType.TEXT }
    val textSuggestions =
      if (textCriteria.isEmpty()) {
        emptyMap()
      } else {
        textCriteria.associate { crit ->
          val topValues =
            entriesList
              .mapNotNull {
                it.values[crit.id]?.trim()?.takeIf { s ->
                  s.isNotEmpty() && !ValueFormatters.isUnknownMarker(s)
                }
              }
              .groupingBy { it }
              .eachCount()
              .entries
              .sortedByDescending { it.value }
              .take(6)
              .map { it.key }
          crit.id to topValues
        }
      }
    return DatasetDerivedState(
      sortedEntriesDesc = sortedDesc,
      activeCsvColumns = activeCols,
      correlations = correlations,
      analyzableTargets = analyzableTargets,
      textSuggestionsByCriterion = textSuggestions,
    )
  }

  fun computeCsvText(
    criteria: List<Criterion>,
    entries: Collection<DailyEntry>,
    delimiter: CsvDelimiter,
    includeMetadata: Boolean,
  ): String =
    CsvExporter.generateCsv(
      criteria = criteria,
      entries = entries.toList(),
      delimiter = delimiter.char,
      includeMetadata = includeMetadata,
    )

  fun computeAnalysisMilestone(
    criteria: List<Criterion>,
    entriesByDate: Map<String, DailyEntry>,
    analysisTargetId: String,
  ): AnalysisMilestoneProgress {
    val target = criteria.firstOrNull { it.id == analysisTargetId }
    val targetSampleCount =
      if (target == null) entriesByDate.size
      else
        entriesByDate.values.count { entry ->
          val raw = entry.values[target.id] ?: return@count false
          ValueFormatters.toScalarOrMinutes(target.valueType, raw) != null
        }
    return Sprint2RegularityLogic.computeAnalysisMilestone(
      sampleSize = targetSampleCount,
      targetLabel = target?.label ?: "vos premiers leviers",
    )
  }

  fun computeCatchUpGuidance(
    entriesByDate: Map<String, DailyEntry>,
    selectedDate: LocalDate,
    dismissed: Boolean,
    today: LocalDate = LocalDate.now(),
  ): CatchUpBannerState? =
    if (selectedDate == today && !dismissed) {
      Sprint2RegularityLogic.computeCatchUpGuidance(entriesByDate, today)
    } else {
      null
    }

  fun computeQuickNoteTags(
    entries: Collection<DailyEntry>,
    surpriseReport: ResidualSurpriseReport?,
    criteria: List<Criterion>,
  ): List<String> =
    Sprint3ZeroFrictionLogic.extractQuickNoteTags(
      entries = entries,
      surpriseReport = surpriseReport,
      criteria = criteria,
    )
}

/**
 * E5: Pure reordering helpers for filtered criteria lists and accessible up/down moves.
 */
object CriteriaReorderLogic {
  fun applyFilteredReorder(
    allIds: List<String>,
    reorderedSubsetIds: List<String>,
  ): List<String> {
    if (reorderedSubsetIds.size <= 1) return allIds
    val subsetSet = reorderedSubsetIds.toSet()
    val result = allIds.toMutableList()
    var subsetCursor = 0
    for (i in result.indices) {
      if (result[i] in subsetSet && subsetCursor < reorderedSubsetIds.size) {
        result[i] = reorderedSubsetIds[subsetCursor++]
      }
    }
    return result
  }

  fun moveItemByOffset(ids: List<String>, itemId: String, delta: Int): List<String> {
    if (delta == 0 || ids.size <= 1) return ids
    val idx = ids.indexOf(itemId)
    if (idx < 0) return ids
    val target = (idx + delta).coerceIn(0, ids.lastIndex)
    if (target == idx) return ids
    val mutable = ids.toMutableList()
    val moved = mutable.removeAt(idx)
    mutable.add(target, moved)
    return mutable
  }
}

data class DailyQuestState(
  val experiment: NOf1Experiment,
  val dayIndex: Int,
  val durationDays: Int,
  val completedDaysCount: Int,
  val actionLabel: String,
  val isInterventionDay: Boolean,
  val isDoneForDate: Boolean,
)

data class CompletedQuestBadge(
  val experimentId: String,
  val title: String,
  val durationDays: Int,
  val adheredDays: Int,
  val adherencePercent: Int,
)

/**
 * M12: N-of-1 experiments presented as daily one-tap quests with completion badges.
 */
object QuestLogic {
  fun computeDailyQuest(
    experiments: List<NOf1Experiment>,
    selectedDate: LocalDate,
  ): DailyQuestState? {
    for (exp in experiments) {
      if (exp.status != ExperimentStatus.ACTIVE) continue
      val dayIdx = exp.dayIndexForDate(selectedDate) ?: continue
      val assign = exp.assignmentForDate(selectedDate) ?: continue
      val actionLabel = if (assign == 'B') exp.interventionLabelB else exp.controlLabelA
      val dateIso = selectedDate.toString()
      val isDone = exp.manualAdherenceByDate[dateIso] == true
      val completedDaysCount = exp.manualAdherenceByDate.values.count { it }
      return DailyQuestState(
        experiment = exp,
        dayIndex = dayIdx,
        durationDays = exp.durationDays,
        completedDaysCount = completedDaysCount,
        actionLabel = actionLabel,
        isInterventionDay = assign == 'B',
        isDoneForDate = isDone,
      )
    }
    return null
  }

  fun findExpiredActiveExperiments(
    experiments: List<NOf1Experiment>,
    today: LocalDate = LocalDate.now(),
  ): List<NOf1Experiment> =
    experiments.filter { exp ->
      if (exp.status != ExperimentStatus.ACTIVE) return@filter false
      val start = runCatching { LocalDate.parse(exp.startDate) }.getOrNull() ?: return@filter false
      val endExclusive = start.plusDays(exp.durationDays.toLong())
      !today.isBefore(endExclusive)
    }

  fun computeCompletedQuestBadges(
    experiments: List<NOf1Experiment>,
    today: LocalDate = LocalDate.now(),
  ): List<CompletedQuestBadge> =
    experiments
      .filter { exp ->
        if (exp.status == ExperimentStatus.COMPLETED) return@filter true
        if (exp.status == ExperimentStatus.ACTIVE) {
          val start = runCatching { LocalDate.parse(exp.startDate) }.getOrNull()
          start != null && !today.isBefore(start.plusDays(exp.durationDays.toLong()))
        } else {
          false
        }
      }
      .map { exp ->
        val manualCount = exp.manualAdherenceByDate.values.count { it }
        val adhered =
          if (exp.manualAdherenceByDate.isEmpty() && exp.status == ExperimentStatus.COMPLETED) {
            exp.durationDays
          } else {
            manualCount.coerceIn(0, exp.durationDays)
          }
        val pct =
          if (exp.durationDays > 0) ((adhered * 100.0) / exp.durationDays).roundToInt().coerceIn(0, 100)
          else 0
        CompletedQuestBadge(
          experimentId = exp.id,
          title = exp.title,
          durationDays = exp.durationDays,
          adheredDays = adhered,
          adherencePercent = pct,
        )
      }
}

data class WeeklyDigestSummary(
  val filledDays: Int,
  val totalDays: Int = 7,
  val bestDayLabelFr: String?,
  val bestDayScoreDisplay: String?,
  val topLeverLabelFr: String?,
  val notificationTitle: String,
  val notificationBody: String,
)

/**
 * M11: Weekly Sunday evening summary notification logic.
 */
object WeeklyDigestLogic {
  fun computeWeeklyDigest(
    criteria: List<Criterion>,
    entries: Collection<DailyEntry>,
    referenceDate: LocalDate = LocalDate.now(),
  ): WeeklyDigestSummary {
    val windowStart = referenceDate.minusDays(6)
    val weekEntries =
      entries.filter { entry ->
        val d = runCatching { LocalDate.parse(entry.date) }.getOrNull() ?: return@filter false
        !d.isBefore(windowStart) && !d.isAfter(referenceDate)
      }

    val filledDays = weekEntries.size.coerceIn(0, 7)
    if (filledDays == 0) {
      return WeeklyDigestSummary(
        filledDays = 0,
        bestDayLabelFr = null,
        bestDayScoreDisplay = null,
        topLeverLabelFr = null,
        notificationTitle = "Votre bilan de la semaine",
        notificationBody = "Votre semaine : 0/7 jours · Reprenez en douceur ce soir en 10 s !",
      )
    }

    val outcomeCrit =
      criteria.firstOrNull { it.id == "satisfaction" }
        ?: criteria.firstOrNull { it.causalRole == CausalRole.OUTCOME && it.valueType.isQuantitative }
        ?: criteria.firstOrNull { it.valueType == CriterionValueType.SCALE_5 }

    val scaleCriteria = criteria.filter { it.valueType == CriterionValueType.SCALE_5 }

    val bestEntry =
      weekEntries.maxWithOrNull(
        compareBy<DailyEntry>(
          { e ->
            outcomeCrit?.let { oc ->
              e.values[oc.id]?.let { ValueFormatters.toScalarOrMinutes(oc.valueType, it) }
            } ?: Double.NEGATIVE_INFINITY
          },
          { e ->
            val scores =
              scaleCriteria.mapNotNull { sc ->
                e.values[sc.id]?.let { ValueFormatters.toScalarOrMinutes(sc.valueType, it) }
              }
            if (scores.isEmpty()) Double.NEGATIVE_INFINITY else scores.average()
          },
          { e -> e.date },
        )
      )

    val bestDate = bestEntry?.let { runCatching { LocalDate.parse(it.date) }.getOrNull() }
    val bestDayLabelFr =
      bestDate?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.FRENCH)?.lowercase(Locale.FRENCH)
    val bestDayScoreDisplay =
      if (bestEntry != null && outcomeCrit != null) {
        bestEntry.values[outcomeCrit.id]?.let { ValueFormatters.formatForDisplay(outcomeCrit, it) }
      } else {
        null
      }

    val targetId = outcomeCrit?.id ?: "satisfaction"
    val criteriaById = criteria.associateBy { it.id }
    val correlations =
      CsvExporter.computeCorrelations(criteria, entries.toList())
    val topLeverFromCorr =
      correlations
        .asSequence()
        .filter { it.criterionA.id == targetId || it.criterionB.id == targetId }
        .map { corr ->
          val other =
            if (corr.criterionA.id == targetId) corr.criterionB else corr.criterionA
          other to abs(corr.coefficient)
        }
        .filter { (other, _) ->
          other.causalRole == CausalRole.LEVER &&
            weekEntries.any {
              val raw = it.values[other.id]
              !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
            }
        }
        .maxByOrNull { it.second }
        ?.first

    val fallbackLever =
      if (topLeverFromCorr == null && bestEntry != null) {
        criteria
          .asSequence()
          .filter {
            it.causalRole == CausalRole.LEVER &&
              it.trackingMode != TrackingMode.NONE &&
              it.valueType == CriterionValueType.SCALE_5
          }
          .mapNotNull { crit ->
            bestEntry.values[crit.id]?.toDoubleOrNull()?.let { crit to it }
          }
          .maxByOrNull { it.second }
          ?.first
      } else {
        null
      }

    val topLeverLabelFr =
      (topLeverFromCorr ?: fallbackLever)?.label?.lowercase(Locale.FRENCH)

    val parts = mutableListOf<String>()
    parts.add("Votre semaine : $filledDays/7 jours")
    if (bestDayLabelFr != null) {
      parts.add("meilleure journée : $bestDayLabelFr")
    }
    if (topLeverLabelFr != null) {
      parts.add("levier de la semaine : $topLeverLabelFr")
    }

    return WeeklyDigestSummary(
      filledDays = filledDays,
      bestDayLabelFr = bestDayLabelFr,
      bestDayScoreDisplay = bestDayScoreDisplay,
      topLeverLabelFr = topLeverLabelFr,
      notificationTitle = "Votre bilan de la semaine",
      notificationBody = parts.joinToString(" · "),
    )
  }

  fun computeNextSundayEvening(
    now: ZonedDateTime,
    hour: Int = 20,
    minute: Int = 0,
  ): ZonedDateTime {
    val thisSunday =
      now.toLocalDate()
        .with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY))
        .atTime(hour, minute)
        .atZone(now.zone)
    return if (thisSunday.isAfter(now.plusSeconds(5))) {
      thisSunday
    } else {
      thisSunday.plusWeeks(1)
    }
  }
}

/**
 * H2: Pure helpers for weekly automatic CSV backup scheduling & naming.
 */
object AutoBackupLogic {
  private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L

  fun buildWeeklyBackupFileName(date: LocalDate): String =
    "journal_bien_etre_sauvegarde_${date}.csv"

  fun computeNextWeeklyBackupTime(
    now: ZonedDateTime,
    hour: Int = 20,
    minute: Int = 30,
  ): ZonedDateTime = WeeklyDigestLogic.computeNextSundayEvening(now, hour = hour, minute = minute)

  fun isBackupDueForCatchUp(lastBackupEpochMs: Long, nowEpochMs: Long): Boolean {
    if (lastBackupEpochMs <= 0L) return true
    return (nowEpochMs - lastBackupEpochMs) >= SEVEN_DAYS_MS
  }
}
