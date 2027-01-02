package com.journal.bienetre.analytics

import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Implicit bias-auditing engine combining submission paradata (recall delay, active completion time,
 * circadian submit timing, batch backfilling, counterbalanced ordering) with psychometric and
 * econometric diagnostics (straightlining, common-method halo, MNAR attrition, informative
 * missingness, ceiling compression, response shift, confounding & cross-lagged asymmetry).
 */
object ScientificBiasEngine {
  private const val BATCH_WINDOW_MS = 15L * 60L * 1000L

  fun auditPreliminary(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    targetCriterion: Criterion,
  ): BiasAuditReport {
    val sorted =
      entries
        .mapNotNull { e -> runCatching { LocalDate.parse(e.date) }.getOrNull()?.let { it to e } }
        .sortedBy { it.first }
    if (sorted.isEmpty()) {
      return emptyReport()
    }

    val targetValuesByDate =
      sorted.mapNotNull { (date, e) ->
        val raw = e.values[targetCriterion.id] ?: return@mapNotNull null
        val num = ValueFormatters.toScalarOrMinutes(targetCriterion.valueType, raw) ?: return@mapNotNull null
        Triple(date, e, num)
      }

    val unwrappedTargetMap: Map<LocalDate, Double> =
      if (targetCriterion.valueType == CriterionValueType.TIME_OF_DAY && targetValuesByDate.isNotEmpty()) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(targetValuesByDate.map { it.third })
        targetValuesByDate.associate { it.first to mapper(it.third) }
      } else {
        targetValuesByDate.associate { it.first to it.third }
      }

    val scale5Criteria =
      criteria.filter {
        it.valueType == CriterionValueType.SCALE_5 &&
          (it.trackingMode != TrackingMode.NONE ||
            entries.any { e ->
              val raw = e.values[it.id]
              !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
            })
      }

    // 1 & 2. Per-entry paradata: Recall weight, Batch Backfill detection, Speeding & Straightlining
    val entryQualityWeights = mutableMapOf<String, Double>()
    val simultaneousBackfillDates = mutableSetOf<String>()
    var trackedMetaCount = 0
    var onTimeCount = 0
    var editedCount = 0
    var counterbalancedCount = 0
    var straightlinedCount = 0
    var batchPairsCount = 0
    var expressWidgetCount = 0
    val completionSecsList = mutableListOf<Double>()
    val secsPerItemList = mutableListOf<Double>()
    val submitMinutesList = mutableListOf<Pair<LocalDate, Double>>()

    for (idx in sorted.indices) {
      val (date, entry) = sorted[idx]
      val m = entry.metadata
      val hasMeta = m.submittedAtEpochMs > 0L

      var wRecall = 1.0
      val isFastMode = m.entryMode == EntryMode.EXPRESS || m.entryMode == EntryMode.WIDGET
      if (isFastMode) {
        expressWidgetCount++
      }
      if (hasMeta) {
        trackedMetaCount++
        if (m.retrospectiveDelayHours <= 12.0) onTimeCount++
        if (m.editCount > 0) editedCount++
        if (m.orderCounterbalanced) counterbalancedCount++

        if (m.retrospectiveDelayHours > 6.0) {
          wRecall = (1.0 / (1.0 + (m.retrospectiveDelayHours - 6.0) / 36.0)).coerceIn(0.35, 1.0)
        }
        if (m.activeDurationMs > 0L) {
          val totalSec = m.activeDurationMs / 1000.0
          val itemCount = max(1, entry.values.size)
          completionSecsList.add(totalSec)
          secsPerItemList.add(totalSec / itemCount)
        }
        if (m.submitMinutesOfDay in 0..1439) {
          submitMinutesList.add(date to m.submitMinutesOfDay.toDouble())
        }

        // Batch backfill check against previous consecutive day (J-1 -> J)
        if (idx > 0) {
          val (prevDate, prevEntry) = sorted[idx - 1]
          val pm = prevEntry.metadata
          if (
            ChronoUnit.DAYS.between(prevDate, date) == 1L &&
              pm.submittedAtEpochMs > 0L &&
              pm.retrospectiveDelayHours > 6.0 &&
              abs(m.submittedAtEpochMs - pm.submittedAtEpochMs) <= BATCH_WINDOW_MS
          ) {
            simultaneousBackfillDates.add(entry.date)
            batchPairsCount++
          }
        }
      }

      // Straightlining & Speeding detection on SCALE_5 scores within this entry
      val scaleScores =
        scale5Criteria.mapNotNull { c ->
          entry.values[c.id]?.toIntOrNull()?.takeIf { it in 1..5 }?.toDouble()
        }
      var wAttention = 1.0
      val secPerItem =
        if (hasMeta && m.activeDurationMs > 0L) (m.activeDurationMs / 1000.0) / max(1, entry.values.size)
        else Double.POSITIVE_INFINITY

      if (scaleScores.size >= 4) {
        val meanS = scaleScores.average()
        val stdS = sqrt(scaleScores.sumOf { (it - meanS).pow(2) } / scaleScores.size)
        val isFlat = stdS == 0.0 && scaleScores.size >= 5
        val nearFlatFastLimit = if (isFastMode) 0.30 else 0.45
        val pureSpeedLimit = if (isFastMode) 0.22 else 0.35
        val isNearFlatFast = stdS < nearFlatFastLimit && secPerItem < nearFlatFastLimit
        if (isFlat || isNearFlatFast) {
          straightlinedCount++
          wAttention = if (secPerItem < 0.50) 0.45 else 0.65
        } else if (secPerItem < pureSpeedLimit) {
          wAttention = 0.65
        }
      } else {
        val smallSetSpeedLimit = if (isFastMode) 0.20 else 0.30
        if (secPerItem < smallSetSpeedLimit) {
          wAttention = 0.65
        }
      }

      entryQualityWeights[entry.date] = (wRecall * wAttention).coerceIn(0.25, 1.0)
    }

    val detectedBiases = mutableListOf<DetectedBias>()

    // Detector 1: Recall & Batch Backfilling
    val onTimePct =
      if (trackedMetaCount > 0) ((onTimeCount.toDouble() / trackedMetaCount) * 100.0).roundToInt()
      else 100
    val lateTargetVals =
      sorted.mapNotNull { (d, e) ->
        if (e.metadata.submittedAtEpochMs > 0L && e.metadata.retrospectiveDelayHours > 12.0)
          unwrappedTargetMap[d]
        else null
      }
    val onTimeTargetVals =
      sorted.mapNotNull { (d, e) ->
        if (e.metadata.submittedAtEpochMs > 0L && e.metadata.retrospectiveDelayHours <= 12.0)
          unwrappedTargetMap[d]
        else null
      }
    val targetValsAll = unwrappedTargetMap.values.toList()
    val targetStd = stdDev(targetValsAll).coerceAtLeast(1e-6)

    if (trackedMetaCount >= 4) {
      val lateRate = 100 - onTimePct
      val recallShift =
        if (lateTargetVals.size >= 2 && onTimeTargetVals.size >= 2)
          lateTargetVals.average() - onTimeTargetVals.average()
        else 0.0

      val severity =
        when {
          lateRate >= 25 || batchPairsCount >= 3 || abs(recallShift) >= 0.40 * targetStd -> BiasSeverity.HIGH
          lateRate >= 12 || batchPairsCount >= 1 -> BiasSeverity.MODERATE
          else -> BiasSeverity.LOW
        }
      val shiftStr =
        if (lateTargetVals.size >= 2 && onTimeTargetVals.size >= 2)
          String.format(Locale.FRANCE, " · Δ cible %+.2f", recallShift)
        else ""
      detectedBiases.add(
        DetectedBias(
          id = "recall_backfill",
          title = "Biais de rappel rétrospectif",
          category = BiasCategory.PARADATA_SUBMIT,
          severity = severity,
          metricBadge = "$onTimePct % à temps$shiftStr",
          evidenceText =
            if (severity == BiasSeverity.LOW)
              "$onTimeCount / $trackedMetaCount entrées saisies le jour même ou avant 04h (délai mémoriel minimal, $batchPairsCount paire(s) rétro-saisie(s))."
            else
              "$lateRate % des entrées ont été remplies avec >12h de retard, et $batchPairsCount paire(s) consécutive(s) ont été soumises à <15 min d'intervalle.",
          correctionAppliedText =
            "Pondération de fraîcheur mnésique appliquée et exclusion de $batchPairsCount paire(s) rétro-saisie(s) des effets décalés J-1 → J.",
        )
      )
    }

    // Detector 2: Straightlining & Speeding
    val medianSec = median(completionSecsList)
    val medianPerItem = median(secsPerItemList)
    if (sorted.size >= 5) {
      val straightPct = ((straightlinedCount.toDouble() / sorted.size) * 100.0).roundToInt()
      val severity =
        when {
          straightPct >= 15 || (trackedMetaCount >= 5 && medianPerItem in 0.01..0.45) -> BiasSeverity.HIGH
          straightPct >= 5 || (trackedMetaCount >= 5 && medianPerItem in 0.01..0.75) -> BiasSeverity.MODERATE
          else -> BiasSeverity.LOW
        }
      val expressModeSuffix =
        if (expressWidgetCount > 0) " (dont $expressWidgetCount en mode express/widget)" else ""
      detectedBiases.add(
        DetectedBias(
          id = "speeding_straightlining",
          title = "Saisie mécanique & vitesse (Satisficing)",
          category = BiasCategory.PSYCHOMETRIC_SCALE,
          severity = severity,
          metricBadge =
            if (medianPerItem > 0.0) String.format(Locale.FRANCE, "%.1f s/critère · %d plat(s)", medianPerItem, straightlinedCount)
            else "$straightlinedCount saisie(s) uniforme(s)",
          evidenceText =
            if (severity == BiasSeverity.LOW)
              "Vos réponses sont bien différenciées d'un critère à l'autre ($straightlinedCount journée(s) uniforme(s) sur ${sorted.size}$expressModeSuffix)."
            else
              "$straightlinedCount journée(s) présentent des notes identiques sur tous les critères ou une saisie précipitée (< 0,75 s/critère)$expressModeSuffix.",
          correctionAppliedText =
            "Poids d'attention abaissé (×0,45 à ×0,65) sur les entrées mécaniques pour limiter l'atténuation des pentes.",
        )
      )
    }

    // Detector 3: Diurnal Submission-Time Bias
    var submitHourStd = 0.0
    if (submitMinutesList.size >= 6) {
      val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(submitMinutesList.map { it.second })
      val unwrappedHours = submitMinutesList.map { (d, mins) -> d to mapper(mins) }
      submitHourStd = stdDev(unwrappedHours.map { it.second })
      val pairedHours = mutableListOf<Double>()
      val pairedY = mutableListOf<Double>()
      for ((d, h) in unwrappedHours) {
        val y = unwrappedTargetMap[d] ?: continue
        pairedHours.add(h)
        pairedY.add(y)
      }
      val rTimeY = if (pairedHours.size >= 6) abs(pearson(pairedHours, pairedY)) else 0.0
      val severity =
        when {
          submitHourStd >= 1.5 && rTimeY >= 0.30 -> BiasSeverity.HIGH
          submitHourStd >= 1.0 && rTimeY >= 0.18 -> BiasSeverity.MODERATE
          else -> BiasSeverity.LOW
        }
      detectedBiases.add(
        DetectedBias(
          id = "diurnal_submit",
          title = "Biais circadien d'heure de saisie",
          category = BiasCategory.PARADATA_SUBMIT,
          severity = severity,
          metricBadge = String.format(Locale.FRANCE, "σ=%.1fh · |r|=%.2f", submitHourStd, rTimeY),
          evidenceText =
            if (severity == BiasSeverity.LOW)
              "L'heure de saisie est régulière (dispersion σ = ${String.format(Locale.FRANCE, "%.1f", submitHourStd)}h) et peu corrélée au score (|r| = ${String.format(Locale.FRANCE, "%.2f", rTimeY)})."
            else
              "Vos notes varient selon l'heure à laquelle vous ouvrez le journal (σ = ${String.format(Locale.FRANCE, "%.1f", submitHourStd)}h, corrélation |r| = ${String.format(Locale.FRANCE, "%.2f", rTimeY)}).",
          correctionAppliedText =
            "Covariable circulaire « heure de saisie » injectée dans la régression pour neutraliser l'humeur liée au moment de la journée.",
        )
      )
    }

    // Detector 4: Common-Method Halo (Harman single-factor approximation on cross-category SCALE_5)
    var haloVarianceRatio = 0.0
    if (scale5Criteria.size >= 4 && sorted.size >= 7) {
      val crossCorrs = mutableListOf<Double>()
      for (i in scale5Criteria.indices) {
        for (j in (i + 1) until scale5Criteria.size) {
          val cA = scale5Criteria[i]
          val cB = scale5Criteria[j]
          if (cA.category == cB.category) continue
          val pairs =
            sorted.mapNotNull { (_, e) ->
              val a = e.values[cA.id]?.toDoubleOrNull()
              val b = e.values[cB.id]?.toDoubleOrNull()
              if (a != null && b != null) a to b else null
            }
          if (pairs.size >= 7) {
            crossCorrs.add(abs(pearson(pairs.map { it.first }, pairs.map { it.second })))
          }
        }
      }
      if (crossCorrs.isNotEmpty()) {
        val avgAbsR = crossCorrs.average()
        val k = scale5Criteria.size.toDouble()
        haloVarianceRatio = (1.0 + (k - 1.0) * avgAbsR) / k
        val haloPct = (haloVarianceRatio * 100.0).roundToInt()
        val severity =
          when {
            haloVarianceRatio >= 0.65 -> BiasSeverity.HIGH
            haloVarianceRatio >= 0.54 -> BiasSeverity.MODERATE
            else -> BiasSeverity.LOW
          }
        detectedBiases.add(
          DetectedBias(
            id = "common_method_halo",
            title = "Effet de halo global (Variance commune)",
            category = BiasCategory.PSYCHOMETRIC_SCALE,
            severity = severity,
            metricBadge = "$haloPct % variance commune",
            evidenceText =
              if (severity == BiasSeverity.LOW)
                "Les notes inter-catégories restent suffisamment indépendantes ($haloPct % de facteur commun sur ${scale5Criteria.size} échelles)."
              else
                "Un facteur global unique explique $haloPct % des notes subjectives : l'humeur du moment tend à teinter toutes les réponses.",
            correctionAppliedText =
              "Régression Ridge multivariée + recommandation d'ancrages factuels (Heure, Durée) et du protocole d'ordre rotatif.",
          )
        )
      }
    }

    // Detector 5: MNAR Gap-Boundary Attrition
    val allDates = sorted.map { it.first }
    val dateSet = allDates.toSet()
    var gapCount = 0
    val adjacentToGapVals = mutableListOf<Double>()
    val continuousVals = mutableListOf<Double>()
    if (allDates.size >= 6) {
      var cursor = allDates.first().plusDays(1)
      val lastDate = allDates.last()
      while (cursor.isBefore(lastDate)) {
        if (cursor !in dateSet) gapCount++
        cursor = cursor.plusDays(1)
      }
      for (d in allDates) {
        val y = unwrappedTargetMap[d] ?: continue
        val prevMissing = d.isAfter(allDates.first()) && d.minusDays(1) !in dateSet
        val nextMissing = d.isBefore(allDates.last()) && d.plusDays(1) !in dateSet
        if (prevMissing || nextMissing) adjacentToGapVals.add(y) else continuousVals.add(y)
      }
      if (gapCount >= 2 && adjacentToGapVals.size >= 2 && continuousVals.size >= 3) {
        val delta = adjacentToGapVals.average() - continuousVals.average()
        val normGap = abs(delta) / targetStd
        val severity =
          when {
            normGap >= 0.45 -> BiasSeverity.HIGH
            normGap >= 0.25 -> BiasSeverity.MODERATE
            else -> BiasSeverity.LOW
          }
        detectedBiases.add(
          DetectedBias(
            id = "mnar_attrition",
            title = "Omission sélective des jours difficiles (MNAR)",
            category = BiasCategory.MISSINGNESS_SELECTION,
            severity = severity,
            metricBadge = String.format(Locale.FRANCE, "%d trou(s) · Δ %+.2f", gapCount, delta),
            evidenceText =
              if (severity == BiasSeverity.LOW)
                "$gapCount jour(s) manquant(s) détecté(s) sans écart significatif autour des interruptions."
              else
                "$gapCount jour(s) manquant(s) ; les jours encadrant une absence diffèrent de ${String.format(Locale.FRANCE, "%+.2f", delta)} par rapport aux séries continues.",
            correctionAppliedText =
              "Signalement des séries discontinues ; privilégier la courbe lissée et la médiane plutôt que la moyenne brute.",
          )
        )
      }
    }

    // Detector 6: Informative Missingness on optional criteria
    val informativeMissingIds = mutableSetOf<String>()
    val informativeNames = mutableListOf<String>()
    val optionalTracked =
      criteria.filter {
        it.id != targetCriterion.id &&
          it.trackingMode == TrackingMode.OPTIONAL &&
          it.valueType.isQuantitative
      }
    if (sorted.size >= 10) {
      for (crit in optionalTracked) {
        val presentY = mutableListOf<Double>()
        val missingY = mutableListOf<Double>()
        for ((d, e) in sorted) {
          val y = unwrappedTargetMap[d] ?: continue
          val raw = e.values[crit.id]
          // Explicit N/A ("?") is non-informative (MCAR), never an MNAR omission
          if (ValueFormatters.isUnknownMarker(raw)) continue
          if (raw.isNullOrBlank()) missingY.add(y) else presentY.add(y)
        }
        val missingRatio = missingY.size.toDouble() / max(1, presentY.size + missingY.size)
        if (missingRatio in 0.15..0.85 && presentY.size >= 3 && missingY.size >= 3) {
          val diff = abs(presentY.average() - missingY.average()) / targetStd
          if (diff >= 0.28) {
            informativeMissingIds.add(crit.id)
            informativeNames.add(crit.label)
          }
        }
      }
      if (informativeMissingIds.isNotEmpty()) {
        detectedBiases.add(
          DetectedBias(
            id = "informative_missingness",
            title = "Omission informative sur critères facultatifs",
            category = BiasCategory.MISSINGNESS_SELECTION,
            severity = if (informativeMissingIds.size >= 2) BiasSeverity.HIGH else BiasSeverity.MODERATE,
            metricBadge = "${informativeMissingIds.size} critère(s) concerné(s)",
            evidenceText =
              "Le simple fait de remplir ou laisser vide (${informativeNames.take(3).joinToString(", ")}) est corrélé au score cible (≥ 0,28 σ).",
            correctionAppliedText =
              "Indicateurs binaires de présence (Rosenbaum & Rubin) ajoutés au modèle Ridge pour éviter le biais d'imputation.",
          )
        )
      }
    }

    // Detector 7: Ceiling / Floor Compression
    if (targetCriterion.valueType == CriterionValueType.SCALE_5 && targetValsAll.size >= 8) {
      val topPct = ((targetValsAll.count { it >= 4.9 }.toDouble() / targetValsAll.size) * 100.0).roundToInt()
      val lowPct = ((targetValsAll.count { it <= 1.1 }.toDouble() / targetValsAll.size) * 100.0).roundToInt()
      val maxEdge = max(topPct, lowPct)
      val edgeLabel = if (topPct >= lowPct) "plafond (5/5)" else "plancher (1/5)"
      val severity =
        when {
          maxEdge >= 65 -> BiasSeverity.HIGH
          maxEdge >= 45 -> BiasSeverity.MODERATE
          else -> BiasSeverity.LOW
        }
      if (severity != BiasSeverity.LOW) {
        detectedBiases.add(
          DetectedBias(
            id = "ceiling_floor",
            title = "Compression d'échelle ($edgeLabel)",
            category = BiasCategory.PSYCHOMETRIC_SCALE,
            severity = severity,
            metricBadge = "$maxEdge % en butée",
            evidenceText =
              "$maxEdge % des saisies de « ${targetCriterion.label} » s'accumulent sur le $edgeLabel, réduisant la variance observable.",
            correctionAppliedText =
              "L'échelle /5 sature : envisagez un critère complémentaire en Durée, Heure ou Nombre pour affiner la discrimination.",
          )
        )
      }
    }

    // Detector 8 (Lot 3 #11): Response Shift (Schwartz & Sprangers, 1999) when N >= 45.
    // Regresses Subjective ~ Objective + Time on objective-anchor / subjective-scale pairs
    // to detect silent personal scale recalibration at constant objective measurement.
    if (sorted.size >= 45) {
      val criteriaById = criteria.associateBy { it.id }
      val anchorPairs =
        listOf(
          "duree_sommeil" to "sommeil",
          "duree_sport" to "energie",
          "pas" to "energie",
        )
      data class ResponseShiftFinding(
        val objLabel: String,
        val subjLabel: String,
        val betaTimeStd: Double,
        val rawDriftPts: Double,
        val pValue: Double,
        val pairCount: Int,
      )

      val findings = mutableListOf<ResponseShiftFinding>()
      for ((objId, subjId) in anchorPairs) {
        val objCrit = criteriaById[objId] ?: continue
        val subjCrit = criteriaById[subjId] ?: continue
        if (!objCrit.valueType.isQuantitative || !subjCrit.valueType.isQuantitative) continue

        val paired =
          sorted.mapNotNull { (date, entry) ->
            val rawObj = entry.values[objId] ?: return@mapNotNull null
            val rawSubj = entry.values[subjId] ?: return@mapNotNull null
            if (ValueFormatters.isUnknownMarker(rawObj) || ValueFormatters.isUnknownMarker(rawSubj)) {
              return@mapNotNull null
            }
            val vObj = ValueFormatters.toScalarOrMinutes(objCrit.valueType, rawObj) ?: return@mapNotNull null
            val vSubj = ValueFormatters.toScalarOrMinutes(subjCrit.valueType, rawSubj) ?: return@mapNotNull null
            Triple(date, vObj, vSubj)
          }
        if (paired.size < 30) continue

        val firstDate = paired.first().first
        val lastDate = paired.last().first
        val spanDays = ChronoUnit.DAYS.between(firstDate, lastDate).toDouble()
        if (spanDays < 30.0) continue

        val m = paired.size
        val yVals = paired.map { it.third }
        val xObjVals = paired.map { it.second }
        val xTimeVals = paired.map { ChronoUnit.DAYS.between(firstDate, it.first).toDouble() }

        val yMean = yVals.average()
        val ySd = stdDev(yVals)
        val tMean = xTimeVals.average()
        val tSd = stdDev(xTimeVals)
        if (ySd < 1e-6 || tSd < 1e-6) continue

        val objMean = xObjVals.average()
        val objSd = stdDev(xObjVals)
        val zY = DoubleArray(m) { (yVals[it] - yMean) / ySd }
        val zT = DoubleArray(m) { (xTimeVals[it] - tMean) / tSd }

        val useObjControl = objSd > 1e-6
        val pCols = if (useObjControl) 3 else 2
        val timeColIdx = if (useObjControl) 2 else 1
        val zObj =
          if (useObjControl) DoubleArray(m) { (xObjVals[it] - objMean) / objSd }
          else DoubleArray(m)

        // Normal equations (X^T X) beta = X^T zY
        val xtx = Array(pCols) { DoubleArray(pCols) }
        val xty = DoubleArray(pCols)
        for (i in 0 until m) {
          val row =
            if (useObjControl) doubleArrayOf(1.0, zObj[i], zT[i])
            else doubleArrayOf(1.0, zT[i])
          for (j in 0 until pCols) {
            xty[j] += row[j] * zY[i]
            for (k in j until pCols) {
              xtx[j][k] += row[j] * row[k]
            }
          }
        }
        for (j in 0 until pCols) {
          xtx[j][j] += 1e-6
          for (k in 0 until j) xtx[j][k] = xtx[k][j]
        }
        val inv = TabularAnalyticsEngine.invertSymmetricMatrix(xtx) ?: continue
        val beta = DoubleArray(pCols)
        for (j in 0 until pCols) {
          var s = 0.0
          for (k in 0 until pCols) s += inv[j][k] * xty[k]
          beta[j] = s
        }

        var sse = 0.0
        for (i in 0 until m) {
          val pred =
            if (useObjControl) beta[0] + beta[1] * zObj[i] + beta[2] * zT[i]
            else beta[0] + beta[1] * zT[i]
          val e = zY[i] - pred
          sse += e * e
        }
        val df = (m - pCols).coerceAtLeast(1)
        val sigma2 = sse / df.toDouble()
        val seTime = sqrt((sigma2 * inv[timeColIdx][timeColIdx]).coerceAtLeast(1e-9))
        val betaTimeStd = beta[timeColIdx]
        val tStat = abs(betaTimeStd) / seTime
        val pVal = AsymmetricAndNonLinearEngine.twoSidedStudentTPValue(tStat, df.toDouble())
        val rawDriftPts = (betaTimeStd * (ySd / tSd)) * spanDays

        if (pVal <= 0.05 && abs(betaTimeStd) >= 0.22) {
          findings.add(
            ResponseShiftFinding(
              objLabel = objCrit.label,
              subjLabel = subjCrit.label,
              betaTimeStd = betaTimeStd,
              rawDriftPts = rawDriftPts,
              pValue = pVal,
              pairCount = m,
            )
          )
        }
      }

      val topShift = findings.maxByOrNull { abs(it.betaTimeStd) }
      if (topShift != null) {
        val severity =
          if (topShift.pValue <= 0.01 && abs(topShift.betaTimeStd) >= 0.35) BiasSeverity.HIGH
          else BiasSeverity.MODERATE
        val direction =
          if (topShift.betaTimeStd > 0.0) "plus indulgente" else "plus sévère"
        detectedBiases.add(
          DetectedBias(
            id = "response_shift",
            title = "Recalibrage d'échelle (Response Shift)",
            category = BiasCategory.PSYCHOMETRIC_SCALE,
            severity = severity,
            metricBadge =
              String.format(
                Locale.FRANCE,
                "%+.2f pt · p=%.3f",
                topShift.rawDriftPts,
                topShift.pValue,
              ),
            evidenceText =
              "À « ${topShift.objLabel} » identique sur ${topShift.pairCount} j, votre notation « ${topShift.subjLabel} » devient $direction au fil du temps (${String.format(Locale.FRANCE, "%+.2f", topShift.rawDriftPts)} pt sur la période, β_temps=${String.format(Locale.FRANCE, "%+.2f", topShift.betaTimeStd)}).",
            correctionAppliedText =
              "Contrôlé partiellement par la tendance temporelle ; appuyez-vous sur les ancres comportementales (1 à 5) et vos mesures objectives pour garder un étalon stable.",
          )
        )
      }
    }

    // Compute Sub-Scores (0..100)
    val freshnessScore =
      if (trackedMetaCount == 0) 75
      else (onTimePct - batchPairsCount * 8).coerceIn(25, 100)

    val straightPenalty =
      if (sorted.isEmpty()) 0 else ((straightlinedCount.toDouble() / sorted.size) * 120.0).roundToInt()
    val haloPenalty = if (haloVarianceRatio > 0.55) ((haloVarianceRatio - 0.55) * 110.0).roundToInt() else 0
    val attentionScore = (100 - straightPenalty - haloPenalty).coerceIn(25, 100)

    val continuityRatio =
      if (allDates.size >= 2) {
        val totalSpan = ChronoUnit.DAYS.between(allDates.first(), allDates.last()).toInt() + 1
        (allDates.size.toDouble() / max(1, totalSpan)).coerceIn(0.0, 1.0)
      } else 1.0
    val continuityScore = (continuityRatio * 100.0).roundToInt().coerceIn(30, 100)

    val objectiveCount =
      criteria.count {
        (it.trackingMode != TrackingMode.NONE ||
          entries.any { e ->
            val raw = e.values[it.id]
            !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
          }) &&
          it.valueType != CriterionValueType.SCALE_5 &&
          it.valueType != CriterionValueType.TEXT
      }
    val counterbalancedPct =
      if (trackedMetaCount > 0) ((counterbalancedCount.toDouble() / trackedMetaCount) * 100.0).roundToInt()
      else 0
    val passiveEntriesPct =
      if (sorted.isNotEmpty()) ((sorted.count { it.second.metadata.passiveSensorCount > 0 }.toDouble() / sorted.size) * 100.0).roundToInt()
      else 0
    val passiveBonus = min(8, (passiveEntriesPct * 0.12).roundToInt())
    val objectiveScore =
      (35 + objectiveCount.coerceAtMost(4) * 12 + (counterbalancedPct * 0.12).roundToInt() + passiveBonus)
        .coerceIn(30, 100)

    val rigorScore =
      (0.30 * freshnessScore + 0.25 * attentionScore + 0.25 * continuityScore + 0.20 * objectiveScore)
        .roundToInt()
        .coerceIn(0, 100)
    val rigorLabel =
      when {
        rigorScore >= 82 -> "Rigueur élevée"
        rigorScore >= 65 -> "Bonne rigueur"
        rigorScore >= 48 -> "Vigilance conseillée"
        else -> "Biais importants"
      }

    val telemetry =
      ParadataTelemetrySummary(
        trackedMetadataCount = trackedMetaCount,
        onTimeRatePercent = onTimePct,
        medianCompletionSeconds = medianSec,
        medianSecondsPerItem = medianPerItem,
        submissionHourStdHours = submitHourStd,
        editedEntriesCount = editedCount,
        counterbalancedRatePercent = counterbalancedPct,
        batchBackfilledPairsCount = batchPairsCount,
        straightlinedEntriesCount = straightlinedCount,
      )

    return BiasAuditReport(
      scientificRigorScore = rigorScore,
      rigorLabel = rigorLabel,
      freshnessSubScore = freshnessScore,
      attentionSubScore = attentionScore,
      continuitySubScore = continuityScore,
      objectiveAnchorsSubScore = objectiveScore,
      telemetry = telemetry,
      entryQualityWeights = entryQualityWeights,
      simultaneousBackfillDates = simultaneousBackfillDates,
      informativeMissingCriteriaIds = informativeMissingIds,
      detectedBiases = detectedBiases.sortedByDescending { it.severity.ordinal },
      confoundingShifts = emptyList(),
    )
  }

  /**
   * Enriches the preliminary audit with regression-based diagnostics: confounding comparison
   * (raw bivariate r vs multivariate debiased beta) and cross-lagged reverse causality check.
   */
  fun finalizeWithRegression(
    preliminary: BiasAuditReport,
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    targetCriterion: Criterion,
    influences: List<FactorInfluence>,
    rawCorrelations: List<Pair<Criterion, Double>>,
    includeMediatorsInModel: Boolean = false,
    excludedMediatorCount: Int = 0,
  ): BiasAuditReport {
    val shifts = mutableListOf<ConfoundingShift>()
    val betaByCritId = influences.filter { !it.isLagged && it.categoryValue == null }.associateBy { it.criterion.id }

    // Identify third-variable confounders when raw |r| is large but multivariate beta shrinks
    val corrPairsMatrix = buildPairwiseCorrMap(criteria, entries, targetCriterion)
    for ((crit, rawR) in rawCorrelations) {
      val inf = betaByCritId[crit.id]
      val beta = inf?.standardizedBeta ?: 0.0
      if (abs(rawR) >= 0.28 && abs(rawR) - abs(beta) >= 0.16) {
        val confounder =
          rawCorrelations
            .filter { it.first.id != crit.id && abs(it.second) >= 0.25 }
            .maxByOrNull { (otherCrit, rOtherY) ->
              val rCritOther = abs(corrPairsMatrix[setOf(crit.id, otherCrit.id)] ?: 0.0)
              rCritOther * abs(rOtherY)
            }
            ?.first
        shifts.add(
          ConfoundingShift(
            criterionLabel = crit.label,
            rawCorrelation = rawR,
            debiasedBeta = beta,
            mainConfounderLabel = confounder?.label,
          )
        )
      }
    }

    val updatedBiases = preliminary.detectedBiases.toMutableList()

    // Overcontrol / mediation bias check (Pillar 1)
    if (targetCriterion.causalRole == com.journal.bienetre.model.CausalRole.OUTCOME) {
      if (!includeMediatorsInModel && excludedMediatorCount > 0) {
        updatedBiases.add(
          DetectedBias(
            id = "mediation_overcontrol",
            title = "Biais de sur-contrôle (États médiateurs)",
            category = BiasCategory.CAUSAL_CONFOUNDING,
            severity = BiasSeverity.LOW,
            metricBadge = "$excludedMediatorCount médiateur(s) isolé(s)",
            evidenceText =
              "$excludedMediatorCount état(s) interne(s) (humeur, énergie, sérénité...) ont été séparés des leviers d'action pour éviter qu'ils n'absorbent l'effet réel de vos habitudes.",
            correctionAppliedText =
              "Effet total estimé sur les seuls Leviers + décomposition de médiation dédiée.",
          )
        )
      } else if (includeMediatorsInModel) {
        val activeMedCount =
          influences.count { !it.isLagged && it.criterion.causalRole == com.journal.bienetre.model.CausalRole.MEDIATOR }
        if (activeMedCount > 0) {
          updatedBiases.add(
            DetectedBias(
              id = "mediation_overcontrol",
              title = "Biais de sur-contrôle (Médiateurs inclus)",
              category = BiasCategory.CAUSAL_CONFOUNDING,
              severity = BiasSeverity.HIGH,
              metricBadge = "$activeMedCount médiateur(s) actif(s)",
              evidenceText =
                "Les ressentis co-occurrents (humeur, énergie...) sont mélangés aux habitudes et masquent probablement vos véritables leviers.",
              correctionAppliedText =
                "Activez « Leviers seuls ✓ » dans l'onglet Analyse pour restaurer l'estimation causale totale.",
            )
          )
        }
      }
    }

    if (shifts.isNotEmpty()) {
      val topShift = shifts.first()
      updatedBiases.add(
        DetectedBias(
          id = "confounding_shift",
          title = "Biais de confusion multivarié",
          category = BiasCategory.CAUSAL_CONFOUNDING,
          severity = if (shifts.size >= 2) BiasSeverity.HIGH else BiasSeverity.MODERATE,
          metricBadge = "${shifts.size} corrélation(s) atténuée(s)",
          evidenceText =
            "« ${topShift.criterionLabel} » affichait une corrélation brute r=${String.format(Locale.FRANCE, "%+.2f", topShift.rawCorrelation)} ramenée à β=${String.format(Locale.FRANCE, "%+.2f", topShift.debiasedBeta)}" +
              (topShift.mainConfounderLabel?.let { " (confondue en partie avec « $it »)" } ?: "") + ".",
          correctionAppliedText =
            "Neutralisé automatiquement par l'estimation simultanée Ridge + contrôles temporels.",
        )
      )
    }

    // Cross-lagged asymmetry check on the strongest same-day driver
    val topDriver = influences.firstOrNull { !it.isLagged && it.categoryValue == null && it.criterion.valueType.isQuantitative }
    if (topDriver != null && entries.size >= 14) {
      val (fwdR, revR, pairCount) =
        computeCrossLaggedPair(
          entries = entries,
          targetCriterion = targetCriterion,
          driverCriterion = topDriver.criterion,
          excludedDates = preliminary.simultaneousBackfillDates,
        )
      if (pairCount >= 10 && abs(revR) > abs(fwdR) + 0.18 && abs(revR) >= 0.25) {
        updatedBiases.add(
          DetectedBias(
            id = "reverse_causality",
            title = "Asymétrie & causalité inverse possible",
            category = BiasCategory.CAUSAL_CONFOUNDING,
            severity = BiasSeverity.MODERATE,
            metricBadge = String.format(Locale.FRANCE, "J-1→J %.2f vs inv %.2f", abs(fwdR), abs(revR)),
            evidenceText =
              "Pour « ${topDriver.criterion.label} », l'état de « ${targetCriterion.label} » la veille prédit davantage « ${topDriver.criterion.label} » le lendemain (|r|=${String.format(Locale.FRANCE, "%.2f", abs(revR))}) que l'inverse (|r|=${String.format(Locale.FRANCE, "%.2f", abs(fwdR))}).",
            correctionAppliedText =
              "Le lien est probablement bidirectionnel ou induit par l'état de la veille ; le modèle inclut les variables J-1 pour distinguer l'ordre temporel.",
          )
        )
      }
    }

    return preliminary.copy(
      detectedBiases = updatedBiases.sortedByDescending { it.severity.ordinal },
      confoundingShifts = shifts.take(4),
    )
  }

  private fun computeCrossLaggedPair(
    entries: List<DailyEntry>,
    targetCriterion: Criterion,
    driverCriterion: Criterion,
    excludedDates: Set<String>,
  ): Triple<Double, Double, Int> {
    val byDate =
      entries.mapNotNull { e ->
        runCatching { LocalDate.parse(e.date) }.getOrNull()?.let { it to e }
      }.toMap()
    val yRaw =
      byDate.entries.mapNotNull { (d, e) ->
        e.values[targetCriterion.id]?.let { ValueFormatters.toScalarOrMinutes(targetCriterion.valueType, it) }
          ?.let { d to it }
      }
    val xRaw =
      byDate.entries.mapNotNull { (d, e) ->
        e.values[driverCriterion.id]?.let { ValueFormatters.toScalarOrMinutes(driverCriterion.valueType, it) }
          ?.let { d to it }
      }
    val yMap =
      if (targetCriterion.valueType == CriterionValueType.TIME_OF_DAY && yRaw.isNotEmpty()) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(yRaw.map { it.second })
        yRaw.associate { it.first to mapper(it.second) }
      } else yRaw.toMap()

    val xMap =
      if (driverCriterion.valueType == CriterionValueType.TIME_OF_DAY && xRaw.isNotEmpty()) {
        val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(xRaw.map { it.second })
        xRaw.associate { it.first to mapper(it.second) }
      } else xRaw.toMap()

    val xPrevList = mutableListOf<Double>()
    val yCurrList = mutableListOf<Double>()
    val yPrevList = mutableListOf<Double>()
    val xCurrList = mutableListOf<Double>()

    for ((d, _) in byDate) {
      if (d.toString() in excludedDates) continue
      val prev = d.minusDays(1)
      val xPrev = xMap[prev]
      val yCurr = yMap[d]
      val yPrev = yMap[prev]
      val xCurr = xMap[d]
      if (xPrev != null && yCurr != null && yPrev != null && xCurr != null) {
        xPrevList.add(xPrev)
        yCurrList.add(yCurr)
        yPrevList.add(yPrev)
        xCurrList.add(xCurr)
      }
    }

    if (xPrevList.size < 8) return Triple(0.0, 0.0, xPrevList.size)
    return Triple(pearson(xPrevList, yCurrList), pearson(yPrevList, xCurrList), xPrevList.size)
  }

  private fun buildPairwiseCorrMap(
    criteria: List<Criterion>,
    entries: List<DailyEntry>,
    targetCriterion: Criterion,
  ): Map<Set<String>, Double> {
    val quant = criteria.filter { it.id != targetCriterion.id && it.valueType.isQuantitative }
    val series = mutableMapOf<String, Map<String, Double>>()
    for (c in quant) {
      val pts =
        entries.mapNotNull { e ->
          e.values[c.id]?.let { ValueFormatters.toScalarOrMinutes(c.valueType, it) }?.let { e.date to it }
        }
      if (pts.size < 7) continue
      series[c.id] =
        if (c.valueType == CriterionValueType.TIME_OF_DAY) {
          val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(pts.map { it.second })
          pts.associate { it.first to mapper(it.second) }
        } else pts.toMap()
    }
    val map = mutableMapOf<Set<String>, Double>()
    val ids = series.keys.toList()
    for (i in ids.indices) {
      for (j in (i + 1) until ids.size) {
        val mA = series[ids[i]] ?: continue
        val mB = series[ids[j]] ?: continue
        val pairs = mA.entries.mapNotNull { (d, a) -> mB[d]?.let { a to it } }
        if (pairs.size >= 7) {
          map[setOf(ids[i], ids[j])] = pearson(pairs.map { it.first }, pairs.map { it.second })
        }
      }
    }
    return map
  }

  private fun pearson(a: List<Double>, b: List<Double>): Double {
    if (a.size < 3 || a.size != b.size) return 0.0
    val ma = a.average()
    val mb = b.average()
    var num = 0.0
    var sa = 0.0
    var sb = 0.0
    for (i in a.indices) {
      val da = a[i] - ma
      val db = b[i] - mb
      num += da * db
      sa += da * da
      sb += db * db
    }
    val den = sqrt(sa * sb)
    return if (den <= 1e-9) 0.0 else (num / den).coerceIn(-1.0, 1.0)
  }

  private fun stdDev(values: List<Double>): Double {
    if (values.size < 2) return 0.0
    val m = values.average()
    return sqrt(values.sumOf { (it - m).pow(2) } / values.size)
  }

  private fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val s = values.sorted()
    val mid = s.size / 2
    return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
  }

  private fun emptyReport(): BiasAuditReport =
    BiasAuditReport(
      scientificRigorScore = 0,
      rigorLabel = "Aucune donnée",
      freshnessSubScore = 0,
      attentionSubScore = 0,
      continuitySubScore = 0,
      objectiveAnchorsSubScore = 0,
      telemetry = ParadataTelemetrySummary(0, 0, 0.0, 0.0, 0.0, 0, 0, 0, 0),
      entryQualityWeights = emptyMap(),
      simultaneousBackfillDates = emptySet(),
      informativeMissingCriteriaIds = emptySet(),
      detectedBiases = emptyList(),
      confoundingShifts = emptyList(),
    )
}
