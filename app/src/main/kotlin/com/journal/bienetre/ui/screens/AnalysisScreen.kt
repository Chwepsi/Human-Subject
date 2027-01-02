package com.journal.bienetre.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.journal.bienetre.analytics.AsymmetricAnalysisReport
import com.journal.bienetre.analytics.AsymmetricFactorProfile
import com.journal.bienetre.analytics.AsymmetricQuadrant
import com.journal.bienetre.analytics.BiasAuditReport
import com.journal.bienetre.analytics.BiasSeverity
import com.journal.bienetre.analytics.CircadianRegularityMetric
import com.journal.bienetre.analytics.CommentLexicalSignal
import com.journal.bienetre.analytics.ConfoundingShift
import com.journal.bienetre.analytics.CumulativeDebtInsight
import com.journal.bienetre.analytics.DayArchetype
import com.journal.bienetre.analytics.DayRescueSimulation
import com.journal.bienetre.analytics.DetectedBias
import com.journal.bienetre.analytics.EffectShape
import com.journal.bienetre.analytics.ExperimentCandidateSuggestion
import com.journal.bienetre.analytics.FactorInfluence
import com.journal.bienetre.analytics.HabitChangePoint
import com.journal.bienetre.analytics.MediationInsight
import com.journal.bienetre.analytics.MilestoneImpactSummary
import com.journal.bienetre.analytics.MultiDayDynamicsReport
import com.journal.bienetre.analytics.NOf1EvaluationResult
import com.journal.bienetre.analytics.NaturalLanguageSection
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ReliabilityTier
import com.journal.bienetre.analytics.ResidualSurpriseReport
import com.journal.bienetre.analytics.SurpriseDay
import com.journal.bienetre.analytics.SynergyInteraction
import com.journal.bienetre.analytics.TabularRegressionReport
import com.journal.bienetre.analytics.TemporalSummary
import com.journal.bienetre.analytics.ThresholdInsight
import com.journal.bienetre.analytics.TradeOffWarning
import com.journal.bienetre.model.AnalysisMilestoneProgress
import com.journal.bienetre.model.CorrelationResult
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object AnalysisTabIndex {
  const val SUMMARY = 0
  const val MODEL = 1
  const val DYNAMICS = 2
  const val N_OF_1_LAB = 3
  const val BIAS = 4
}

private enum class AnalysisSubTab(val label: String) {
  SUMMARY("Résumé"),
  MODEL("Leviers & Modèle"),
  DYNAMICS_SURPRISES("Dynamiques & Surprises"),
  N_OF_1_LAB("Labo N-of-1 & Simu"),
  BIAS_CORRELATIONS("Biais & Corrélations"),
}

@Composable
fun AnalysisScreen(
  uiState: JournalUiState,
  listState: LazyListState = rememberLazyListState(),
  initialSubTabIndex: Int = 0,
  onSubTabChanged: (Int) -> Unit = {},
  onSelectTarget: (String) -> Unit,
  onSelectGoal: (OptimizationGoal) -> Unit,
  onToggleBiasCorrections: () -> Unit,
  onToggleIncludeMediators: () -> Unit,
  onToggleAntiBiasOrder: () -> Unit,
  onLoadDemoData: () -> Unit,
  onOpenDateInJournal: (LocalDate) -> Unit,
  onCreateCriterionFromLexicalSignal: (CommentLexicalSignal) -> Unit,
  onSetSimulatorOverride: (String, String?) -> Unit,
  onClearSimulatorOverrides: () -> Unit,
  onApplyRescueActionToToday: (String, String) -> Unit,
  onStartExperiment: (ExperimentCandidateSuggestion) -> Unit,
  onRecordExperimentAdherence: (String, String, Boolean) -> Unit,
  onDeleteExperiment: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showDemoConfirm by remember { mutableStateOf(false) }
  var selectedSubTab by remember {
    mutableStateOf(
      AnalysisSubTab.entries.getOrElse(initialSubTabIndex) { AnalysisSubTab.SUMMARY }
    )
  }

  LaunchedEffect(initialSubTabIndex) {
    val targetTab = AnalysisSubTab.entries.getOrNull(initialSubTabIndex)
    if (targetTab != null && targetTab != selectedSubTab) {
      selectedSubTab = targetTab
    }
  }

  if (showDemoConfirm) {
    AlertDialog(
      onDismissRequest = { showDemoConfirm = false },
      title = { Text("Explorer 90 jours d'exemple ?") },
      text = {
        Text(
          "Ouvre un Mode démo séparé avec 90 journées réalistes (notes, heures de coucher, sommeil/sport, caféine, contexte et métadonnées) pour tester les analyses sans modifier ni écraser vos vraies données."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showDemoConfirm = false
            onLoadDemoData()
          }
        ) {
          Text("Ouvrir la démo")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDemoConfirm = false }) { Text("Annuler") }
      },
    )
  }

  val report = uiState.regressionReport

  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      AnalysisControlCard(
        targets = uiState.analyzableTargets,
        selectedTargetId = uiState.analysisTargetId,
        goal = uiState.analysisGoal,
        biasCorrectionsEnabled = uiState.applyBiasCorrections,
        includeMediatorsInModel = uiState.includeMediatorsInModel,
        isSummaryMode = selectedSubTab == AnalysisSubTab.SUMMARY,
        report = report,
        milestone = uiState.analysisMilestone,
        isAnalyzing = uiState.isAnalyzing,
        onSelectTarget = onSelectTarget,
        onSelectGoal = onSelectGoal,
        onToggleBiasCorrections = onToggleBiasCorrections,
        onToggleIncludeMediators = onToggleIncludeMediators,
      )
    }

    if (report == null) {
      item {
        Box(
          modifier = Modifier.fillMaxWidth().padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator()
        }
      }
    } else if (report.reliability == ReliabilityTier.INSUFFICIENT) {
      item {
        InsufficientDataCard(
          report = report,
          milestone = uiState.analysisMilestone,
          onRequestDemoData = { showDemoConfirm = true },
        )
      }
      val audit = report.biasAudit
      if (audit != null && audit.detectedBiases.isNotEmpty()) {
        item {
          RigorScoreCard(
            audit = audit,
            antiBiasOrderEnabled = uiState.antiBiasOrderEnabled,
            onToggleAntiBiasOrder = onToggleAntiBiasOrder,
          )
        }
      }
      if (uiState.correlations.isNotEmpty()) {
        item {
          SectionTitle(
            title = "Premières corrélations simples (${uiState.correlations.size})",
            subtitle = "Calculées sur au moins 3 journées communes",
          )
        }
        items(uiState.correlations, key = { "${it.criterionA.id}_${it.criterionB.id}" }) { corr ->
          CorrelationRowCard(result = corr)
        }
      }
    } else {
      item {
        PrimaryScrollableTabRow(
          selectedTabIndex = selectedSubTab.ordinal,
          edgePadding = 0.dp,
          containerColor = MaterialTheme.colorScheme.surface,
        ) {
          AnalysisSubTab.entries.forEach { tab ->
            Tab(
              selected = selectedSubTab == tab,
              onClick = {
                selectedSubTab = tab
                onSubTabChanged(tab.ordinal)
              },
              text = {
                Text(
                  text = tab.label,
                  maxLines = 1,
                  fontWeight = if (selectedSubTab == tab) FontWeight.Bold else FontWeight.Medium,
                )
              },
            )
          }
        }
      }

      when (selectedSubTab) {
        AnalysisSubTab.SUMMARY -> {
          item {
            val plainSummary =
              remember(report) { Sprint3ZeroFrictionLogic.buildPlainAnalysisSummary(report) }
            PlainAnalysisSummaryCard(
              summary = plainSummary,
              onStartChallenge = onStartExperiment,
              onOpenScientificDetail = {
                selectedSubTab = AnalysisSubTab.MODEL
                onSubTabChanged(AnalysisTabIndex.MODEL)
              },
            )
          }
        }

        AnalysisSubTab.MODEL -> {
          item {
            TemporalTrendChartCard(
              criterion = report.targetCriterion,
              summary = report.temporalSummary,
              milestoneImpacts = report.habitEvolutionReport?.milestoneImpacts.orEmpty(),
            )
          }

          if (report.naturalLanguageParagraphs.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Synthèse en langage naturel",
                subtitle = "Interprétation causale, asymétrie et dynamique temporelle",
              )
            }
            items(report.naturalLanguageParagraphs, key = { it.title }) { section ->
              NaturalLanguageSectionCard(section = section)
            }
          }

          report.asymmetricReport?.let { asym ->
            item { AsymmetricMatrixCard(asym = asym) }
          }

          if (report.mediationInsights.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Analyse de médiation (Leviers → Ressentis)",
                subtitle = "Décomposition de l'effet total via vos états internes",
              )
            }
            items(report.mediationInsights, key = { "med_${it.leverCriterion.id}" }) { med ->
              MediationInsightCard(med = med)
            }
          }

          if (report.influences.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Leviers classés par influence",
                subtitle =
                  if (!report.includeMediatorsInModel && report.excludedMediatorCount > 0)
                    "${report.excludedMediatorCount} médiateur(s) isolé(s) · effets propres, J-1 et multi-jours"
                  else if (report.biasCorrectionsEnabled)
                    "Régression Ridge temporelle dé-biaisée"
                  else "Régression Ridge brute",
              )
            }
            items(report.influences, key = { it.featureKey }) { factor ->
              FactorInfluenceCard(factor = factor, goal = report.goal)
            }
          }

          if (report.archetypes.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Archétypes de journée idéale",
                subtitle = "Combinaison optimale du modèle & profils réels de vos meilleures journées",
              )
            }
            items(report.archetypes, key = { it.title }) { archetype ->
              ArchetypeCard(
                archetype = archetype,
                onOpenDate = { dateStr -> onOpenDateInJournal(LocalDate.parse(dateStr)) },
              )
            }
          }
        }

        AnalysisSubTab.DYNAMICS_SURPRISES -> {
          val majorChangePoints =
            report.habitEvolutionReport?.changePoints?.take(2).orEmpty()
          if (majorChangePoints.isNotEmpty()) {
            item {
              HabitChangePointsCard(
                changePoints = majorChangePoints,
                onOpenDate = { dateStr -> onOpenDateInJournal(LocalDate.parse(dateStr)) },
              )
            }
          }

          if (report.thresholdInsights.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Effets de seuil (Falaise / Plateau)",
                subtitle = "Splines à charnière capturant les ruptures non linéaires",
              )
            }
            items(report.thresholdInsights, key = { "thr_${it.criterion.id}" }) { thr ->
              ThresholdCard(thr = thr)
            }
          }

          if (report.synergies.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Synergies & Interactions conditionnelles",
                subtitle = "Paires de leviers qui se conditionnent ou se renforcent mutuellement",
              )
            }
            items(report.synergies, key = { "syn_${it.criterionA.id}_${it.criterionB.id}" }) { syn ->
              SynergyCard(syn = syn)
            }
          }

          report.multiDayDynamics?.let { md ->
            if (md.circadianMetrics.isNotEmpty() || md.cumulativeDebts.isNotEmpty() || md.tradeOffs.isNotEmpty()) {
              item {
                MultiDayDynamicsSectionCard(md = md)
              }
            }
          }

          report.surpriseReport?.let { sr ->
            item {
              SurpriseAndLexicalCard(
                sr = sr,
                onOpenDate = { dateStr -> onOpenDateInJournal(LocalDate.parse(dateStr)) },
                onCreateCriterionFromSignal = onCreateCriterionFromLexicalSignal,
              )
            }
          }
        }

        AnalysisSubTab.N_OF_1_LAB -> {
          report.dayRescueSimulation?.let { sim ->
            item {
              DayRescueSimulatorCard(
                sim = sim,
                criteria = uiState.criteria,
                overrides = uiState.simulatorOverrides,
                onSetOverride = onSetSimulatorOverride,
                onClearOverrides = onClearSimulatorOverrides,
                onApplyActionToToday = onApplyRescueActionToToday,
              )
            }
          }

          item {
            SectionTitle(
              title = "Protocole d'auto-expérimentation N-of-1",
              subtitle = "Défis randomisés 14 j (blocs A/B) & test de permutation exact",
            )
          }

          if (report.experimentEvaluations.isEmpty()) {
            item {
              Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Aucune expérience N-of-1 lancée. Choisissez un défi recommandé ci-dessous pour passer de la corrélation à la preuve causale.",
                  style = MaterialTheme.typography.bodyMedium,
                  modifier = Modifier.padding(16.dp),
                )
              }
            }
          } else {
            items(report.experimentEvaluations, key = { it.experiment.id }) { evalRes ->
              ExperimentEvaluationCard(
                evalRes = evalRes,
                onRecordAdherence = onRecordExperimentAdherence,
                onDelete = onDeleteExperiment,
              )
            }
          }

          if (report.experimentSuggestions.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Expériences recommandées (14 jours)",
                subtitle = "Sélectionnées sur vos leviers les plus influents ou confondus",
              )
            }
            items(report.experimentSuggestions, key = { "sug_${it.leverCriterion.id}" }) { sug ->
              ExperimentSuggestionCard(
                suggestion = sug,
                onStart = { onStartExperiment(sug) },
              )
            }
          }
        }

        AnalysisSubTab.BIAS_CORRELATIONS -> {
          val audit = report.biasAudit
          if (audit != null) {
            item {
              RigorScoreCard(
                audit = audit,
                antiBiasOrderEnabled = uiState.antiBiasOrderEnabled,
                onToggleAntiBiasOrder = onToggleAntiBiasOrder,
              )
            }
            item { ParadataTelemetryCard(audit = audit) }

            if (audit.confoundingShifts.isNotEmpty()) {
              item { ConfoundingShiftsCard(shifts = audit.confoundingShifts) }
            }

            item {
              SectionTitle(
                title = "Biais analysés (${audit.detectedBiases.size})",
                subtitle = "Mesure implicite à partir des paradata et du graphe causal",
              )
            }
            items(audit.detectedBiases, key = { it.id }) { bias ->
              DetectedBiasCard(bias = bias)
            }
          }

          if (uiState.correlations.isNotEmpty()) {
            item {
              SectionTitle(
                title = "Corrélations bivariées de Pearson (${uiState.correlations.size})",
                subtitle = "Liens bruts deux à deux (rôle causal indiqué)",
              )
            }
            items(uiState.correlations, key = { "corr_${it.criterionA.id}_${it.criterionB.id}" }) { corr ->
              CorrelationRowCard(result = corr)
            }
          }
        }
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@Composable
private fun PlainAnalysisSummaryCard(
  summary: com.journal.bienetre.model.AnalysisPlainSummary,
  onStartChallenge: (ExperimentCandidateSuggestion) -> Unit,
  onOpenScientificDetail: () -> Unit,
) {
  val icons = listOf("✨", "🎯", "📈")
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Ce que vos journées montrent",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        summary.sentences.forEachIndexed { index, sentence ->
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(text = icons.getOrElse(index) { "•" })
            Text(
              text = sentence,
              style = MaterialTheme.typography.bodyMedium,
              modifier = Modifier.weight(1f),
            )
          }
        }
        // Lot 2 #6: 1 dedicated line in Summary when a major habit regime shift is recent
        if (!summary.recentChangePointLine.isNullOrBlank()) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
          Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(text = "🔄")
            Text(
              text = summary.recentChangePointLine,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    summary.suggestedChallenge?.let { challenge ->
      Card(
        colors =
          CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
          ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Défi proposé : ${challenge.title}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = challenge.reasonFr,
            style = MaterialTheme.typography.bodySmall,
          )
          Button(
            onClick = { onStartChallenge(challenge) },
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("Lancer ce défi (14 jours)")
          }
        }
      }
    }

    FilledTonalButton(
      onClick = onOpenScientificDetail,
      modifier = Modifier.fillMaxWidth().height(46.dp),
      shape = RoundedCornerShape(12.dp),
    ) {
      Text("Voir le détail scientifique")
    }
  }
}

@Composable
private fun AnalysisControlCard(
  targets: List<Criterion>,
  selectedTargetId: String,
  goal: OptimizationGoal,
  biasCorrectionsEnabled: Boolean,
  includeMediatorsInModel: Boolean,
  isSummaryMode: Boolean,
  report: TabularRegressionReport?,
  milestone: AnalysisMilestoneProgress,
  isAnalyzing: Boolean,
  onSelectTarget: (String) -> Unit,
  onSelectGoal: (OptimizationGoal) -> Unit,
  onToggleBiasCorrections: () -> Unit,
  onToggleIncludeMediators: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isSummaryMode) "Mes tendances" else "Modèle prédictif & Archétypes",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        if (report != null) {
          val badgeColor =
            when (report.reliability) {
              ReliabilityTier.HIGH -> MaterialTheme.colorScheme.primaryContainer
              ReliabilityTier.MODERATE -> MaterialTheme.colorScheme.secondaryContainer
              ReliabilityTier.EXPLORATORY -> MaterialTheme.colorScheme.tertiaryContainer
              ReliabilityTier.INSUFFICIENT -> MaterialTheme.colorScheme.surfaceVariant
            }
          Surface(color = badgeColor, shape = RoundedCornerShape(999.dp)) {
            Text(
              text = report.reliability.labelFr,
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      Text(
        text = "Critère cible à analyser",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(targets, key = { it.id }) { target ->
          FilterChip(
            selected = target.id == selectedTargetId,
            onClick = { onSelectTarget(target.id) },
            label = { Text(target.label) },
          )
        }
      }

      if (!isSummaryMode) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(OptimizationGoal.entries) { option ->
            FilterChip(
              selected = goal == option,
              onClick = { onSelectGoal(option) },
              label = { Text(option.labelFr) },
            )
          }
          item {
            FilterChip(
              selected = biasCorrectionsEnabled,
              onClick = onToggleBiasCorrections,
              label = {
                Text(if (biasCorrectionsEnabled) "Corrigé des biais ✓" else "Modèle brut")
              },
            )
          }
          item {
            FilterChip(
              selected = !includeMediatorsInModel,
              onClick = onToggleIncludeMediators,
              label = {
                Text(if (!includeMediatorsInModel) "Leviers seuls ✓" else "Avec médiateurs")
              },
            )
          }
        }
      }

      if (isAnalyzing) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          CircularProgressIndicator(modifier = Modifier.height(16.dp).width(16.dp), strokeWidth = 2.dp)
          Text(
            text = if (isSummaryMode) "Mise à jour de votre résumé..." else "Recalcul du modèle et de l'audit des biais...",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else if (report != null && report.reliability != ReliabilityTier.INSUFFICIENT) {
        if (!isSummaryMode) {
          val r2Pct = (report.rSquared * 100).roundToInt()
          val rigorPart = report.biasAudit?.let { " · Rigueur ${it.scientificRigorScore}/100" }.orEmpty()
          val rawPart =
            report.rawComparisonRSquared?.let { rawR2 ->
              val rawPct = (rawR2 * 100).roundToInt()
              if (rawPct != r2Pct) " (brut $rawPct %)" else ""
            }.orEmpty()
          Text(
            text = "${report.sampleSize} j · R² $r2Pct %$rawPart$rigorPart",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
        }
        if (milestone.nextTier != null) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = milestone.headlineFr,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
              progress = { milestone.progressFraction },
              modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun RigorScoreCard(
  audit: BiasAuditReport,
  antiBiasOrderEnabled: Boolean,
  onToggleAntiBiasOrder: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Indice de Rigueur Scientifique",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = audit.rigorLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Surface(
          color = MaterialTheme.colorScheme.primary,
          shape = RoundedCornerShape(12.dp),
        ) {
          Text(
            text = "${audit.scientificRigorScore} / 100",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          )
        }
      }

      SubScoreRow("Fraîcheur temps réel", audit.freshnessSubScore)
      SubScoreRow("Attention & différenciation", audit.attentionSubScore)
      SubScoreRow("Continuité (hors trous MNAR)", audit.continuitySubScore)
      SubScoreRow("Ancrages objectifs & protocole", audit.objectiveAnchorsSubScore)

      FilledTonalButton(
        onClick = onToggleAntiBiasOrder,
        modifier = Modifier.fillMaxWidth().height(44.dp),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          if (antiBiasOrderEnabled) "Protocole anti-biais d'ordre : Activé ✓"
          else "Activer le protocole anti-biais d'ordre (saisie)"
        )
      }
      Text(
        text = "Alternance douce Cible ↔ Médiateurs après les faits · ordre figé dès le début de la saisie",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SubScoreRow(label: String, score: Int) {
  Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(text = label, style = MaterialTheme.typography.bodySmall)
      Text(
        text = "$score %",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
      )
    }
    LinearProgressIndicator(
      progress = { (score / 100f).coerceIn(0f, 1f) },
      modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
    )
  }
}

@Composable
private fun ParadataTelemetryCard(audit: BiasAuditReport) {
  val t = audit.telemetry
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Télémétrie implicite des saisies (Paradata)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        StatBox("À temps (≤04h)", "${t.onTimeRatePercent} %", Modifier.weight(1f))
        StatBox(
          "Temps / critère",
          if (t.medianSecondsPerItem > 0.0) String.format(Locale.FRANCE, "%.1f s", t.medianSecondsPerItem) else "—",
          Modifier.weight(1f),
        )
        StatBox(
          "Dispersion heure",
          String.format(Locale.FRANCE, "±%.1fh", t.submissionHourStdHours),
          Modifier.weight(1f),
        )
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        StatBox("Rétro-paires J-1", "${t.batchBackfilledPairsCount}", Modifier.weight(1f))
        StatBox("Saisies plates", "${t.straightlinedEntriesCount}", Modifier.weight(1f))
        StatBox("Ordre anti-biais", "${t.counterbalancedRatePercent} %", Modifier.weight(1f))
      }
    }
  }
}

@Composable
private fun ConfoundingShiftsCard(shifts: List<ConfoundingShift>) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Effets de confusion neutralisés (r brut → β corrigé)",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      shifts.forEach { s ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(text = s.criterionLabel, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (s.mainConfounderLabel != null) {
              Text(
                text = "Facteur tiers lié : ${s.mainConfounderLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Text(
            text = String.format(Locale.FRANCE, "r %+.2f → β %+.2f", s.rawCorrelation, s.debiasedBeta),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
      }
    }
  }
}

@Composable
private fun DetectedBiasCard(bias: DetectedBias) {
  val (badgeBg, badgeFg) =
    when (bias.severity) {
      BiasSeverity.HIGH -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
      BiasSeverity.MODERATE -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
      BiasSeverity.LOW -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = bias.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "${bias.category.labelFr} · ${bias.metricBadge}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Surface(color = badgeBg, shape = RoundedCornerShape(999.dp)) {
          Text(
            text = bias.severity.labelFr,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = badgeFg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      Text(
        text = bias.evidenceText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = "Correction : ${bias.correctionAppliedText}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun InsufficientDataCard(
  report: TabularRegressionReport,
  milestone: AnalysisMilestoneProgress,
  onRequestDemoData: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = milestone.headlineFr,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      LinearProgressIndicator(
        progress = { milestone.progressFraction },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
      )
      Text(
        text = "${milestone.subtitleFr} · Paliers : 7 j (Exploratoire) · 20 j (Modérée) · 50 j (Solide)",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.9f),
      )
      Text(
        text = report.naturalLanguageParagraphs.firstOrNull()?.body ?: "",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
      Button(onClick = onRequestDemoData) {
        Text("Tester avec 90 journées de démonstration")
      }
    }
  }
}

@Composable
private fun TemporalTrendChartCard(
  criterion: Criterion,
  summary: TemporalSummary,
  milestoneImpacts: List<MilestoneImpactSummary> = emptyList(),
) {
  val points = summary.dailySeries
  val primaryColor = MaterialTheme.colorScheme.primary
  val secondaryColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
  val dotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
  val milestoneColor = MaterialTheme.colorScheme.tertiary

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Évolution temporelle",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Courbe lissée 7 j",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      if (points.size >= 2) {
        val parsedPointDates =
          remember(points) {
            points.mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
          }
        val firstEpoch = parsedPointDates.firstOrNull()?.toEpochDay()
        val lastEpoch = parsedPointDates.lastOrNull()?.toEpochDay()
        val milestoneFractions =
          remember(milestoneImpacts, firstEpoch, lastEpoch) {
            if (firstEpoch == null || lastEpoch == null || lastEpoch <= firstEpoch) {
              emptyList()
            } else {
              milestoneImpacts.mapNotNull { imp ->
                val d = runCatching { LocalDate.parse(imp.milestone.date) }.getOrNull() ?: return@mapNotNull null
                val ep = d.toEpochDay()
                if (ep in firstEpoch..lastEpoch) {
                  ((ep - firstEpoch).toFloat() / (lastEpoch - firstEpoch).toFloat()).coerceIn(0f, 1f)
                } else {
                  null
                }
              }
            }
          }

        Canvas(modifier = Modifier.fillMaxWidth().height(130.dp)) {
          val rawVals = points.map { it.rawValue }
          val maVals = points.map { it.movingAverage7d }
          val minY = (rawVals.minOrNull() ?: 0.0) - 0.15
          val maxY = (rawVals.maxOrNull() ?: 1.0) + 0.15
          val spanY = (maxY - minY).coerceAtLeast(0.5)

          val width = size.width
          val height = size.height
          val padY = 12f
          val plotH = (height - 2 * padY).coerceAtLeast(10f)

          fun xFor(idx: Int): Float =
            if (points.size == 1) width / 2f else (idx.toFloat() / (points.size - 1)) * width

          fun yFor(v: Double): Float {
            val norm = ((v - minY) / spanY).toFloat().coerceIn(0f, 1f)
            return padY + (1f - norm) * plotH
          }

          drawLine(
            color = secondaryColor,
            start = Offset(0f, height / 2f),
            end = Offset(width, height / 2f),
            strokeWidth = 1.5f,
          )

          // Lot 2 #6: Vertical milestone markers on the temporal chart
          val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
          milestoneFractions.forEach { frac ->
            val mx = frac * width
            drawLine(
              color = milestoneColor,
              start = Offset(mx, 4f),
              end = Offset(mx, height - 4f),
              strokeWidth = 2.5f,
              pathEffect = dashEffect,
            )
            drawCircle(
              color = milestoneColor,
              radius = 5f,
              center = Offset(mx, 8f),
            )
          }

          val rawPath = Path()
          points.forEachIndexed { idx, pt ->
            val x = xFor(idx)
            val y = yFor(pt.rawValue)
            if (idx == 0) rawPath.moveTo(x, y) else rawPath.lineTo(x, y)
            drawCircle(color = dotColor, radius = 3.5f, center = Offset(x, y))
          }
          drawPath(
            path = rawPath,
            color = secondaryColor,
            style = Stroke(width = 2f, cap = StrokeCap.Round, join = StrokeJoin.Round),
          )

          val maPath = Path()
          maVals.forEachIndexed { idx, v ->
            val x = xFor(idx)
            val y = yFor(v)
            if (idx == 0) maPath.moveTo(x, y) else maPath.lineTo(x, y)
          }
          drawPath(
            path = maPath,
            color = primaryColor,
            style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = points.first().date,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = points.last().date,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      HorizontalDivider()

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        StatBox(
          label = "Moyenne globale",
          value = ValueFormatters.formatNumericPrediction(criterion, summary.overallMean),
          modifier = Modifier.weight(1f),
        )
        StatBox(
          label = "${summary.recentWindowDays} derniers j",
          value = ValueFormatters.formatNumericPrediction(criterion, summary.recentMean),
          modifier = Modifier.weight(1f),
        )
        StatBox(
          label = "Tendance / 30 j",
          value = String.format(Locale.FRANCE, "%+.2f", summary.slopePer30Days),
          modifier = Modifier.weight(1f),
        )
      }

      if (milestoneImpacts.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Jalons (comparaison Avant / Après)",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.tertiary,
          )
          milestoneImpacts.take(3).forEach { imp ->
            Text(
              text = "📍 ${imp.summaryFr}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun HabitChangePointsCard(
  changePoints: List<HabitChangePoint>,
  onOpenDate: (String) -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = "Ruptures d'habitudes détectées",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "Expériences naturelles repérées automatiquement (fenêtre minimale 10 j)",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      changePoints.forEach { cp ->
        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
          shape = RoundedCornerShape(10.dp),
          modifier =
            Modifier.fillMaxWidth()
              .clip(RoundedCornerShape(10.dp))
              .clickable { onOpenDate(cp.changeDate) },
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "🔄 ${cp.summaryFr}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Avant (${cp.beforeDays} j) : ${cp.beforeDisplay} → Après (${cp.afterDays} j) : ${cp.afterDisplay}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
    shape = RoundedCornerShape(10.dp),
    modifier = modifier,
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = value,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun NaturalLanguageSectionCard(section: NaturalLanguageSection) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = section.title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(
        text = section.body,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun ArchetypeCard(
  archetype: DayArchetype,
  onOpenDate: (String) -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (archetype.isModelOptimal) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
          else MaterialTheme.colorScheme.surface
      ),
    border =
      BorderStroke(
        width = if (archetype.isModelOptimal) 1.5.dp else 1.dp,
        color =
          if (archetype.isModelOptimal) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text = archetype.title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = archetype.subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          color = MaterialTheme.colorScheme.primary,
          shape = RoundedCornerShape(999.dp),
        ) {
          Text(
            text = archetype.predictedOrMeanScoreDisplay,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
        Text(
          text = archetype.supportText,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f).padding(start = 8.dp),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }

      HorizontalDivider()

      archetype.traits.forEach { trait ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = trait.criterionLabel,
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "${trait.deltaHint} (moy. ${trait.baselineValueDisplay})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
          ) {
            Text(
              text = trait.targetValueDisplay,
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }

      if (archetype.representativeDate != null) {
        Text(
          text = "Ouvrir la journée exemple (${archetype.representativeDate}) →",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable { onOpenDate(archetype.representativeDate) }
              .padding(vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun FactorInfluenceCard(
  factor: FactorInfluence,
  goal: OptimizationGoal,
) {
  val pctInt = factor.influencePercent.roundToInt().coerceIn(0, 100)
  val effectLabel =
    when (factor.shape) {
      EffectShape.THRESHOLD_CLIFF -> "Seuil / falaise ⚡"
      EffectShape.SWEET_SPOT -> "Zone optimale ◎"
      EffectShape.POSITIVE_LINEAR ->
        if (goal == OptimizationGoal.MAXIMIZE) "Favorise ↑" else "Augmente ↑"
      EffectShape.NEGATIVE_LINEAR ->
        if (goal == OptimizationGoal.MAXIMIZE) "Freine ↓" else "Réduit ↓"
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = factor.displayLabel,
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
              modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
              color =
                if (factor.isLagged || factor.featureOriginTag != "Jour J")
                  MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = factor.featureOriginTag,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "$pctInt %",
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      LinearProgressIndicator(
        progress = { (factor.influencePercent / 100.0).toFloat().coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp)),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "$effectLabel · ${factor.marginalImpactText}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = "Cible : ${factor.recommendedDisplayValue}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
        Text(
          text = "Moy. : ${factor.currentAverageDisplayValue}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun CorrelationRowCard(result: CorrelationResult) {
  val r = result.coefficient
  val absR = abs(r).toFloat().coerceIn(0f, 1f)
  val formattedR = String.format(Locale.FRANCE, "%+.2f", r)
  val direction =
    when {
      r >= 0.65 -> "Corrélation positive forte"
      r >= 0.35 -> "Corrélation positive modérée"
      r <= -0.65 -> "Corrélation négative forte"
      r <= -0.35 -> "Corrélation négative modérée"
      else -> "Lien faible"
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${result.criterionA.label} (${result.criterionA.causalRole.shortBadgeFr}) ↔ ${result.criterionB.label} (${result.criterionB.causalRole.shortBadgeFr})",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = "r = $formattedR",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color =
            if (r >= 0) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.tertiary,
        )
      }

      LinearProgressIndicator(
        progress = { absR },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = direction,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Sur ${result.sharedDays} journées communes",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
  Column(modifier = Modifier.padding(top = 4.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
    )
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun AsymmetricMatrixCard(asym: AsymmetricAnalysisReport) {
  val guardrails = asym.factors.filter { it.quadrant == AsymmetricQuadrant.GUARDRAIL }.take(3)
  val catalysts = asym.factors.filter { it.quadrant == AsymmetricQuadrant.CATALYST }.take(3)
  val duals = asym.factors.filter { it.quadrant == AsymmetricQuadrant.DUAL_LEVER }.take(3)

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(
        text = "Matrice 2×2 : Garde-fous vs Catalyseurs",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      Text(
        text = "Plancher (${asym.floorThresholdLabel} : ${asym.floorEventCount} j) vs Plafond (${asym.ceilingThresholdLabel} : ${asym.ceilingEventCount} j)",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        QuadrantBox(
          title = "🛡 Garde-fous",
          subtitle = "Évitent le crash",
          items = guardrails,
          bg = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.weight(1f),
        )
        QuadrantBox(
          title = "🚀 Catalyseurs",
          subtitle = "Créent les pics",
          items = catalysts,
          bg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.weight(1f),
        )
      }

      if (duals.isNotEmpty()) {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "⭐ Leviers complets (Plancher + Plafond)",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
            )
            duals.forEach { f ->
              Text(
                text = "• ${f.criterion.label} — ${f.lowRiskFloorProbText} | ${f.highPeakCeilingProbText}",
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun QuadrantBox(
  title: String,
  subtitle: String,
  items: List<AsymmetricFactorProfile>,
  bg: androidx.compose.ui.graphics.Color,
  modifier: Modifier = Modifier,
) {
  Surface(color = bg, shape = RoundedCornerShape(10.dp), modifier = modifier) {
    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(text = title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
      Text(text = subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (items.isEmpty()) {
        Text(text = "Aucun net", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      } else {
        items.forEach { f ->
          Text(text = "• ${f.criterion.label}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
          Text(
            text = if (f.quadrant == AsymmetricQuadrant.GUARDRAIL) f.lowRiskFloorProbText else f.highPeakCeilingProbText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun MediationInsightCard(med: MediationInsight) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = med.leverCriterion.label,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(999.dp)) {
          Text(
            text = "${med.mediatedSharePercent.roundToInt()} % via états internes",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
      Text(text = med.summaryFr, style = MaterialTheme.typography.bodySmall)
      med.pathways.take(3).forEach { pw ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(text = "↳ ${pw.mediator.label}", style = MaterialTheme.typography.labelSmall)
          Text(
            text = "${pw.sharePercent.roundToInt()} %",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
    }
  }
}

@Composable
private fun ThresholdCard(thr: ThresholdInsight) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = "${thr.criterion.label} · Seuil à ${thr.knotDisplay}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = RoundedCornerShape(999.dp)) {
          Text(
            text = "-${thr.gcvGainPercent.roundToInt()} % erreur",
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }
      Text(text = thr.summaryFr, style = MaterialTheme.typography.bodySmall)
      Text(
        text = "Sous seuil : ${thr.belowSlopeText}  |  Au-dessus : ${thr.aboveSlopeText}",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun SynergyCard(syn: SynergyInteraction) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = "${syn.criterionA.label} × ${syn.criterionB.label}",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
        )
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(999.dp)) {
          Text(
            text = syn.type.labelFr,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          )
        }
      }
      Text(text = syn.summaryFr, style = MaterialTheme.typography.bodySmall)
    }
  }
}

@Composable
private fun MultiDayDynamicsSectionCard(md: MultiDayDynamicsReport) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(
        text = "Dynamiques multi-jours & Coûts cachés",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )

      md.cumulativeDebts.forEach { d ->
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape = RoundedCornerShape(8.dp)) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(text = d.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
              Text(text = d.currentDebtDisplay, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Text(text = d.summaryFr, style = MaterialTheme.typography.bodySmall)
          }
        }
      }

      md.circadianMetrics.forEach { c ->
        Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape = RoundedCornerShape(8.dp)) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Régularité circadienne · ${c.criterion.label}",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(text = c.summaryFr, style = MaterialTheme.typography.bodySmall)
          }
        }
      }

      md.tradeOffs.forEach { t ->
        Surface(color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f), shape = RoundedCornerShape(8.dp)) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "⚖ Arbitrage : ${t.leverCriterion.label} ↔ ${t.harmedDimension.label}",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(text = t.summaryFr, style = MaterialTheme.typography.bodySmall)
          }
        }
      }
    }
  }
}

@Composable
private fun SurpriseAndLexicalCard(
  sr: ResidualSurpriseReport,
  onOpenDate: (String) -> Unit,
  onCreateCriterionFromSignal: (CommentLexicalSignal) -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text(
        text = "Journées Surprises & Notes libres (${sr.analyzedCommentCount} notes)",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )

      val allSignals = sr.positiveSignals + sr.negativeSignals
      if (allSignals.isNotEmpty()) {
        Text(
          text = "Facteurs cachés repérés dans vos commentaires :",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
        )
        allSignals.forEach { sig ->
          Surface(
            color =
              if (sig.isPositive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
              else MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(10.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = "« ${sig.term} » · ${sig.occurrenceCount} notes (${if (sig.isPositive) "bonus" else "malus"} ${String.format(Locale.FRANCE, "%+.1f σ", sig.meanResidualZ)})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                sig.sampleExcerpts.firstOrNull()?.let { ex ->
                  Text(
                    text = "Ex. : $ex",
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              Spacer(modifier = Modifier.width(8.dp))
              FilledTonalButton(
                onClick = { onCreateCriterionFromSignal(sig) },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.height(36.dp),
              ) {
                Text("+ Suivre", style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }

      val surprises = sr.positiveSurprises.take(2) + sr.negativeSurprises.take(2)
      if (surprises.isNotEmpty()) {
        Text(
          text = "Écarts notables vs prédiction du modèle :",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        surprises.forEach { day ->
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onOpenDate(day.date) }
                .padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "${day.date} · Réel ${day.actualDisplay} vs prévu ${day.predictedDisplay}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color =
                  if (day.isPositiveSurprise) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.error,
              )
              if (day.comment.isNotBlank()) {
                Text(
                  text = day.comment,
                  style = MaterialTheme.typography.bodySmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            Text(
              text = "Ouvrir →",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DayRescueSimulatorCard(
  sim: DayRescueSimulation,
  criteria: List<Criterion>,
  overrides: Map<String, String>,
  onSetOverride: (String, String?) -> Unit,
  onClearOverrides: () -> Unit,
  onApplyActionToToday: (String, String) -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Simulateur « Sauver ma journée »",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Contrefactuel basé sur votre contexte figé d'hier & de la nuit",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (overrides.isNotEmpty()) {
          TextButton(onClick = onClearOverrides) { Text("Réinitialiser") }
        }
      }

      if (sim.frozenContextLabels.isNotEmpty()) {
        Text(
          text = "Contexte connu : ${sim.frozenContextLabels.joinToString(" · ")}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatBox("Prévision de base", sim.baselineDisplay, Modifier.weight(1f))
        StatBox("Avec actions ciblées", sim.simulatedDisplay, Modifier.weight(1f))
      }

      // Interactive "What if today" overrides for top levers
      val leverSimCriteria =
        criteria.filter { it.id in setOf("duree_sport", "cafeine_tardive", "relations", "nourriture") && it.trackingMode != com.journal.bienetre.model.TrackingMode.NONE }
      if (leverSimCriteria.isNotEmpty()) {
        Text(
          text = "Tester une hypothèse pour aujourd'hui :",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(leverSimCriteria, key = { "ov_${it.id}" }) { crit ->
            val testVal =
              when (crit.valueType) {
                CriterionValueType.BOOLEAN -> "0"
                CriterionValueType.DURATION -> "01:00"
                CriterionValueType.SCALE_5 -> "5"
                else -> "1"
              }
            val active = overrides[crit.id] == testVal
            FilterChip(
              selected = active,
              onClick = { onSetOverride(crit.id, if (active) null else testVal) },
              label = {
                Text(
                  when (crit.id) {
                    "cafeine_tardive" -> "0 caféine"
                    "duree_sport" -> "Sport 1h"
                    else -> "${crit.label} = 5/5"
                  }
                )
              },
            )
          }
        }
      }

      sim.topActions.forEach { rec ->
        Surface(
          color = MaterialTheme.colorScheme.surface,
          shape = RoundedCornerShape(10.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "${rec.criterion.label} → ${rec.recommendedDisplay}",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                Text(text = rec.rationaleFr, style = MaterialTheme.typography.bodySmall)
              }
              Spacer(modifier = Modifier.width(8.dp))
              FilledTonalButton(
                onClick = { onApplyActionToToday(rec.criterion.id, rec.rawTargetValue) },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier.height(34.dp),
              ) {
                Text("Appliquer", style = MaterialTheme.typography.labelSmall)
              }
            }
            if (rec.synergyContextNote != null) {
              Text(
                text = rec.synergyContextNote,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun ExperimentEvaluationCard(
  evalRes: NOf1EvaluationResult,
  onRecordAdherence: (String, String, Boolean) -> Unit,
  onDelete: (String) -> Unit,
) {
  val exp = evalRes.experiment
  val today = LocalDate.now()
  val todayAssign = exp.assignmentForDate(today)

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = if (evalRes.isStatisticallyMeaningful) 1.5.dp else 1.dp,
        color =
          if (evalRes.isStatisticallyMeaningful) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(text = exp.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
          val adherenceLabel =
            if (evalRes.verifiedAdherenceDays > 0) {
              "Observance ${evalRes.adherencePercent} % (${evalRes.verifiedAdherenceDays} j)"
            } else {
              "Observance non vérifiée"
            }
          Text(
            text = "${exp.startDate} · ${exp.durationDays} j · $adherenceLabel",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (exp.status == ExperimentStatus.COMPLETED) {
            Spacer(modifier = Modifier.height(4.dp))
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "🏅 Défi terminé",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
        Surface(
          color =
            if (evalRes.isStatisticallyMeaningful) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(999.dp),
        ) {
          val pStr =
            evalRes.exactPermutationPValue?.let { String.format(Locale.FRANCE, "p=%.3f", it) }
              ?: "${evalRes.countA}+${evalRes.countB} j"
          Text(
            text = pStr,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color =
              if (evalRes.isStatisticallyMeaningful) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatBox("Groupe A (${evalRes.countA} j)", evalRes.meanADisplay, Modifier.weight(1f))
        StatBox("Groupe B (${evalRes.countB} j)", evalRes.meanBDisplay, Modifier.weight(1f))
        StatBox("Écart B - A", evalRes.differenceDisplay, Modifier.weight(1f))
      }

      Text(text = evalRes.verdictFr, style = MaterialTheme.typography.bodySmall)

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (todayAssign != null) {
          TextButton(onClick = { onRecordAdherence(exp.id, today.toString(), true) }) {
            Text("Valider protocole aujourd'hui ($todayAssign)")
          }
        } else {
          Spacer(modifier = Modifier.width(4.dp))
        }
        TextButton(onClick = { onDelete(exp.id) }) {
          Text("Supprimer", color = MaterialTheme.colorScheme.error)
        }
      }
    }
  }
}

@Composable
private fun ExperimentSuggestionCard(
  suggestion: ExperimentCandidateSuggestion,
  onStart: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(text = suggestion.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
      Text(
        text = "A : ${suggestion.controlLabelA}  ↔  B : ${suggestion.interventionLabelB}",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
      )
      Text(text = suggestion.reasonFr, style = MaterialTheme.typography.bodySmall)
      Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(42.dp)) {
        Text("Démarrer le protocole 14 jours (A/B)")
      }
    }
  }
}
