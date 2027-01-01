package com.journal.bienetre.analytics

import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.ValueFormatters
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Engines for Pillars 5 & 6:
 * - Residual "Surprise Days" & regularized TF-IDF/log-odds lexical discovery on free comments
 * - Contextual counterfactual "Save My Day" simulator locking past-night/yesterday constraints
 * - Counterbalanced 14-day N-of-1 protocol & Exact Permutation Test
 */
internal object SurpriseAndNOf1Engine {

  private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val wordSplitRegex = Regex("[^a-z]+")

  private val frenchStopwords =
    setOf(
      "avec", "sans", "dans", "pour", "plus", "moins", "tres", "trop", "tout", "tous", "toute",
      "toutes", "mais", "donc", "alors", "apres", "avant", "entre", "chez", "sous", "vers",
      "cette", "ceci", "cela", "etre", "avoir", "faire", "fait", "meme", "aussi", "comme",
      "quand", "elle", "nous", "vous", "leur", "leurs", "notre", "votre", "sont", "etait",
      "jour", "jours", "journee", "soiree", "matin", "midi", "soir", "aujourd", "hui", "hier",
      // Adjectifs évaluatifs génériques pour isoler des activités/causes actionnables
      "super", "bonne", "bon", "bons", "belle", "beau", "belles", "bien", "mieux", "genial",
      "geniale", "parfait", "parfaite", "excellent", "excellente", "mauvais", "mauvaise",
      "difficile", "complique", "compliquee", "moyen", "moyenne", "agreable", "cool",
    )

  // --- Pilier 5 : Journées Surprises & Scoring lexical sur les notes libres ---
  fun analyzeSurprisesAndComments(
    targetCriterion: Criterion,
    goalSign: Double,
    parsedRows: List<TabularAnalyticsEngine.ParsedRow>,
    zMatrix: Array<DoubleArray>,
    beta: DoubleArray,
    yMeanW: Double,
    yStdW: Double,
    criteria: List<Criterion>,
  ): ResidualSurpriseReport {
    val n = parsedRows.size
    if (n < 10) {
      return ResidualSurpriseReport(emptyList(), emptyList(), emptyList(), emptyList(), 0)
    }

    val rawResiduals = DoubleArray(n)
    val predictedValues = DoubleArray(n)
    for (i in 0 until n) {
      var predStd = 0.0
      val row = zMatrix[i]
      for (j in beta.indices) predStd += row[j] * beta[j]
      val predRaw = yMeanW + predStd * yStdW
      predictedValues[i] = predRaw
      rawResiduals[i] = (parsedRows[i].targetValue - predRaw) * goalSign
    }

    val resStd =
      sqrt(rawResiduals.sumOf { it * it } / max(1, n)).coerceAtLeast(0.15 * yStdW.coerceAtLeast(0.5))
    val residualZ = DoubleArray(n) { rawResiduals[it] / resStd }

    val activeCriterionWords =
      criteria
        .flatMap { normalizeAscii(it.label).split(wordSplitRegex) }
        .filter { it.length >= 4 }
        .toSet()

    val surprises =
      parsedRows.indices.map { i ->
        val row = parsedRows[i]
        SurpriseDay(
          date = row.date.toString(),
          actualValue = row.targetValue,
          predictedValue = predictedValues[i],
          residualZ = residualZ[i],
          actualDisplay = ValueFormatters.formatNumericPrediction(targetCriterion, row.targetValue),
          predictedDisplay = ValueFormatters.formatNumericPrediction(targetCriterion, predictedValues[i]),
          comment = row.entry.comment,
          isPositiveSurprise = residualZ[i] >= 0.0,
        )
      }

    val positiveSurprises =
      surprises.filter { it.residualZ >= 1.10 }.sortedByDescending { it.residualZ }.take(4)
    val negativeSurprises =
      surprises.filter { it.residualZ <= -1.10 }.sortedBy { it.residualZ }.take(4)

    // Tokenize comments -> unigrams + meaningful bigrams
    val termObservations = mutableMapOf<String, MutableList<Pair<Double, String>>>()
    var commentCount = 0

    for (i in 0 until n) {
      val comment = parsedRows[i].entry.comment.trim()
      if (comment.isEmpty()) continue
      commentCount++
      val tokens = tokenizeFrenchWords(comment, activeCriterionWords)
      val termsInDoc = LinkedHashSet<String>()
      for (t in tokens) {
        if (t.length >= 4) termsInDoc.add(t)
      }
      for (idx in 0 until (tokens.size - 1)) {
        val w1 = tokens[idx]
        val w2 = tokens[idx + 1]
        if (w1.length >= 4 && w2.length >= 4 && w1 != w2) {
          termsInDoc.add("$w1 $w2")
        }
      }
      val rZ = residualZ[i]
      for (term in termsInDoc) {
        termObservations.getOrPut(term) { mutableListOf() }.add(rZ to comment)
      }
    }

    val allSignals =
      termObservations.entries
        .filter { (_, occ) -> occ.size >= 3 && occ.size <= (n * 0.60).toInt().coerceAtLeast(3) }
        .map { (term, occ) ->
          val sumZ = occ.sumOf { it.first }
          val meanZ = occ.map { it.first }.average()
          val score = sumZ / sqrt(occ.size + 2.0)
          val prettyTerm = term.replaceFirstChar { it.titlecase(Locale.FRENCH) }
          val suggestedType =
            if (term in setOf("marche", "lecture", "meditation", "cuisine", "musique", "sieste", "ecrans", "reunions")) {
              CriterionValueType.BOOLEAN
            } else {
              CriterionValueType.BOOLEAN
            }
          CommentLexicalSignal(
            term = term,
            logOddsResidualScore = score,
            occurrenceCount = occ.size,
            meanResidualZ = meanZ,
            isPositive = score >= 0.0,
            sampleExcerpts = occ.map { it.second }.distinct().take(2),
            suggestedCriterionLabel = prettyTerm,
            suggestedValueType = suggestedType,
          )
        }

    val posSignals =
      allSignals.filter { it.logOddsResidualScore >= 0.85 }.sortedByDescending { it.logOddsResidualScore }.take(3)
    val negSignals =
      allSignals.filter { it.logOddsResidualScore <= -0.85 }.sortedBy { it.logOddsResidualScore }.take(3)

    return ResidualSurpriseReport(
      positiveSurprises = positiveSurprises,
      negativeSurprises = negativeSurprises,
      positiveSignals = posSignals,
      negativeSignals = negSignals,
      analyzedCommentCount = commentCount,
    )
  }

  private fun tokenizeFrenchWords(raw: String, excludedLabelWords: Set<String>): List<String> {
    val ascii =
      normalizeAscii(raw)
        .replace("l'", " ")
        .replace("d'", " ")
        .replace("qu'", " ")
        .replace("j'", " ")
        .replace("n'", " ")
        .replace("s'", " ")
        .replace("c'", " ")
        .replace("m'", " ")
        .replace("t'", " ")
    return ascii
      .split(wordSplitRegex)
      .filter { w ->
        w.length >= 4 &&
          w !in frenchStopwords &&
          w !in excludedLabelWords &&
          !(w.length >= 6 && w.dropLast(1) in activeStemExcluded)
      }
  }

  private val activeStemExcluded = frenchStopwords

  private fun normalizeAscii(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
  }

  // --- Pilier 6a : Simulateur contrefactuel « Sauver ma journée » ---
  private val frozenNightCriteriaIds = setOf("duree_sommeil", "heure_coucher", "heure_lever", "sommeil")

  fun simulateDayRescue(
    targetCriterion: Criterion,
    goalSign: Double,
    date: LocalDate,
    todayDraftValues: Map<String, String>,
    simulatorOverrides: Map<String, String>,
    entriesByDate: Map<String, DailyEntry>,
    criteria: List<Criterion>,
    features: List<TabularAnalyticsEngine.FeatureColumn>,
    quadColumns: List<TabularAnalyticsEngine.QuadColumn>,
    beta: DoubleArray,
    yMeanW: Double,
    yStdW: Double,
    influences: List<FactorInfluence>,
    synergies: List<SynergyInteraction>,
    thresholds: List<ThresholdInsight>,
  ): DayRescueSimulation? {
    if (features.isEmpty()) return null

    val prevEntry = entriesByDate[date.minusDays(1).toString()]
    val effectiveDraft = todayDraftValues + simulatorOverrides
    val frozenContext = mutableListOf<String>()

    // Precompute today's feature vector z_0 using known J-1 / night values & means for undecided levers
    val zVecBaseline = DoubleArray(beta.size)
    val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
    val criteriaById = criteria.associateBy { it.id }

    features.forEachIndexed { idx, feat ->
      when (feat.role) {
        TabularAnalyticsEngine.FeatureRole.CONTROL_WEEKEND -> {
          val w = if (isWeekend) 1.0 else 0.0
          zVecBaseline[idx] = ((w - feat.meanW) / feat.stdW) * sqrt(feat.coverage)
        }
        TabularAnalyticsEngine.FeatureRole.CONTROL_TREND -> {
          // Today is at the leading edge (+1)
          zVecBaseline[idx] = ((1.0 - feat.meanW) / feat.stdW) * sqrt(feat.coverage)
        }
        TabularAnalyticsEngine.FeatureRole.CONTROL_AR1 -> {
          val prevY =
            prevEntry?.values?.get(targetCriterion.id)?.let {
              ValueFormatters.toScalarOrMinutes(targetCriterion.valueType, it)
            }
          if (prevY != null) {
            zVecBaseline[idx] = ((prevY - feat.meanW) / feat.stdW) * sqrt(feat.coverage)
            frozenContext.add("Veille ${targetCriterion.label} : ${ValueFormatters.formatNumericPrediction(targetCriterion, prevY)}")
          }
        }
        TabularAnalyticsEngine.FeatureRole.ACTIONABLE_LAGGED -> {
          val crit = feat.criterion ?: return@forEachIndexed
          val prevRaw = prevEntry?.values?.get(crit.id)
          val prevNum = prevRaw?.let { ValueFormatters.toScalarOrMinutes(crit.valueType, it) }
          if (prevNum != null) {
            val z =
              if (crit.valueType == CriterionValueType.TIME_OF_DAY) {
                unwrapSingleAgainstMean(prevNum, feat.meanW)
              } else {
                ((prevNum - feat.meanW) / feat.stdW) * sqrt(feat.coverage)
              }
            zVecBaseline[idx] = z.coerceIn(-2.2, 2.2)
            if (crit.id in setOf("cafeine_tardive", "heure_coucher", "duree_sommeil")) {
              frozenContext.add("Veille ${crit.label} : ${ValueFormatters.formatForDisplay(crit, prevRaw)}")
            }
          }
        }
        TabularAnalyticsEngine.FeatureRole.ACTIONABLE_SAME_DAY -> {
          val crit = feat.criterion ?: return@forEachIndexed
          val todayRaw = effectiveDraft[crit.id]
          if (todayRaw != null && feat.categoryValue == null) {
            val todayNum = ValueFormatters.toScalarOrMinutes(crit.valueType, todayRaw)
            if (todayNum != null) {
              val xCont =
                if (crit.valueType == CriterionValueType.TIME_OF_DAY) {
                  unwrapRawHourAgainstMean(todayNum, feat.meanW)
                } else todayNum
              val z = ((xCont - feat.meanW) / feat.stdW).coerceIn(-2.2, 2.2)
              zVecBaseline[idx] = z * sqrt(feat.coverage)
              if (feat.quadColumnIndex >= 0) {
                val qIdx = feat.quadColumnIndex - features.size
                val qCol = quadColumns[qIdx]
                zVecBaseline[feat.quadColumnIndex] =
                  ((z * z - qCol.meanZ2) / qCol.stdZ2) * sqrt(feat.coverage)
              }
              if (crit.id in frozenNightCriteriaIds) {
                frozenContext.add("Nuit ${crit.label} : ${ValueFormatters.formatForDisplay(crit, todayRaw)}")
              }
            }
          }
        }
        else -> {}
      }
    }

    var baselineStd = 0.0
    for (j in beta.indices) baselineStd += zVecBaseline[j] * beta[j]
    val baselineY = clampTargetPrediction(targetCriterion, yMeanW + baselineStd * yStdW)

    // Evaluate counterfactual interventions on modifiable same-day levers
    val actionableToday =
      influences.filter {
        !it.isLagged &&
          it.featureOriginTag == "Jour J" &&
          it.categoryValue == null &&
          it.criterion.id !in frozenNightCriteriaIds
      }

    val recs = mutableListOf<RescueActionRecommendation>()
    val simVec = zVecBaseline.copyOf()

    for (inf in actionableToday.take(6)) {
      val crit = inf.criterion
      val featIdx = features.indexOfFirst { it.key == inf.featureKey }
      if (featIdx < 0) continue
      val feat = features[featIdx]
      val obsSorted = feat.rawValues.indices.filter { feat.observedMask[it] }.map { feat.rawValues[it] }.sorted()
      if (obsSorted.isEmpty()) continue

      // Choose candidate target raw value
      val candidateNumeric =
        when (crit.valueType) {
          CriterionValueType.BOOLEAN -> if (inf.standardizedBeta * goalSign >= 0) 1.0 else 0.0
          CriterionValueType.SCALE_5 -> if (inf.standardizedBeta * goalSign >= 0) 5.0 else 1.0
          CriterionValueType.DURATION ->
            if (inf.standardizedBeta * goalSign >= 0) TabularAnalyticsEngine.percentile(obsSorted, 0.85)
            else TabularAnalyticsEngine.percentile(obsSorted, 0.15)
          else ->
            if (inf.standardizedBeta * goalSign >= 0) TabularAnalyticsEngine.percentile(obsSorted, 0.80)
            else TabularAnalyticsEngine.percentile(obsSorted, 0.20)
        }

      // Check active synergy constraint against already-known context (e.g. sleep < threshold reduces sport gain)
      var synergyNote: String? = null
      var synergyFactor = 1.0
      for (syn in synergies) {
        val partnerCrit =
          when {
            syn.criterionA.id == crit.id -> syn.criterionB
            syn.criterionB.id == crit.id -> syn.criterionA
            else -> null
          } ?: continue
        val partnerDraft = effectiveDraft[partnerCrit.id]
        val partnerNum = partnerDraft?.let { ValueFormatters.toScalarOrMinutes(partnerCrit.valueType, it) }
        if (partnerNum != null && syn.type == SynergyType.PREREQUISITE) {
          val partnerThresh = thresholds.firstOrNull { it.criterion.id == partnerCrit.id }?.knotRawValue
            ?: criteriaById[partnerCrit.id]?.let { c ->
              features.firstOrNull { it.criterion?.id == c.id && it.categoryValue == null }?.meanW
            }
          if (partnerThresh != null && partnerNum < partnerThresh) {
            synergyFactor = 0.55
            synergyNote =
              "Attention : votre « ${partnerCrit.label} » du jour (${ValueFormatters.formatForDisplay(partnerCrit, partnerDraft)}) limite en partie ce levier — privilégier une intensité douce."
          } else {
            synergyNote = "Synergie active avec votre « ${partnerCrit.label} »."
          }
        }
      }

      val zTarget = ((candidateNumeric - feat.meanW) / feat.stdW).coerceIn(-2.0, 2.0) * sqrt(feat.coverage)
      val zDiff = zTarget - zVecBaseline[featIdx]
      var deltaY = zDiff * beta[featIdx] * yStdW * synergyFactor
      if (feat.quadColumnIndex >= 0) {
        val qIdx = feat.quadColumnIndex - features.size
        val qCol = quadColumns[qIdx]
        val zUnscaled = (candidateNumeric - feat.meanW) / feat.stdW
        val z2New = ((zUnscaled * zUnscaled - qCol.meanZ2) / qCol.stdZ2) * sqrt(feat.coverage)
        deltaY += (z2New - zVecBaseline[feat.quadColumnIndex]) * beta[feat.quadColumnIndex] * yStdW
      }

      if (deltaY * goalSign > 0.03) {
        val rawStorageValue = numericToRawStorage(crit.valueType, candidateNumeric)
        val dispTarget = ValueFormatters.formatNumericPrediction(crit, candidateNumeric)
        val rationale =
          String.format(
            Locale.FRANCE,
            "Impact estimé aujourd'hui : %+.2f %s sur « %s ».",
            deltaY,
            if (targetCriterion.valueType == CriterionValueType.SCALE_5) "pt" else targetCriterion.unit,
            targetCriterion.label,
          )
        recs.add(
          RescueActionRecommendation(
            criterion = crit,
            recommendedDisplay = dispTarget,
            rawTargetValue = rawStorageValue,
            deltaTargetValue = deltaY,
            synergyContextNote = synergyNote,
            rationaleFr = rationale,
          )
        )
      }
    }

    val topActions = recs.sortedByDescending { it.deltaTargetValue * goalSign }.take(3)
    topActions.forEach { rec ->
      val featIdx =
        features.indexOfFirst {
          it.criterion?.id == rec.criterion.id &&
            it.categoryValue == null &&
            it.role == TabularAnalyticsEngine.FeatureRole.ACTIONABLE_SAME_DAY
        }
      if (featIdx >= 0) {
        val feat = features[featIdx]
        val num = ValueFormatters.toScalarOrMinutes(rec.criterion.valueType, rec.rawTargetValue) ?: feat.meanW
        val zUn = ((num - feat.meanW) / feat.stdW).coerceIn(-2.0, 2.0)
        simVec[featIdx] = zUn * sqrt(feat.coverage)
      }
    }

    val totalGain = topActions.sumOf { it.deltaTargetValue }
    val simulatedY = clampTargetPrediction(targetCriterion, baselineY + totalGain)

    return DayRescueSimulation(
      dateIso = date.toString(),
      frozenContextLabels = frozenContext.distinct().take(4),
      baselinePredictedScore = baselineY,
      simulatedPredictedScore = simulatedY,
      baselineDisplay = ValueFormatters.formatNumericPrediction(targetCriterion, baselineY),
      simulatedDisplay = ValueFormatters.formatNumericPrediction(targetCriterion, simulatedY),
      topActions = topActions,
    )
  }

  private fun unwrapSingleAgainstMean(minutes: Double, meanHours: Double): Double {
    var h = minutes / 60.0
    while (h - meanHours > 12.0) h -= 24.0
    while (h - meanHours < -12.0) h += 24.0
    return h - meanHours
  }

  private fun unwrapRawHourAgainstMean(minutes: Double, meanHours: Double): Double {
    var h = minutes / 60.0
    while (h - meanHours > 12.0) h -= 24.0
    while (h - meanHours < -12.0) h += 24.0
    return h
  }

  private fun numericToRawStorage(type: CriterionValueType, num: Double): String {
    return when (type) {
      CriterionValueType.BOOLEAN -> if (num >= 0.5) "1" else "0"
      CriterionValueType.SCALE_5 -> num.roundToInt().coerceIn(1, 5).toString()
      CriterionValueType.DURATION ->
        ValueFormatters.minutesToHhMm(((num * 60.0) / 15.0).roundToInt() * 15)
      CriterionValueType.TIME_OF_DAY ->
        ValueFormatters.minutesToHhMm((((num * 60.0).roundToInt() % 1440) + 1440) % 1440)
      CriterionValueType.NUMBER -> (num * 10.0).roundToInt().let { if (it % 10 == 0) (it / 10).toString() else (it / 10.0).toString() }
      CriterionValueType.TEXT -> ""
    }
  }

  private fun clampTargetPrediction(crit: Criterion, raw: Double): Double =
    when (crit.valueType) {
      CriterionValueType.SCALE_5 -> raw.coerceIn(1.0, 5.0)
      CriterionValueType.BOOLEAN -> raw.coerceIn(0.0, 1.0)
      else -> raw
    }

  // --- Pilier 6b : Protocole N-of-1 contrebalancé & Test de permutation exact ---
  fun generateCounterbalancedSchedule(durationDays: Int = 14, seed: Long = 1337L): String {
    val rng = Random(seed)
    val sb = StringBuilder()
    var remaining = durationDays
    while (remaining >= 2) {
      sb.append(if (rng.nextBoolean()) "AB" else "BA")
      remaining -= 2
    }
    if (remaining == 1) {
      sb.append(if (rng.nextBoolean()) 'A' else 'B')
    }
    return sb.toString()
  }

  fun suggestExperiments(
    targetCriterion: Criterion,
    influences: List<FactorInfluence>,
    biasAudit: BiasAuditReport?,
    activeExperiments: List<NOf1Experiment>,
  ): List<ExperimentCandidateSuggestion> {
    val activeLeverIds = activeExperiments.filter { it.status == ExperimentStatus.ACTIVE }.map { it.leverCriterionId }.toSet()
    val shiftedLabels = biasAudit?.confoundingShifts?.map { it.criterionLabel }?.toSet().orEmpty()

    val candidates =
      influences
        .filter {
          it.categoryValue == null &&
            it.featureOriginTag in setOf("Jour J", "Veille J-1") &&
            it.criterion.id !in activeLeverIds &&
            it.criterion.valueType != CriterionValueType.TEXT
        }
        .sortedByDescending { inf ->
          val uncertainBonus =
            if (inf.criterion.label in shiftedLabels || inf.stabilityScore < 0.85) 25.0 else 0.0
          inf.influencePercent + uncertainBonus
        }
        .distinctBy { it.criterion.id }
        .take(3)

    return candidates.map { inf ->
      val c = inf.criterion
      val lag = if (inf.isLagged) 1 else 0
      when {
        c.id == "cafeine_tardive" || c.valueType == CriterionValueType.BOOLEAN -> {
          val favorTrue = inf.standardizedBeta >= 0.0
          ExperimentCandidateSuggestion(
            leverCriterion = c,
            title = if (!favorTrue) "Défi 14 j : Zéro ${c.label}" else "Défi 14 j : Tester ${c.label}",
            controlLabelA = if (!favorTrue) "Habitude normale (Oui autorisé)" else "Sans (${c.lowLabel})",
            interventionLabelB = if (!favorTrue) "Aucune (Non strict)" else "Activé (${c.highLabel})",
            interventionRawValueB = if (!favorTrue) "0" else "1",
            controlRawValueA = if (!favorTrue) "1" else "0",
            outcomeLagDays = lag,
            reasonFr =
              if (c.label in shiftedLabels) "Lien confondu ou instable en observationnel : un test randomisé A/B tranche la causalité."
              else "Vérifier l'effet causal réel sur « ${targetCriterion.label} » (${if (lag == 1) "mesuré à J+1" else "jour même"}).",
          )
        }
        c.valueType == CriterionValueType.DURATION -> {
          val recRaw =
            if (c.id == "duree_sport") "00:45"
            else if (c.id == "duree_sommeil") "07:45"
            else "00:30"
          ExperimentCandidateSuggestion(
            leverCriterion = c,
            title = "Défi 14 j : ${c.label} ≥ ${inf.recommendedDisplayValue}",
            controlLabelA = "Journée libre habituelle",
            interventionLabelB = "Objectif ${inf.recommendedDisplayValue}",
            interventionRawValueB = recRaw,
            controlRawValueA = "",
            outcomeLagDays = lag,
            reasonFr = "Mesurer si l'objectif « ${inf.recommendedDisplayValue} » cause un gain statistiquement significatif.",
          )
        }
        else -> {
          ExperimentCandidateSuggestion(
            leverCriterion = c,
            title = "Défi 14 j : Viser ${inf.recommendedDisplayValue} (${c.label})",
            controlLabelA = "Routine habituelle",
            interventionLabelB = "Cible ${inf.recommendedDisplayValue}",
            interventionRawValueB = "",
            controlRawValueA = "",
            outcomeLagDays = lag,
            reasonFr = "Tester en blocs alternés A/B pour isoler l'effet propre de « ${c.label} ».",
          )
        }
      }
    }
  }

  fun evaluateExperiment(
    experiment: NOf1Experiment,
    criteria: List<Criterion>,
    entriesByDate: Map<String, DailyEntry>,
  ): NOf1EvaluationResult {
    val start = runCatching { LocalDate.parse(experiment.startDate) }.getOrNull()
    val targetCrit = criteria.firstOrNull { it.id == experiment.targetCriterionId }
    val leverCrit = criteria.firstOrNull { it.id == experiment.leverCriterionId }
    val leverLabel = leverCrit?.label ?: experiment.leverCriterionId
    val targetLabel = targetCrit?.label ?: experiment.targetCriterionId

    if (start == null || targetCrit == null) {
      return NOf1EvaluationResult(
        experiment = experiment,
        leverLabel = leverLabel,
        targetLabel = targetLabel,
        countA = 0,
        countB = 0,
        meanA = null,
        meanB = null,
        meanADisplay = "—",
        meanBDisplay = "—",
        differenceDisplay = "—",
        adherencePercent = 0,
        exactPermutationPValue = null,
        causalConfidencePercent = 0,
        isStatisticallyMeaningful = false,
        verdictFr = "Protocole incomplet.",
      )
    }

    val valsA = mutableListOf<Double>()
    val valsB = mutableListOf<Double>()
    var scheduledDaysObserved = 0
    var adheredDays = 0

    for (dayIdx in 0 until experiment.durationDays) {
      val date = start.plusDays(dayIdx.toLong())
      val dateIso = date.toString()
      val assign = experiment.scheduleAB.getOrNull(dayIdx) ?: continue
      val leverEntry = entriesByDate[dateIso]
      val outcomeEntry = entriesByDate[date.plusDays(experiment.outcomeLagDays.toLong()).toString()]
      val outcomeRaw = outcomeEntry?.values?.get(targetCrit.id)
      val outcomeVal = outcomeRaw?.let { ValueFormatters.toScalarOrMinutes(targetCrit.valueType, it) }

      if (leverEntry != null) {
        scheduledDaysObserved++
        val autoAdhered = checkAutomaticAdherence(experiment, leverCrit, leverEntry, assign)
        val adhered = experiment.manualAdherenceByDate[dateIso] ?: autoAdhered ?: true
        if (adhered) adheredDays++
      }

      if (outcomeVal != null) {
        if (assign == 'A') valsA.add(outcomeVal) else if (assign == 'B') valsB.add(outcomeVal)
      }
    }

    val adherencePct =
      if (scheduledDaysObserved == 0) 0 else ((adheredDays.toDouble() / scheduledDaysObserved) * 100.0).roundToInt()

    val meanA = if (valsA.isNotEmpty()) valsA.average() else null
    val meanB = if (valsB.isNotEmpty()) valsB.average() else null
    val meanADisp = meanA?.let { ValueFormatters.formatNumericPrediction(targetCrit, it) } ?: "—"
    val meanBDisp = meanB?.let { ValueFormatters.formatNumericPrediction(targetCrit, it) } ?: "—"
    val diff = if (meanA != null && meanB != null) meanB - meanA else null
    val diffDisp =
      if (diff != null) String.format(Locale.FRANCE, "%+.2f", diff) else "—"

    val pValue =
      if (valsA.size >= 4 && valsB.size >= 4) {
        exactOrMonteCarloPermutationPValue(valsA, valsB)
      } else null

    val confidencePct =
      if (pValue != null) ((1.0 - pValue / 2.0) * 100.0).roundToInt().coerceIn(50, 99) else 0
    val meaningful = pValue != null && pValue <= 0.05

    val verdict =
      when {
        valsA.size < 4 || valsB.size < 4 ->
          "Collecte en cours (${valsA.size} j A, ${valsB.size} j B). Attendez au moins 4 journées dans chaque groupe pour le test exact."
        meaningful ->
          String.format(
            Locale.FRANCE,
            "Effet causal probable (p = %.3f exact par permutation) : le protocole B (%s) décale « %s » de %s par rapport à A (%s).",
            pValue,
            experiment.interventionLabelB,
            targetLabel,
            diffDisp,
            meanADisp,
          )
        pValue != null && pValue <= 0.15 ->
          String.format(
            Locale.FRANCE,
            "Tendance encourageante mais non concluante (p = %.3f, écart %s). Prolongez ou répliquez le test.",
            pValue,
            diffDisp,
          )
        else ->
          String.format(
            Locale.FRANCE,
            "Aucun effet causal net détecté (p = %.2f, écart %s) — la corrélation initiale provenait sans doute d'un biais externe.",
            pValue ?: 1.0,
            diffDisp,
          )
      }

    return NOf1EvaluationResult(
      experiment = experiment,
      leverLabel = leverLabel,
      targetLabel = targetLabel,
      countA = valsA.size,
      countB = valsB.size,
      meanA = meanA,
      meanB = meanB,
      meanADisplay = meanADisp,
      meanBDisplay = meanBDisp,
      differenceDisplay = diffDisp,
      adherencePercent = adherencePct,
      exactPermutationPValue = pValue,
      causalConfidencePercent = confidencePct,
      isStatisticallyMeaningful = meaningful,
      verdictFr = verdict,
    )
  }

  private fun checkAutomaticAdherence(
    exp: NOf1Experiment,
    leverCrit: Criterion?,
    entry: DailyEntry,
    assign: Char,
  ): Boolean? {
    leverCrit ?: return null
    val raw = entry.values[leverCrit.id] ?: return null
    return when (leverCrit.valueType) {
      CriterionValueType.BOOLEAN -> {
        val target = if (assign == 'B') exp.interventionRawValueB else exp.controlRawValueA
        if (target.isEmpty()) null else raw == target
      }
      CriterionValueType.DURATION -> {
        val actualMins = ValueFormatters.hhMmToMinutes(raw) ?: return null
        val targetMins = ValueFormatters.hhMmToMinutes(exp.interventionRawValueB) ?: return null
        if (assign == 'B') actualMins >= targetMins else true
      }
      else -> null
    }
  }

  /**
   * Exact two-sided permutation p-value for difference in means when N <= 16 (enumerates all
   * C(N, nB) subsets deterministically, valid for small N >= 8), and deterministic 8000-shuffle
   * Monte Carlo fallback when N > 16.
   */
  fun exactOrMonteCarloPermutationPValue(groupA: List<Double>, groupB: List<Double>): Double {
    val nA = groupA.size
    val nB = groupB.size
    val nTotal = nA + nB
    if (nA == 0 || nB == 0) return 1.0

    val all = (groupA + groupB).toDoubleArray()
    val totalSum = all.sum()
    val obsDiff = abs(groupB.average() - groupA.average())

    if (nTotal <= 16) {
      var totalComb = 0
      var extremeCount = 0

      fun comb(startIdx: Int, chosen: Int, sumB: Double) {
        if (chosen == nB) {
          totalComb++
          val meanB = sumB / nB
          val meanA = (totalSum - sumB) / nA
          if (abs(meanB - meanA) >= obsDiff - 1e-9) extremeCount++
          return
        }
        val limit = nTotal - (nB - chosen)
        for (i in startIdx..limit) {
          comb(i + 1, chosen + 1, sumB + all[i])
        }
      }

      comb(0, 0, 0.0)
      return (extremeCount.toDouble() / max(1, totalComb)).coerceIn(1.0 / max(1, totalComb), 1.0)
    }

    val rng = Random(4242)
    val perms = 8000
    var extreme = 0
    val indices = IntArray(nTotal) { it }
    repeat(perms) {
      for (i in (nTotal - 1) downTo 1) {
        val j = rng.nextInt(i + 1)
        val tmp = indices[i]
        indices[i] = indices[j]
        indices[j] = tmp
      }
      var sumB = 0.0
      for (k in 0 until nB) sumB += all[indices[k]]
      val meanB = sumB / nB
      val meanA = (totalSum - sumB) / nA
      if (abs(meanB - meanA) >= obsDiff - 1e-9) extreme++
    }
    return ((extreme + 1.0) / (perms + 1.0)).coerceIn(0.0, 1.0)
  }
}
