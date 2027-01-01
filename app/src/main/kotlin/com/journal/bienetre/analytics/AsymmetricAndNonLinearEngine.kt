package com.journal.bienetre.analytics

import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.ValueFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Advanced econometric modules covering Pillars 1b, 2, 3, and 4:
 * - Causal mediation decomposition (Lever -> Mediator -> Outcome)
 * - Asymmetric Guardrail (floor P(Y<=2)) vs Catalyst (ceiling P(Y=5)) logistic models
 * - Piecewise-linear hinge splines (cliff/plateau thresholds)
 * - Residual synergy & interaction screening
 * - Multi-day cumulative debt, circadian irregularity (social jetlag), and cross-target trade-offs
 */
internal object AsymmetricAndNonLinearEngine {

  private val positivePolarityIds =
    setOf(
      "satisfaction",
      "humeur",
      "energie",
      "serenite",
      "sommeil",
      "duree_sommeil",
      "productivite",
      "confort_physique",
      "charge_mentale",
      "confiance",
      "satisfaction_travail",
    )

  // --- Pilier 1b : Analyse de Médiation (Leviers -> États internes -> Cible) ---
  fun computeMediationInsights(
    targetCriterion: Criterion,
    goalSign: Double,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    weights: DoubleArray,
    yStd: DoubleArray,
    yStdW: Double,
    leverFeatures: List<TabularAnalyticsEngine.FeatureColumn>,
    controlFeatures: List<TabularAnalyticsEngine.FeatureColumn>,
    leverTotalInfluences: List<FactorInfluence>,
    allCriteria: List<Criterion>,
    unwrappedAllValues: Map<String, Map<LocalDate, Double>>,
  ): List<MediationInsight> {
    if (targetCriterion.causalRole != CausalRole.OUTCOME) return emptyList()
    val n = parsedRows.size
    if (n < 14) return emptyList()

    // Extract quantitative MEDIATOR columns
    val mediatorCriteria =
      allCriteria.filter { it.id != targetCriterion.id && it.causalRole == CausalRole.MEDIATOR && it.valueType.isQuantitative }
    val mediatorCols =
      mediatorCriteria.mapNotNull { crit ->
        val valMap = unwrappedAllValues[crit.id] ?: return@mapNotNull null
        val raw = DoubleArray(n) { Double.NaN }
        val mask = BooleanArray(n)
        var obs = 0
        for (i in 0 until n) {
          val v = valMap[parsedRows[i].date]
          if (v != null) {
            raw[i] = v
            mask[i] = true
            obs++
          }
        }
        if (obs < max(10, n / 3)) return@mapNotNull null
        TabularAnalyticsEngine.buildStandardizedColumn(
          key = "med_${crit.id}",
          criterion = crit,
          displayLabel = crit.label,
          role = TabularAnalyticsEngine.FeatureRole.CONTROL_PARADATA,
          categoryValue = null,
          rawValues = raw,
          mask = mask,
          weights = weights,
          penaltyMultiplier = 1.0,
        )
      }

    if (mediatorCols.isEmpty()) return emptyList()

    val sameDayLevers =
      leverFeatures.filter {
        it.role == TabularAnalyticsEngine.FeatureRole.ACTIONABLE_SAME_DAY && it.categoryValue == null
      }
    if (sameDayLevers.isEmpty()) return emptyList()

    // Full outcome model: LEVERS + MEDIATORS + CONTROLS -> Y
    val fullCols = sameDayLevers + mediatorCols + controlFeatures
    val fullZ = buildMatrix(n, fullCols)
    val fullPenalties = DoubleArray(fullCols.size) { idx -> fullCols[idx].penaltyMultiplier }
    val fullSol = TabularAnalyticsEngine.fitBestRidgeGcv(fullZ, yStd, weights, fullPenalties)

    val gammaByMediatorId = mutableMapOf<String, Double>()
    mediatorCols.forEachIndexed { mIdx, col ->
      val crit = col.criterion ?: return@forEachIndexed
      gammaByMediatorId[crit.id] = fullSol.beta[sameDayLevers.size + mIdx]
    }

    // For each mediator M_k: fit LEVERS + CONTROLS -> M_k
    val lcCols = sameDayLevers + controlFeatures
    val lcZ = buildMatrix(n, lcCols)
    val lcPenalties = DoubleArray(lcCols.size) { idx -> lcCols[idx].penaltyMultiplier }
    val alphaMatrix = mutableMapOf<String, DoubleArray>() // mediatorId -> betas on sameDayLevers
    for (medCol in mediatorCols) {
      val medCrit = medCol.criterion ?: continue
      val medSol = TabularAnalyticsEngine.fitBestRidgeGcv(lcZ, medCol.standardized, weights, lcPenalties)
      alphaMatrix[medCrit.id] = medSol.beta.copyOfRange(0, sameDayLevers.size)
    }

    val topLevers =
      leverTotalInfluences
        .filter { !it.isLagged && it.categoryValue == null && it.featureOriginTag == "Jour J" && abs(it.standardizedBeta) >= 0.08 }
        .take(4)

    val insights = mutableListOf<MediationInsight>()
    for (inf in topLevers) {
      val leverIdx = sameDayLevers.indexOfFirst { it.key == inf.featureKey }
      if (leverIdx < 0) continue
      val totalBeta = inf.standardizedBeta
      val totalSign = if (totalBeta >= 0) 1.0 else -1.0
      val directBeta = fullSol.beta[leverIdx]

      val rawPathways = mutableListOf<MediatorPathway>()
      val nonImpacted = mutableListOf<Criterion>()

      for (medCol in mediatorCols) {
        val medCrit = medCol.criterion ?: continue
        val alpha = alphaMatrix[medCrit.id]?.getOrNull(leverIdx) ?: 0.0
        val gamma = gammaByMediatorId[medCrit.id] ?: 0.0
        val indirect = alpha * gamma
        val isNegligible = abs(alpha) < 0.10 || indirect * totalSign <= 0.005
        if (abs(alpha) < 0.10) {
          nonImpacted.add(medCrit)
        }
        if (indirect * totalSign > 0.008) {
          rawPathways.add(
            MediatorPathway(
              mediator = medCrit,
              alphaLeverToMediator = alpha,
              gammaMediatorToOutcome = gamma,
              indirectEffect = indirect,
              sharePercent = 0.0,
              isNegligible = isNegligible,
            )
          )
        }
      }

      if (rawPathways.isEmpty()) continue
      val sumPositiveIndirect = rawPathways.sumOf { abs(it.indirectEffect) }
      val alignedDirect = if (directBeta * totalSign > 0.0) abs(directBeta) else 0.0
      val denom = (sumPositiveIndirect + alignedDirect).coerceAtLeast(1e-6)
      val mediatedPct = ((sumPositiveIndirect / denom) * 100.0).coerceIn(0.0, 100.0)
      val directPct = (100.0 - mediatedPct).coerceIn(0.0, 100.0)

      val normalizedPathways =
        rawPathways
          .sortedByDescending { abs(it.indirectEffect) }
          .map { pw ->
            pw.copy(sharePercent = ((abs(pw.indirectEffect) / sumPositiveIndirect.coerceAtLeast(1e-6)) * 100.0))
          }

      val topPathsText =
        normalizedPathways.take(2).joinToString(" et ") { pw ->
          "${pw.sharePercent.roundToInt()} % via ${pw.mediator.label}"
        }
      val nonImpactText =
        if (nonImpacted.isNotEmpty()) {
          " — sans effet notable sur ${nonImpacted.take(2).joinToString(", ") { it.label }}"
        } else ""
      val verb = if (totalBeta * goalSign >= 0) "favorise" else "pénalise"
      val summaryFr =
        "« ${inf.criterion.label} » $verb « ${targetCriterion.label} » (${inf.marginalImpactText}), " +
          "dont ${mediatedPct.roundToInt()} % transitent par vos ressentis ($topPathsText)$nonImpactText."

      insights.add(
        MediationInsight(
          leverCriterion = inf.criterion,
          totalEffectDisplay = inf.marginalImpactText,
          directSharePercent = directPct,
          mediatedSharePercent = mediatedPct,
          pathways = normalizedPathways,
          nonImpactedMediators = nonImpacted.take(2),
          summaryFr = summaryFr,
        )
      )
    }
    return insights
  }

  // --- Pilier 2 : Modèles asymétriques Plancher (Garde-fous) & Plafond (Catalyseurs) ---
  fun computeAsymmetricReport(
    targetCriterion: Criterion,
    goal: OptimizationGoal,
    yRaw: DoubleArray,
    weights: DoubleArray,
    actionableFeatures: List<TabularAnalyticsEngine.FeatureColumn>,
    controlFeatures: List<TabularAnalyticsEngine.FeatureColumn>,
  ): AsymmetricAnalysisReport? {
    val n = yRaw.size
    val sameDay =
      actionableFeatures.filter {
        it.role == TabularAnalyticsEngine.FeatureRole.ACTIONABLE_SAME_DAY && it.categoryValue == null
      }
    if (n < 16 || sameDay.isEmpty()) return null

    val isMax = goal == OptimizationGoal.MAXIMIZE
    val minEvents = max(4, (n * 0.10).roundToInt())

    // Floor event (Bad day): Y <= 2 on 1..5 (fallback <= 3 if sparse), or P25 for continuous
    var floorLabel: String
    val floorTarget =
      if (targetCriterion.valueType == CriterionValueType.SCALE_5) {
        val cut =
          if (isMax) {
            val c2 = yRaw.count { it <= 2.1 }
            if (c2 >= minEvents) 2.1 else 3.1
          } else {
            val c4 = yRaw.count { it >= 3.9 }
            if (c4 >= minEvents) 3.9 else 2.9
          }
        floorLabel =
          if (isMax) (if (cut < 2.5) "Y ≤ 2/5" else "Y ≤ 3/5")
          else (if (cut > 3.5) "Y ≥ 4/5" else "Y ≥ 3/5")
        DoubleArray(n) { i -> if (isMax) (if (yRaw[i] <= cut) 1.0 else 0.0) else (if (yRaw[i] >= cut) 1.0 else 0.0) }
      } else {
        val sortedY = yRaw.sorted()
        val cut = TabularAnalyticsEngine.percentile(sortedY, if (isMax) 0.25 else 0.75)
        val disp = ValueFormatters.formatNumericPrediction(targetCriterion, cut)
        floorLabel = if (isMax) "Y ≤ $disp" else "Y ≥ $disp"
        DoubleArray(n) { i -> if (isMax) (if (yRaw[i] <= cut) 1.0 else 0.0) else (if (yRaw[i] >= cut) 1.0 else 0.0) }
      }

    // Ceiling event (Peak day): Y = 5 on 1..5 (fallback >= 4 if sparse), or P75 for continuous
    var ceilingLabel: String
    val ceilingTarget =
      if (targetCriterion.valueType == CriterionValueType.SCALE_5) {
        val cut =
          if (isMax) {
            val c5 = yRaw.count { it >= 4.5 }
            if (c5 >= minEvents) 4.5 else 3.9
          } else {
            val c1 = yRaw.count { it <= 1.5 }
            if (c1 >= minEvents) 1.5 else 2.1
          }
        ceilingLabel =
          if (isMax) (if (cut > 4.2) "Y = 5/5" else "Y ≥ 4/5")
          else (if (cut < 1.8) "Y = 1/5" else "Y ≤ 2/5")
        DoubleArray(n) { i -> if (isMax) (if (yRaw[i] >= cut) 1.0 else 0.0) else (if (yRaw[i] <= cut) 1.0 else 0.0) }
      } else {
        val sortedY = yRaw.sorted()
        val cut = TabularAnalyticsEngine.percentile(sortedY, if (isMax) 0.75 else 0.25)
        val disp = ValueFormatters.formatNumericPrediction(targetCriterion, cut)
        ceilingLabel = if (isMax) "Y ≥ $disp" else "Y ≤ $disp"
        DoubleArray(n) { i -> if (isMax) (if (yRaw[i] >= cut) 1.0 else 0.0) else (if (yRaw[i] <= cut) 1.0 else 0.0) }
      }

    val floorEvents = floorTarget.count { it > 0.5 }
    val ceilingEvents = ceilingTarget.count { it > 0.5 }
    if (floorEvents < 3 || ceilingEvents < 3 || floorEvents > n - 3 || ceilingEvents > n - 3) {
      return null
    }

    val cols = sameDay + controlFeatures
    val z = buildMatrix(n, cols)
    val penalties = DoubleArray(cols.size) { cols[it].penaltyMultiplier * 2.5 }

    val floorBetas = fitLogisticIrlsWeighted(z, floorTarget, weights, penalties)
    val ceilingBetas = fitLogisticIrlsWeighted(z, ceilingTarget, weights, penalties)

    val profiles = mutableListOf<AsymmetricFactorProfile>()
    for (j in sameDay.indices) {
      val feat = sameDay[j]
      val crit = feat.criterion ?: continue
      val bFloor = floorBetas[j]
      val bCeil = ceilingBetas[j]
      val floorStr = abs(bFloor)
      val ceilStr = abs(bCeil)

      val quadrant =
        when {
          floorStr >= 0.20 && floorStr >= ceilStr * 1.45 -> AsymmetricQuadrant.GUARDRAIL
          ceilStr >= 0.20 && ceilStr >= floorStr * 1.45 -> AsymmetricQuadrant.CATALYST
          floorStr >= 0.22 && ceilStr >= 0.22 -> AsymmetricQuadrant.DUAL_LEVER
          floorStr >= 0.18 && floorStr >= ceilStr * 1.25 -> AsymmetricQuadrant.GUARDRAIL
          ceilStr >= 0.18 && ceilStr >= floorStr * 1.25 -> AsymmetricQuadrant.CATALYST
          floorStr < 0.14 && ceilStr < 0.14 -> AsymmetricQuadrant.LOW_IMPACT
          floorStr >= ceilStr -> AsymmetricQuadrant.GUARDRAIL
          else -> AsymmetricQuadrant.CATALYST
        }

      // Compute empirical Laplace-smoothed probabilities across High vs Low split of this lever
      val obsPairs =
        (0 until n).filter { feat.observedMask[it] }.map { idx ->
          Triple(feat.rawValues[idx], floorTarget[idx] > 0.5, ceilingTarget[idx] > 0.5)
        }
      val (pFloorLow, pFloorHigh, pCeilLow, pCeilHigh) =
        computeEmpiricalSplitProbs(feat, obsPairs)

      val protectiveHighSide = bFloor < 0.0
      val peakHighSide = bCeil > 0.0
      val floorProbText =
        if (protectiveHighSide) {
          "Mauvais jour : ${(pFloorLow * 100).roundToInt()} % si bas → ${(pFloorHigh * 100).roundToInt()} % si élevé"
        } else {
          "Mauvais jour : ${(pFloorHigh * 100).roundToInt()} % si élevé → ${(pFloorLow * 100).roundToInt()} % si bas"
        }
      val ceilProbText =
        if (peakHighSide) {
          "Jour d'exception : ${(pCeilLow * 100).roundToInt()} % si bas → ${(pCeilHigh * 100).roundToInt()} % si élevé"
        } else {
          "Jour d'exception : ${(pCeilHigh * 100).roundToInt()} % si élevé → ${(pCeilLow * 100).roundToInt()} % si bas"
        }

      val hint =
        when (quadrant) {
          AsymmetricQuadrant.GUARDRAIL ->
            "Garde-fou essentiel : son défaut déclenche $floorLabel, mais au-delà du seuil il n'ajoute plus de pic."
          AsymmetricQuadrant.CATALYST ->
            "Catalyseur de pic : son absence laisse une journée neutre, mais sa présence fait basculer vers $ceilingLabel."
          AsymmetricQuadrant.DUAL_LEVER ->
            "Levier complet : protège contre $floorLabel tout en augmentant nettement $ceilingLabel."
          AsymmetricQuadrant.LOW_IMPACT ->
            "Effet asymétrique modeste sur les extrêmes."
        }

      profiles.add(
        AsymmetricFactorProfile(
          featureKey = feat.key,
          criterion = crit,
          displayLabel = feat.displayLabel,
          floorProtectionStrength = floorStr,
          ceilingBoostStrength = ceilStr,
          floorBetaSign = bFloor,
          ceilingBetaSign = bCeil,
          quadrant = quadrant,
          lowRiskFloorProbText = floorProbText,
          highPeakCeilingProbText = ceilProbText,
          actionableHintFr = hint,
        )
      )
    }

    return AsymmetricAnalysisReport(
      floorThresholdLabel = floorLabel,
      ceilingThresholdLabel = ceilingLabel,
      floorEventCount = floorEvents,
      ceilingEventCount = ceilingEvents,
      factors = profiles.sortedByDescending { max(it.floorProtectionStrength, it.ceilingBoostStrength) },
    )
  }

  private data class SplitProbs(
    val floorLow: Double,
    val floorHigh: Double,
    val ceilLow: Double,
    val ceilHigh: Double,
  )

  private fun computeEmpiricalSplitProbs(
    feat: TabularAnalyticsEngine.FeatureColumn,
    obs: List<Triple<Double, Boolean, Boolean>>,
  ): SplitProbs {
    if (obs.size < 6) return SplitProbs(0.2, 0.2, 0.2, 0.2)
    val cutoff =
      if (feat.criterion?.valueType == CriterionValueType.BOOLEAN) 0.5
      else TabularAnalyticsEngine.percentile(obs.map { it.first }.sorted(), 0.5)
    val low = obs.filter { it.first <= cutoff }
    val high = obs.filter { it.first > cutoff }
    if (low.isEmpty() || high.isEmpty()) return SplitProbs(0.2, 0.2, 0.2, 0.2)

    val fl = (low.count { it.second } + 0.5) / (low.size + 1.0)
    val fh = (high.count { it.second } + 0.5) / (high.size + 1.0)
    val cl = (low.count { it.third } + 0.5) / (low.size + 1.0)
    val ch = (high.count { it.third } + 0.5) / (high.size + 1.0)
    return SplitProbs(fl, fh, cl, ch)
  }

  private fun fitLogisticIrlsWeighted(
    z: Array<DoubleArray>,
    yBinary: DoubleArray,
    sampleWeights: DoubleArray,
    penalties: DoubleArray,
  ): DoubleArray {
    val n = z.size
    val p = z[0].size
    val beta = DoubleArray(p + 1) // index p is intercept (unpenalized)
    val meanY = yBinary.average().coerceIn(0.05, 0.95)
    beta[p] = kotlin.math.ln(meanY / (1.0 - meanY))

    repeat(10) {
      val h = Array(p + 1) { DoubleArray(p + 1) }
      val g = DoubleArray(p + 1)
      for (i in 0 until n) {
        var eta = beta[p]
        val row = z[i]
        for (j in 0 until p) eta += row[j] * beta[j]
        val prob = (1.0 / (1.0 + exp(-eta.coerceIn(-12.0, 12.0)))).coerceIn(1e-4, 1.0 - 1e-4)
        val wi = sampleWeights[i]
        val wIrls = wi * prob * (1.0 - prob)
        val diff = wi * (yBinary[i] - prob)

        for (j in 0 until p) {
          g[j] += row[j] * diff
          for (k in j until p) {
            h[j][k] += wIrls * row[j] * row[k]
          }
          h[j][p] += wIrls * row[j]
        }
        g[p] += diff
        h[p][p] += wIrls
      }

      for (j in 0 until p) {
        g[j] -= penalties[j] * beta[j]
        h[j][j] += penalties[j] + 1e-4
        h[p][j] = h[j][p]
        for (k in 0 until j) h[j][k] = h[k][j]
      }
      h[p][p] += 1e-4

      val step = TabularAnalyticsEngine.solveLinearSystem(h, g) ?: return beta.copyOfRange(0, p)
      var maxStep = 0.0
      for (j in 0..p) {
        beta[j] += step[j].coerceIn(-1.5, 1.5)
        maxStep = max(maxStep, abs(step[j]))
      }
      if (maxStep < 1e-4) return beta.copyOfRange(0, p)
    }
    return beta.copyOfRange(0, p)
  }

  // --- Pilier 3a : Splines à charnière (Effets falaise / seuil asymétrique) ---
  fun detectThresholdCliffs(
    targetCriterion: Criterion,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    yStd: DoubleArray,
    yStdW: Double,
    weights: DoubleArray,
    features: List<TabularAnalyticsEngine.FeatureColumn>,
    quadColumns: List<TabularAnalyticsEngine.QuadColumn>,
    beta: DoubleArray,
  ): List<ThresholdInsight> {
    val n = parsedRows.size
    if (n < 18) return emptyList()

    val detrendedY = TabularAnalyticsEngine.detrendLinearly(parsedRows, yStd)
    val insights = mutableListOf<ThresholdInsight>()

    for (featIdx in features.indices) {
      val feat = features[featIdx]
      if (feat.role != TabularAnalyticsEngine.FeatureRole.ACTIONABLE_SAME_DAY || feat.categoryValue != null) continue
      val crit = feat.criterion ?: continue
      if (
        crit.valueType != CriterionValueType.DURATION &&
          crit.valueType != CriterionValueType.TIME_OF_DAY &&
          crit.valueType != CriterionValueType.NUMBER
      ) {
        continue
      }
      if (feat.sampleCount < 18) continue

      val obsIdx = (0 until n).filter { feat.observedMask[it] }
      val obsVals = obsIdx.map { feat.rawValues[it] }.sorted()
      if (obsVals.toSet().size < 5) continue

      // Partial residual response removing all OTHER model predictors (keeps feature's linear + quad signal)
      val m = obsIdx.size
      val subY =
        DoubleArray(m) { pos ->
          val rowIdx = obsIdx[pos]
          var otherPred = 0.0
          for (j in features.indices) {
            if (j != featIdx) {
              otherPred += features[j].standardized[rowIdx] * beta[j]
            }
          }
          for (qIdx in quadColumns.indices) {
            if (quadColumns[qIdx].parentFeatureIndex != featIdx) {
              otherPred += quadColumns[qIdx].standardized[rowIdx] * beta[features.size + qIdx]
            }
          }
          val partial = yStd[rowIdx] - otherPred
          if (otherPred == 0.0) detrendedY[rowIdx] else partial
        }
      val subW = DoubleArray(m) { weights[obsIdx[it]] }
      val subX = DoubleArray(m) { feat.rawValues[obsIdx[it]] }

      // Linear baseline (1, z)
      val xMean = subX.average()
      val xStd = sqrt(subX.sumOf { (it - xMean).pow(2) } / m).coerceAtLeast(1e-6)
      val linZ = Array(m) { i -> doubleArrayOf(1.0, (subX[i] - xMean) / xStd) }
      val linGcv = fitSmallGcv(linZ, subY, subW, doubleArrayOf(1e-6, 0.75))

      // Quadratic U-shape check (to avoid misclassifying genuine U-curves as cliffs)
      val qZ =
        Array(m) { i ->
          val z = (subX[i] - xMean) / xStd
          doubleArrayOf(1.0, z, z * z)
        }
      val quadGcv = fitSmallGcv(qZ, subY, subW, doubleArrayOf(1e-6, 0.75, 1.5))

      var bestKnot: Double? = null
      var bestGcv = Double.MAX_VALUE
      var bestSlopeLeft = 0.0
      var bestSlopeRight = 0.0

      for (q in listOf(0.25, 0.35, 0.50, 0.65, 0.75)) {
        val knot = TabularAnalyticsEngine.percentile(obsVals, q)
        val hingeLeft = DoubleArray(m) { i -> min(0.0, subX[i] - knot) / xStd }
        val hingeRight = DoubleArray(m) { i -> max(0.0, subX[i] - knot) / xStd }
        val hZ = Array(m) { i -> doubleArrayOf(1.0, hingeLeft[i], hingeRight[i]) }
        val (gcvH, betaH) = fitSmallGcvWithBeta(hZ, subY, subW, doubleArrayOf(1e-6, 1.2, 1.2))
        if (gcvH < bestGcv) {
          bestGcv = gcvH
          bestKnot = knot
          bestSlopeLeft = betaH[1] / xStd
          bestSlopeRight = betaH[2] / xStd
        }
      }

      if (bestKnot == null) continue
      val gcvGain = (linGcv - bestGcv) / linGcv.coerceAtLeast(1e-6)
      if (gcvGain < 0.05 || bestGcv > quadGcv * 1.08) continue

      // Must be asymmetric cliff/plateau rather than inverted-U bell curve (strong opposite slopes)
      val hasOppositeStrongSlopes =
        (bestSlopeLeft * bestSlopeRight < 0.0) &&
          min(abs(bestSlopeLeft), abs(bestSlopeRight)) > 0.35 * max(abs(bestSlopeLeft), abs(bestSlopeRight))
      if (hasOppositeStrongSlopes) continue
      val maxAbsSlope = max(abs(bestSlopeLeft), abs(bestSlopeRight))
      val minAbsSlope = min(abs(bestSlopeLeft), abs(bestSlopeRight))
      if (minAbsSlope > 0.65 * maxAbsSlope && bestSlopeLeft * bestSlopeRight >= 0.0) continue

      val slopeRawLeft = bestSlopeLeft * yStdW
      val slopeRawRight = bestSlopeRight * yStdW
      val knotDisp = ValueFormatters.formatNumericPrediction(crit, bestKnot)
      val unitStr =
        when (targetCriterion.valueType) {
          CriterionValueType.SCALE_5 -> "pt"
          CriterionValueType.DURATION, CriterionValueType.TIME_OF_DAY -> "h"
          else -> targetCriterion.unit.ifEmpty { "u" }
        }
      val xStep = if (crit.valueType == CriterionValueType.DURATION || crit.valueType == CriterionValueType.TIME_OF_DAY) 1.0 else xStd
      val stepLabel =
        when (crit.valueType) {
          CriterionValueType.DURATION, CriterionValueType.TIME_OF_DAY -> "heure"
          else -> "${String.format(Locale.FRANCE, "%.1f", xStd)} ${crit.unit}".trim()
        }

      val leftText = String.format(Locale.FRANCE, "%+.2f %s / %s", slopeRawLeft * xStep, unitStr, stepLabel)
      val rightText = String.format(Locale.FRANCE, "%+.2f %s / %s", slopeRawRight * xStep, unitStr, stepLabel)
      val isLeftSteeper = abs(slopeRawLeft) >= abs(slopeRawRight)
      val summaryFr =
        if (isLeftSteeper) {
          "Effet falaise à $knotDisp : chaque $stepLabel en dessous varie de $leftText, puis l'effet plafonne au-delà ($rightText)."
        } else {
          "Seuil déclencheur à $knotDisp : faible impact en dessous ($leftText), puis accélération nette au-dessus ($rightText)."
        }

      insights.add(
        ThresholdInsight(
          criterion = crit,
          knotRawValue = bestKnot,
          knotDisplay = knotDisp,
          belowSlopeText = leftText,
          aboveSlopeText = rightText,
          gcvGainPercent = gcvGain * 100.0,
          summaryFr = summaryFr,
        )
      )
    }

    return insights.sortedByDescending { it.gcvGainPercent }.take(4)
  }

  private fun fitSmallGcv(
    z: Array<DoubleArray>,
    y: DoubleArray,
    w: DoubleArray,
    penalties: DoubleArray,
  ): Double = fitSmallGcvWithBeta(z, y, w, penalties).first

  private fun fitSmallGcvWithBeta(
    z: Array<DoubleArray>,
    y: DoubleArray,
    w: DoubleArray,
    penalties: DoubleArray,
  ): Pair<Double, DoubleArray> {
    val n = z.size
    val p = z[0].size
    val a = Array(p) { DoubleArray(p) }
    val rhs = DoubleArray(p)
    for (i in 0 until n) {
      val wi = w[i]
      for (j in 0 until p) {
        rhs[j] += wi * z[i][j] * y[i]
        for (k in j until p) a[j][k] += wi * z[i][j] * z[i][k]
      }
    }
    for (j in 0 until p) {
      for (k in 0 until j) a[j][k] = a[k][j]
      a[j][j] += penalties[j]
    }
    val beta = TabularAnalyticsEngine.solveLinearSystem(a, rhs) ?: return Double.MAX_VALUE to DoubleArray(p)
    val inv = TabularAnalyticsEngine.invertSymmetricMatrix(a) ?: return Double.MAX_VALUE to beta
    var df = 0.0
    for (j in 0 until p) {
      val unpen = a[j][j] - penalties[j]
      df += inv[j][j] * unpen
      for (k in 0 until p) {
        if (k != j) df += inv[j][k] * a[k][j]
      }
    }
    val sumW = w.sum().coerceAtLeast(1e-6)
    var sse = 0.0
    for (i in 0 until n) {
      var pred = 0.0
      for (j in 0 until p) pred += z[i][j] * beta[j]
      val e = y[i] - pred
      sse += w[i] * e * e
    }
    val denom = (1.0 - min(0.85, df / n)).coerceAtLeast(0.15)
    return (sse / sumW) / (denom * denom) to beta
  }

  // --- Pilier 3b : Synergies & Règles conditionnelles z_A × z_B ---
  fun detectSynergyInteractions(
    targetCriterion: Criterion,
    goalSign: Double,
    yRaw: DoubleArray,
    yStd: DoubleArray,
    yStdW: Double,
    weights: DoubleArray,
    zMatrix: Array<DoubleArray>,
    solutionBeta: DoubleArray,
    features: List<TabularAnalyticsEngine.FeatureColumn>,
    influences: List<FactorInfluence>,
  ): List<SynergyInteraction> {
    val n = yRaw.size
    if (n < 18) return emptyList()

    val residuals =
      DoubleArray(n) { i ->
        var pred = 0.0
        val row = zMatrix[i]
        for (j in solutionBeta.indices) pred += row[j] * solutionBeta[j]
        yStd[i] - pred
      }

    val candidates =
      influences
        .filter { !it.isLagged && it.categoryValue == null && it.featureOriginTag == "Jour J" }
        .take(8)
        .mapNotNull { inf -> features.firstOrNull { it.key == inf.featureKey } }

    if (candidates.size < 2) return emptyList()
    val found = mutableListOf<SynergyInteraction>()

    for (i in candidates.indices) {
      for (j in (i + 1) until candidates.size) {
        val fA = candidates[i]
        val fB = candidates[j]
        val critA = fA.criterion ?: continue
        val critB = fB.criterion ?: continue
        if (critA.id == critB.id) continue

        val sharedIdx = (0 until n).filter { fA.observedMask[it] && fB.observedMask[it] }
        if (sharedIdx.size < 15) continue

        val valsA = sharedIdx.map { fA.rawValues[it] }.sorted()
        val valsB = sharedIdx.map { fB.rawValues[it] }.sorted()
        val cutA =
          if (critA.valueType == CriterionValueType.BOOLEAN) 0.5
          else TabularAnalyticsEngine.percentile(valsA, 0.5)
        val cutB =
          if (critB.valueType == CriterionValueType.BOOLEAN) 0.5
          else TabularAnalyticsEngine.percentile(valsB, 0.5)

        val cellLL = mutableListOf<Double>()
        val cellLH = mutableListOf<Double>()
        val cellHL = mutableListOf<Double>()
        val cellHH = mutableListOf<Double>()
        for (idx in sharedIdx) {
          val highA = fA.rawValues[idx] > cutA
          val highB = fB.rawValues[idx] > cutB
          val yVal = yRaw[idx]
          when {
            !highA && !highB -> cellLL.add(yVal)
            !highA && highB -> cellLH.add(yVal)
            highA && !highB -> cellHL.add(yVal)
            else -> cellHH.add(yVal)
          }
        }
        if (cellLL.size < 2 || cellLH.size < 2 || cellHL.size < 2 || cellHH.size < 2) continue

        // Orthogonalize zA * zB against (1, zA, zB) on sharedIdx and check residual correlation
        val prodRaw =
          DoubleArray(sharedIdx.size) { pos ->
            val idx = sharedIdx[pos]
            val zA = (fA.rawValues[idx] - fA.meanW) / fA.stdW
            val zB = (fB.rawValues[idx] - fB.meanW) / fB.stdW
            zA * zB
          }
        val subW = DoubleArray(sharedIdx.size) { pos -> weights[sharedIdx[pos]] }
        val (prodMean, prodStd) = TabularAnalyticsEngine.weightedMeanAndStd(prodRaw, subW)
        if (prodStd < 1e-6) continue
        val prodStdArr = DoubleArray(sharedIdx.size) { pos -> (prodRaw[pos] - prodMean) / prodStd }
        val resSub = DoubleArray(sharedIdx.size) { pos -> residuals[sharedIdx[pos]] }

        val regZ =
          Array(sharedIdx.size) { pos ->
            val idx = sharedIdx[pos]
            val zA = (fA.rawValues[idx] - fA.meanW) / fA.stdW
            val zB = (fB.rawValues[idx] - fB.meanW) / fB.stdW
            doubleArrayOf(1.0, zA, zB, prodStdArr[pos])
          }
        val (_, betaReg) = fitSmallGcvWithBeta(regZ, resSub, subW, doubleArrayOf(1e-6, 2.0, 2.0, 5.0))
        val interactionBeta = betaReg[3]
        if (abs(interactionBeta) < 0.11) continue

        // Temporal split sign consistency (2 halves)
        val mid = sharedIdx.size / 2
        val bHalf1 =
          fitSmallGcvWithBeta(
            regZ.copyOfRange(0, mid),
            resSub.copyOfRange(0, mid),
            subW.copyOfRange(0, mid),
            doubleArrayOf(1e-6, 2.0, 2.0, 5.0),
          ).second[3]
        val bHalf2 =
          fitSmallGcvWithBeta(
            regZ.copyOfRange(mid, sharedIdx.size),
            resSub.copyOfRange(mid, sharedIdx.size),
            subW.copyOfRange(mid, sharedIdx.size),
            doubleArrayOf(1e-6, 2.0, 2.0, 5.0),
          ).second[3]
        val sameHalf1 = (bHalf1 * interactionBeta) > 0.0
        val sameHalf2 = (bHalf2 * interactionBeta) > 0.0
        val stability = (if (sameHalf1) 0.5 else 0.0) + (if (sameHalf2) 0.5 else 0.0)
        if (stability < 0.5) continue

        val cutADisp = ValueFormatters.formatNumericPrediction(critA, cutA)
        val cutBDisp = ValueFormatters.formatNumericPrediction(critB, cutB)
        val cells =
          listOf(
            "(${critA.label} ≤ $cutADisp, ${critB.label} ≤ $cutBDisp)" to cellLL.average(),
            "(${critA.label} ≤ $cutADisp, ${critB.label} > $cutBDisp)" to cellLH.average(),
            "(${critA.label} > $cutADisp, ${critB.label} ≤ $cutBDisp)" to cellHL.average(),
            "(${critA.label} > $cutADisp, ${critB.label} > $cutBDisp)" to cellHH.average(),
          )
        val sortedCells =
          if (goalSign >= 0) cells.sortedByDescending { it.second }
          else cells.sortedBy { it.second }
        val bestCell = sortedCells.first()
        val worstCell = sortedCells.last()

        val meanHighBWhenHighA = cellHH.average() - cellHL.average()
        val meanHighBWhenLowA = cellLH.average() - cellLL.average()
        val synergyType =
          when {
            (meanHighBWhenHighA * goalSign > 0.15 * yStdW) && (meanHighBWhenLowA * goalSign <= 0.0) ->
              SynergyType.PREREQUISITE
            interactionBeta * goalSign > 0.0 -> SynergyType.AMPLIFIER
            else -> SynergyType.ANTAGONIST
          }

        val bestDisp = ValueFormatters.formatNumericPrediction(targetCriterion, bestCell.second)
        val worstDisp = ValueFormatters.formatNumericPrediction(targetCriterion, worstCell.second)
        val summaryFr =
          when (synergyType) {
            SynergyType.PREREQUISITE ->
              "Condition préalable : l'effet de « ${critB.label} » dépend de « ${critA.label} ». Meilleure combinaison ${bestCell.first} ($bestDisp) vs ${worstCell.first} ($worstDisp)."
            SynergyType.AMPLIFIER ->
              "Synergie amplificatrice : « ${critA.label} » et « ${critB.label} » se renforcent mutuellement — jusqu'à $bestDisp en combinaison optimale (vs $worstDisp)."
            SynergyType.ANTAGONIST ->
              "Effet compensateur : un niveau favorable sur l'un compense en partie un déficit sur l'autre (pic à $bestDisp)."
          }

        found.add(
          SynergyInteraction(
            criterionA = critA,
            criterionB = critB,
            type = synergyType,
            interactionBeta = interactionBeta,
            stabilityScore = stability,
            bestComboLabel = bestCell.first,
            bestComboMeanDisplay = bestDisp,
            riskyComboLabel = worstCell.first,
            riskyComboMeanDisplay = worstDisp,
            summaryFr = summaryFr,
          )
        )
      }
    }

    return found.sortedByDescending { abs(it.interactionBeta) }.take(3)
  }

  // --- Pilier 4 : Dynamiques multi-jours (Dette 3j, Irrégularité circadienne & Coûts cachés) ---
  data class MultiDayPreparation(
    val derivedFeatures: List<TabularAnalyticsEngine.FeatureColumn>,
    val debtDefinitions: Map<String, Triple<Criterion, String, Int>>, // key -> (crit, title, windowDays)
    val circadianDefinitions: Map<String, Pair<Criterion, Double>>, // key -> (crit, weekendShiftHours)
  )

  fun prepareMultiDayFeatures(
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    candidateCriteria: List<Criterion>,
    unwrappedAllValues: Map<String, Map<LocalDate, Double>>,
    weights: DoubleArray,
    excludedBackfillDates: Set<String>,
  ): MultiDayPreparation {
    val n = parsedRows.size
    if (n < 14) {
      return MultiDayPreparation(emptyList(), emptyMap(), emptyMap())
    }

    val derived = mutableListOf<TabularAnalyticsEngine.FeatureColumn>()
    val debtDefs = mutableMapOf<String, Triple<Criterion, String, Int>>()
    val circDefs = mutableMapOf<String, Pair<Criterion, Double>>()

    // 4a. 3-day rolling cumulative debts on key levers
    val sleepDurCrit = candidateCriteria.firstOrNull { it.id == "duree_sommeil" }
    if (sleepDurCrit != null) {
      val map = unwrappedAllValues[sleepDurCrit.id].orEmpty()
      val obsAll = map.values.sorted()
      val threshold = if (obsAll.isNotEmpty()) max(7.0, min(7.75, TabularAnalyticsEngine.percentile(obsAll, 0.50))) else 7.25
      buildRollingDebtColumn(
        key = "debt3_sommeil",
        crit = sleepDurCrit,
        title = "Dette de sommeil cumulée (3 nuits)",
        windowDays = 3,
        parsedRows = parsedRows,
        valueMap = map,
        weights = weights,
        excludedDates = excludedBackfillDates,
      ) { v -> max(0.0, threshold - v) }?.let { (col, _) ->
        derived.add(col)
        debtDefs[col.key] = Triple(sleepDurCrit, "Dette de sommeil cumulée (3 nuits)", 3)
      }
    }

    val sportDurCrit = candidateCriteria.firstOrNull { it.id == "duree_sport" || it.id == "sport" }
    if (sportDurCrit != null) {
      val map = unwrappedAllValues[sportDurCrit.id].orEmpty()
      val inactiveCutoff = if (sportDurCrit.valueType == CriterionValueType.DURATION) 0.25 else 2.1
      buildRollingDebtColumn(
        key = "debt3_inactivite",
        crit = sportDurCrit,
        title = "Manque d'activité physique (3 j)",
        windowDays = 3,
        parsedRows = parsedRows,
        valueMap = map,
        weights = weights,
        excludedDates = excludedBackfillDates,
      ) { v -> if (v < inactiveCutoff) 1.0 else 0.0 }?.let { (col, _) ->
        derived.add(col)
        debtDefs[col.key] = Triple(sportDurCrit, "Manque d'activité physique (3 j)", 3)
      }
    }

    val relationsCrit = candidateCriteria.firstOrNull { it.id == "relations" }
    if (relationsCrit != null) {
      val map = unwrappedAllValues[relationsCrit.id].orEmpty()
      buildRollingDebtColumn(
        key = "debt3_isolement",
        crit = relationsCrit,
        title = "Isolement social cumulé (3 j)",
        windowDays = 3,
        parsedRows = parsedRows,
        valueMap = map,
        weights = weights,
        excludedDates = excludedBackfillDates,
      ) { v -> max(0.0, 3.0 - v) }?.let { (col, _) ->
        derived.add(col)
        debtDefs[col.key] = Triple(relationsCrit, "Isolement social cumulé (3 j)", 3)
      }
    }

    // 4b. Circadian irregularity (|h(J) - mean_{7j}|) for TIME_OF_DAY criteria
    for (crit in candidateCriteria.filter { it.valueType == CriterionValueType.TIME_OF_DAY }) {
      val map = unwrappedAllValues[crit.id].orEmpty()
      val raw = DoubleArray(n) { Double.NaN }
      val mask = BooleanArray(n)
      val wdVals = mutableListOf<Double>()
      val weVals = mutableListOf<Double>()
      var count = 0

      for (i in 0 until n) {
        val d = parsedRows[i].date
        val todayV = map[d] ?: continue
        if (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) weVals.add(todayV)
        else wdVals.add(todayV)

        val priorVals = (1..7).mapNotNull { lag -> map[d.minusDays(lag.toLong())] }
        if (priorVals.size >= 3) {
          raw[i] = abs(todayV - priorVals.average())
          mask[i] = true
          count++
        }
      }
      if (count >= 10) {
        val col =
          TabularAnalyticsEngine.buildStandardizedColumn(
            key = "circ_${crit.id}",
            criterion = crit,
            displayLabel = "Irrégularité : ${crit.label}",
            role = TabularAnalyticsEngine.FeatureRole.ACTIONABLE_MULTIDAY,
            categoryValue = null,
            rawValues = raw,
            mask = mask,
            weights = weights,
            penaltyMultiplier = 1.6,
          )
        if (col != null) {
          derived.add(col)
          val shift = if (wdVals.size >= 3 && weVals.size >= 2) weVals.average() - wdVals.average() else 0.0
          circDefs[col.key] = crit to shift
        }
      }
    }

    return MultiDayPreparation(derived, debtDefs, circDefs)
  }

  private fun buildRollingDebtColumn(
    key: String,
    crit: Criterion,
    title: String,
    windowDays: Int,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    valueMap: Map<LocalDate, Double>,
    weights: DoubleArray,
    excludedDates: Set<String>,
    deficitFn: (Double) -> Double,
  ): Pair<TabularAnalyticsEngine.FeatureColumn, DoubleArray>? {
    val n = parsedRows.size
    val raw = DoubleArray(n) { Double.NaN }
    val mask = BooleanArray(n)
    var count = 0
    for (i in 0 until n) {
      val d = parsedRows[i].date
      if (d.toString() in excludedDates) continue
      val prevVals = (1..windowDays).mapNotNull { lag -> valueMap[d.minusDays(lag.toLong())] }
      if (prevVals.size >= 2) {
        raw[i] = prevVals.sumOf { deficitFn(it) }
        mask[i] = true
        count++
      }
    }
    if (count < 10) return null
    val col =
      TabularAnalyticsEngine.buildStandardizedColumn(
        key = key,
        criterion = crit,
        displayLabel = title,
        role = TabularAnalyticsEngine.FeatureRole.ACTIONABLE_MULTIDAY,
        categoryValue = null,
        rawValues = raw,
        mask = mask,
        weights = weights,
        penaltyMultiplier = 1.5,
      ) ?: return null
    return col to raw
  }

  fun finalizeMultiDayReport(
    prep: MultiDayPreparation,
    targetCriterion: Criterion,
    goalSign: Double,
    yStdW: Double,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    features: List<TabularAnalyticsEngine.FeatureColumn>,
    beta: DoubleArray,
    influences: List<FactorInfluence>,
    allCriteria: List<Criterion>,
    unwrappedAllValues: Map<String, Map<LocalDate, Double>>,
    excludedBackfillDates: Set<String>,
  ): MultiDayDynamicsReport {
    val circMetrics = mutableListOf<CircadianRegularityMetric>()
    val debtInsights = mutableListOf<CumulativeDebtInsight>()

    features.forEachIndexed { idx, col ->
      val betaVal = beta[idx]
      prep.debtDefinitions[col.key]?.let { (crit, title, win) ->
        val lastIdx = (parsedRows.lastIndex downTo 0).firstOrNull { col.observedMask[it] }
        val lastVal = if (lastIdx != null) col.rawValues[lastIdx] else 0.0
        val disp =
          when {
            crit.valueType == CriterionValueType.DURATION && col.key == "debt3_sommeil" ->
              ValueFormatters.formatMinutesAsDuration((lastVal * 60.0).roundToInt())
            col.key == "debt3_inactivite" -> "${lastVal.roundToInt()} j / $win"
            else -> String.format(Locale.FRANCE, "%.1f pt", lastVal)
          }
        val betaDir = if (betaVal * goalSign < -0.05) "pénalise nettement" else "affecte"
        val summaryFr =
          String.format(
            Locale.FRANCE,
            "Cette dette cumulée sur %d jours %s « %s » (β=%+.2f). Niveau actuel : %s.",
            win,
            betaDir,
            targetCriterion.label,
            betaVal,
            disp,
          )
        debtInsights.add(
          CumulativeDebtInsight(
            key = col.key,
            criterion = crit,
            title = title,
            windowDays = win,
            betaOnTarget = betaVal,
            currentDebtDisplay = disp,
            summaryFr = summaryFr,
          )
        )
      }
    }

    // Always report circadian regularity metrics for tracked TIME_OF_DAY criteria
    for ((key, def) in prep.circadianDefinitions) {
      val (crit, weShift) = def
      val col = prep.derivedFeatures.firstOrNull { it.key == key } ?: continue
      val featIdx = features.indexOfFirst { it.key == key }
      val betaVal = if (featIdx >= 0) beta[featIdx] else 0.0
      val meanAbs =
        col.rawValues.indices.filter { col.observedMask[it] }.map { col.rawValues[it] }.average()
      val deltaPerHour = (betaVal / col.stdW) * yStdW
      val dir = if (betaVal * goalSign < -0.05) "dégrade" else "influence peu"
      val summaryFr =
        String.format(
          Locale.FRANCE,
          "Écart quotidien moyen : ±%.1fh (décalage week-end %+.1fh). Chaque +1h d'irrégularité %s « %s » (%+.2f).",
          meanAbs,
          weShift,
          dir,
          targetCriterion.label,
          deltaPerHour,
        )
      circMetrics.add(
        CircadianRegularityMetric(
          criterion = crit,
          meanAbsDeviationHours = meanAbs,
          weekendShiftHours = weShift,
          betaOnTarget = betaVal,
          summaryFr = summaryFr,
        )
      )
    }

    // 4c. Cross-target Trade-off warnings (hidden costs on J or J+1)
    val tradeOffs =
      detectCrossTargetTradeOffs(
        targetCriterion = targetCriterion,
        goalSign = goalSign,
        parsedRows = parsedRows,
        influences = influences,
        allCriteria = allCriteria,
        unwrappedAllValues = unwrappedAllValues,
        excludedBackfillDates = excludedBackfillDates,
      )

    return MultiDayDynamicsReport(
      circadianMetrics = circMetrics,
      cumulativeDebts = debtInsights,
      tradeOffs = tradeOffs,
    )
  }

  private fun detectCrossTargetTradeOffs(
    targetCriterion: Criterion,
    goalSign: Double,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    influences: List<FactorInfluence>,
    allCriteria: List<Criterion>,
    unwrappedAllValues: Map<String, Map<LocalDate, Double>>,
    excludedBackfillDates: Set<String>,
  ): List<TradeOffWarning> {
    if (parsedRows.size < 14) return emptyList()

    val positiveLevers =
      influences
        .filter {
          !it.isLagged &&
            it.categoryValue == null &&
            it.featureOriginTag == "Jour J" &&
            it.standardizedBeta * goalSign >= 0.10
        }
        .take(5)
    if (positiveLevers.isEmpty()) return emptyList()

    val otherDimensions =
      allCriteria.filter {
        it.id != targetCriterion.id &&
          it.id in positivePolarityIds &&
          (unwrappedAllValues[it.id]?.size ?: 0) >= 12
      }
    if (otherDimensions.isEmpty()) return emptyList()

    val warnings = mutableListOf<TradeOffWarning>()
    for (inf in positiveLevers) {
      val leverMap = unwrappedAllValues[inf.criterion.id] ?: continue
      for (other in otherDimensions) {
        if (other.id == inf.criterion.id) continue
        val otherMap = unwrappedAllValues[other.id] ?: continue

        // Lag 0 (same day) and Lag 1 (next day J -> J+1)
        for (lag in listOf(0, 1)) {
          val pairs =
            parsedRows.mapNotNull { row ->
              if (lag == 1 && row.date.plusDays(1).toString() in excludedBackfillDates) return@mapNotNull null
              val x = leverMap[row.date] ?: return@mapNotNull null
              val y = otherMap[row.date.plusDays(lag.toLong())] ?: return@mapNotNull null
              Triple(row.date, x, y)
            }
          if (pairs.size < 12) continue

          val nP = pairs.size
          val xArr = DoubleArray(nP) { pairs[it].second }
          val yArr = DoubleArray(nP) { pairs[it].third }
          val unitW = DoubleArray(nP) { 1.0 }
          val (mx, sx) = TabularAnalyticsEngine.weightedMeanAndStd(xArr, unitW)
          val (my, sy) = TabularAnalyticsEngine.weightedMeanAndStd(yArr, unitW)
          if (sx < 1e-6 || sy < 1e-6) continue

          // Detrend both slightly via day index to avoid false positives from opposite drifts
          val tArr = DoubleArray(nP) { it.toDouble() }
          val (mt, st) = TabularAnalyticsEngine.weightedMeanAndStd(tArr, unitW)
          val zX = DoubleArray(nP) { (xArr[it] - mx) / sx }
          val zY = DoubleArray(nP) { (yArr[it] - my) / sy }
          val zT = DoubleArray(nP) { (tArr[it] - mt) / st }
          val design = Array(nP) { i -> doubleArrayOf(1.0, zX[i], zT[i]) }
          val (_, beta) = fitSmallGcvWithBeta(design, zY, unitW, doubleArrayOf(1e-6, 1.5, 1.5))
          val effectOnOther = beta[1]

          if (effectOnOther <= -0.16) {
            val lagText = if (lag == 0) "le jour même" else "le lendemain (J+1)"
            val summaryFr =
              String.format(
                Locale.FRANCE,
                "Coût caché : « %s » soutient « %s » (β=%+.2f) mais dégrade « %s » %s (β=%+.2f).",
                inf.criterion.label,
                targetCriterion.label,
                inf.standardizedBeta,
                other.label,
                lagText,
                effectOnOther,
              )
            warnings.add(
              TradeOffWarning(
                leverCriterion = inf.criterion,
                benefitedTargetLabel = targetCriterion.label,
                harmedDimension = other,
                lagDays = lag,
                positiveBeta = inf.standardizedBeta,
                negativeEffectOnHarmed = effectOnOther,
                summaryFr = summaryFr,
              )
            )
          }
        }
      }
    }

    return warnings
      .distinctBy { it.leverCriterion.id to it.harmedDimension.id }
      .sortedBy { it.negativeEffectOnHarmed }
      .take(4)
  }

  private fun buildMatrix(n: Int, cols: List<TabularAnalyticsEngine.FeatureColumn>): Array<DoubleArray> {
    val p = cols.size
    return Array(n) { i -> DoubleArray(p) { j -> cols[j].standardized[i] } }
  }
}
