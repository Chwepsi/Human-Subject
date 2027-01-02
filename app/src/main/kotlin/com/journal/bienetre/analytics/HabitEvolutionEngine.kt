package com.journal.bienetre.analytics

import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure Kotlin longitudinal habit evolution engine (Lot 2 #6):
 * - Computes 30-day vs prior averages/frequencies & regularity for habits tracked >= 21 days.
 * - Detects regime shifts (Change-Points via CUSUM + Welch mean-shift test with min window 10d)
 *   and estimates associated changes on the analyzed target criterion.
 * - Computes Before/After & Interrupted Time Series (ITS) level shifts for user life milestones.
 */
object HabitEvolutionEngine {
  const val MIN_HABIT_DAYS = 21
  const val MIN_WINDOW_DAYS = 10
  private const val RECENT_CHANGE_WINDOW_DAYS = 45L
  private val shortDateFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.FRENCH)

  private data class DatedValue(
    val date: LocalDate,
    val value: Double,
  )

  fun analyze(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    targetCriterion: Criterion,
    milestones: List<LifeMilestone> = emptyList(),
  ): HabitEvolutionReport {
    val sortedEntries =
      entries
        .mapNotNull { e ->
          runCatching { LocalDate.parse(e.date) }.getOrNull()?.let { it to e }
        }
        .sortedBy { it.first }

    if (sortedEntries.isEmpty()) {
      return HabitEvolutionReport()
    }

    val maxDate = sortedEntries.last().first
    val targetSeries = extractSeries(targetCriterion, sortedEntries)
    val targetByDate = targetSeries.associate { it.date to it.value }
    val targetStd = stdDev(targetSeries.map { it.value })

    val summaries = mutableListOf<HabitEvolutionSummary>()
    val changePoints = mutableListOf<HabitChangePoint>()

    val candidateHabits =
      criteria.filter { crit ->
        crit.valueType.isQuantitative &&
          (crit.causalRole == CausalRole.LEVER || crit.trackingMode != TrackingMode.NONE)
      }

    for (crit in candidateHabits) {
      val series = extractSeries(crit, sortedEntries)
      if (series.size < MIN_HABIT_DAYS) continue

      summaries.add(buildHabitSummary(crit, series))

      // Detect regime shifts on levers (or non-target habits) to surface natural experiments
      if (crit.id != targetCriterion.id && crit.causalRole == CausalRole.LEVER) {
        detectChangePoint(
          criterion = crit,
          series = series,
          maxDate = maxDate,
          targetCriterion = targetCriterion,
          targetByDate = targetByDate,
          targetStd = targetStd,
        )?.let { changePoints.add(it) }
      }
    }

    val rankedChangePoints =
      changePoints
        .sortedByDescending { it.tStatistic * it.effectSizeD.coerceAtMost(3.0) }
        .take(4)

    val milestoneImpacts =
      computeMilestoneImpacts(
        milestones = milestones,
        targetCriterion = targetCriterion,
        targetSeries = targetSeries,
      )

    return HabitEvolutionReport(
      habitSummaries = summaries,
      changePoints = rankedChangePoints,
      milestoneImpacts = milestoneImpacts,
    )
  }

  /**
   * Computes a compact evolution summary for a single criterion (used in HistoryScreen when >= 7d).
   */
  fun summarizeSingleCriterion(
    criterion: Criterion,
    entries: Collection<DailyEntry>,
  ): HabitEvolutionSummary? {
    if (!criterion.valueType.isQuantitative) return null
    val sortedEntries =
      entries
        .mapNotNull { e ->
          runCatching { LocalDate.parse(e.date) }.getOrNull()?.let { it to e }
        }
        .sortedBy { it.first }
    val series = extractSeries(criterion, sortedEntries)
    if (series.size < 7) return null
    return buildHabitSummary(criterion, series)
  }

  private fun extractSeries(
    criterion: Criterion,
    sortedEntries: List<Pair<LocalDate, DailyEntry>>,
  ): List<DatedValue> {
    if (!criterion.valueType.isQuantitative) return emptyList()
    val rawPairs =
      sortedEntries.mapNotNull { (date, entry) ->
        val raw = entry.values[criterion.id] ?: return@mapNotNull null
        val scalar = ValueFormatters.toScalarOrMinutes(criterion.valueType, raw) ?: return@mapNotNull null
        date to scalar
      }
    if (rawPairs.isEmpty()) return emptyList()

    return if (criterion.valueType == CriterionValueType.TIME_OF_DAY) {
      val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(rawPairs.map { it.second })
      rawPairs.map { (date, mins) -> DatedValue(date, mapper(mins)) }
    } else {
      rawPairs.map { (date, value) -> DatedValue(date, value) }
    }
  }

  private fun buildHabitSummary(
    criterion: Criterion,
    series: List<DatedValue>,
  ): HabitEvolutionSummary {
    val lastDate = series.last().date
    var recent = series.filter { ChronoUnit.DAYS.between(it.date, lastDate) < 30L }
    var prior = series.filter { ChronoUnit.DAYS.between(it.date, lastDate) >= 30L }

    if (recent.size < 5 || prior.size < 5) {
      val mid = series.size / 2
      prior = series.take(mid)
      recent = series.drop(mid)
    }

    val recentMean = recent.map { it.value }.average()
    val priorMean = if (prior.isNotEmpty()) prior.map { it.value }.average() else recentMean
    val allVals = series.map { it.value }
    val sd = stdDev(allVals)

    val recentDisplay = formatHabitMean(criterion, recentMean)
    val priorDisplay = formatHabitMean(criterion, priorMean)
    val deltaText = formatHabitDelta(criterion, recentMean - priorMean)
    val regularityDisplay =
      when (criterion.valueType) {
        CriterionValueType.BOOLEAN -> {
          val pct = (allVals.average().coerceIn(0.0, 1.0) * 100.0).roundToInt()
          "$pct % des jours"
        }
        CriterionValueType.DURATION -> {
          val sdMins = (sd * 60.0).roundToInt()
          "Régularité ±${ValueFormatters.formatMinutesAsDuration(sdMins)}"
        }
        CriterionValueType.TIME_OF_DAY -> {
          val sdMins = (sd * 60.0).roundToInt()
          "Régularité ±${ValueFormatters.formatMinutesAsDuration(sdMins)}"
        }
        CriterionValueType.SCALE_5 ->
          String.format(Locale.FRANCE, "Écart-type ±%.1f pt", sd)
        CriterionValueType.NUMBER -> {
          val unitSuffix = if (criterion.unit.isNotBlank()) " ${criterion.unit}" else ""
          String.format(Locale.FRANCE, "Écart-type ±%.1f%s", sd, unitSuffix)
        }
        CriterionValueType.TEXT -> "—"
      }

    return HabitEvolutionSummary(
      criterion = criterion,
      observedDays = series.size,
      recent30dMean = recentMean,
      priorMean = priorMean,
      recent30dDisplay = recentDisplay,
      priorDisplay = priorDisplay,
      deltaText = deltaText,
      regularityDisplay = regularityDisplay,
    )
  }

  private fun detectChangePoint(
    criterion: Criterion,
    series: List<DatedValue>,
    maxDate: LocalDate,
    targetCriterion: Criterion,
    targetByDate: Map<LocalDate, Double>,
    targetStd: Double,
  ): HabitChangePoint? {
    val n = series.size
    if (n < MIN_HABIT_DAYS || n < MIN_WINDOW_DAYS * 2) return null

    val vals = DoubleArray(n) { series[it].value }
    val globalMean = vals.average()

    // Cumulative sum (CUSUM) of mean-centered series
    val cusum = DoubleArray(n)
    var running = 0.0
    var maxCusumAbs = 0.0
    for (i in 0 until n) {
      running += vals[i] - globalMean
      cusum[i] = running
      if (abs(running) > maxCusumAbs) maxCusumAbs = abs(running)
    }
    if (maxCusumAbs < 1e-6) return null

    var bestSplit = -1
    var bestScore = 0.0
    var bestT = 0.0
    var bestD = 0.0
    var bestBeforeMean = 0.0
    var bestAfterMean = 0.0

    for (k in MIN_WINDOW_DAYS..(n - MIN_WINDOW_DAYS)) {
      val n1 = k
      val n2 = n - k
      var sum1 = 0.0
      for (i in 0 until k) sum1 += vals[i]
      val m1 = sum1 / n1

      var sum2 = 0.0
      for (i in k until n) sum2 += vals[i]
      val m2 = sum2 / n2

      var ss1 = 0.0
      for (i in 0 until k) {
        val d = vals[i] - m1
        ss1 += d * d
      }
      var ss2 = 0.0
      for (i in k until n) {
        val d = vals[i] - m2
        ss2 += d * d
      }

      val var1 = ss1 / (n1 - 1).coerceAtLeast(1)
      val var2 = ss2 / (n2 - 1).coerceAtLeast(1)
      val pooledVar = (ss1 + ss2) / (n - 2).coerceAtLeast(1)
      val pooledSd = sqrt(pooledVar)

      val diff = abs(m2 - m1)
      if (diff < 1e-6) continue

      val minSe =
        when (criterion.valueType) {
          CriterionValueType.BOOLEAN -> 0.05
          CriterionValueType.SCALE_5 -> 0.12
          else -> (pooledSd * 0.05).coerceAtLeast(1e-4)
        }
      val se = sqrt(var1 / n1 + var2 / n2).coerceAtLeast(minSe)
      val tStat = diff / se
      val effectD =
        if (pooledSd > 1e-6) diff / pooledSd
        else if (criterion.valueType == CriterionValueType.BOOLEAN) diff / 0.35
        else diff / max(se * sqrt(n.toDouble() / 4.0), 1e-4)

      val cusumWeight = 0.5 + 0.5 * (abs(cusum[k - 1]) / maxCusumAbs)
      val combinedScore = tStat * cusumWeight

      if (combinedScore > bestScore) {
        bestScore = combinedScore
        bestSplit = k
        bestT = tStat
        bestD = effectD
        bestBeforeMean = m1
        bestAfterMean = m2
      }
    }

    if (bestSplit < 0) return null

    // Practical & statistical significance gates
    val passesPractical =
      when (criterion.valueType) {
        CriterionValueType.BOOLEAN -> abs(bestAfterMean - bestBeforeMean) >= 0.20
        CriterionValueType.SCALE_5 -> abs(bestAfterMean - bestBeforeMean) >= 0.45 && bestD >= 0.55
        else -> bestD >= 0.55
      }
    if (!passesPractical || bestT < 2.35) return null

    val changeDate = series[bestSplit].date
    val beforeDisplay = formatHabitMean(criterion, bestBeforeMean)
    val afterDisplay = formatHabitMean(criterion, bestAfterMean)

    // Estimate associated shift on targetCriterion around changeDate
    val targetBeforeWindow =
      targetByDate.entries
        .filter { (d, _) -> d.isBefore(changeDate) && ChronoUnit.DAYS.between(d, changeDate) <= 35L }
        .map { it.value }
        .ifEmpty { targetByDate.entries.filter { it.key.isBefore(changeDate) }.map { it.value } }
    val targetAfterWindow =
      targetByDate.entries
        .filter { (d, _) -> !d.isBefore(changeDate) && ChronoUnit.DAYS.between(changeDate, d) <= 35L }
        .map { it.value }
        .ifEmpty { targetByDate.entries.filter { !it.key.isBefore(changeDate) }.map { it.value } }

    val associatedDelta =
      if (targetBeforeWindow.size >= 5 && targetAfterWindow.size >= 5) {
        targetAfterWindow.average() - targetBeforeWindow.average()
      } else {
        null
      }

    val minTargetShift =
      when (targetCriterion.valueType) {
        CriterionValueType.SCALE_5 -> 0.18
        CriterionValueType.BOOLEAN -> 0.10
        else -> (targetStd * 0.20).coerceAtLeast(1e-3)
      }
    val meaningfulTargetDelta =
      associatedDelta?.takeIf { abs(it) >= minTargetShift }
    val associatedDeltaDisplay =
      meaningfulTargetDelta?.let { formatHabitDelta(targetCriterion, it) }

    val dateLabel = changeDate.format(shortDateFormatter)
    val associatedSuffix =
      if (associatedDeltaDisplay != null) {
        ", associé à ${targetCriterion.label} $associatedDeltaDisplay"
      } else {
        ""
      }
    val summaryFr =
      "Changement détecté vers le $dateLabel : ${criterion.label} $beforeDisplay → $afterDisplay$associatedSuffix"

    val isRecent = ChronoUnit.DAYS.between(changeDate, maxDate) <= RECENT_CHANGE_WINDOW_DAYS

    return HabitChangePoint(
      criterion = criterion,
      changeDate = changeDate.toString(),
      beforeDays = bestSplit,
      afterDays = n - bestSplit,
      beforeMean = bestBeforeMean,
      afterMean = bestAfterMean,
      beforeDisplay = beforeDisplay,
      afterDisplay = afterDisplay,
      effectSizeD = bestD,
      tStatistic = bestT,
      targetCriterion = targetCriterion,
      associatedTargetDelta = meaningfulTargetDelta,
      associatedTargetDeltaDisplay = associatedDeltaDisplay,
      isRecent = isRecent,
      summaryFr = summaryFr,
    )
  }

  private fun computeMilestoneImpacts(
    milestones: List<LifeMilestone>,
    targetCriterion: Criterion,
    targetSeries: List<DatedValue>,
  ): List<MilestoneImpactSummary> {
    if (milestones.isEmpty()) return emptyList()
    return milestones
      .sortedByDescending { it.date }
      .mapNotNull { ms ->
        val msDate = runCatching { LocalDate.parse(ms.date) }.getOrNull() ?: return@mapNotNull null
        val beforeAll = targetSeries.filter { it.date.isBefore(msDate) }
        val afterAll = targetSeries.filter { !it.date.isBefore(msDate) }

        val beforeWindow =
          beforeAll
            .filter { ChronoUnit.DAYS.between(it.date, msDate) <= 30L }
            .takeIf { it.size >= 5 } ?: beforeAll.takeLast(30)
        val afterWindow =
          afterAll
            .filter { ChronoUnit.DAYS.between(msDate, it.date) <= 30L }
            .takeIf { it.size >= 5 } ?: afterAll.take(30)

        val beforeMean = beforeWindow.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val afterMean = afterWindow.takeIf { it.isNotEmpty() }?.map { it.value }?.average()
        val delta = if (beforeMean != null && afterMean != null) afterMean - beforeMean else null

        val itsLevelShift =
          if (beforeWindow.size >= 5 && afterWindow.size >= 5) {
            estimateItsLevelShift(msDate, beforeWindow + afterWindow)
          } else {
            null
          }

        val beforeDisplay = beforeMean?.let { ValueFormatters.formatNumericPrediction(targetCriterion, it) }
        val afterDisplay = afterMean?.let { ValueFormatters.formatNumericPrediction(targetCriterion, it) }
        val deltaDisplay = delta?.let { formatHabitDelta(targetCriterion, it) }
        val dateShort = msDate.format(shortDateFormatter)

        val summaryFr =
          when {
            beforeDisplay != null && afterDisplay != null && deltaDisplay != null ->
              "$dateShort — ${ms.title} : avant $beforeDisplay → après $afterDisplay ($deltaDisplay)"
            afterDisplay != null ->
              "$dateShort — ${ms.title} : après $afterDisplay (${afterWindow.size} j)"
            beforeDisplay != null ->
              "$dateShort — ${ms.title} : avant $beforeDisplay (${beforeWindow.size} j)"
            else -> "$dateShort — ${ms.title}"
          }

        MilestoneImpactSummary(
          milestone = ms,
          targetCriterion = targetCriterion,
          beforeDays = beforeWindow.size,
          afterDays = afterWindow.size,
          beforeMean = beforeMean,
          afterMean = afterMean,
          beforeDisplay = beforeDisplay,
          afterDisplay = afterDisplay,
          deltaValue = delta,
          deltaDisplay = deltaDisplay,
          levelShiftIts = itsLevelShift,
          summaryFr = summaryFr,
        )
      }
  }

  /**
   * Segmented linear regression (Interrupted Time Series) on Y ~ b0 + b1*t + b2*I(t>=0) + b3*t*I(t>=0),
   * returning the estimated immediate level shift b2 at the milestone date.
   */
  private fun estimateItsLevelShift(
    milestoneDate: LocalDate,
    points: List<DatedValue>,
  ): Double? {
    val n = points.size
    if (n < 10) return null
    val p = 4
    val xtx = Array(p) { DoubleArray(p) }
    val xty = DoubleArray(p)

    for (pt in points) {
      val t = ChronoUnit.DAYS.between(milestoneDate, pt.date).toDouble() / 14.0
      val post = if (!pt.date.isBefore(milestoneDate)) 1.0 else 0.0
      val row = doubleArrayOf(1.0, t, post, t * post)
      for (i in 0 until p) {
        xty[i] += row[i] * pt.value
        for (j in 0 until p) {
          xtx[i][j] += row[i] * row[j]
        }
      }
    }
    // Small ridge stabilization on slope/interaction for numerical safety
    xtx[1][1] += 0.05
    xtx[2][2] += 0.05
    xtx[3][3] += 0.05

    val beta = solveLinear4x4(xtx, xty) ?: return null
    return beta[2].takeIf { it.isFinite() }
  }

  private fun solveLinear4x4(aIn: Array<DoubleArray>, bIn: DoubleArray): DoubleArray? {
    val n = 4
    val a = Array(n) { r -> DoubleArray(n + 1) { c -> if (c < n) aIn[r][c] else bIn[r] } }
    for (col in 0 until n) {
      var pivot = col
      for (r in (col + 1) until n) {
        if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
      }
      if (abs(a[pivot][col]) < 1e-10) return null
      if (pivot != col) {
        val tmp = a[col]
        a[col] = a[pivot]
        a[pivot] = tmp
      }
      val div = a[col][col]
      for (c in col..n) a[col][c] /= div
      for (r in 0 until n) {
        if (r == col) continue
        val factor = a[r][col]
        for (c in col..n) a[r][c] -= factor * a[col][c]
      }
    }
    return DoubleArray(n) { a[it][n] }
  }

  internal fun formatHabitMean(criterion: Criterion, value: Double): String =
    when (criterion.valueType) {
      CriterionValueType.BOOLEAN -> "${(value.coerceIn(0.0, 1.0) * 100.0).roundToInt()} %"
      else -> ValueFormatters.formatNumericPrediction(criterion, value)
    }

  internal fun formatHabitDelta(criterion: Criterion, delta: Double): String {
    val sign = if (delta >= 0.0) "+" else "−"
    val absVal = abs(delta)
    return when (criterion.valueType) {
      CriterionValueType.SCALE_5 ->
        String.format(Locale.FRANCE, "%s%.1f pt", sign, absVal)
      CriterionValueType.BOOLEAN ->
        "${sign}${(absVal * 100.0).roundToInt()} pts %"
      CriterionValueType.DURATION, CriterionValueType.TIME_OF_DAY -> {
        val mins = (absVal * 60.0).roundToInt()
        "$sign${ValueFormatters.formatMinutesAsDuration(mins)}"
      }
      CriterionValueType.NUMBER -> {
        val formatted =
          if (absVal >= 100.0) absVal.roundToInt().toString()
          else String.format(Locale.FRANCE, "%.1f", absVal).trimEnd('0').trimEnd(',')
        if (criterion.unit.isNotBlank()) "$sign$formatted ${criterion.unit}" else "$sign$formatted"
      }
      CriterionValueType.TEXT -> "—"
    }
  }

  private fun stdDev(values: List<Double>): Double {
    if (values.size < 2) return 0.0
    val mean = values.average()
    var sumSq = 0.0
    for (v in values) {
      val d = v - mean
      sumSq += d * d
    }
    return sqrt(sumSq / values.size)
  }
}
