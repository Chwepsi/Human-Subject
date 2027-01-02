package com.journal.bienetre.analytics

import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Time-weighted regularized Ridge regression engine designed for personal journal datasets
 * spanning tens to hundreds of daily entries. Accounts for recency, secular trend, weekend
 * seasonality, AR(1) inertia, J-1 lagged predictors, circular clock unwrapping, and quadratic
 * sweet-spot detection.
 */
object TabularAnalyticsEngine {
  private val lambdaGrid = listOf(0.25, 0.75, 1.5, 3.5, 8.0, 18.0, 40.0)

  internal data class ParsedRow(
    val date: LocalDate,
    val entry: DailyEntry,
    val targetValue: Double,
  )

  internal enum class FeatureRole {
    ACTIONABLE_SAME_DAY,
    ACTIONABLE_LAGGED,
    ACTIONABLE_MULTIDAY,
    CONTROL_TREND,
    CONTROL_WEEKEND,
    CONTROL_AR1,
    CONTROL_PARADATA,
  }

  internal data class FeatureColumn(
    val key: String,
    val criterion: Criterion?,
    val displayLabel: String,
    val role: FeatureRole,
    val categoryValue: String? = null,
    val rawValues: DoubleArray, // NaN where missing
    val observedMask: BooleanArray,
    val standardized: DoubleArray,
    val meanW: Double,
    val stdW: Double,
    val coverage: Double,
    val penaltyMultiplier: Double,
    val sampleCount: Int,
    var quadColumnIndex: Int = -1,
  )

  internal data class QuadColumn(
    val parentFeatureIndex: Int,
    val standardized: DoubleArray,
    val meanZ2: Double,
    val stdZ2: Double,
    val penaltyMultiplier: Double,
  )

  internal data class RidgeSolution(
    val lambda: Double,
    val beta: DoubleArray,
    val df: Double,
    val gcv: Double,
    val rSquared: Double,
    val adjRSquared: Double,
    val mseW: Double,
    val standardErrors: DoubleArray,
  )

  fun analyze(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    targetCriterionId: String,
    goal: OptimizationGoal = OptimizationGoal.MAXIMIZE,
    applyBiasCorrections: Boolean = true,
    includeMediatorsInModel: Boolean = false,
    todayDate: LocalDate = LocalDate.now(),
    todayDraftValues: Map<String, String> = emptyMap(),
    simulatorOverrides: Map<String, String> = emptyMap(),
    experiments: List<NOf1Experiment> = emptyList(),
    milestones: List<LifeMilestone> = emptyList(),
  ): TabularRegressionReport {
    val targetCriterion =
      criteria.firstOrNull { it.id == targetCriterionId && it.valueType.isQuantitative }
        ?: criteria.firstOrNull { it.valueType.isQuantitative }
        ?: error("No quantitative criterion available")

    val preliminaryAudit = ScientificBiasEngine.auditPreliminary(criteria, entries, targetCriterion)
    val parsedTargetAll = extractTargetRows(targetCriterion, entries)
    val temporalSummary = buildTemporalSummary(parsedTargetAll)
    val n = parsedTargetAll.size

    val experimentEvals =
      experiments.map { exp ->
        val entriesMap = entries.associateBy { it.date }
        SurpriseAndNOf1Engine.evaluateExperiment(exp, criteria, entriesMap)
      }

    val habitEvolutionReport =
      HabitEvolutionEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterion = targetCriterion,
        milestones = milestones,
      )

    if (n < 7 || temporalSummary.stdDev < 1e-6) {
      val report =
        TabularRegressionReport(
          targetCriterion = targetCriterion,
          goal = goal,
          reliability = ReliabilityTier.INSUFFICIENT,
          sampleSize = n,
          rSquared = 0.0,
          adjustedRSquared = 0.0,
          selectedLambda = 0.0,
          autocorrelationBeta = null,
          temporalSummary = temporalSummary,
          influences = emptyList(),
          archetypes = emptyList(),
          naturalLanguageParagraphs = emptyList(),
          biasCorrectionsEnabled = applyBiasCorrections,
          biasAudit = preliminaryAudit,
          includeMediatorsInModel = includeMediatorsInModel,
          experimentEvaluations = experimentEvals,
          habitEvolutionReport = habitEvolutionReport,
        )
      return report.copy(
        naturalLanguageParagraphs = NaturalLanguageInsightEngine.generate(report)
      )
    }

    val reliability =
      when {
        n < 20 -> ReliabilityTier.EXPLORATORY
        n < 50 -> ReliabilityTier.MODERATE
        else -> ReliabilityTier.HIGH
      }

    // Recency exponential weights (half-life 120 days) * paradata quality weights * atypical day weight (0.25)
    val maxDate = parsedTargetAll.last().date
    val rawWeights =
      DoubleArray(n) { idx ->
        val ageDays = ChronoUnit.DAYS.between(parsedTargetAll[idx].date, maxDate).toDouble()
        val wRecency = 0.5.pow(ageDays / 120.0)
        val wQuality =
          if (applyBiasCorrections) {
            preliminaryAudit.entryQualityWeights[parsedTargetAll[idx].date.toString()] ?: 1.0
          } else {
            1.0
          }
        val wAtypical = if (parsedTargetAll[idx].entry.metadata.isAtypical) 0.25 else 1.0
        wRecency * wQuality * wAtypical
      }
    val sumW = rawWeights.sum().coerceAtLeast(1e-9)
    val weights = DoubleArray(n) { rawWeights[it] * (n / sumW) }

    val yRaw = DoubleArray(n) { parsedTargetAll[it].targetValue }
    val (yMeanW, yStdW) = weightedMeanAndStd(yRaw, weights)
    val yStd = DoubleArray(n) { (yRaw[it] - yMeanW) / yStdW }

    // Precompute unwrapped numeric values across all entries for every criterion
    val allEntriesByDate =
      entries.mapNotNull { e ->
        runCatching { LocalDate.parse(e.date) }.getOrNull()?.let { it to e }
      }.toMap()
    val unwrappedAllValues = precomputeAllNumericValues(criteria, allEntriesByDate)

    val activeCandidates =
      criteria.filter {
        it.id != targetCriterion.id &&
          (it.trackingMode != TrackingMode.NONE ||
            entries.any { entry ->
              val raw = entry.values[it.id]
              !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
            })
      }

    // Pillar 1: Causal hierarchy filtering (LEVER -> MEDIATOR -> OUTCOME) to avoid overcontrol bias
    var excludedMediatorCount = 0
    val candidateCriteria =
      when (targetCriterion.causalRole) {
        CausalRole.OUTCOME -> {
          if (includeMediatorsInModel) {
            activeCandidates
          } else {
            val leversOnly = activeCandidates.filter { it.causalRole == CausalRole.LEVER }
            val minObs = max(5, min(8, n / 2))
            val hasUsableLevers =
              leversOnly.any { c ->
                if (c.valueType.isQuantitative) {
                  val m = unwrappedAllValues[c.id].orEmpty()
                  parsedTargetAll.count { row -> m[row.date] != null } >= minObs
                } else {
                  parsedTargetAll.count { row ->
                    val raw = row.entry.values[c.id]
                    !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
                  } >= max(5, n / 4)
                }
              }
            if (hasUsableLevers) {
              excludedMediatorCount = activeCandidates.count { it.causalRole == CausalRole.MEDIATOR }
              leversOnly
            } else {
              activeCandidates
            }
          }
        }
        CausalRole.MEDIATOR -> {
          if (includeMediatorsInModel) {
            activeCandidates.filter { it.causalRole != CausalRole.OUTCOME }
          } else {
            activeCandidates.filter { it.causalRole == CausalRole.LEVER }
          }
        }
        CausalRole.LEVER -> {
          activeCandidates.filter { it.causalRole == CausalRole.LEVER }
        }
      }

    val features = mutableListOf<FeatureColumn>()

    // 1. Same-day actionable features (quantitative + top categorical modalities for TEXT)
    for (crit in candidateCriteria) {
      if (crit.valueType.isQuantitative) {
        val valueMap = unwrappedAllValues[crit.id] ?: emptyMap()
        val rawVals = DoubleArray(n) { Double.NaN }
        val mask = BooleanArray(n)
        var count = 0
        for (i in 0 until n) {
          val v = valueMap[parsedTargetAll[i].date]
          if (v != null) {
            rawVals[i] = v
            mask[i] = true
            count++
          }
        }
        val minObs = max(5, min(8, n / 2))
        if (count >= minObs) {
          val col =
            buildStandardizedColumn(
              key = "same_${crit.id}",
              criterion = crit,
              displayLabel = crit.label,
              role = FeatureRole.ACTIONABLE_SAME_DAY,
              categoryValue = null,
              rawValues = rawVals,
              mask = mask,
              weights = weights,
              penaltyMultiplier = 1.0,
            )
          if (col != null) features.add(col)
        }
      } else if (crit.valueType == CriterionValueType.TEXT) {
        val rawTexts =
          parsedTargetAll.map {
            val trimmed = it.entry.values[crit.id]?.trim().orEmpty()
            if (ValueFormatters.isUnknownMarker(trimmed)) "" else trimmed
          }
        val minCatCount = max(3, n / 15)
        val grouped =
          rawTexts
            .filter { it.isNotEmpty() }
            .groupBy { it.lowercase(Locale.FRENCH) }
            .values
            .filter { it.size >= minCatCount && it.size < (n * 0.92).toInt().coerceAtLeast(minCatCount + 1) }
            .sortedByDescending { it.size }
            .take(4)

        for (group in grouped) {
          val canonicalLabel = group.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: group.first()
          val lowerKey = canonicalLabel.lowercase(Locale.FRENCH)
          val rawVals = DoubleArray(n)
          val mask = BooleanArray(n)
          var obs = 0
          for (i in 0 until n) {
            val txt = rawTexts[i]
            if (txt.isNotEmpty()) {
              mask[i] = true
              rawVals[i] = if (txt.lowercase(Locale.FRENCH) == lowerKey) 1.0 else 0.0
              obs++
            }
          }
          if (obs >= max(5, n / 4)) {
            val col =
              buildStandardizedColumn(
                key = "text_${crit.id}_$lowerKey",
                criterion = crit,
                displayLabel = "${crit.label} : $canonicalLabel",
                role = FeatureRole.ACTIONABLE_SAME_DAY,
                categoryValue = canonicalLabel,
                rawValues = rawVals,
                mask = mask,
                weights = weights,
                penaltyMultiplier = 1.15,
              )
            if (col != null) features.add(col)
          }
        }
      }
    }

    // 2. Lagged predictors (J-1 -> J) when N >= 14 (excluding simultaneous backfill pairs if debiased)
    val excludedBackfillDates =
      if (applyBiasCorrections) preliminaryAudit.simultaneousBackfillDates else emptySet()
    if (n >= 14) {
      val detrendedY = detrendLinearly(parsedTargetAll, yStd)
      val lagCandidates = mutableListOf<Pair<Double, FeatureColumn>>()
      for (crit in candidateCriteria) {
        if (!crit.valueType.isQuantitative) continue
        val valueMap = unwrappedAllValues[crit.id] ?: emptyMap()
        val rawVals = DoubleArray(n) { Double.NaN }
        val mask = BooleanArray(n)
        var count = 0
        for (i in 0 until n) {
          if (parsedTargetAll[i].date.toString() in excludedBackfillDates) continue
          val prevDate = parsedTargetAll[i].date.minusDays(1)
          val v = valueMap[prevDate]
          if (v != null) {
            rawVals[i] = v
            mask[i] = true
            count++
          }
        }
        if (count >= 8) {
          val col =
            buildStandardizedColumn(
              key = "lag1_${crit.id}",
              criterion = crit,
              displayLabel = "${crit.label} (veille J-1)",
              role = FeatureRole.ACTIONABLE_LAGGED,
              categoryValue = null,
              rawValues = rawVals,
              mask = mask,
              weights = weights,
              penaltyMultiplier = 1.5,
            )
          if (col != null) {
            val corr = abs(weightedCorrelation(col.standardized, detrendedY, weights))
            if (corr >= 0.12) {
              lagCandidates.add(corr to col)
            }
          }
        }
      }
      lagCandidates.sortedByDescending { it.first }.take(5).forEach { features.add(it.second) }
    }

    // 2b. Multi-day derived dynamics (cumulative debt 3d, circadian irregularity 7d,
    // plus generalized 3d/7d rolling aggregates, J-2 lags, and delta vs 7d baseline screened via FDR)
    val detrendedForMulti = detrendLinearly(parsedTargetAll, yStd)
    val multiDayPrep =
      AsymmetricAndNonLinearEngine.prepareMultiDayFeatures(
        parsedRows = parsedTargetAll,
        candidateCriteria = candidateCriteria,
        unwrappedAllValues = unwrappedAllValues,
        weights = weights,
        excludedBackfillDates = excludedBackfillDates,
        detrendedY = detrendedForMulti,
      )
    multiDayPrep.derivedFeatures
      .filter { col -> abs(weightedCorrelation(col.standardized, detrendedForMulti, weights)) >= 0.10 }
      .take(4)
      .forEach { features.add(it) }
    multiDayPrep.screenedGeneralizedFeatures.forEach { features.add(it) }

    // 3. Temporal control covariates (secular trend, weekend, AR(1) inertia)
    val minDate = parsedTargetAll.first().date
    val spanDays = ChronoUnit.DAYS.between(minDate, maxDate).toDouble()
    if (spanDays >= 2.0) {
      val rawTrend =
        DoubleArray(n) { idx ->
          val d = ChronoUnit.DAYS.between(minDate, parsedTargetAll[idx].date).toDouble()
          (2.0 * d / spanDays) - 1.0
        }
      buildStandardizedColumn(
        key = "ctrl_trend",
        criterion = null,
        displayLabel = "Tendance temporelle",
        role = FeatureRole.CONTROL_TREND,
        categoryValue = null,
        rawValues = rawTrend,
        mask = BooleanArray(n) { true },
        weights = weights,
        penaltyMultiplier = 1.0,
      )?.let { features.add(it) }
    }

    val rawWeekend =
      DoubleArray(n) { idx ->
        val dow = parsedTargetAll[idx].date.dayOfWeek
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) 1.0 else 0.0
      }
    buildStandardizedColumn(
      key = "ctrl_weekend",
      criterion = null,
      displayLabel = "Week-end",
      role = FeatureRole.CONTROL_WEEKEND,
      categoryValue = null,
      rawValues = rawWeekend,
      mask = BooleanArray(n) { true },
      weights = weights,
      penaltyMultiplier = 1.2,
    )?.let { features.add(it) }

    // Lot 3 #11: Fine day-of-week controls (Monday & Friday) when N >= 35
    if (n >= 35) {
      val rawMonday =
        DoubleArray(n) { idx ->
          if (parsedTargetAll[idx].date.dayOfWeek == DayOfWeek.MONDAY) 1.0 else 0.0
        }
      buildStandardizedColumn(
        key = "ctrl_monday",
        criterion = null,
        displayLabel = "Effet lundi",
        role = FeatureRole.CONTROL_WEEKEND,
        categoryValue = null,
        rawValues = rawMonday,
        mask = BooleanArray(n) { true },
        weights = weights,
        penaltyMultiplier = 1.8,
      )?.let { features.add(it) }

      val rawFriday =
        DoubleArray(n) { idx ->
          if (parsedTargetAll[idx].date.dayOfWeek == DayOfWeek.FRIDAY) 1.0 else 0.0
        }
      buildStandardizedColumn(
        key = "ctrl_friday",
        criterion = null,
        displayLabel = "Effet vendredi",
        role = FeatureRole.CONTROL_WEEKEND,
        categoryValue = null,
        rawValues = rawFriday,
        mask = BooleanArray(n) { true },
        weights = weights,
        penaltyMultiplier = 1.8,
      )?.let { features.add(it) }
    }

    // Lot 3 #11: Seasonal harmonic pair (sin, cos of day-of-year) when history spans >= 90 days
    if (spanDays >= 90.0) {
      val rawSeasonSin =
        DoubleArray(n) { idx ->
          val theta = 2.0 * PI * (parsedTargetAll[idx].date.dayOfYear - 1).toDouble() / 365.25
          sin(theta)
        }
      buildStandardizedColumn(
        key = "ctrl_season_sin",
        criterion = null,
        displayLabel = "Saisonnalité (sin)",
        role = FeatureRole.CONTROL_TREND,
        categoryValue = null,
        rawValues = rawSeasonSin,
        mask = BooleanArray(n) { true },
        weights = weights,
        penaltyMultiplier = 1.8,
      )?.let { features.add(it) }

      val rawSeasonCos =
        DoubleArray(n) { idx ->
          val theta = 2.0 * PI * (parsedTargetAll[idx].date.dayOfYear - 1).toDouble() / 365.25
          cos(theta)
        }
      buildStandardizedColumn(
        key = "ctrl_season_cos",
        criterion = null,
        displayLabel = "Saisonnalité (cos)",
        role = FeatureRole.CONTROL_TREND,
        categoryValue = null,
        rawValues = rawSeasonCos,
        mask = BooleanArray(n) { true },
        weights = weights,
        penaltyMultiplier = 1.8,
      )?.let { features.add(it) }
    }

    // AR(1) target inertia (excluding simultaneous backfill pairs when debiased)
    val targetMap = parsedTargetAll.associate { it.date to it.targetValue }
    val arRaw = DoubleArray(n) { Double.NaN }
    val arMask = BooleanArray(n)
    var arCount = 0
    for (i in 0 until n) {
      if (parsedTargetAll[i].date.toString() in excludedBackfillDates) continue
      val prev = targetMap[parsedTargetAll[i].date.minusDays(1)]
      if (prev != null) {
        arRaw[i] = prev
        arMask[i] = true
        arCount++
      }
    }
    if (arCount >= max(5, n / 2)) {
      buildStandardizedColumn(
        key = "ctrl_ar1",
        criterion = null,
        displayLabel = "Inertie J-1",
        role = FeatureRole.CONTROL_AR1,
        categoryValue = null,
        rawValues = arRaw,
        mask = arMask,
        weights = weights,
        penaltyMultiplier = 2.5,
      )?.let { features.add(it) }
    }

    // 3b. Paradata & informative-missingness bias controls when enabled
    if (applyBiasCorrections) {
      val submitMins = parsedTargetAll.map { it.entry.metadata.submitMinutesOfDay }
      val validSubmitPairs = submitMins.withIndex().filter { it.value in 0..1439 }
      if (validSubmitPairs.size >= max(6, n / 2)) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(validSubmitPairs.map { it.value.toDouble() })
        val submitRaw = DoubleArray(n) { Double.NaN }
        val submitMask = BooleanArray(n)
        for ((idx, mins) in validSubmitPairs) {
          submitRaw[idx] = mapper(mins.toDouble())
          submitMask[idx] = true
        }
        buildStandardizedColumn(
          key = "ctrl_submit_hour",
          criterion = null,
          displayLabel = "Heure de saisie",
          role = FeatureRole.CONTROL_PARADATA,
          categoryValue = null,
          rawValues = submitRaw,
          mask = submitMask,
          weights = weights,
          penaltyMultiplier = 1.5,
        )?.let { features.add(it) }
      }

      val delayedCount =
        parsedTargetAll.count {
          it.entry.metadata.submittedAtEpochMs > 0L && it.entry.metadata.retrospectiveDelayHours > 1.0
        }
      if (delayedCount >= 3) {
        val delayRaw =
          DoubleArray(n) { idx ->
            val m = parsedTargetAll[idx].entry.metadata
            if (m.submittedAtEpochMs > 0L) ln(1.0 + m.retrospectiveDelayHours.coerceAtLeast(0.0))
            else Double.NaN
          }
        val delayMask = BooleanArray(n) { parsedTargetAll[it].entry.metadata.submittedAtEpochMs > 0L }
        buildStandardizedColumn(
          key = "ctrl_retro_delay",
          criterion = null,
          displayLabel = "Délai rétrospectif",
          role = FeatureRole.CONTROL_PARADATA,
          categoryValue = null,
          rawValues = delayRaw,
          mask = delayMask,
          weights = weights,
          penaltyMultiplier = 1.5,
        )?.let { features.add(it) }
      }

      val nonFullModeCount =
        parsedTargetAll.count {
          val mode = it.entry.metadata.entryMode
          mode == com.journal.bienetre.model.EntryMode.WIDGET ||
            mode == com.journal.bienetre.model.EntryMode.EXPRESS
        }
      if (n > 0 && nonFullModeCount.toDouble() / n >= 0.15) {
        val modeRaw =
          DoubleArray(n) { idx ->
            val mode = parsedTargetAll[idx].entry.metadata.entryMode
            if (
              mode == com.journal.bienetre.model.EntryMode.WIDGET ||
                mode == com.journal.bienetre.model.EntryMode.EXPRESS
            ) {
              1.0
            } else {
              0.0
            }
          }
        buildStandardizedColumn(
          key = "ctrl_entry_mode_widget",
          criterion = null,
          displayLabel = "Mode express / widget",
          role = FeatureRole.CONTROL_PARADATA,
          categoryValue = null,
          rawValues = modeRaw,
          mask = BooleanArray(n) { true },
          weights = weights,
          penaltyMultiplier = 1.5,
        )?.let { features.add(it) }
      }

      for (critId in preliminaryAudit.informativeMissingCriteriaIds) {
        val obsRaw = DoubleArray(n) { Double.NaN }
        val obsMask = BooleanArray(n)
        for (idx in 0 until n) {
          val raw = parsedTargetAll[idx].entry.values[critId]
          if (ValueFormatters.isUnknownMarker(raw)) continue
          obsRaw[idx] = if (raw.isNullOrBlank()) 0.0 else 1.0
          obsMask[idx] = true
        }
        buildStandardizedColumn(
          key = "ctrl_obs_$critId",
          criterion = null,
          displayLabel = "Présence $critId",
          role = FeatureRole.CONTROL_PARADATA,
          categoryValue = null,
          rawValues = obsRaw,
          mask = obsMask,
          weights = weights,
          penaltyMultiplier = 1.8,
        )?.let { features.add(it) }
      }
    }

    // 4. Quadratic terms for continuous same-day criteria when N >= 20
    val quadColumns = mutableListOf<QuadColumn>()
    if (n >= 20) {
      features.forEachIndexed { idx, col ->
        val crit = col.criterion
        if (
          col.role == FeatureRole.ACTIONABLE_SAME_DAY &&
          crit != null &&
          (crit.valueType == CriterionValueType.DURATION ||
            crit.valueType == CriterionValueType.TIME_OF_DAY ||
            crit.valueType == CriterionValueType.NUMBER) &&
          col.sampleCount >= 15
        ) {
          val distinctCount =
            col.rawValues.indices.filter { col.observedMask[it] }.map { col.rawValues[it] }.toSet().size
          if (distinctCount >= 5) {
            val zSqRaw = DoubleArray(n) { i ->
              if (col.observedMask[i]) {
                val z = (col.rawValues[i] - col.meanW) / col.stdW
                z * z
              } else {
                Double.NaN
              }
            }
            val obsIndices = (0 until n).filter { col.observedMask[it] }
            val obsWeights = DoubleArray(obsIndices.size) { weights[obsIndices[it]] }
            val obsVals = DoubleArray(obsIndices.size) { zSqRaw[obsIndices[it]] }
            val (meanZ2, stdZ2) = weightedMeanAndStd(obsVals, obsWeights)
            if (stdZ2 > 1e-6) {
              val scale = sqrt(col.coverage)
              val z2Std = DoubleArray(n) { i ->
                if (col.observedMask[i]) ((zSqRaw[i] - meanZ2) / stdZ2) * scale else 0.0
              }
              col.quadColumnIndex = features.size + quadColumns.size
              quadColumns.add(
                QuadColumn(
                  parentFeatureIndex = idx,
                  standardized = z2Std,
                  meanZ2 = meanZ2,
                  stdZ2 = stdZ2,
                  penaltyMultiplier = 2.0,
                )
              )
            }
          }
        }
      }
    }

    val actionableCount =
      features.count {
        it.role == FeatureRole.ACTIONABLE_SAME_DAY ||
          it.role == FeatureRole.ACTIONABLE_LAGGED ||
          it.role == FeatureRole.ACTIONABLE_MULTIDAY
      }

    if (actionableCount == 0) {
      val report =
        TabularRegressionReport(
          targetCriterion = targetCriterion,
          goal = goal,
          reliability = ReliabilityTier.INSUFFICIENT,
          sampleSize = n,
          rSquared = 0.0,
          adjustedRSquared = 0.0,
          selectedLambda = 0.0,
          autocorrelationBeta = null,
          temporalSummary = temporalSummary,
          influences = emptyList(),
          archetypes = emptyList(),
          naturalLanguageParagraphs = emptyList(),
          biasCorrectionsEnabled = applyBiasCorrections,
          biasAudit = preliminaryAudit,
          includeMediatorsInModel = includeMediatorsInModel,
          excludedMediatorCount = excludedMediatorCount,
          experimentEvaluations = experimentEvals,
          habitEvolutionReport = habitEvolutionReport,
        )
      return report.copy(
        naturalLanguageParagraphs = NaturalLanguageInsightEngine.generate(report)
      )
    }

    // Build design matrix Z (n x p) and penalty vector
    val p = features.size + quadColumns.size
    val zMatrix = Array(n) { DoubleArray(p) }
    val penaltyMultipliers = DoubleArray(p)
    for (j in features.indices) {
      penaltyMultipliers[j] = features[j].penaltyMultiplier
      val col = features[j].standardized
      for (i in 0 until n) zMatrix[i][j] = col[i]
    }
    for (qIdx in quadColumns.indices) {
      val colIdx = features.size + qIdx
      penaltyMultipliers[colIdx] = quadColumns[qIdx].penaltyMultiplier
      val col = quadColumns[qIdx].standardized
      for (i in 0 until n) zMatrix[i][colIdx] = col[i]
    }

    val bestSolution = fitBestRidgeGcv(zMatrix, yStd, weights, penaltyMultipliers)
    val goalSign = if (goal == OptimizationGoal.MAXIMIZE) 1.0 else -1.0

    // Temporal block sign-stability for each feature
    val stabilityScores =
      computeTemporalStability(
        zMatrix = zMatrix,
        yStd = yStd,
        weights = weights,
        penaltyMultipliers = penaltyMultipliers,
        selectedLambda = bestSolution.lambda,
        fullBeta = bestSolution.beta,
        standardErrors = bestSolution.standardErrors,
      )

    val arIndex = features.indexOfFirst { it.role == FeatureRole.CONTROL_AR1 }
    val arBeta = if (arIndex >= 0) bestSolution.beta[arIndex] else null

    val actionableFeaturesList =
      features.filter {
        it.role == FeatureRole.ACTIONABLE_SAME_DAY ||
          it.role == FeatureRole.ACTIONABLE_LAGGED ||
          it.role == FeatureRole.ACTIONABLE_MULTIDAY
      }
    val controlFeaturesList =
      features.filter {
        it.role == FeatureRole.CONTROL_TREND ||
          it.role == FeatureRole.CONTROL_WEEKEND ||
          it.role == FeatureRole.CONTROL_AR1 ||
          it.role == FeatureRole.CONTROL_PARADATA
      }

    val thresholdInsights =
      AsymmetricAndNonLinearEngine.detectThresholdCliffs(
        targetCriterion = targetCriterion,
        parsedRows = parsedTargetAll,
        yStd = yStd,
        yStdW = yStdW,
        weights = weights,
        features = features,
        quadColumns = quadColumns,
        beta = bestSolution.beta,
      )
    val cliffByCriterionId = thresholdInsights.associateBy { it.criterion.id }

    // Assemble FactorInfluence list for actionable features
    val rawInfluences = mutableListOf<Pair<Double, FactorInfluence>>()
    for (j in features.indices) {
      val feat = features[j]
      if (
        feat.role != FeatureRole.ACTIONABLE_SAME_DAY &&
          feat.role != FeatureRole.ACTIONABLE_LAGGED &&
          feat.role != FeatureRole.ACTIONABLE_MULTIDAY
      ) {
        continue
      }
      val crit = feat.criterion ?: continue
      val betaLin = bestSolution.beta[j]
      val qIdx = if (feat.quadColumnIndex >= 0) feat.quadColumnIndex - features.size else -1
      val betaQuadRaw = if (qIdx >= 0) bestSolution.beta[feat.quadColumnIndex] else 0.0
      val quadCol = if (qIdx >= 0) quadColumns[qIdx] else null

      val rawScore = abs(betaLin) + 0.6 * abs(betaQuadRaw)
      if (rawScore < 1e-5) continue

      val obsVals =
        feat.rawValues.indices.filter { feat.observedMask[it] }.map { feat.rawValues[it] }.sorted()

      // Check for asymmetric threshold cliff first (hinge spline beats linear without opposing U-slopes),
      // otherwise check for interior quadratic sweet spot
      var detectedShape =
        if (betaLin >= 0.0) EffectShape.POSITIVE_LINEAR else EffectShape.NEGATIVE_LINEAR
      var optimalRawValue: Double? = null

      val cliff =
        if (feat.role == FeatureRole.ACTIONABLE_SAME_DAY && feat.categoryValue == null) {
          cliffByCriterionId[crit.id]
        } else null

      if (cliff != null) {
        detectedShape = EffectShape.THRESHOLD_CLIFF
        optimalRawValue = cliff.knotRawValue
      } else if (quadCol != null && abs(betaQuadRaw) > 1e-4) {
        val quadCoeffInZ = (betaQuadRaw * sqrt(feat.coverage)) / quadCol.stdZ2
        val linCoeffInZ = betaLin * sqrt(feat.coverage)
        if (goalSign * quadCoeffInZ < -0.04) {
          val zStar = -linCoeffInZ / (2.0 * quadCoeffInZ)
          val xStar = feat.meanW + zStar * feat.stdW
          val p10 = percentile(obsVals, 0.10)
          val p90 = percentile(obsVals, 0.90)
          if (xStar in p10..p90) {
            detectedShape = EffectShape.SWEET_SPOT
            optimalRawValue = xStar
          }
        }
      }

      val recommendedValue =
        optimalRawValue ?: recommendObservedValue(crit, feat, obsVals, betaLin, goalSign)
      val originTag =
        when {
          feat.key.startsWith("lag2_") -> "Avant-veille J-2"
          feat.role == FeatureRole.ACTIONABLE_LAGGED -> "Veille J-1"
          feat.key.startsWith("delta7_") -> "Écart vs 7 j"
          feat.key.startsWith("freq7_") -> "Fréquence 7 j"
          feat.key.startsWith("cum3_") -> "Cumul 3 j"
          feat.key.startsWith("debt3_") -> "Dette 3 j"
          feat.key.startsWith("circ_") -> "Irrégularité 7 j"
          else -> "Jour J"
        }
      val recommendedDisplay =
        if (feat.role == FeatureRole.ACTIONABLE_MULTIDAY) {
          when {
            feat.key.startsWith("circ_") -> "Écart ≤ ±0,8h"
            feat.key.startsWith("delta7_") ->
              if (betaLin * goalSign >= 0.0) "Au-dessus de sa moyenne 7 j" else "En dessous de sa moyenne 7 j"
            feat.key.startsWith("freq7_") ->
              if (betaLin * goalSign >= 0.0) "Fréquence élevée (7 j)" else "Fréquence réduite (7 j)"
            feat.key.startsWith("cum3_") ->
              if (betaLin * goalSign >= 0.0) "Maintenir sur 3 j" else "Alléger sur 3 j"
            else -> "Minimiser le déficit"
          }
        } else {
          formatRecommendedDisplay(crit, feat, recommendedValue, betaLin, goalSign, detectedShape)
        }
      val currentAvgDisplay =
        when {
          feat.key.startsWith("circ_") -> String.format(Locale.FRANCE, "±%.1fh", feat.meanW)
          feat.key == "debt3_inactivite" -> String.format(Locale.FRANCE, "%.1f j / 3", feat.meanW)
          feat.key.startsWith("freq7_") -> "${(feat.meanW * 100.0).roundToInt()} %"
          feat.key.startsWith("delta7_") -> String.format(Locale.FRANCE, "%+.2f", feat.meanW)
          feat.key.startsWith("cum3_") && crit.valueType == CriterionValueType.DURATION ->
            ValueFormatters.formatMinutesAsDuration((feat.meanW * 60.0).roundToInt())
          else -> formatAverageDisplay(crit, feat)
        }
      val marginalImpactText =
        if (feat.role == FeatureRole.ACTIONABLE_MULTIDAY) {
          String.format(
            Locale.FRANCE,
            "%+.2f %s pour +1 écart-type",
            betaLin * yStdW,
            if (targetCriterion.valueType == CriterionValueType.SCALE_5) "pt" else targetCriterion.unit,
          )
        } else {
          buildMarginalImpactText(
            targetCriterion = targetCriterion,
            featureCriterion = crit,
            feature = feat,
            betaLin = betaLin,
            yStdW = yStdW,
            shape = detectedShape,
            recommendedDisplay = recommendedDisplay,
          )
        }

      val influence =
        FactorInfluence(
          featureKey = feat.key,
          criterion = crit,
          displayLabel = feat.displayLabel,
          isLagged = feat.role == FeatureRole.ACTIONABLE_LAGGED,
          categoryValue = feat.categoryValue,
          standardizedBeta = betaLin,
          influencePercent = rawScore, // normalized below
          stabilityScore = stabilityScores[j],
          shape = detectedShape,
          recommendedDisplayValue = recommendedDisplay,
          currentAverageDisplayValue = currentAvgDisplay,
          marginalImpactText = marginalImpactText,
          sampleCount = feat.sampleCount,
          featureOriginTag = originTag,
        )
      rawInfluences.add(rawScore to influence)
    }

    val totalScore = rawInfluences.sumOf { it.first }.coerceAtLeast(1e-9)
    val rankedInfluences =
      rawInfluences
        .sortedByDescending { it.first }
        .map { (score, inf) -> inf.copy(influencePercent = (score / totalScore) * 100.0) }

    val archetypes =
      buildIdealDayArchetypes(
        targetCriterion = targetCriterion,
        goal = goal,
        parsedRows = parsedTargetAll,
        features = features,
        quadColumns = quadColumns,
        solution = bestSolution,
        yMeanW = yMeanW,
        yStdW = yStdW,
        influences = rankedInfluences,
      )

    val rawCorrelationsForAudit =
      features.mapNotNull { feat ->
        val crit = feat.criterion
        if (feat.role == FeatureRole.ACTIONABLE_SAME_DAY && crit != null && feat.categoryValue == null) {
          crit to weightedCorrelation(feat.standardized, yStd, DoubleArray(n) { 1.0 })
        } else null
      }

    val finalBiasAudit =
      ScientificBiasEngine.finalizeWithRegression(
        preliminary = preliminaryAudit,
        criteria = criteria,
        entries = entries,
        targetCriterion = targetCriterion,
        influences = rankedInfluences,
        rawCorrelations = rawCorrelationsForAudit,
        includeMediatorsInModel = includeMediatorsInModel,
        excludedMediatorCount = excludedMediatorCount,
      )

    // Advanced 6-pillar modules
    val mediationInsights =
      if (!includeMediatorsInModel) {
        AsymmetricAndNonLinearEngine.computeMediationInsights(
          targetCriterion = targetCriterion,
          goalSign = goalSign,
          parsedRows = parsedTargetAll,
          weights = weights,
          yStd = yStd,
          yStdW = yStdW,
          leverFeatures = actionableFeaturesList,
          controlFeatures = controlFeaturesList,
          leverTotalInfluences = rankedInfluences,
          allCriteria = criteria,
          unwrappedAllValues = unwrappedAllValues,
        )
      } else emptyList()

    val asymmetricReport =
      AsymmetricAndNonLinearEngine.computeAsymmetricReport(
        targetCriterion = targetCriterion,
        goal = goal,
        yRaw = yRaw,
        weights = weights,
        actionableFeatures = actionableFeaturesList,
        controlFeatures = controlFeaturesList,
      )

    val synergies =
      AsymmetricAndNonLinearEngine.detectSynergyInteractions(
        targetCriterion = targetCriterion,
        goalSign = goalSign,
        yRaw = yRaw,
        yStd = yStd,
        yStdW = yStdW,
        weights = weights,
        zMatrix = zMatrix,
        solutionBeta = bestSolution.beta,
        features = features,
        influences = rankedInfluences,
      )

    val multiDayDynamics =
      AsymmetricAndNonLinearEngine.finalizeMultiDayReport(
        prep = multiDayPrep,
        targetCriterion = targetCriterion,
        goalSign = goalSign,
        yStdW = yStdW,
        parsedRows = parsedTargetAll,
        features = features,
        beta = bestSolution.beta,
        influences = rankedInfluences,
        allCriteria = criteria,
        unwrappedAllValues = unwrappedAllValues,
        excludedBackfillDates = excludedBackfillDates,
      )

    val surpriseReport =
      SurpriseAndNOf1Engine.analyzeSurprisesAndComments(
        targetCriterion = targetCriterion,
        goalSign = goalSign,
        parsedRows = parsedTargetAll,
        zMatrix = zMatrix,
        beta = bestSolution.beta,
        yMeanW = yMeanW,
        yStdW = yStdW,
        criteria = criteria,
      )

    val dayRescueSimulation =
      SurpriseAndNOf1Engine.simulateDayRescue(
        targetCriterion = targetCriterion,
        goalSign = goalSign,
        date = todayDate,
        todayDraftValues = todayDraftValues,
        simulatorOverrides = simulatorOverrides,
        entriesByDate = entries.associateBy { it.date },
        criteria = criteria,
        features = features,
        quadColumns = quadColumns,
        beta = bestSolution.beta,
        yMeanW = yMeanW,
        yStdW = yStdW,
        influences = rankedInfluences,
        synergies = synergies,
        thresholds = thresholdInsights,
      )

    val expSuggestions =
      SurpriseAndNOf1Engine.suggestExperiments(
        targetCriterion = targetCriterion,
        influences = rankedInfluences,
        biasAudit = finalBiasAudit,
        activeExperiments = experiments,
      )

    val report =
      TabularRegressionReport(
        targetCriterion = targetCriterion,
        goal = goal,
        reliability = reliability,
        sampleSize = n,
        rSquared = bestSolution.rSquared,
        adjustedRSquared = bestSolution.adjRSquared,
        selectedLambda = bestSolution.lambda,
        autocorrelationBeta = arBeta,
        temporalSummary = temporalSummary,
        influences = rankedInfluences,
        archetypes = archetypes,
        naturalLanguageParagraphs = emptyList(),
        biasCorrectionsEnabled = applyBiasCorrections,
        biasAudit = finalBiasAudit,
        includeMediatorsInModel = includeMediatorsInModel,
        excludedMediatorCount = excludedMediatorCount,
        mediationInsights = mediationInsights,
        asymmetricReport = asymmetricReport,
        thresholdInsights = thresholdInsights,
        synergies = synergies,
        multiDayDynamics = multiDayDynamics,
        surpriseReport = surpriseReport,
        dayRescueSimulation = dayRescueSimulation,
        experimentSuggestions = expSuggestions,
        experimentEvaluations = experimentEvals,
        habitEvolutionReport = habitEvolutionReport,
      )

    return report.copy(
      naturalLanguageParagraphs = NaturalLanguageInsightEngine.generate(report)
    )
  }

  private fun extractTargetRows(
    targetCriterion: Criterion,
    entries: List<DailyEntry>,
  ): List<ParsedRow> {
    val rawPairs =
      entries
        .mapNotNull { entry ->
          val date = runCatching { LocalDate.parse(entry.date) }.getOrNull() ?: return@mapNotNull null
          val raw = entry.values[targetCriterion.id] ?: return@mapNotNull null
          val num = ValueFormatters.toScalarOrMinutes(targetCriterion.valueType, raw) ?: return@mapNotNull null
          Triple(date, entry, num)
        }
        .sortedBy { it.first }

    if (rawPairs.isEmpty()) return emptyList()

    if (targetCriterion.valueType == CriterionValueType.TIME_OF_DAY) {
      val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(rawPairs.map { it.third })
      return rawPairs.map { (date, entry, mins) ->
        ParsedRow(date = date, entry = entry, targetValue = mapper(mins))
      }
    }

    return rawPairs.map { (date, entry, num) ->
      ParsedRow(date = date, entry = entry, targetValue = num)
    }
  }

  private fun precomputeAllNumericValues(
    criteria: List<Criterion>,
    entriesByDate: Map<LocalDate, DailyEntry>,
  ): Map<String, Map<LocalDate, Double>> {
    val result = mutableMapOf<String, Map<LocalDate, Double>>()
    for (crit in criteria) {
      if (!crit.valueType.isQuantitative) continue
      val rawByDate =
        entriesByDate.entries.mapNotNull { (date, entry) ->
          val raw = entry.values[crit.id] ?: return@mapNotNull null
          val num = ValueFormatters.toScalarOrMinutes(crit.valueType, raw) ?: return@mapNotNull null
          date to num
        }
      if (rawByDate.isEmpty()) continue
      if (crit.valueType == CriterionValueType.TIME_OF_DAY) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(rawByDate.map { it.second })
        result[crit.id] = rawByDate.associate { it.first to mapper(it.second) }
      } else {
        result[crit.id] = rawByDate.toMap()
      }
    }
    return result
  }

  private fun buildTemporalSummary(rows: List<ParsedRow>): TemporalSummary {
    if (rows.isEmpty()) {
      return TemporalSummary(0, 0.0, 0.0, 0.0, 14, 0.0, 0.0, null, null, emptyList())
    }
    val n = rows.size
    val values = rows.map { it.targetValue }
    val overallMean = values.average()
    val variance = values.sumOf { (it - overallMean).pow(2) } / n
    val stdDev = sqrt(variance)

    val windowDays = if (n >= 28) 14 else max(3, n / 2)
    val recentStartIdx = (n - windowDays).coerceAtLeast(0)
    val recentVals = values.subList(recentStartIdx, n)
    val priorVals = if (recentStartIdx > 0) values.subList(0, recentStartIdx) else values
    val recentMean = recentVals.average()
    val priorMean = priorVals.average()

    // OLS slope per 30 days
    val firstDate = rows.first().date
    val xDays = rows.map { ChronoUnit.DAYS.between(firstDate, it.date).toDouble() }
    val xMean = xDays.average()
    var num = 0.0
    var den = 0.0
    for (i in 0 until n) {
      val dx = xDays[i] - xMean
      num += dx * (values[i] - overallMean)
      den += dx * dx
    }
    val slopePer30Days = if (den > 1e-6) (num / den) * 30.0 else 0.0

    val weekdayVals =
      rows.filter {
        it.date.dayOfWeek != DayOfWeek.SATURDAY && it.date.dayOfWeek != DayOfWeek.SUNDAY
      }.map { it.targetValue }
    val weekendVals =
      rows.filter {
        it.date.dayOfWeek == DayOfWeek.SATURDAY || it.date.dayOfWeek == DayOfWeek.SUNDAY
      }.map { it.targetValue }

    val dailySeries =
      rows.mapIndexed { idx, row ->
        val start = (idx - 6).coerceAtLeast(0)
        val ma = values.subList(start, idx + 1).average()
        TimePoint(date = row.date.toString(), rawValue = row.targetValue, movingAverage7d = ma)
      }

    return TemporalSummary(
      sampleSize = n,
      overallMean = overallMean,
      recentMean = recentMean,
      priorMean = priorMean,
      recentWindowDays = windowDays,
      slopePer30Days = slopePer30Days,
      stdDev = stdDev,
      weekdayMean = if (weekdayVals.size >= 3) weekdayVals.average() else null,
      weekendMean = if (weekendVals.size >= 2) weekendVals.average() else null,
      dailySeries = dailySeries,
    )
  }

  internal fun buildStandardizedColumn(
    key: String,
    criterion: Criterion?,
    displayLabel: String,
    role: FeatureRole,
    categoryValue: String?,
    rawValues: DoubleArray,
    mask: BooleanArray,
    weights: DoubleArray,
    penaltyMultiplier: Double,
  ): FeatureColumn? {
    val n = rawValues.size
    val obsIndices = (0 until n).filter { mask[it] }
    if (obsIndices.size < 3) return null

    val obsValues = DoubleArray(obsIndices.size) { rawValues[obsIndices[it]] }
    val obsWeights = DoubleArray(obsIndices.size) { weights[obsIndices[it]] }
    val (meanW, stdW) = weightedMeanAndStd(obsValues, obsWeights)
    if (stdW < 1e-6) return null

    val coverage = obsIndices.size.toDouble() / n
    val scale = sqrt(coverage)
    val stdCol =
      DoubleArray(n) { i ->
        if (mask[i]) ((rawValues[i] - meanW) / stdW) * scale else 0.0
      }

    return FeatureColumn(
      key = key,
      criterion = criterion,
      displayLabel = displayLabel,
      role = role,
      categoryValue = categoryValue,
      rawValues = rawValues,
      observedMask = mask,
      standardized = stdCol,
      meanW = meanW,
      stdW = stdW,
      coverage = coverage,
      penaltyMultiplier = penaltyMultiplier,
      sampleCount = obsIndices.size,
    )
  }

  internal fun fitBestRidgeGcv(
    zMatrix: Array<DoubleArray>,
    yStd: DoubleArray,
    weights: DoubleArray,
    penaltyMultipliers: DoubleArray,
    useHuberIrls: Boolean = true,
  ): RidgeSolution {
    var solution = fitRidgeGridGcvOnce(zMatrix, yStd, weights, penaltyMultipliers)
    val n = zMatrix.size
    if (!useHuberIrls || n < 10) return solution

    val baseWeightSum = weights.sum().coerceAtLeast(1e-9)
    val p = zMatrix[0].size
    val adjResiduals = DoubleArray(n)
    val absDev = DoubleArray(n)
    var currentWeights = weights

    // 3 iterations of Huber-IRLS reweighting: w_i^{(t+1)} = w_i * min(1, delta / |r_i^*|)
    // with delta = 2.0 * sigma_MAD and Mallows/Schweppe leverage protection so high-leverage
    // atypical days (e.g. 11h flu sleep with satisfaction 1/5) cannot mask their own residual.
    repeat(3) {
      val sumCw = currentWeights.sum().coerceAtLeast(1e-9)
      var yBar = 0.0
      val zBar = DoubleArray(p)
      for (i in 0 until n) {
        val wi = currentWeights[i]
        yBar += wi * yStd[i]
        val row = zMatrix[i]
        for (j in 0 until p) zBar[j] += wi * row[j]
      }
      yBar /= sumCw
      for (j in 0 until p) zBar[j] /= sumCw

      // Approximate hat diagonal h_ii from current regularized system for leverage-adjusted residuals
      val hatDiag = computeHatDiagonal(zMatrix, zBar, currentWeights, penaltyMultipliers, solution.lambda)
      val dfEff = solution.df.coerceAtLeast(1.0)

      var maxAbsRes = 0.0
      for (i in 0 until n) {
        var pred = yBar
        val row = zMatrix[i]
        for (j in 0 until p) pred += (row[j] - zBar[j]) * solution.beta[j]
        val rawRes = yStd[i] - pred
        val oneMinusH = (1.0 - hatDiag[i]).coerceAtLeast(0.35)
        val adjRes = rawRes / oneMinusH
        adjResiduals[i] = adjRes
        val ar = abs(adjRes)
        if (ar > maxAbsRes) maxAbsRes = ar
      }
      if (maxAbsRes < 1e-4) return solution

      val medR = medianOf(adjResiduals)
      for (i in 0 until n) absDev[i] = abs(adjResiduals[i] - medR)
      val mad = medianOf(absDev)
      val sigmaMad = 1.4826 * mad
      val robustScale =
        if (sigmaMad >= 0.05) sigmaMad else sqrt(solution.mseW).coerceAtLeast(0.15)
      val delta = 2.0 * robustScale

      val huberWeights = DoubleArray(n)
      var downweightedAny = false
      var sumHw = 0.0
      for (i in 0 until n) {
        val ar = abs(adjResiduals[i])
        val huberFactor = if (ar > delta) delta / ar else 1.0
        val levScale = sqrt((hatDiag[i] * n / dfEff).coerceAtLeast(0.0))
        val levFactor =
          if (levScale > 2.2) {
            val ratio = 2.2 / levScale
            ratio * ratio
          } else {
            1.0
          }
        val combined = huberFactor * levFactor
        if (combined < 0.999) downweightedAny = true
        val hw = weights[i] * combined
        huberWeights[i] = hw
        sumHw += hw
      }
      if (!downweightedAny || sumHw <= 1e-9) return solution

      val rescale = baseWeightSum / sumHw
      for (i in 0 until n) huberWeights[i] *= rescale

      // Re-center Z and y using updated IRLS weights (exact unpenalized intercept)
      val nextSumW = huberWeights.sum().coerceAtLeast(1e-9)
      var nextYBar = 0.0
      val nextZBar = DoubleArray(p)
      for (i in 0 until n) {
        val wi = huberWeights[i]
        nextYBar += wi * yStd[i]
        val row = zMatrix[i]
        for (j in 0 until p) nextZBar[j] += wi * row[j]
      }
      nextYBar /= nextSumW
      for (j in 0 until p) nextZBar[j] /= nextSumW

      val centeredZ = Array(n) { i -> DoubleArray(p) { j -> zMatrix[i][j] - nextZBar[j] } }
      val centeredY = DoubleArray(n) { i -> yStd[i] - nextYBar }

      currentWeights = huberWeights
      solution = fitRidgeGridGcvOnce(centeredZ, centeredY, huberWeights, penaltyMultipliers)
    }

    return solution
  }

  private fun computeHatDiagonal(
    zMatrix: Array<DoubleArray>,
    zBar: DoubleArray,
    weights: DoubleArray,
    penaltyMultipliers: DoubleArray,
    lambda: Double,
  ): DoubleArray {
    val n = zMatrix.size
    val p = zMatrix[0].size
    val a = Array(p) { DoubleArray(p) }
    for (i in 0 until n) {
      val wi = weights[i]
      val row = zMatrix[i]
      for (j in 0 until p) {
        val dj = row[j] - zBar[j]
        val wdj = wi * dj
        for (k in j until p) {
          a[j][k] += wdj * (row[k] - zBar[k])
        }
      }
    }
    for (j in 0 until p) {
      for (k in 0 until j) a[j][k] = a[k][j]
      a[j][j] += lambda * penaltyMultipliers[j] + 1e-6
    }
    val inv = invertSymmetricMatrix(a) ?: return DoubleArray(n)
    val hat = DoubleArray(n)
    val dRow = DoubleArray(p)
    for (i in 0 until n) {
      val row = zMatrix[i]
      for (j in 0 until p) dRow[j] = row[j] - zBar[j]
      var quad = 0.0
      for (j in 0 until p) {
        var dot = 0.0
        for (k in 0 until p) dot += inv[j][k] * dRow[k]
        quad += dRow[j] * dot
      }
      hat[i] = (weights[i] * quad).coerceIn(0.0, 0.95)
    }
    return hat
  }

  private fun medianOf(values: DoubleArray): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.copyOf()
    sorted.sort()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
  }

  private fun fitRidgeGridGcvOnce(
    zMatrix: Array<DoubleArray>,
    yStd: DoubleArray,
    weights: DoubleArray,
    penaltyMultipliers: DoubleArray,
  ): RidgeSolution {
    val n = zMatrix.size
    val p = zMatrix[0].size

    // Compute Z^T W Z and Z^T W y once
    val ztwz = Array(p) { DoubleArray(p) }
    val ztwy = DoubleArray(p)
    for (i in 0 until n) {
      val wi = weights[i]
      val yi = yStd[i]
      val row = zMatrix[i]
      for (j in 0 until p) {
        val wrij = wi * row[j]
        ztwy[j] += wrij * yi
        for (k in j until p) {
          ztwz[j][k] += wrij * row[k]
        }
      }
    }
    for (j in 0 until p) {
      for (k in 0 until j) {
        ztwz[j][k] = ztwz[k][j]
      }
    }

    val yTotalSumSq = weights.indices.sumOf { i -> weights[i] * yStd[i] * yStd[i] }.coerceAtLeast(1e-9)
    val sumWeights = weights.sum().coerceAtLeast(1e-9)

    var best: RidgeSolution? = null

    for (lambda in lambdaGrid) {
      val regularized =
        Array(p) { j ->
          DoubleArray(p) { k ->
            val base = ztwz[j][k]
            if (j == k) base + lambda * penaltyMultipliers[j] + 1e-6 else base
          }
        }

      val inv = invertSymmetricMatrix(regularized) ?: continue
      val beta = DoubleArray(p)
      for (j in 0 until p) {
        var sum = 0.0
        for (k in 0 until p) sum += inv[j][k] * ztwy[k]
        beta[j] = sum
      }

      // df = tr(inv * Z^T W Z)
      var df = 0.0
      for (j in 0 until p) {
        for (k in 0 until p) {
          df += inv[j][k] * ztwz[k][j]
        }
      }

      var sseW = 0.0
      for (i in 0 until n) {
        var pred = 0.0
        val row = zMatrix[i]
        for (j in 0 until p) pred += row[j] * beta[j]
        val err = yStd[i] - pred
        sseW += weights[i] * err * err
      }

      val mseW = sseW / sumWeights
      val denomFactor = (1.0 - min(0.85, df / n)).coerceAtLeast(0.15)
      val gcv = mseW / (denomFactor * denomFactor)
      val r2 = (1.0 - sseW / yTotalSumSq).coerceIn(0.0, 0.99)
      val adjR2 =
        if (n - df - 1.0 > 1.0) {
          (1.0 - (1.0 - r2) * (n - 1.0) / (n - df - 1.0)).coerceIn(0.0, 0.99)
        } else {
          r2 * 0.8
        }

      // Approximate Ridge standard errors: sigma^2 * diag(inv * Z^T W Z * inv)
      val sigma2 = sseW / (n - df).coerceAtLeast(1.0)
      val se = DoubleArray(p)
      for (j in 0 until p) {
        var varBeta = 0.0
        for (k in 0 until p) {
          var rowDot = 0.0
          for (l in 0 until p) rowDot += inv[j][l] * ztwz[l][k]
          varBeta += rowDot * inv[k][j]
        }
        se[j] = sqrt((sigma2 * varBeta).coerceAtLeast(1e-9))
      }

      val candidate = RidgeSolution(lambda, beta, df, gcv, r2, adjR2, mseW, se)
      if (best == null || candidate.gcv < best.gcv) {
        best = candidate
      }
    }

    return best
      ?: RidgeSolution(
        lambda = lambdaGrid.last(),
        beta = DoubleArray(p),
        df = 0.0,
        gcv = Double.MAX_VALUE,
        rSquared = 0.0,
        adjRSquared = 0.0,
        mseW = 1.0,
        standardErrors = DoubleArray(p) { 1.0 },
      )
  }

  private fun computeTemporalStability(
    zMatrix: Array<DoubleArray>,
    yStd: DoubleArray,
    weights: DoubleArray,
    penaltyMultipliers: DoubleArray,
    selectedLambda: Double,
    fullBeta: DoubleArray,
    standardErrors: DoubleArray,
  ): DoubleArray {
    val n = zMatrix.size
    val p = zMatrix[0].size
    val numBlocks = min(4, n / 4)
    if (numBlocks < 2) {
      return DoubleArray(p) { j ->
        val tStat = abs(fullBeta[j]) / standardErrors[j].coerceAtLeast(1e-6)
        (tStat / 2.5).coerceIn(0.15, 0.95)
      }
    }

    val blockSize = n / numBlocks
    val blockBetas = mutableListOf<DoubleArray>()
    for (b in 0 until numBlocks) {
      val start = b * blockSize
      val end = if (b == numBlocks - 1) n else (b + 1) * blockSize
      val m = end - start
      if (m < 4) continue

      val subZ = Array(m) { idx -> zMatrix[start + idx] }
      val subY = DoubleArray(m) { idx -> yStd[start + idx] }
      val subW = DoubleArray(m) { idx -> weights[start + idx] }

      val a = Array(p) { DoubleArray(p) }
      val rhs = DoubleArray(p)
      for (i in 0 until m) {
        val wi = subW[i]
        for (j in 0 until p) {
          rhs[j] += wi * subZ[i][j] * subY[i]
          for (k in j until p) {
            a[j][k] += wi * subZ[i][j] * subZ[i][k]
          }
        }
      }
      for (j in 0 until p) {
        for (k in 0 until j) a[j][k] = a[k][j]
        a[j][j] += selectedLambda * penaltyMultipliers[j] * (m.toDouble() / n) + 1e-4
      }
      solveLinearSystem(a, rhs)?.let { blockBetas.add(it) }
    }

    return DoubleArray(p) { j ->
      val signFull = if (fullBeta[j] >= 0.0) 1.0 else -1.0
      val signConsistency =
        if (blockBetas.isEmpty()) 0.5
        else blockBetas.count { it[j] * signFull > 0.0 }.toDouble() / blockBetas.size
      val tStat = (abs(fullBeta[j]) / standardErrors[j].coerceAtLeast(1e-6) / 2.5).coerceIn(0.0, 1.0)
      (0.6 * signConsistency + 0.4 * tStat).coerceIn(0.1, 1.0)
    }
  }

  private fun buildIdealDayArchetypes(
    targetCriterion: Criterion,
    goal: OptimizationGoal,
    parsedRows: List<ParsedRow>,
    features: List<FeatureColumn>,
    quadColumns: List<QuadColumn>,
    solution: RidgeSolution,
    yMeanW: Double,
    yStdW: Double,
    influences: List<FactorInfluence>,
  ): List<DayArchetype> {
    val archetypes = mutableListOf<DayArchetype>()
    val sameDayInfluences =
      influences.filter { !it.isLagged && it.featureOriginTag == "Jour J" && it.categoryValue == null }.take(5)
    if (sameDayInfluences.isEmpty()) return emptyList()

    // 1. Model-predicted Optimal Day
    val predictedZVec = DoubleArray(solution.beta.size)
    val optimalTraits = mutableListOf<ArchetypeTargetItem>()
    val goalSign = if (goal == OptimizationGoal.MAXIMIZE) 1.0 else -1.0

    for (inf in sameDayInfluences) {
      val featIdx = features.indexOfFirst { it.key == inf.featureKey }
      if (featIdx < 0) continue
      val feat = features[featIdx]
      val obsVals = feat.rawValues.indices.filter { feat.observedMask[it] }.map { feat.rawValues[it] }.sorted()
      val targetRaw =
        if (inf.shape == EffectShape.SWEET_SPOT) {
          val qIdx = feat.quadColumnIndex - features.size
          val quadCol = quadColumns[qIdx]
          val quadCoeff = (solution.beta[feat.quadColumnIndex] * sqrt(feat.coverage)) / quadCol.stdZ2
          val linCoeff = solution.beta[featIdx] * sqrt(feat.coverage)
          val zStar = (-linCoeff / (2.0 * quadCoeff)).coerceIn(-2.0, 2.0)
          feat.meanW + zStar * feat.stdW
        } else {
          recommendObservedValue(inf.criterion, feat, obsVals, inf.standardizedBeta, goalSign)
        }

      val zVal = ((targetRaw - feat.meanW) / feat.stdW).coerceIn(-2.0, 2.0)
      predictedZVec[featIdx] = zVal * sqrt(feat.coverage)
      if (feat.quadColumnIndex >= 0) {
        val qIdx = feat.quadColumnIndex - features.size
        val quadCol = quadColumns[qIdx]
        predictedZVec[feat.quadColumnIndex] =
          ((zVal * zVal - quadCol.meanZ2) / quadCol.stdZ2) * sqrt(feat.coverage)
      }

      val deltaHint =
        when (inf.criterion.valueType) {
          CriterionValueType.BOOLEAN ->
            if (targetRaw >= 0.5) "Privilégier Oui" else "Éviter (Non)"
          else -> {
            val diff = targetRaw - feat.meanW
            when {
              abs(diff) < 0.15 * feat.stdW -> "Proche de votre moyenne"
              diff > 0 -> "Au-dessus de votre moyenne"
              else -> "En dessous de votre moyenne"
            }
          }
        }

      optimalTraits.add(
        ArchetypeTargetItem(
          criterionLabel = inf.criterion.label,
          targetValueDisplay = inf.recommendedDisplayValue,
          baselineValueDisplay = inf.currentAverageDisplayValue,
          deltaHint = deltaHint,
        )
      )
    }

    var predYStd = 0.0
    for (j in solution.beta.indices) predYStd += predictedZVec[j] * solution.beta[j]
    val predictedTarget = yMeanW + predYStd * yStdW

    archetypes.add(
      DayArchetype(
        title = "Journée Cible Optimale (Modèle)",
        subtitle = "Combinaison des leviers les plus influents pour ${goal.labelFr.lowercase(Locale.FRENCH)} ${targetCriterion.label}",
        isModelOptimal = true,
        predictedOrMeanScoreDisplay =
          "Score estimé : ${ValueFormatters.formatNumericPrediction(targetCriterion, predictedTarget)}",
        supportText = "Synthèse de ${parsedRows.size} journées (R² = ${(solution.rSquared * 100).roundToInt()} %)",
        representativeDate = null,
        traits = optimalTraits,
      )
    )

    // 2. Real-world Best Days Clustering (K-Means++ weighted by influence)
    val sortedByTarget =
      if (goal == OptimizationGoal.MAXIMIZE) parsedRows.sortedByDescending { it.targetValue }
      else parsedRows.sortedBy { it.targetValue }
    val topCount = max(4, ceil(parsedRows.size * 0.30).toInt()).coerceAtMost(parsedRows.size)
    val topIndicesInParsed =
      sortedByTarget.take(topCount).map { topRow -> parsedRows.indexOfFirst { it.date == topRow.date } }

    val sameDayActionableFeatures =
      features.withIndex().filter { (_, f) -> f.role == FeatureRole.ACTIONABLE_SAME_DAY && f.categoryValue == null }
    if (sameDayActionableFeatures.isEmpty() || topIndicesInParsed.size < 4) {
      return archetypes
    }

    val infPercentMap = influences.associate { it.featureKey to it.influencePercent }
    val dim = sameDayActionableFeatures.size
    val featureWeights =
      DoubleArray(dim) { dIdx ->
        val pct = infPercentMap[sameDayActionableFeatures[dIdx].value.key] ?: 1.0
        sqrt((pct / 100.0).coerceAtLeast(0.02))
      }

    val vectors =
      topIndicesInParsed.map { rowIdx ->
        DoubleArray(dim) { dIdx ->
          val feat = sameDayActionableFeatures[dIdx].value
          feat.standardized[rowIdx] * featureWeights[dIdx]
        }
      }

    val k2 = runKMeansPlusPlus(vectors, k = 2, seed = 2026L)
    var chosenAssignments = k2.first
    var chosenK = if (topIndicesInParsed.size >= 6 && k2.second >= 0.10) 2 else 1

    if (topIndicesInParsed.size >= 12 && chosenK == 2) {
      val k3 = runKMeansPlusPlus(vectors, k = 3, seed = 2026L)
      val counts3 = (0 until 3).map { c -> k3.first.count { it == c } }
      if (k3.second >= 0.18 && k3.second > k2.second && counts3.all { it >= 3 }) {
        chosenAssignments = k3.first
        chosenK = 3
      }
    }

    if (chosenK == 1) {
      chosenAssignments = IntArray(vectors.size) { 0 }
    }

    val clusterIds =
      (0 until chosenK)
        .filter { cid -> chosenAssignments.count { it == cid } > 0 }
        .sortedByDescending { cid -> chosenAssignments.count { it == cid } }

    clusterIds.forEachIndexed { displayIdx, cid ->
      val memberPositions = chosenAssignments.indices.filter { chosenAssignments[it] == cid }
      val memberRowIndices = memberPositions.map { topIndicesInParsed[it] }
      val clusterMeanTarget = memberRowIndices.map { parsedRows[it].targetValue }.average()

      // Centroid & medoid
      val centroid = DoubleArray(dim)
      for (pos in memberPositions) {
        for (d in 0 until dim) centroid[d] += vectors[pos][d]
      }
      for (d in 0 until dim) centroid[d] /= memberPositions.size

      val medoidPos =
        memberPositions.minByOrNull { pos -> squaredDistance(vectors[pos], centroid) } ?: memberPositions.first()
      val medoidDate = parsedRows[topIndicesInParsed[medoidPos]].date.toString()

      // Rank features by absolute z-deviation weighted by influence to name & describe the archetype
      val featureDeviations =
        sameDayActionableFeatures.mapIndexed { dIdx, (_, feat) ->
          val obsInCluster =
            memberRowIndices.filter { feat.observedMask[it] }.map { feat.rawValues[it] }
          val clusterMeanRaw = if (obsInCluster.isNotEmpty()) obsInCluster.average() else feat.meanW
          val zDev = abs((clusterMeanRaw - feat.meanW) / feat.stdW) * featureWeights[dIdx]
          Triple(feat, clusterMeanRaw, zDev)
        }.sortedByDescending { it.third }

      val topTwoNames = featureDeviations.take(2).mapNotNull { it.first.criterion?.label }
      val archTitle =
        if (chosenK == 1) "Profil réel de vos meilleures journées"
        else if (topTwoNames.size >= 2) "Archétype ${displayIdx + 1} : ${topTwoNames[0]} & ${topTwoNames[1]}"
        else "Archétype ${displayIdx + 1}"

      val traits =
        featureDeviations.take(4).mapNotNull { (feat, clusterMeanRaw, _) ->
          val crit = feat.criterion ?: return@mapNotNull null
          val targetDisp = ValueFormatters.formatNumericPrediction(crit, clusterMeanRaw)
          val baseDisp = formatAverageDisplay(crit, feat)
          val diff = clusterMeanRaw - feat.meanW
          val hint =
            when {
              abs(diff) < 0.15 * feat.stdW -> "Stable vs moyenne"
              diff > 0 -> "Plus élevé que la moyenne"
              else -> "Plus bas que la moyenne"
            }
          ArchetypeTargetItem(
            criterionLabel = crit.label,
            targetValueDisplay = targetDisp,
            baselineValueDisplay = baseDisp,
            deltaHint = hint,
          )
        }

      val sharePct = ((memberRowIndices.size.toDouble() / topIndicesInParsed.size) * 100.0).roundToInt()
      archetypes.add(
        DayArchetype(
          title = archTitle,
          subtitle = "Groupe observé parmi le top ${((topIndicesInParsed.size.toDouble() / parsedRows.size) * 100).roundToInt()} % de vos journées",
          isModelOptimal = false,
          predictedOrMeanScoreDisplay =
            "Moyenne réelle : ${ValueFormatters.formatNumericPrediction(targetCriterion, clusterMeanTarget)}",
          supportText = "$sharePct % de vos meilleures journées (${memberRowIndices.size} j) · Exemple : $medoidDate",
          representativeDate = medoidDate,
          traits = traits,
        )
      )
    }

    return archetypes
  }

  private fun runKMeansPlusPlus(
    vectors: List<DoubleArray>,
    k: Int,
    seed: Long,
  ): Pair<IntArray, Double> {
    val m = vectors.size
    val dim = vectors[0].size
    if (m <= k) return IntArray(m) { it % k } to 0.0

    val rng = Random(seed)
    val centroids = mutableListOf<DoubleArray>()
    centroids.add(vectors[0].copyOf())

    while (centroids.size < k) {
      val dists =
        DoubleArray(m) { i ->
          centroids.minOf { c -> squaredDistance(vectors[i], c) }
        }
      val total = dists.sum()
      if (total <= 1e-12) {
        centroids.add(vectors[centroids.size % m].copyOf())
        continue
      }
      var r = rng.nextDouble() * total
      var chosen = m - 1
      for (i in 0 until m) {
        r -= dists[i]
        if (r <= 0.0) {
          chosen = i
          break
        }
      }
      centroids.add(vectors[chosen].copyOf())
    }

    val assignments = IntArray(m)
    repeat(20) {
      var changed = false
      for (i in 0 until m) {
        val bestC = (0 until k).minByOrNull { c -> squaredDistance(vectors[i], centroids[c]) } ?: 0
        if (assignments[i] != bestC) {
          assignments[i] = bestC
          changed = true
        }
      }
      if (!changed) return@repeat
      for (c in 0 until k) {
        val members = (0 until m).filter { assignments[it] == c }
        if (members.isEmpty()) continue
        val next = DoubleArray(dim)
        for (idx in members) {
          for (d in 0 until dim) next[d] += vectors[idx][d]
        }
        for (d in 0 until dim) next[d] /= members.size
        centroids[c] = next
      }
    }

    val silhouette = computeSilhouette(vectors, assignments, k)
    return assignments to silhouette
  }

  private fun computeSilhouette(vectors: List<DoubleArray>, assignments: IntArray, k: Int): Double {
    val m = vectors.size
    if (k < 2 || m <= k) return 0.0
    var sumSil = 0.0
    for (i in 0 until m) {
      val own = assignments[i]
      val ownMembers = (0 until m).filter { assignments[it] == own && it != i }
      if (ownMembers.isEmpty()) continue
      val a = ownMembers.sumOf { sqrt(squaredDistance(vectors[i], vectors[it])) } / ownMembers.size

      var b = Double.MAX_VALUE
      for (c in 0 until k) {
        if (c == own) continue
        val otherMembers = (0 until m).filter { assignments[it] == c }
        if (otherMembers.isEmpty()) continue
        val avgDist =
          otherMembers.sumOf { sqrt(squaredDistance(vectors[i], vectors[it])) } / otherMembers.size
        if (avgDist < b) b = avgDist
      }
      if (b == Double.MAX_VALUE) continue
      val s = (b - a) / max(a, b).coerceAtLeast(1e-9)
      sumSil += s
    }
    return sumSil / m
  }

  private fun squaredDistance(a: DoubleArray, b: DoubleArray): Double {
    var s = 0.0
    for (i in a.indices) {
      val d = a[i] - b[i]
      s += d * d
    }
    return s
  }

  private fun recommendObservedValue(
    crit: Criterion,
    feat: FeatureColumn,
    sortedObs: List<Double>,
    betaLin: Double,
    goalSign: Double,
  ): Double {
    if (sortedObs.isEmpty()) return feat.meanW
    val wantsHigher = (betaLin * goalSign) >= 0.0
    return when (crit.valueType) {
      CriterionValueType.BOOLEAN -> if (wantsHigher) 1.0 else 0.0
      CriterionValueType.TEXT -> if (wantsHigher) 1.0 else 0.0
      else -> if (wantsHigher) percentile(sortedObs, 0.85) else percentile(sortedObs, 0.15)
    }
  }

  internal fun formatRecommendedDisplay(
    crit: Criterion,
    feat: FeatureColumn,
    recommendedRaw: Double,
    betaLin: Double,
    goalSign: Double,
    shape: EffectShape,
  ): String {
    if (crit.valueType == CriterionValueType.TEXT && feat.categoryValue != null) {
      return if (betaLin * goalSign >= 0.0) "Privilégier « ${feat.categoryValue} »"
      else "Éviter « ${feat.categoryValue} »"
    }
    if (crit.valueType == CriterionValueType.BOOLEAN) {
      return if (recommendedRaw >= 0.5) "Oui" else "Non"
    }
    val base = ValueFormatters.formatNumericPrediction(crit, recommendedRaw)
    return if (shape == EffectShape.SWEET_SPOT) "Autour de $base" else base
  }

  private fun formatAverageDisplay(crit: Criterion, feat: FeatureColumn): String {
    return when (crit.valueType) {
      CriterionValueType.TEXT -> "${(feat.meanW * 100).roundToInt()} % des jours"
      else -> ValueFormatters.formatNumericPrediction(crit, feat.meanW)
    }
  }

  private fun buildMarginalImpactText(
    targetCriterion: Criterion,
    featureCriterion: Criterion,
    feature: FeatureColumn,
    betaLin: Double,
    yStdW: Double,
    shape: EffectShape,
    recommendedDisplay: String,
  ): String {
    if (shape == EffectShape.SWEET_SPOT) {
      return "Zone optimale détectée ($recommendedDisplay) avant fléchissement"
    }
    val deltaTargetPerStd = betaLin * yStdW
    val unitStr =
      when (targetCriterion.valueType) {
        CriterionValueType.SCALE_5 -> "pt"
        CriterionValueType.DURATION, CriterionValueType.TIME_OF_DAY -> "h"
        CriterionValueType.BOOLEAN -> "prob."
        else -> targetCriterion.unit.ifEmpty { "u" }
      }

    return when (featureCriterion.valueType) {
      CriterionValueType.BOOLEAN -> {
        val diffRaw = (betaLin / feature.stdW) * yStdW
        val sign = if (diffRaw >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s quand Oui vs Non", sign, diffRaw, unitStr)
      }
      CriterionValueType.TEXT -> {
        val diffRaw = (betaLin / feature.stdW) * yStdW
        val sign = if (diffRaw >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s les jours « %s »", sign, diffRaw, unitStr, feature.categoryValue ?: "")
      }
      CriterionValueType.DURATION -> {
        val perHour = (betaLin / feature.stdW) * yStdW
        val sign = if (perHour >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s par heure", sign, perHour, unitStr)
      }
      CriterionValueType.TIME_OF_DAY -> {
        val perHour = (betaLin / feature.stdW) * yStdW
        val sign = if (perHour >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s par heure plus tard", sign, perHour, unitStr)
      }
      CriterionValueType.SCALE_5 -> {
        val perPt = (betaLin / feature.stdW) * yStdW
        val sign = if (perPt >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s par +1 sur l'échelle", sign, perPt, unitStr)
      }
      CriterionValueType.NUMBER -> {
        val sign = if (deltaTargetPerStd >= 0) "+" else ""
        String.format(Locale.FRANCE, "%s%.2f %s pour +1 écart-type", sign, deltaTargetPerStd, unitStr)
      }
    }
  }

  internal fun detrendLinearly(rows: List<ParsedRow>, yStd: DoubleArray): DoubleArray {
    val n = rows.size
    if (n < 3) return yStd.copyOf()
    val minDate = rows.first().date
    val x = DoubleArray(n) { ChronoUnit.DAYS.between(minDate, rows[it].date).toDouble() }
    val xMean = x.average()
    val yMean = yStd.average()
    var num = 0.0
    var den = 0.0
    for (i in 0 until n) {
      val dx = x[i] - xMean
      num += dx * (yStd[i] - yMean)
      den += dx * dx
    }
    if (den <= 1e-6) return yStd.copyOf()
    val slope = num / den
    val intercept = yMean - slope * xMean
    return DoubleArray(n) { i -> yStd[i] - (intercept + slope * x[i]) }
  }

  internal fun weightedCorrelation(a: DoubleArray, b: DoubleArray, weights: DoubleArray): Double {
    val (ma, sa) = weightedMeanAndStd(a, weights)
    val (mb, sb) = weightedMeanAndStd(b, weights)
    if (sa < 1e-9 || sb < 1e-9) return 0.0
    val sumW = weights.sum().coerceAtLeast(1e-9)
    var cov = 0.0
    for (i in a.indices) cov += weights[i] * (a[i] - ma) * (b[i] - mb)
    return (cov / sumW) / (sa * sb)
  }

  internal fun weightedMeanAndStd(values: DoubleArray, weights: DoubleArray): Pair<Double, Double> {
    if (values.isEmpty()) return 0.0 to 1.0
    val sumW = weights.sum().coerceAtLeast(1e-9)
    var mean = 0.0
    for (i in values.indices) mean += weights[i] * values[i]
    mean /= sumW
    var varSum = 0.0
    for (i in values.indices) {
      val d = values[i] - mean
      varSum += weights[i] * d * d
    }
    val std = sqrt((varSum / sumW).coerceAtLeast(0.0))
    return mean to if (std < 1e-9) 1.0 else std
  }

  internal fun percentile(sorted: List<Double>, q: Double): Double {
    if (sorted.isEmpty()) return 0.0
    if (sorted.size == 1) return sorted.first()
    val pos = q.coerceIn(0.0, 1.0) * (sorted.size - 1)
    val lo = pos.toInt()
    val hi = (lo + 1).coerceAtMost(sorted.lastIndex)
    val frac = pos - lo
    return sorted[lo] * (1.0 - frac) + sorted[hi] * frac
  }

  internal fun solveLinearSystem(a: Array<DoubleArray>, b: DoubleArray): DoubleArray? {
    val p = b.size
    val m = Array(p) { r -> DoubleArray(p + 1) { c -> if (c < p) a[r][c] else b[r] } }
    for (col in 0 until p) {
      var pivot = col
      for (r in (col + 1) until p) {
        if (abs(m[r][col]) > abs(m[pivot][col])) pivot = r
      }
      if (abs(m[pivot][col]) < 1e-10) return null
      val tmp = m[col]
      m[col] = m[pivot]
      m[pivot] = tmp
      val div = m[col][col]
      for (c in col..p) m[col][c] /= div
      for (r in 0 until p) {
        if (r == col) continue
        val factor = m[r][col]
        if (abs(factor) < 1e-12) continue
        for (c in col..p) m[r][c] -= factor * m[col][c]
      }
    }
    return DoubleArray(p) { r -> m[r][p] }
  }

  internal fun invertSymmetricMatrix(a: Array<DoubleArray>): Array<DoubleArray>? {
    val p = a.size
    val aug =
      Array(p) { r ->
        DoubleArray(2 * p) { c ->
          if (c < p) a[r][c] else if (c - p == r) 1.0 else 0.0
        }
      }
    for (col in 0 until p) {
      var pivot = col
      for (r in (col + 1) until p) {
        if (abs(aug[r][col]) > abs(aug[pivot][col])) pivot = r
      }
      if (abs(aug[pivot][col]) < 1e-10) return null
      val tmp = aug[col]
      aug[col] = aug[pivot]
      aug[pivot] = tmp
      val div = aug[col][col]
      for (c in 0 until 2 * p) aug[col][c] /= div
      for (r in 0 until p) {
        if (r == col) continue
        val factor = aug[r][col]
        if (abs(factor) < 1e-12) continue
        for (c in 0 until 2 * p) aug[r][c] -= factor * aug[col][c]
      }
    }
    return Array(p) { r -> DoubleArray(p) { c -> aug[r][p + c] } }
  }
}
