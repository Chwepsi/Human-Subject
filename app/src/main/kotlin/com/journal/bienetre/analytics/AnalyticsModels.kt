package com.journal.bienetre.analytics

import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment

enum class ReliabilityTier(val labelFr: String) {
  INSUFFICIENT("Données insuffisantes"),
  EXPLORATORY("Exploratoire"),
  MODERATE("Modérée"),
  HIGH("Solide"),
}

enum class OptimizationGoal(val labelFr: String) {
  MAXIMIZE("Maximiser ↑"),
  MINIMIZE("Minimiser ↓"),
}

enum class EffectShape {
  POSITIVE_LINEAR,
  NEGATIVE_LINEAR,
  SWEET_SPOT,
  THRESHOLD_CLIFF,
}

enum class BiasSeverity(val labelFr: String) {
  LOW("Contrôlé"),
  MODERATE("À surveiller"),
  HIGH("Biais marqué"),
}

enum class BiasCategory(val labelFr: String) {
  PARADATA_SUBMIT("Métadonnées de saisie"),
  PSYCHOMETRIC_SCALE("Psychométrie & échelles"),
  MISSINGNESS_SELECTION("Omission & sélection"),
  CAUSAL_CONFOUNDING("Confusion & causalité"),
}

data class DetectedBias(
  val id: String,
  val title: String,
  val category: BiasCategory,
  val severity: BiasSeverity,
  val metricBadge: String,
  val evidenceText: String,
  val correctionAppliedText: String,
)

data class ConfoundingShift(
  val criterionLabel: String,
  val rawCorrelation: Double,
  val debiasedBeta: Double,
  val mainConfounderLabel: String?,
)

data class ParadataTelemetrySummary(
  val trackedMetadataCount: Int,
  val onTimeRatePercent: Int,
  val medianCompletionSeconds: Double,
  val medianSecondsPerItem: Double,
  val submissionHourStdHours: Double,
  val editedEntriesCount: Int,
  val counterbalancedRatePercent: Int,
  val batchBackfilledPairsCount: Int,
  val straightlinedEntriesCount: Int,
)

data class BiasAuditReport(
  val scientificRigorScore: Int,
  val rigorLabel: String,
  val freshnessSubScore: Int,
  val attentionSubScore: Int,
  val continuitySubScore: Int,
  val objectiveAnchorsSubScore: Int,
  val telemetry: ParadataTelemetrySummary,
  val entryQualityWeights: Map<String, Double>,
  val simultaneousBackfillDates: Set<String>,
  val informativeMissingCriteriaIds: Set<String>,
  val detectedBiases: List<DetectedBias>,
  val confoundingShifts: List<ConfoundingShift>,
)

data class TimePoint(
  val date: String,
  val rawValue: Double,
  val movingAverage7d: Double,
)

data class TemporalSummary(
  val sampleSize: Int,
  val overallMean: Double,
  val recentMean: Double,
  val priorMean: Double,
  val recentWindowDays: Int,
  val slopePer30Days: Double,
  val stdDev: Double,
  val weekdayMean: Double?,
  val weekendMean: Double?,
  val dailySeries: List<TimePoint>,
)

data class FactorInfluence(
  val featureKey: String,
  val criterion: Criterion,
  val displayLabel: String,
  val isLagged: Boolean,
  val categoryValue: String? = null,
  val standardizedBeta: Double,
  val influencePercent: Double,
  val stabilityScore: Double,
  val shape: EffectShape,
  val recommendedDisplayValue: String,
  val currentAverageDisplayValue: String,
  val marginalImpactText: String,
  val sampleCount: Int,
  val featureOriginTag: String = if (isLagged) "Veille J-1" else "Jour J",
)

// --- Pilier 1 : Médiation causale (Leviers -> États internes -> Cible) ---
data class MediatorPathway(
  val mediator: Criterion,
  val alphaLeverToMediator: Double,
  val gammaMediatorToOutcome: Double,
  val indirectEffect: Double,
  val sharePercent: Double,
  val isNegligible: Boolean,
)

data class MediationInsight(
  val leverCriterion: Criterion,
  val totalEffectDisplay: String,
  val directSharePercent: Double,
  val mediatedSharePercent: Double,
  val pathways: List<MediatorPathway>,
  val nonImpactedMediators: List<Criterion>,
  val summaryFr: String,
)

// --- Pilier 2 : Modélisation asymétrique (Garde-fous vs Catalyseurs) ---
enum class AsymmetricQuadrant(val labelFr: String, val shortHintFr: String) {
  GUARDRAIL("Garde-fou", "Protège contre les mauvaises journées"),
  CATALYST("Catalyseur", "Propulse vers les journées d'exception"),
  DUAL_LEVER("Levier complet", "Protège le plancher ET pousse le plafond"),
  LOW_IMPACT("Impact neutre", "Effet asymétrique limité"),
}

data class AsymmetricFactorProfile(
  val featureKey: String,
  val criterion: Criterion,
  val displayLabel: String,
  val floorProtectionStrength: Double,
  val ceilingBoostStrength: Double,
  val floorBetaSign: Double,
  val ceilingBetaSign: Double,
  val quadrant: AsymmetricQuadrant,
  val lowRiskFloorProbText: String,
  val highPeakCeilingProbText: String,
  val actionableHintFr: String,
)

data class AsymmetricAnalysisReport(
  val floorThresholdLabel: String,
  val ceilingThresholdLabel: String,
  val floorEventCount: Int,
  val ceilingEventCount: Int,
  val factors: List<AsymmetricFactorProfile>,
)

// --- Pilier 3 : Seuils (Splines à charnière) & Synergies (Interactions) ---
data class ThresholdInsight(
  val criterion: Criterion,
  val knotRawValue: Double,
  val knotDisplay: String,
  val belowSlopeText: String,
  val aboveSlopeText: String,
  val gcvGainPercent: Double,
  val summaryFr: String,
)

enum class SynergyType(val labelFr: String) {
  PREREQUISITE("Condition préalable"),
  AMPLIFIER("Synergie amplificatrice"),
  ANTAGONIST("Effet tampon / compensation"),
}

data class SynergyInteraction(
  val criterionA: Criterion,
  val criterionB: Criterion,
  val type: SynergyType,
  val interactionBeta: Double,
  val stabilityScore: Double,
  val bestComboLabel: String,
  val bestComboMeanDisplay: String,
  val riskyComboLabel: String,
  val riskyComboMeanDisplay: String,
  val summaryFr: String,
)

// --- Pilier 4 : Dynamiques multi-jours, Irrégularité circadienne & Coûts cachés ---
data class CircadianRegularityMetric(
  val criterion: Criterion,
  val meanAbsDeviationHours: Double,
  val weekendShiftHours: Double,
  val betaOnTarget: Double,
  val summaryFr: String,
)

data class CumulativeDebtInsight(
  val key: String,
  val criterion: Criterion,
  val title: String,
  val windowDays: Int,
  val betaOnTarget: Double,
  val currentDebtDisplay: String,
  val summaryFr: String,
)

data class TradeOffWarning(
  val leverCriterion: Criterion,
  val benefitedTargetLabel: String,
  val harmedDimension: Criterion,
  val lagDays: Int,
  val positiveBeta: Double,
  val negativeEffectOnHarmed: Double,
  val summaryFr: String,
)

data class MultiDayDynamicsReport(
  val circadianMetrics: List<CircadianRegularityMetric>,
  val cumulativeDebts: List<CumulativeDebtInsight>,
  val tradeOffs: List<TradeOffWarning>,
)

// --- Pilier 5 : Journées Surprises & Scoring lexical des commentaires ---
data class SurpriseDay(
  val date: String,
  val actualValue: Double,
  val predictedValue: Double,
  val residualZ: Double,
  val actualDisplay: String,
  val predictedDisplay: String,
  val comment: String,
  val isPositiveSurprise: Boolean,
)

data class CommentLexicalSignal(
  val term: String,
  val logOddsResidualScore: Double,
  val occurrenceCount: Int,
  val meanResidualZ: Double,
  val isPositive: Boolean,
  val sampleExcerpts: List<String>,
  val suggestedCriterionLabel: String,
  val suggestedValueType: CriterionValueType,
)

data class ResidualSurpriseReport(
  val positiveSurprises: List<SurpriseDay>,
  val negativeSurprises: List<SurpriseDay>,
  val positiveSignals: List<CommentLexicalSignal>,
  val negativeSignals: List<CommentLexicalSignal>,
  val analyzedCommentCount: Int,
)

// --- Pilier 6 : Simulateur contrefactuel & Protocole N-of-1 ---
data class RescueActionRecommendation(
  val criterion: Criterion,
  val recommendedDisplay: String,
  val rawTargetValue: String,
  val deltaTargetValue: Double,
  val synergyContextNote: String?,
  val rationaleFr: String,
)

data class DayRescueSimulation(
  val dateIso: String,
  val frozenContextLabels: List<String>,
  val baselinePredictedScore: Double,
  val simulatedPredictedScore: Double,
  val baselineDisplay: String,
  val simulatedDisplay: String,
  val topActions: List<RescueActionRecommendation>,
)

data class ExperimentCandidateSuggestion(
  val leverCriterion: Criterion,
  val title: String,
  val controlLabelA: String,
  val interventionLabelB: String,
  val interventionRawValueB: String,
  val controlRawValueA: String,
  val outcomeLagDays: Int,
  val reasonFr: String,
)

data class NOf1EvaluationResult(
  val experiment: NOf1Experiment,
  val leverLabel: String,
  val targetLabel: String,
  val countA: Int,
  val countB: Int,
  val meanA: Double?,
  val meanB: Double?,
  val meanADisplay: String,
  val meanBDisplay: String,
  val differenceDisplay: String,
  val adherencePercent: Int,
  val exactPermutationPValue: Double?,
  val causalConfidencePercent: Int,
  val isStatisticallyMeaningful: Boolean,
  val verdictFr: String,
  val verifiedAdherenceDays: Int = 0,
  val washoutExcludedDays: Int = 0,
  val completeBlocksCount: Int = 0,
)

data class ArchetypeTargetItem(
  val criterionLabel: String,
  val targetValueDisplay: String,
  val baselineValueDisplay: String,
  val deltaHint: String,
)

data class DayArchetype(
  val title: String,
  val subtitle: String,
  val isModelOptimal: Boolean,
  val predictedOrMeanScoreDisplay: String,
  val supportText: String,
  val representativeDate: String?,
  val traits: List<ArchetypeTargetItem>,
)

data class NaturalLanguageSection(
  val title: String,
  val body: String,
)

data class HabitEvolutionSummary(
  val criterion: Criterion,
  val observedDays: Int,
  val recent30dMean: Double,
  val priorMean: Double,
  val recent30dDisplay: String,
  val priorDisplay: String,
  val deltaText: String,
  val regularityDisplay: String,
)

data class HabitChangePoint(
  val criterion: Criterion,
  val changeDate: String,
  val beforeDays: Int,
  val afterDays: Int,
  val beforeMean: Double,
  val afterMean: Double,
  val beforeDisplay: String,
  val afterDisplay: String,
  val effectSizeD: Double,
  val tStatistic: Double,
  val targetCriterion: Criterion?,
  val associatedTargetDelta: Double?,
  val associatedTargetDeltaDisplay: String?,
  val isRecent: Boolean,
  val summaryFr: String,
)

data class MilestoneImpactSummary(
  val milestone: LifeMilestone,
  val targetCriterion: Criterion,
  val beforeDays: Int,
  val afterDays: Int,
  val beforeMean: Double?,
  val afterMean: Double?,
  val beforeDisplay: String?,
  val afterDisplay: String?,
  val deltaValue: Double?,
  val deltaDisplay: String?,
  val levelShiftIts: Double?,
  val summaryFr: String,
)

data class HabitEvolutionReport(
  val habitSummaries: List<HabitEvolutionSummary> = emptyList(),
  val changePoints: List<HabitChangePoint> = emptyList(),
  val milestoneImpacts: List<MilestoneImpactSummary> = emptyList(),
)

data class TabularRegressionReport(
  val targetCriterion: Criterion,
  val goal: OptimizationGoal,
  val reliability: ReliabilityTier,
  val sampleSize: Int,
  val rSquared: Double,
  val adjustedRSquared: Double,
  val selectedLambda: Double,
  val autocorrelationBeta: Double?,
  val temporalSummary: TemporalSummary,
  val influences: List<FactorInfluence>,
  val archetypes: List<DayArchetype>,
  val naturalLanguageParagraphs: List<NaturalLanguageSection>,
  val biasCorrectionsEnabled: Boolean = true,
  val biasAudit: BiasAuditReport? = null,
  val rawComparisonRSquared: Double? = null,
  val includeMediatorsInModel: Boolean = false,
  val excludedMediatorCount: Int = 0,
  val mediationInsights: List<MediationInsight> = emptyList(),
  val asymmetricReport: AsymmetricAnalysisReport? = null,
  val thresholdInsights: List<ThresholdInsight> = emptyList(),
  val synergies: List<SynergyInteraction> = emptyList(),
  val multiDayDynamics: MultiDayDynamicsReport? = null,
  val surpriseReport: ResidualSurpriseReport? = null,
  val dayRescueSimulation: DayRescueSimulation? = null,
  val experimentSuggestions: List<ExperimentCandidateSuggestion> = emptyList(),
  val experimentEvaluations: List<NOf1EvaluationResult> = emptyList(),
  val habitEvolutionReport: HabitEvolutionReport? = null,
)
