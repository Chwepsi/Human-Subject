package com.journal.bienetre.analytics

import com.journal.bienetre.model.CorrelationResult
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.ValueFormatters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Deterministic rule-based Natural Language Generation (NLG) engine converting tabular Ridge
 * regression diagnostics, temporal trends, lagged J-1 effects, and day archetypes into clear,
 * actionable French prose.
 */
object NaturalLanguageInsightEngine {
  fun generate(report: TabularRegressionReport): List<NaturalLanguageSection> {
    val target = report.targetCriterion
    val targetName = target.label
    val summary = report.temporalSummary

    if (report.reliability == ReliabilityTier.INSUFFICIENT || summary.sampleSize < 7) {
      val missing = (7 - summary.sampleSize).coerceAtLeast(1)
      return listOf(
        NaturalLanguageSection(
          title = "Analyse en attente de données",
          body =
            "Vous disposez actuellement de ${summary.sampleSize} journée(s) renseignée(s) pour « $targetName ». " +
              "Enregistrez encore $missing journée(s) variée(s) (ou chargez le jeu de démonstration de 90 jours dans l'onglet Réglages) " +
              "pour activer le modèle de régression temporelle, le classement d'influence et les archétypes de journée idéale.",
        )
      )
    }

    val sections = mutableListOf<NaturalLanguageSection>()

    // 1. Tendance & dynamique temporelle
    val meanDisplay = ValueFormatters.formatNumericPrediction(target, summary.overallMean)
    val recentDisplay = ValueFormatters.formatNumericPrediction(target, summary.recentMean)
    val deltaRecent = summary.recentMean - summary.priorMean
    val dEffect = if (summary.stdDev > 1e-6) deltaRecent / summary.stdDev else 0.0

    val trendPhrase =
      when {
        dEffect >= 0.45 ->
          "en nette progression sur les ${summary.recentWindowDays} derniers jours ($recentDisplay en moyenne contre $meanDisplay sur l'ensemble de la période)"
        dEffect >= 0.18 ->
          "en légère hausse récemment ($recentDisplay sur les ${summary.recentWindowDays} derniers jours, moyenne globale : $meanDisplay)"
        dEffect <= -0.45 ->
          "en recul marqué récemment ($recentDisplay sur les ${summary.recentWindowDays} derniers jours contre $meanDisplay globalement)"
        dEffect <= -0.18 ->
          "en léger repli sur les ${summary.recentWindowDays} derniers jours ($recentDisplay contre $meanDisplay globalement)"
        else ->
          "globalement stable dans le temps autour de $meanDisplay (moyenne récente : $recentDisplay)"
      }

    val slopePer30 = summary.slopePer30Days
    val slopeNote =
      if (abs(slopePer30) >= 0.12 * summary.stdDev && target.valueType != CriterionValueType.TIME_OF_DAY) {
        val dir = if (slopePer30 > 0) "hausse" else "baisse"
        val mag = String.format(Locale.FRANCE, "%.2f", abs(slopePer30))
        " La dérive tendancielle est estimée à $mag point(s)/unité de $dir par mois."
      } else {
        ""
      }

    val variabilityNote =
      if (target.valueType == CriterionValueType.SCALE_5) {
        when {
          summary.stdDev < 0.45 -> " Vos journées sont très régulières d'un jour à l'autre."
          summary.stdDev > 1.0 -> " L'amplitude de variation d'un jour à l'autre est importante, ce qui offre de bons leviers d'optimisation."
          else -> ""
        }
      } else {
        ""
      }

    val weekendNote =
      if (summary.weekdayMean != null && summary.weekendMean != null && summary.stdDev > 1e-6) {
        val diffWe = summary.weekendMean - summary.weekdayMean
        if (abs(diffWe) >= 0.25 * summary.stdDev) {
          val weDisp = ValueFormatters.formatNumericPrediction(target, summary.weekendMean)
          val wdDisp = ValueFormatters.formatNumericPrediction(target, summary.weekdayMean)
          val comp = if (diffWe > 0) "plus favorable" else "plus bas"
          " On observe également un effet week-end : « $targetName » est $comp le week-end ($weDisp) qu'en semaine ($wdDisp)."
        } else {
          ""
        }
      } else {
        ""
      }

    sections.add(
      NaturalLanguageSection(
        title = "Tendance & dynamique temporelle",
        body = "Sur ${summary.sampleSize} journées analysées, « $targetName » est $trendPhrase.$slopeNote$variabilityNote$weekendNote",
      )
    )

    // 2. Facteurs clés par ordre d'influence (Jour J)
    val sameDayTop = report.influences.filter { !it.isLagged }.take(3)
    if (sameDayTop.isNotEmpty()) {
      val goalVerb = if (report.goal == OptimizationGoal.MAXIMIZE) "maximiser" else "minimiser"
      val phrases =
        sameDayTop.mapIndexed { index, inf ->
          val rankLabel =
            when (index) {
              0 -> "En tête (${inf.influencePercent.roundToInt()} % d'influence)"
              1 -> "En deuxième position (${inf.influencePercent.roundToInt()} %)"
              else -> "Ensuite (${inf.influencePercent.roundToInt()} %)"
            }
          when (inf.shape) {
            EffectShape.THRESHOLD_CLIFF ->
              "$rankLabel, « ${inf.criterion.label} » suit un effet de seuil autour de ${inf.recommendedDisplayValue} (${inf.marginalImpactText})."
            EffectShape.SWEET_SPOT ->
              "$rankLabel, « ${inf.criterion.label} » suit une courbe en cloche avec une zone optimale ${inf.recommendedDisplayValue} (votre moyenne actuelle est de ${inf.currentAverageDisplayValue})."
            EffectShape.POSITIVE_LINEAR ->
              if (inf.criterion.valueType == CriterionValueType.TEXT && inf.categoryValue != null) {
                "$rankLabel, le contexte « ${inf.categoryValue} » est associé à un niveau plus élevé de « $targetName » (${inf.marginalImpactText})."
              } else {
                "$rankLabel, « ${inf.criterion.label} » tire nettement « $targetName » vers le haut (${inf.marginalImpactText}) ; viser ${inf.recommendedDisplayValue} pour $goalVerb l'objectif."
              }
            EffectShape.NEGATIVE_LINEAR ->
              if (inf.criterion.valueType == CriterionValueType.TEXT && inf.categoryValue != null) {
                "$rankLabel, le contexte « ${inf.categoryValue} » tend à réduire « $targetName » (${inf.marginalImpactText})."
              } else {
                "$rankLabel, une hausse de « ${inf.criterion.label} » est associée à une baisse de « $targetName » (${inf.marginalImpactText}) ; privilégier ${inf.recommendedDisplayValue}."
              }
          }
        }
      val rolePrefix =
        if (!report.includeMediatorsInModel && report.excludedMediatorCount > 0) {
          "Sur les seuls leviers actionnables (${report.excludedMediatorCount} médiateurs internes isolés) : "
        } else ""
      sections.add(
        NaturalLanguageSection(
          title = "Leviers principaux par ordre d'influence",
          body = rolePrefix + phrases.joinToString(" "),
        )
      )
    }

    // 2b. Médiation & Asymétrie Garde-fous / Catalyseurs & Dynamiques avancées
    val advancedParts = mutableListOf<String>()
    report.mediationInsights.firstOrNull()?.let { med ->
      advancedParts.add(med.summaryFr)
    }
    report.asymmetricReport?.let { asym ->
      val guard = asym.factors.firstOrNull { it.quadrant == AsymmetricQuadrant.GUARDRAIL }
      val cat = asym.factors.firstOrNull { it.quadrant == AsymmetricQuadrant.CATALYST }
      if (guard != null) {
        advancedParts.add("Garde-fou prioritaire : « ${guard.criterion.label} » (${guard.lowRiskFloorProbText}).")
      }
      if (cat != null) {
        advancedParts.add("Catalyseur de pic : « ${cat.criterion.label} » (${cat.highPeakCeilingProbText}).")
      }
    }
    report.thresholdInsights.firstOrNull()?.let { thr ->
      advancedParts.add(thr.summaryFr)
    }
    report.synergies.firstOrNull()?.let { syn ->
      advancedParts.add(syn.summaryFr)
    }
    report.multiDayDynamics?.tradeOffs?.firstOrNull()?.let { to ->
      advancedParts.add(to.summaryFr)
    }
    val topPosLex = report.surpriseReport?.positiveSignals?.firstOrNull()
    val topNegLex = report.surpriseReport?.negativeSignals?.firstOrNull()
    if (topPosLex != null || topNegLex != null) {
      val hints =
        listOfNotNull(
          topPosLex?.let { "« ${it.term} » (+, ${it.occurrenceCount} notes)" },
          topNegLex?.let { "« ${it.term} » (-, ${it.occurrenceCount} notes)" },
        ).joinToString(" et ")
      advancedParts.add("Piste cachée dans vos notes libres : $hints apparaissent dans vos journées surprises.")
    }
    if (advancedParts.isNotEmpty()) {
      sections.add(
        NaturalLanguageSection(
          title = "Mécanismes causaux, seuils & pistes cachées",
          body = advancedParts.joinToString(" "),
        )
      )
    }

    // 3. Effets décalés de la veille (J-1 -> J)
    val laggedTop = report.influences.filter { it.isLagged && it.influencePercent >= 5.0 }.take(2)
    val arBeta = report.autocorrelationBeta
    if (laggedTop.isNotEmpty() || (arBeta != null && abs(arBeta) >= 0.15)) {
      val parts = mutableListOf<String>()
      for (lag in laggedTop) {
        val dir =
          when (lag.shape) {
            EffectShape.POSITIVE_LINEAR -> "améliore le lendemain"
            EffectShape.NEGATIVE_LINEAR -> "pénalise le lendemain"
            EffectShape.SWEET_SPOT -> "présente un optimum pour le lendemain"
            EffectShape.THRESHOLD_CLIFF -> "crée un effet de seuil le lendemain"
          }
        parts.add(
          "« ${lag.criterion.label} » de la veille (J-1) $dir (${lag.influencePercent.roundToInt()} % d'influence, ${lag.marginalImpactText} ; repère : ${lag.recommendedDisplayValue})."
        )
      }
      if (arBeta != null && abs(arBeta) >= 0.15) {
        if (arBeta > 0) {
          parts.add("On note une inertie positive d'un jour sur l'autre : les bonnes journées ont tendance à se prolonger le lendemain.")
        } else {
          parts.add("On observe un léger effet de rebond d'un jour sur l'autre (alternance après une journée intense).")
        }
      }
      sections.add(
        NaturalLanguageSection(
          title = "Effets temporels & influence de la veille (J-1 → J)",
          body = parts.joinToString(" "),
        )
      )
    }

    // 4. Portrait des archétypes & fiabilité
    val r2Pct = (report.rSquared * 100.0).roundToInt()
    val optimal = report.archetypes.firstOrNull { it.isModelOptimal }
    val realClusters = report.archetypes.filter { !it.isModelOptimal }
    val archParts = mutableListOf<String>()
    if (optimal != null && optimal.traits.isNotEmpty()) {
      val recipe =
        optimal.traits.take(4).joinToString(", ") { "${it.criterionLabel} (${it.targetValueDisplay})" }
      archParts.add(
        "D'après la régression temporelle, votre journée idéale combine : $recipe (${optimal.predictedOrMeanScoreDisplay})."
      )
    }
    if (realClusters.size >= 2) {
      archParts.add(
        "Dans vos données réelles, ${realClusters.size} archétypes distincts émergent parmi vos meilleures journées : " +
          realClusters.joinToString(" ; ") { "${it.title} (${it.predictedOrMeanScoreDisplay})" } +
          "."
      )
    } else if (realClusters.size == 1) {
      val only = realClusters.first()
      archParts.add("Votre profil observé de meilleure journée (${only.predictedOrMeanScoreDisplay}) s'appuie sur la journée type du ${only.representativeDate ?: "journal"}.")
    }

    val tierComment =
      when (report.reliability) {
        ReliabilityTier.EXPLORATORY ->
          "Fiabilité exploratoire ($r2Pct % de variance expliquée sur ${report.sampleSize} jours) : les tendances se confirmeront vers 30 à 50 entrées."
        ReliabilityTier.MODERATE ->
          "Fiabilité modérée ($r2Pct % de variance expliquée sur ${report.sampleSize} jours, λ=${report.selectedLambda})."
        ReliabilityTier.HIGH ->
          "Modèle solide ($r2Pct % de variance expliquée sur ${report.sampleSize} jours, pondération temporelle active)."
        ReliabilityTier.INSUFFICIENT -> ""
      }
    archParts.add(tierComment)

    sections.add(
      NaturalLanguageSection(
        title = "Archétypes de journée idéale & fiabilité",
        body = archParts.joinToString(" "),
      )
    )

    val audit = report.biasAudit
    if (audit != null) {
      val topAlert =
        audit.detectedBiases.firstOrNull {
          it.severity == BiasSeverity.HIGH || it.severity == BiasSeverity.MODERATE
        }
      val biasSummary =
        buildString {
          append(
            "Indice de rigueur scientifique : ${audit.scientificRigorScore} / 100 (${audit.rigorLabel.lowercase(Locale.FRENCH)})."
          )
          if (topAlert != null) {
            append(" Principal point de vigilance : ${topAlert.title.lowercase(Locale.FRENCH)} (${topAlert.metricBadge}).")
          } else {
            append(" Aucun biais méthodologique majeur détecté sur la période.")
          }
          if (report.biasCorrectionsEnabled) {
            append(" Les pondérations de qualité par saisie, contrôles horaires/délai et filtres J-1 sont actifs.")
          } else {
            append(" Mode brut actif : les corrections de biais sont temporairement désactivées.")
          }
        }
      sections.add(
        NaturalLanguageSection(
          title = "Rigueur scientifique & biais implicites",
          body = biasSummary,
        )
      )
    }

    return sections
  }

  /**
   * M5: Generates a single concise insight sentence for the post-save closure card, linking the
   * daily entry directly to what the data reveals so far.
   */
  fun generateClosureInsight(
    criteria: List<Criterion>,
    entries: Collection<DailyEntry>,
    report: TabularRegressionReport?,
    correlations: List<CorrelationResult>,
    targetCriterionId: String = "satisfaction",
  ): String {
    if (report != null && report.reliability != ReliabilityTier.INSUFFICIENT) {
      report.thresholdInsights.firstOrNull()?.let { thr ->
        return thr.summaryFr
      }
      report.influences.firstOrNull()?.let { inf ->
        val targetLabel = report.targetCriterion.label
        return when (inf.shape) {
          EffectShape.THRESHOLD_CLIFF ->
            "« ${inf.criterion.label} » montre un effet de seuil autour de ${inf.recommendedDisplayValue} sur « $targetLabel » (${inf.marginalImpactText})."
          EffectShape.SWEET_SPOT ->
            "Votre zone optimale pour « ${inf.criterion.label} » se situe vers ${inf.recommendedDisplayValue} pour soutenir « $targetLabel »."
          EffectShape.POSITIVE_LINEAR ->
            if (inf.criterion.valueType == CriterionValueType.TEXT && inf.categoryValue != null) {
              "Le contexte « ${inf.categoryValue} » est associé à un meilleur niveau de « $targetLabel » (${inf.marginalImpactText})."
            } else {
              "Les jours où « ${inf.criterion.label} » approche ${inf.recommendedDisplayValue}, « $targetLabel » est en moyenne plus élevé (${inf.marginalImpactText})."
            }
          EffectShape.NEGATIVE_LINEAR ->
            if (inf.criterion.valueType == CriterionValueType.TEXT && inf.categoryValue != null) {
              "Le contexte « ${inf.categoryValue} » tend à réduire « $targetLabel » (${inf.marginalImpactText})."
            } else {
              "Limiter « ${inf.criterion.label} » (repère : ${inf.recommendedDisplayValue}) favorise « $targetLabel » (${inf.marginalImpactText})."
            }
        }
      }
      report.synergies.firstOrNull()?.let { syn ->
        return syn.summaryFr
      }
      report.naturalLanguageParagraphs.firstOrNull()?.body?.let { body ->
        val firstSentence = body.substringBefore(". ").trim()
        if (firstSentence.isNotEmpty()) {
          return if (firstSentence.endsWith(".")) firstSentence else "$firstSentence."
        }
      }
    }

    val bestCorr =
      correlations.firstOrNull {
        it.criterionA.id == targetCriterionId || it.criterionB.id == targetCriterionId
      } ?: correlations.firstOrNull()
    if (bestCorr != null) {
      val (target, other) =
        if (bestCorr.criterionB.id == targetCriterionId) bestCorr.criterionB to bestCorr.criterionA
        else bestCorr.criterionA to bestCorr.criterionB
      val direction = if (bestCorr.coefficient >= 0) "évolue dans le même sens que" else "évolue à l'inverse de"
      val rStr = String.format(Locale.FRANCE, "%+.2f", bestCorr.coefficient)
      return "Première tendance sur ${bestCorr.sharedDays} j : « ${other.label} » $direction « ${target.label} » (r = $rStr)."
    }

    val targetCrit =
      criteria.firstOrNull { it.id == targetCriterionId }
        ?: criteria.firstOrNull { it.valueType.isQuantitative }
    val countForTarget =
      if (targetCrit != null) {
        entries.count {
          val raw = it.values[targetCrit.id]
          !raw.isNullOrBlank() && !ValueFormatters.isUnknownMarker(raw)
        }
      } else entries.size
    val milestone = Sprint2RegularityLogic.computeAnalysisMilestone(countForTarget)
    return "${milestone.headlineFr}."
  }
}
