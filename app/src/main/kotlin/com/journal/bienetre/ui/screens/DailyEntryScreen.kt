package com.journal.bienetre.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journal.bienetre.data.PassiveCapabilitiesStatus
import com.journal.bienetre.data.PassiveCollectorManager
import com.journal.bienetre.model.AnalysisMilestoneProgress
import com.journal.bienetre.model.CatchUpBannerState
import com.journal.bienetre.model.CompletedQuestBadge
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.DailyQuestState
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.ObjectiveQuickFillHints
import com.journal.bienetre.model.PassiveValueSuggestion
import com.journal.bienetre.model.QuickValuePreset
import com.journal.bienetre.model.SaveClosureSnapshot
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.TimeDurationSmartDefault
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.components.JournalDatePickerDialog
import com.journal.bienetre.ui.components.JournalTimePickerDialog
import com.journal.bienetre.ui.components.performConfirmHaptic
import com.journal.bienetre.ui.components.performRejectHaptic
import com.journal.bienetre.ui.components.performSelectionHaptic
import com.journal.bienetre.ui.theme.scoreContainerColor
import com.journal.bienetre.ui.theme.scoreOnContainerColor
import com.journal.bienetre.ui.theme.themedScoreOnSoftBackgroundColor
import com.journal.bienetre.ui.theme.themedScoreSoftBackgroundColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val frenchDateFormatter =
  DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.FRENCH)

private val compactDateFormatter =
  DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH)

private val MicIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "Mic",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  )
    .apply {
      path(fill = SolidColor(Color.Black)) {
        moveTo(12f, 14f)
        curveTo(13.66f, 14f, 15f, 12.66f, 15f, 11f)
        verticalLineTo(5f)
        curveTo(15f, 3.34f, 13.66f, 2f, 12f, 2f)
        curveTo(10.34f, 2f, 9f, 3.34f, 9f, 5f)
        verticalLineTo(11f)
        curveTo(9f, 12.66f, 10.34f, 14f, 12f, 14f)
        close()
        moveTo(17.3f, 11f)
        curveTo(17.3f, 14f, 14.76f, 16.1f, 12f, 16.1f)
        curveTo(9.24f, 16.1f, 6.7f, 14f, 6.7f, 11f)
        horizontalLineTo(5f)
        curveTo(5f, 14.41f, 7.72f, 17.23f, 11f, 17.72f)
        verticalLineTo(21f)
        horizontalLineTo(13f)
        verticalLineTo(17.72f)
        curveTo(16.28f, 17.23f, 19f, 14.41f, 19f, 11f)
        horizontalLineTo(17.3f)
        close()
      }
    }
    .build()
}

private val SensorsTuneIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "SensorsTune",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  )
    .apply {
      path(fill = SolidColor(Color.Black)) {
        // Top slider
        moveTo(3f, 17f)
        verticalLineTo(19f)
        horizontalLineTo(9f)
        verticalLineTo(17f)
        horizontalLineTo(3f)
        close()
        moveTo(3f, 5f)
        verticalLineTo(7f)
        horizontalLineTo(13f)
        verticalLineTo(5f)
        horizontalLineTo(3f)
        close()
        moveTo(13f, 21f)
        verticalLineTo(19f)
        horizontalLineTo(21f)
        verticalLineTo(17f)
        horizontalLineTo(13f)
        verticalLineTo(15f)
        horizontalLineTo(11f)
        verticalLineTo(21f)
        horizontalLineTo(13f)
        close()
        moveTo(7f, 9f)
        verticalLineTo(11f)
        horizontalLineTo(3f)
        verticalLineTo(13f)
        horizontalLineTo(7f)
        verticalLineTo(15f)
        horizontalLineTo(9f)
        verticalLineTo(9f)
        horizontalLineTo(7f)
        close()
        moveTo(21f, 13f)
        verticalLineTo(11f)
        horizontalLineTo(11f)
        verticalLineTo(13f)
        horizontalLineTo(21f)
        close()
        moveTo(15f, 9f)
        horizontalLineTo(17f)
        verticalLineTo(7f)
        horizontalLineTo(21f)
        verticalLineTo(5f)
        horizontalLineTo(17f)
        verticalLineTo(3f)
        horizontalLineTo(15f)
        verticalLineTo(9f)
        close()
      }
    }
    .build()
}

@Composable
fun DailyEntryScreen(
  uiState: JournalUiState,
  listState: LazyListState = rememberLazyListState(),
  onPreviousDay: () -> Unit,
  onNextDay: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onToggleDiscreteValue: (String, String) -> Unit,
  onSetRawValue: (String, String) -> Unit,
  onClearValue: (String) -> Unit,
  onSetComment: (String) -> Unit,
  onToggleAtypical: () -> Unit = {},
  onFlagMissingRequired: () -> Unit,
  onSaveEntry: () -> Unit,
  onStartEditing: () -> Unit,
  onCancelEditing: () -> Unit,
  onDeleteEntry: (String) -> Unit,
  onSaveMilestone: (String, String) -> Unit = { _, _ -> },
  onDeleteMilestone: (String) -> Unit = {},
  onOpenCriteriaTab: () -> Unit,
  onSyncPassiveSensors: () -> Unit,
  onRefreshPassiveCapabilities: () -> Unit,
  onHealthPermissionsUpdated: () -> Unit,
  onSetWeatherCity: (String?) -> Unit,
  onAcceptPassiveConflict: (String) -> Unit,
  onDismissPassiveConflict: (String) -> Unit,
  onAcceptUntrackedPassiveProposal: () -> Unit,
  onDeclineUntrackedPassiveProposal: () -> Unit,
  onApplyExperimentToDraft: (String) -> Unit,
  onToggleQuestDone: (String) -> Unit = {},
  onDismissCompletedQuestBadge: (String) -> Unit = {},
  onOpenRescueSimulator: () -> Unit,
  onShowMessage: (String) -> Unit,
  onOpenHistoryTab: () -> Unit = {},
  onOpenAnalysisTab: () -> Unit = {},
  onStartGuidedCatchUp: (LocalDate, Boolean) -> Unit = { _, _ -> },
  onToggleShortCatchUpMode: (Boolean) -> Unit = {},
  onDismissCatchUpBanner: () -> Unit = {},
  onDismissSaveClosure: () -> Unit = {},
  onOpenExpressMode: () -> Unit = {},
  scrollToOptionalTick: Int = 0,
  modifier: Modifier = Modifier,
) {
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var showPassiveDialog by remember { mutableStateOf(false) }
  var showMilestoneDialog by remember { mutableStateOf(false) }
  var showAllOptionalForDate by remember(uiState.selectedDateIso) { mutableStateOf(false) }
  var lastScrolledMissingId by remember(uiState.selectedDateIso) { mutableStateOf<String?>(null) }
  val scope = rememberCoroutineScope()
  val view = LocalView.current
  val textSuggestions = uiState.textSuggestionsByCriterion

  val smartDefaults =
    remember(uiState.criteria, uiState.entriesByDate, uiState.selectedDate) {
      uiState.criteria
        .filter {
          it.valueType == CriterionValueType.TIME_OF_DAY ||
            it.valueType == CriterionValueType.DURATION
        }
        .associate { crit ->
          crit.id to
            CriterionSmartDefaults.computeForCriterion(
              criterion = crit,
              selectedDate = uiState.selectedDate,
              entriesByDate = uiState.entriesByDate,
            )
        }
    }

  val objectiveQuickFills =
    remember(uiState.criteria, uiState.entriesByDate, uiState.selectedDate) {
      uiState.criteria
        .filter {
          it.valueType != CriterionValueType.SCALE_5 &&
            it.valueType != CriterionValueType.BOOLEAN
        }
        .associate { crit ->
          crit.id to
            Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(
              criterion = crit,
              selectedDate = uiState.selectedDate,
              entriesByDate = uiState.entriesByDate,
            )
        }
    }

  val speechLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == Activity.RESULT_OK) {
        val spoken =
          result.data
            ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
            ?.trim()
            .orEmpty()
        if (spoken.isNotEmpty()) {
          val capitalized =
            spoken.replaceFirstChar {
              if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
            }
          val existing = uiState.draftComment.trimEnd()
          val appended =
            when {
              existing.isEmpty() -> capitalized
              existing.endsWith(".") || existing.endsWith("!") || existing.endsWith("?") ->
                "$existing $capitalized"
              else -> "$existing. $capitalized"
            }
          onSetComment(appended)
        }
      }
    }

  if (showPassiveDialog) {
    PassiveCollectionDialog(
      capabilities = uiState.passiveCapabilities,
      isSyncing = uiState.isSyncingPassive,
      lastMessage = uiState.lastPassiveSyncMessage,
      onRefreshCapabilities = onRefreshPassiveCapabilities,
      onHealthPermissionsUpdated = onHealthPermissionsUpdated,
      onSetWeatherCity = onSetWeatherCity,
      onSyncNow = onSyncPassiveSensors,
      onDismiss = { showPassiveDialog = false },
    )
  }

  if (showDeleteConfirm && uiState.existingEntry != null) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      title = { Text("Supprimer cette entrée ?") },
      text = {
        Text(
          "Les données enregistrées pour le ${formatFrenchDate(uiState.selectedDate)} seront supprimées (annulable pendant 5 s)."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showDeleteConfirm = false
            onDeleteEntry(uiState.selectedDateIso)
          }
        ) {
          Text("Supprimer", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) { Text("Annuler") }
      },
    )
  }

  val currentMilestone = uiState.milestonesByDate[uiState.selectedDateIso]
  if (showMilestoneDialog && uiState.existingEntry != null) {
    MilestoneEditDialog(
      dateLabel = formatFrenchDate(uiState.selectedDate),
      existingMilestone = currentMilestone,
      onSave = { title ->
        showMilestoneDialog = false
        onSaveMilestone(uiState.selectedDateIso, title)
      },
      onDelete = {
        showMilestoneDialog = false
        onDeleteMilestone(uiState.selectedDateIso)
      },
      onDismiss = { showMilestoneDialog = false },
    )
  }

  val activeSources =
    remember(uiState.passiveCapabilities) {
      listOfNotNull(
        if (uiState.passiveCapabilities?.usageAccessGranted == true) "Écran" else null,
        if ((uiState.passiveCapabilities?.healthConnectGrantedCount ?: 0) > 0) "Santé" else null,
        uiState.passiveCapabilities?.weatherCity?.name,
      )
    }
  val dailyQuest = uiState.dailyQuest
  val visibleCompletedBadges =
    remember(uiState.completedQuestBadges, uiState.dismissedCompletedQuestIds) {
      uiState.completedQuestBadges.filter { it.experimentId !in uiState.dismissedCompletedQuestIds }
    }
  val dayRescue =
    if (uiState.selectedDate == LocalDate.now()) uiState.regressionReport?.dayRescueSimulation
    else null
  val hasAssistantChips =
    (uiState.isFormVisible && uiState.isSyncingPassive) ||
      (dayRescue != null && dayRescue.topActions.isNotEmpty())
  val showAssistantItem = hasAssistantChips || uiState.pendingUntrackedPassiveProposal.isNotEmpty()
  val catchUpGuidance = uiState.catchUpGuidance
  val showGuidedCatchUp = catchUpGuidance != null && !uiState.isEditingExisting
  val displayedOptionalCriteria =
    if (showAllOptionalForDate) {
      uiState.allOptionalCriteria.ifEmpty { uiState.optionalCriteria }
    } else {
      uiState.optionalCriteria
    }
  val hiddenOptionalCount =
    if (showAllOptionalForDate) 0 else uiState.hiddenOptionalCriteria.size
  val totalOptionalCount =
    uiState.allOptionalCriteria.size.takeIf { it > 0 } ?: uiState.optionalCriteria.size

  val showShortCatchUpBanner =
    uiState.isFormVisible && uiState.isShortCatchUpMode && uiState.selectedDate.isBefore(LocalDate.now())
  val showOptionalSection = !showShortCatchUpBanner && (displayedOptionalCriteria.isNotEmpty() || hiddenOptionalCount > 0)
  val showExpandOptionalButton = showShortCatchUpBanner && totalOptionalCount > 0
  val showFormMilestone = uiState.isFormVisible && uiState.analysisMilestone.sampleSize < 7

  val totalRequired = uiState.requiredCriteria.size
  val completedRequired = totalRequired - uiState.missingRequiredCount

  val lazyItemKeys =
    remember(
      uiState.isInitialLoading,
      showGuidedCatchUp,
      showShortCatchUpBanner,
      dailyQuest,
      visibleCompletedBadges,
      showAssistantItem,
      uiState.isFormVisible,
      uiState.existingEntry,
      uiState.isEffectiveOrderRandomized,
      uiState.requiredCriteria,
      displayedOptionalCriteria,
      hiddenOptionalCount,
      showFormMilestone,
    ) {
      buildList {
        if (uiState.isInitialLoading) {
          add("initial_loading")
        } else {
          if (showGuidedCatchUp) add("catchup_banner")
          if (showShortCatchUpBanner) add("short_mode_banner")
          if (dailyQuest != null) add("daily_quest")
          visibleCompletedBadges.forEach { add("quest_badge_${it.experimentId}") }
          if (showAssistantItem) add("assistant_chips")
          if (!uiState.isFormVisible && uiState.existingEntry != null) {
            add("closure_card")
            add("saved_summary")
            if (uiState.analysisMilestone.nextTier != null) add("milestone_summary_banner")
          } else if (uiState.requiredCriteria.isEmpty() && displayedOptionalCriteria.isEmpty() && hiddenOptionalCount == 0) {
            add("empty_criteria")
          } else {
            if (showFormMilestone) add("milestone_banner")
            if (uiState.isEffectiveOrderRandomized) add("anti_bias_badge")
            if (uiState.requiredCriteria.isNotEmpty()) {
              add("req_header")
              uiState.requiredCriteria.forEach { add("crit_${it.id}") }
            }
            if (showOptionalSection) {
              add("opt_header")
              displayedOptionalCriteria.forEach { add("crit_${it.id}") }
              if (hiddenOptionalCount > 0) add("opt_show_more")
            } else if (showExpandOptionalButton) {
              add("expand_optional")
            }
            add("free_note")
          }
        }
      }
    }

  val scrollToCriterion: (String) -> Unit = { criterionId ->
    val idx = lazyItemKeys.indexOf("crit_$criterionId")
    if (idx >= 0) {
      scope.launch { listState.animateScrollToItem(idx) }
    }
  }

  LaunchedEffect(scrollToOptionalTick) {
    if (scrollToOptionalTick > 0) {
      val idx = lazyItemKeys.indexOf("opt_header")
      if (idx >= 0) {
        listState.animateScrollToItem(idx)
      }
    }
  }

  val onDiscreteTap: (Criterion, String) -> Unit = { criterion, rawVal ->
    val wasDifferent = uiState.draftValues[criterion.id] != rawVal
    onToggleDiscreteValue(criterion.id, rawVal)
    if (wasDifferent && uiState.autoAdvanceEnabled) {
      val updatedValues = uiState.draftValues + (criterion.id to rawVal)
      val nextId =
        DailyFormFlowLogic.findNextEmptyCriterionId(
          requiredCriteria = uiState.requiredCriteria,
          optionalCriteria = if (showShortCatchUpBanner) emptyList() else displayedOptionalCriteria,
          currentCriterionId = criterion.id,
          updatedDraftValues = updatedValues,
        )
      if (nextId != null) {
        scope.launch {
          delay(90L)
          val idx = lazyItemKeys.indexOf("crit_$nextId")
          if (idx >= 0) {
            listState.animateScrollToItem(idx)
          }
        }
      }
    }
  }

  val hasFormItems = uiState.requiredCriteria.isNotEmpty() || totalOptionalCount > 0

  Column(modifier = modifier.fillMaxSize().imePadding()) {
    CompactJournalHeader(
      selectedDate = uiState.selectedDate,
      hasEntry = uiState.existingEntry != null,
      hasDraft = uiState.hasUnsavedDraft,
      isFormVisible = uiState.isFormVisible,
      completedRequired = completedRequired,
      totalRequired = totalRequired,
      showMissingErrorTint = uiState.showMissingRequiredErrors && uiState.missingRequiredCount > 0,
      hasActiveSensors = activeSources.isNotEmpty(),
      streakDays = uiState.streakSummary.currentStreakDays,
      onPreviousDay = onPreviousDay,
      onNextDay = onNextDay,
      onSelectDate = onSelectDate,
      onOpenPassiveDialog = { showPassiveDialog = true },
      onStreakClick = onOpenHistoryTab,
      onProgressRingClick = {
        onFlagMissingRequired()
        val nextMissing =
          DailyFormFlowLogic.findNextMissingRequiredCriterionId(
            requiredCriteria = uiState.requiredCriteria,
            draftValues = uiState.draftValues,
            afterCriterionId = lastScrolledMissingId,
          )
        if (nextMissing != null) {
          lastScrolledMissingId = nextMissing
          scrollToCriterion(nextMissing)
        }
      },
    )

    LazyColumn(
      state = listState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (uiState.isInitialLoading) {
        item(key = "initial_loading") {
          Box(
            modifier = Modifier.fillMaxWidth().padding(48.dp),
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator()
          }
        }
      } else {
      if (catchUpGuidance != null && !uiState.isEditingExisting) {
        item(key = "catchup_banner") {
          GuidedCatchUpBanner(
            guidance = catchUpGuidance,
            onStartCatchUp = {
              onStartGuidedCatchUp(catchUpGuidance.targetDate, catchUpGuidance.recommendShortMode)
            },
            onDismiss = onDismissCatchUpBanner,
          )
        }
      }

      if (showShortCatchUpBanner) {
        item(key = "short_mode_banner") {
          ShortCatchUpModeBanner(
            onShowAll = { onToggleShortCatchUpMode(false) },
          )
        }
      }

      if (dailyQuest != null) {
        item(key = "daily_quest") {
          DailyQuestCard(
            quest = dailyQuest,
            onToggleDone = {
              performSelectionHaptic(view)
              onToggleQuestDone(dailyQuest.experiment.id)
              if (!dailyQuest.isDoneForDate) {
                onShowMessage("Défi validé pour aujourd'hui ✓")
              }
            },
          )
        }
      }

      items(visibleCompletedBadges, key = { "quest_badge_${it.experimentId}" }) { badge ->
        CompletedQuestBadgeCard(
          badge = badge,
          onOpenAnalysis = onOpenRescueSimulator,
          onDismiss = { onDismissCompletedQuestBadge(badge.experimentId) },
        )
      }

      if (showAssistantItem) {
        item(key = "assistant_chips") {
          AssistantChipsSection(
            criteria = uiState.criteria,
            isFormVisible = uiState.isFormVisible,
            isSyncingPassive = uiState.isSyncingPassive,
            pendingUntrackedProposal = uiState.pendingUntrackedPassiveProposal,
            dayRescue = dayRescue,
            onAcceptUntrackedProposal = onAcceptUntrackedPassiveProposal,
            onDeclineUntrackedProposal = onDeclineUntrackedPassiveProposal,
            onOpenRescueSimulator = onOpenRescueSimulator,
          )
        }
      }

      if (!uiState.isFormVisible && uiState.existingEntry != null) {
        item(key = "closure_card") {
          val closure = uiState.lastSaveClosure
          AnimatedVisibility(
            visible = closure != null && closure.dateIso == uiState.selectedDateIso,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
          ) {
            if (closure != null) {
              EntryClosureCelebrationCard(
                closure = closure,
                onDismiss = onDismissSaveClosure,
              )
            }
          }
        }

        item(key = "saved_summary") {
          SavedEntrySummaryCard(
            entry = uiState.existingEntry!!,
            criteria = uiState.criteria,
            milestone = currentMilestone,
            onEditClick = onStartEditing,
            onDeleteClick = { showDeleteConfirm = true },
            onMilestoneClick = { showMilestoneDialog = true },
          )
        }

        if (uiState.analysisMilestone.nextTier != null) {
          item(key = "milestone_summary_banner") {
            MilestoneProgressBanner(
              milestone = uiState.analysisMilestone,
              onClick = onOpenAnalysisTab,
            )
          }
        }
      } else if (!hasFormItems) {
        item(key = "empty_criteria") {
          Card(
            colors =
              CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Aucun critère suivi pour l'instant",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text =
                  "Activez des critères nécessaires ou facultatifs dans l'onglet Critères pour commencer votre journal quotidien.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Button(onClick = onOpenCriteriaTab) { Text("Choisir mes critères") }
            }
          }
        }
      } else {
        if (showFormMilestone) {
          item(key = "milestone_banner") {
            MilestoneProgressBanner(
              milestone = uiState.analysisMilestone,
              onClick = onOpenAnalysisTab,
            )
          }
        }

        if (uiState.isEffectiveOrderRandomized) {
          item(key = "anti_bias_badge") {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { onOpenCriteriaTab() },
              ) {
                Text(
                  text = "alternance anti-biais",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
              }
              Text(
                text = "Critères",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier =
                  Modifier.clip(RoundedCornerShape(8.dp))
                    .clickable { onOpenCriteriaTab() }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }
        }

        if (uiState.requiredCriteria.isNotEmpty()) {
          item(key = "req_header") {
            SectionHeader(
              title = "Nécessaires (${uiState.requiredCriteria.size})",
              showCriteriaLink = !uiState.isEffectiveOrderRandomized,
              showExpressButton = uiState.isFormVisible && totalRequired > 0,
              onOpenExpressMode = onOpenExpressMode,
              onOpenCriteriaTab = onOpenCriteriaTab,
            )
          }
          items(uiState.requiredCriteria, key = { "crit_${it.id}" }) { criterion ->
            CriterionInputCard(
              criterion = criterion,
              rawValue = uiState.draftValues[criterion.id],
              isRequired = true,
              showMissingError = uiState.showMissingRequiredErrors,
              passiveSourceBadge = uiState.passiveSourceBadgesForDraft[criterion.id],
              passiveConflictSuggestion = uiState.passiveConflictSuggestionsForDraft[criterion.id],
              smartDefault = smartDefaults[criterion.id],
              quickFillHints = objectiveQuickFills[criterion.id] ?: ObjectiveQuickFillHints(),
              textSuggestions = textSuggestions[criterion.id].orEmpty(),
              onToggleDiscrete = { v -> onDiscreteTap(criterion, v) },
              onSetRawValue = { v -> onSetRawValue(criterion.id, v) },
              onClearValue = { onClearValue(criterion.id) },
              onAcceptPassiveConflict = { onAcceptPassiveConflict(criterion.id) },
              onDismissPassiveConflict = { onDismissPassiveConflict(criterion.id) },
            )
          }
        }

        if (showOptionalSection) {
          item(key = "opt_header") {
            val optTitle =
              if (hiddenOptionalCount > 0) {
                "Facultatifs du jour (${displayedOptionalCriteria.size} / $totalOptionalCount)"
              } else {
                "Facultatifs (${displayedOptionalCriteria.size})"
              }
            SectionHeader(
              title = optTitle,
              showCriteriaLink =
                uiState.requiredCriteria.isEmpty() && !uiState.isEffectiveOrderRandomized,
              showExpressButton = false,
              onOpenExpressMode = onOpenExpressMode,
              onOpenCriteriaTab = onOpenCriteriaTab,
            )
          }
          items(displayedOptionalCriteria, key = { "crit_${it.id}" }) { criterion ->
            CriterionInputCard(
              criterion = criterion,
              rawValue = uiState.draftValues[criterion.id],
              isRequired = false,
              showMissingError = false,
              passiveSourceBadge = uiState.passiveSourceBadgesForDraft[criterion.id],
              passiveConflictSuggestion = uiState.passiveConflictSuggestionsForDraft[criterion.id],
              smartDefault = smartDefaults[criterion.id],
              quickFillHints = objectiveQuickFills[criterion.id] ?: ObjectiveQuickFillHints(),
              textSuggestions = textSuggestions[criterion.id].orEmpty(),
              onToggleDiscrete = { v -> onDiscreteTap(criterion, v) },
              onSetRawValue = { v -> onSetRawValue(criterion.id, v) },
              onClearValue = { onClearValue(criterion.id) },
              onAcceptPassiveConflict = { onAcceptPassiveConflict(criterion.id) },
              onDismissPassiveConflict = { onDismissPassiveConflict(criterion.id) },
            )
          }
          if (hiddenOptionalCount > 0) {
            item(key = "opt_show_more") {
              Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
              ) {
                TextButton(
                  onClick = { showAllOptionalForDate = true },
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                  val label =
                    if (hiddenOptionalCount == 1) "Afficher 1 autre"
                    else "Afficher les $hiddenOptionalCount autres"
                  Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        } else if (showExpandOptionalButton) {
          item(key = "expand_optional") {
            OutlinedButton(
              onClick = { onToggleShortCatchUpMode(false) },
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text("Afficher aussi les facultatifs ($totalOptionalCount)")
            }
          }
        }

        item(key = "free_note") {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
              value = uiState.draftComment,
              onValueChange = onSetComment,
              label = { Text("Note libre (facultatif)") },
              placeholder = { Text("Contexte de la journée, événement marquant, ressenti...") },
              keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
              trailingIcon = {
                IconButton(
                  onClick = {
                    val intent =
                      Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                          RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                          RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.FRENCH.toLanguageTag())
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Dicter votre note du jour")
                      }
                    runCatching { speechLauncher.launch(intent) }.onFailure {
                      onShowMessage("Dictée vocale indisponible sur cet appareil")
                    }
                  }
                ) {
                  Icon(imageVector = MicIcon, contentDescription = "Dicter la note")
                }
              },
              minLines = 2,
              maxLines = 4,
              modifier = Modifier.fillMaxWidth(),
            )

            val quickTags = uiState.quickNoteTags
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              item(key = "qtag_atypical") {
                FilterChip(
                  selected = uiState.draftIsAtypical,
                  onClick = {
                    performSelectionHaptic(view)
                    onToggleAtypical()
                  },
                  label = {
                    Text(
                      if (uiState.draftIsAtypical) "✓ Journée atypique"
                      else "Journée atypique (maladie / voyage)"
                    )
                  },
                )
              }
              items(quickTags, key = { "qtag_$it" }) { tag ->
                val present = Sprint3ZeroFrictionLogic.isQuickTagPresent(uiState.draftComment, tag)
                FilterChip(
                  selected = present,
                  onClick = {
                    performSelectionHaptic(view)
                    onSetComment(
                      Sprint3ZeroFrictionLogic.appendQuickTagToNote(uiState.draftComment, tag)
                    )
                  },
                  label = { Text(if (present) "✓ $tag" else "+ $tag") },
                )
              }
            }
          }
        }
      }
      }

      item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(6.dp)) }
    }

    if (!uiState.isInitialLoading && uiState.isFormVisible && hasFormItems) {
      BottomSaveBar(
        canSave = uiState.canSaveCurrentEntry,
        completedRequired = completedRequired,
        totalRequired = totalRequired,
        isEditingExisting = uiState.isEditingExisting,
        onSaveClick = {
          if (uiState.canSaveCurrentEntry) {
            performConfirmHaptic(view)
            onSaveEntry()
          } else {
            onFlagMissingRequired()
            performRejectHaptic(view)
            val firstMissing =
              DailyFormFlowLogic.findNextMissingRequiredCriterionId(
                requiredCriteria = uiState.requiredCriteria,
                draftValues = uiState.draftValues,
              )
            if (firstMissing != null) {
              lastScrolledMissingId = firstMissing
              scrollToCriterion(firstMissing)
            }
          }
        },
        onCancelEditing = onCancelEditing,
      )
    }
  }
}

@Composable
private fun CompactJournalHeader(
  selectedDate: LocalDate,
  hasEntry: Boolean,
  hasDraft: Boolean,
  isFormVisible: Boolean,
  completedRequired: Int,
  totalRequired: Int,
  showMissingErrorTint: Boolean,
  hasActiveSensors: Boolean,
  streakDays: Int,
  onPreviousDay: () -> Unit,
  onNextDay: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onOpenPassiveDialog: () -> Unit,
  onStreakClick: () -> Unit,
  onProgressRingClick: () -> Unit,
) {
  var showDatePicker by remember { mutableStateOf(false) }
  val today = LocalDate.now()
  val isFutureBlocked = !selectedDate.isBefore(today)

  if (showDatePicker) {
    JournalDatePickerDialog(
      initialDate = selectedDate,
      maxDate = today,
      onConfirm = onSelectDate,
      onDismiss = { showDatePicker = false },
    )
  }

  val compactDateLabel =
    remember(selectedDate) {
      val base = selectedDate.format(compactDateFormatter)
      when {
        selectedDate == today -> "Aujourd'hui · $base"
        selectedDate == today.minusDays(1) -> "Hier · $base"
        selectedDate.year != today.year -> formatFrenchDate(selectedDate)
        else ->
          base.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
          }
      }
    }

  Surface(
    color = MaterialTheme.colorScheme.surface,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      Row(
        modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onPreviousDay, modifier = Modifier.size(40.dp)) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = "Jour précédent",
          )
        }

        Row(
          modifier =
            Modifier.weight(1f)
              .clip(RoundedCornerShape(10.dp))
              .clickable { showDatePicker = true }
              .padding(horizontal = 6.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.Center,
        ) {
          Text(
            text = compactDateLabel,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (hasDraft) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Brouillon",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          } else if (!isFormVisible && hasEntry) {
            Spacer(modifier = Modifier.width(6.dp))
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Rempli",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
        }

        IconButton(
          onClick = onNextDay,
          enabled = !isFutureBlocked,
          modifier = Modifier.size(40.dp),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = "Jour suivant",
          )
        }

        if (streakDays > 0) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(999.dp),
            modifier =
              Modifier.padding(end = 2.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable { onStreakClick() },
          ) {
            Text(
              text = "🔥 $streakDays",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
        }

        IconButton(onClick = onOpenPassiveDialog, modifier = Modifier.size(38.dp)) {
          Icon(
            imageVector = SensorsTuneIcon,
            contentDescription = "Données automatiques",
            tint =
              if (hasActiveSensors) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }

        if (isFormVisible && totalRequired > 0) {
          val progress = completedRequired.toFloat() / totalRequired.toFloat()
          val ringColor =
            if (showMissingErrorTint) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary
          Box(
            modifier =
              Modifier.padding(end = 6.dp)
                .size(40.dp)
                .clip(CircleShape)
                .semantics {
                  contentDescription =
                    "Progression $completedRequired sur $totalRequired critères nécessaires"
                }
                .clickable { onProgressRingClick() },
            contentAlignment = Alignment.Center,
          ) {
            CircularProgressIndicator(
              progress = { progress },
              strokeWidth = 3.dp,
              color = ringColor,
              trackColor = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier.fillMaxSize(),
            )
            Text(
              text = "$completedRequired/$totalRequired",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = ringColor,
              maxLines = 1,
            )
          }
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    }
  }
}

@Composable
private fun SectionHeader(
  title: String,
  showCriteriaLink: Boolean,
  showExpressButton: Boolean = false,
  onOpenExpressMode: () -> Unit = {},
  onOpenCriteriaTab: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth().padding(top = 2.dp, start = 2.dp, end = 2.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (showExpressButton) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer,
          shape = RoundedCornerShape(999.dp),
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(999.dp))
              .clickable { onOpenExpressMode() },
        ) {
          Text(
            text = "⚡ Express",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }
      if (showCriteriaLink) {
        Text(
          text = "Critères",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          modifier =
            Modifier.minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(8.dp))
              .clickable { onOpenCriteriaTab() }
              .padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun BottomSaveBar(
  canSave: Boolean,
  completedRequired: Int,
  totalRequired: Int,
  isEditingExisting: Boolean,
  onSaveClick: () -> Unit,
  onCancelEditing: () -> Unit,
) {
  val actionText =
    when {
      isEditingExisting && totalRequired > 0 ->
        "Mettre à jour · $completedRequired/$totalRequired"
      isEditingExisting -> "Mettre à jour"
      totalRequired > 0 -> "Enregistrer · $completedRequired/$totalRequired"
      else -> "Enregistrer"
    }

  Surface(
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column {
      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (isEditingExisting) {
          OutlinedButton(
            onClick = onCancelEditing,
            modifier = Modifier.height(48.dp),
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp),
          ) {
            Text("Annuler")
          }
        }
        Button(
          onClick = onSaveClick,
          enabled = true,
          colors =
            if (canSave) ButtonDefaults.buttonColors()
            else
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
              ),
          modifier = Modifier.weight(1f).height(48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Icon(imageVector = Icons.Filled.Check, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = actionText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CriterionInputCard(
  criterion: Criterion,
  rawValue: String?,
  isRequired: Boolean,
  showMissingError: Boolean,
  passiveSourceBadge: String? = null,
  passiveConflictSuggestion: PassiveValueSuggestion? = null,
  smartDefault: TimeDurationSmartDefault? = null,
  quickFillHints: ObjectiveQuickFillHints = ObjectiveQuickFillHints(),
  textSuggestions: List<String>,
  onToggleDiscrete: (String) -> Unit,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
  onAcceptPassiveConflict: () -> Unit = {},
  onDismissPassiveConflict: () -> Unit = {},
) {
  val view = LocalView.current
  val spec = remember(criterion) { SurveyScienceCatalog.specFor(criterion) }
  var showAnchorPopover by remember(criterion.id) { mutableStateOf(false) }
  val isMarkedUnknown = spec.allowUnknownSkip && ValueFormatters.isUnknownMarker(rawValue)
  val isValidFilled =
    rawValue != null && ValueFormatters.isValidValue(criterion.valueType, rawValue)
  val isSatisfied = isValidFilled || isMarkedUnknown
  val isMissingFlagged = isRequired && !isSatisfied && showMissingError
  val borderColor =
    when {
      isMissingFlagged -> MaterialTheme.colorScheme.error
      isMarkedUnknown -> MaterialTheme.colorScheme.outlineVariant
      !isValidFilled -> MaterialTheme.colorScheme.outlineVariant
      criterion.valueType == CriterionValueType.SCALE_5 && spec.useAffectiveEmojis ->
        scoreContainerColor(rawValue.toIntOrNull() ?: 5)
      else -> MaterialTheme.colorScheme.primary
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = if (isValidFilled || isMissingFlagged) 1.5.dp else 1.dp,
        color = borderColor,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        val dotColor =
          if (isMissingFlagged) MaterialTheme.colorScheme.error
          else MaterialTheme.colorScheme.primary
        // Lot 2 #9: Clicking or long-pressing the criterion title opens a lightweight popover
        // with questionPrompt and the full 1..5 anchor guide on demand.
        Box(modifier = Modifier.weight(1f)) {
          Text(
            text =
              buildAnnotatedString {
                append(criterion.label)
                if (spec.shortCue.isNotBlank()) {
                  withStyle(
                    SpanStyle(
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      fontWeight = FontWeight.Normal,
                      fontSize = 12.sp,
                    )
                  ) {
                    append(" · ${spec.shortCue}")
                  }
                }
                if (isRequired) {
                  withStyle(SpanStyle(color = dotColor, fontWeight = FontWeight.Bold)) {
                    append(" •")
                  }
                }
              },
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
              Modifier.clip(RoundedCornerShape(6.dp))
                .combinedClickable(
                  onClick = { showAnchorPopover = true },
                  onLongClick = { showAnchorPopover = true },
                  onClickLabel = "Afficher la question et les repères de ${criterion.label}",
                )
                .padding(vertical = 2.dp),
          )
          DropdownMenu(
            expanded = showAnchorPopover,
            onDismissRequest = { showAnchorPopover = false },
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = spec.questionPrompt.ifBlank { criterion.label },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
              )
              if (criterion.valueType != CriterionValueType.SCALE_5 && spec.shortRationale.isNotBlank()) {
                Text(
                  text = spec.shortRationale,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (criterion.valueType == CriterionValueType.SCALE_5) {
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
              val selectedInt = rawValue?.toIntOrNull()
              for (score in 1..5) {
                val anchor = SurveyScienceCatalog.scaleAnchorFor(criterion, score)
                val isCurrent = selectedInt == score
                DropdownMenuItem(
                  text = {
                    Text(
                      text = "$score · $anchor",
                      style = MaterialTheme.typography.bodySmall,
                      fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                      color =
                        if (isCurrent) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                    )
                  },
                  onClick = {
                    showAnchorPopover = false
                    performSelectionHaptic(view)
                    onToggleDiscrete(score.toString())
                  },
                )
              }
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (isMissingFlagged) {
            Text(
              text = "À remplir",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.error,
            )
          }
          if (spec.allowUnknownSkip && !isValidFilled && !isMarkedUnknown) {
            Text(
              text = "Passer",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Medium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier =
                Modifier.clip(RoundedCornerShape(8.dp))
                  .clickable {
                    performSelectionHaptic(view)
                    onSetRawValue(ValueFormatters.UNKNOWN_VALUE_MARKER)
                  }
                  .padding(horizontal = 6.dp, vertical = 4.dp),
            )
          }
          if (passiveSourceBadge != null) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
              modifier =
                Modifier.size(24.dp).semantics {
                  contentDescription = "Auto : $passiveSourceBadge"
                },
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = SensorsTuneIcon,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(14.dp),
                )
              }
            }
          }
          if (
            isValidFilled &&
              (criterion.valueType == CriterionValueType.SCALE_5 ||
                criterion.valueType == CriterionValueType.BOOLEAN)
          ) {
            IconButton(
              onClick = {
                performSelectionHaptic(view)
                onClearValue()
              },
              modifier = Modifier.size(28.dp),
            ) {
              Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = "Effacer ${criterion.label}",
                modifier = Modifier.size(15.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (isMarkedUnknown) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Non mesuré aujourd'hui (ignoré sans biais)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
          )
          TextButton(
            onClick = {
              performSelectionHaptic(view)
              onClearValue()
            },
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
          ) {
            Text("Renseigner", style = MaterialTheme.typography.labelMedium)
          }
        }
      } else when (criterion.valueType) {
        CriterionValueType.SCALE_5 -> {
          val selectedScore = rawValue?.toIntOrNull()
          val useEmojis = spec.useAffectiveEmojis
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth().selectableGroup(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              for (value in 1..5) {
                val isSelected = selectedScore == value
                val anchorText = SurveyScienceCatalog.scaleAnchorFor(criterion, value)
                val bgColor =
                  when {
                    useEmojis && isSelected -> scoreContainerColor(value)
                    useEmojis -> themedScoreSoftBackgroundColor(value).copy(alpha = 0.45f)
                    isSelected -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                  }
                val textColor =
                  when {
                    useEmojis && isSelected -> scoreOnContainerColor(value)
                    !useEmojis && isSelected -> MaterialTheme.colorScheme.onPrimary
                    else -> MaterialTheme.colorScheme.onSurface
                  }
                val borderStroke =
                  when {
                    isSelected -> null
                    useEmojis -> BorderStroke(1.dp, scoreContainerColor(value).copy(alpha = 0.35f))
                    else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                  }

                Surface(
                  color = bgColor,
                  shape = RoundedCornerShape(10.dp),
                  border = borderStroke,
                  modifier =
                    Modifier.weight(1f)
                      .height(if (useEmojis) 56.dp else 46.dp)
                      .semantics {
                        contentDescription = "${criterion.label} note $value sur 5 : $anchorText"
                        role = Role.RadioButton
                        selected = isSelected
                      }
                      .clip(RoundedCornerShape(10.dp))
                      .combinedClickable(
                        onClick = {
                          performSelectionHaptic(view)
                          onToggleDiscrete(value.toString())
                        },
                        onLongClickLabel = "Effacer la sélection",
                        onLongClick = {
                          if (isSelected) {
                            performSelectionHaptic(view)
                            onClearValue()
                          }
                        },
                      ),
                ) {
                  Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    if (useEmojis) {
                      Text(
                        text = Sprint3ZeroFrictionLogic.scaleEmoji(value),
                        fontSize = 18.sp,
                      )
                    }
                    Text(
                      text = value.toString(),
                      style =
                        if (useEmojis) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.titleSmall,
                      fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                      color = textColor,
                    )
                  }
                }
              }
            }
            if (selectedScore != null && selectedScore in 1..5) {
              val chosenAnchor = SurveyScienceCatalog.scaleAnchorFor(criterion, selectedScore)
              Text(
                text = "$selectedScore / 5 · $chosenAnchor",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            } else {
              val lowAnchor = SurveyScienceCatalog.scaleAnchorFor(criterion, 1)
              val midAnchor = SurveyScienceCatalog.scaleAnchorFor(criterion, 3)
              val highAnchor = SurveyScienceCatalog.scaleAnchorFor(criterion, 5)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "1 · $lowAnchor",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = "3 · $midAnchor",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Center,
                  modifier = Modifier.weight(0.9f),
                )
                Text(
                  text = "5 · $highAnchor",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.End,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }

        CriterionValueType.BOOLEAN -> {
          Row(
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val options = listOf("0" to spec.booleanLabels.first, "1" to spec.booleanLabels.second)
            options.forEach { (code, textLabel) ->
              val isSelected = rawValue == code
              val bgColor =
                when {
                  !isSelected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                  code == "1" -> MaterialTheme.colorScheme.primary
                  else -> MaterialTheme.colorScheme.secondary
                }
              val textColor =
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurface

              Surface(
                color = bgColor,
                shape = RoundedCornerShape(10.dp),
                border =
                  if (isSelected) null
                  else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .semantics {
                      contentDescription = "${criterion.label} : $textLabel"
                      role = Role.RadioButton
                      selected = isSelected
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(
                      onClick = {
                        performSelectionHaptic(view)
                        onToggleDiscrete(code)
                      },
                      onLongClickLabel = "Effacer la sélection",
                      onLongClick = {
                        if (isSelected) {
                          performSelectionHaptic(view)
                          onClearValue()
                        }
                      },
                    ),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = textLabel,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                  )
                }
              }
            }
          }
        }

        CriterionValueType.TIME_OF_DAY -> {
          TimeOfDayInputRow(
            criterion = criterion,
            rawValue = rawValue,
            smartDefault = smartDefault ?: TimeDurationSmartDefault(21 * 60, null, false),
            quickFillHints = quickFillHints,
            presets = spec.quickPresets,
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.DURATION -> {
          DurationInputRow(
            criterion = criterion,
            rawValue = rawValue,
            smartDefault = smartDefault ?: TimeDurationSmartDefault(60, null, false),
            quickFillHints = quickFillHints,
            presets = spec.quickPresets,
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.NUMBER -> {
          NumberInputRow(
            criterion = criterion,
            rawValue = rawValue.orEmpty(),
            quickFillHints = quickFillHints,
            presets = spec.quickPresets,
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.TEXT -> {
          val mergedSuggestions =
            remember(textSuggestions, spec.quickPresets) {
              (textSuggestions + spec.quickPresets.map { it.rawValue }).distinctBy {
                it.lowercase(Locale.FRENCH)
              }
            }
          TextInputBlock(
            criterion = criterion,
            rawValue = rawValue.orEmpty(),
            quickFillHints = quickFillHints,
            suggestions = mergedSuggestions,
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }
      }

      if (passiveConflictSuggestion != null) {
        val suggestedFormatted =
          ValueFormatters.formatForDisplay(criterion, passiveConflictSuggestion.rawValue)
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "${passiveConflictSuggestion.source} : $suggestedFormatted",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = onDismissPassiveConflict,
                modifier = Modifier.size(28.dp),
              ) {
                Icon(
                  imageVector = Icons.Filled.Close,
                  contentDescription = "Ignorer la suggestion",
                  modifier = Modifier.size(16.dp),
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.End,
            ) {
              TextButton(
                onClick = {
                  performSelectionHaptic(view)
                  onAcceptPassiveConflict()
                },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
              ) {
                Text("Remplacer")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EntryClosureCelebrationCard(
  closure: SaveClosureSnapshot,
  onDismiss: () -> Unit,
) {
  // Lot 2 #9: No speed timer ("en X s ⚡"). On low score (<= 2/5) or active N-of-1 experiment,
  // display a calm, neutral closure without average comparison or analytical suggestion.
  if (closure.isSoberMode) {
    Card(
      colors =
        CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        ),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Journée enregistrée ✓",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Fermer le message de clôture",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
    return
  }

  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
      ),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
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
        val streakPart =
          if (closure.streakDays > 0) {
            val dayWord = if (closure.streakDays == 1) "jour" else "jours"
            " · 🔥 Série : ${closure.streakDays} $dayWord"
          } else ""
        Text(
          text = "Journée enregistrée ✓$streakPart",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Fermer le récapitulatif de clôture",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }

      if (closure.todayScoreDisplay != null) {
        val meanPart =
          closure.historicalMeanDisplay?.let { " (votre moyenne : $it)" }.orEmpty()
        Text(
          text =
            "Aujourd'hui : ${closure.outcomeLabel.lowercase(Locale.FRENCH)} ${closure.todayScoreDisplay}$meanPart",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }

      if (closure.insightText.isNotBlank()) {
        Surface(
          color = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Text(
            text = "💡 ${closure.insightText}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun MilestoneProgressBanner(
  milestone: AnalysisMilestoneProgress,
  onClick: () -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().clickable { onClick() },
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = milestone.headlineFr,
          style = MaterialTheme.typography.labelLarge,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = milestone.subtitleFr.substringBefore(" ·"),
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      LinearProgressIndicator(
        progress = { milestone.progressFraction },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(999.dp)),
      )
    }
  }
}

@Composable
private fun GuidedCatchUpBanner(
  guidance: CatchUpBannerState,
  onStartCatchUp: () -> Unit,
  onDismiss: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = guidance.headlineFr,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Masquer le rappel de rattrapage",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
      }
      if (guidance.recallBiasNoteFr != null) {
        Text(
          text = guidance.recallBiasNoteFr,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.85f),
        )
      }
      FilledTonalButton(
        onClick = onStartCatchUp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
      ) {
        Text(guidance.actionLabelFr)
      }
    }
  }
}

@Composable
private fun ShortCatchUpModeBanner(
  onShowAll: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
    shape = RoundedCornerShape(10.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Version courte · critères nécessaires seulement",
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.weight(1f),
      )
      TextButton(onClick = onShowAll) {
        Text("Tout afficher")
      }
    }
  }
}

@Composable
private fun DailyQuestCard(
  quest: DailyQuestState,
  onToggleDone: () -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor =
          if (quest.isDoneForDate)
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
          else MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
      ),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (quest.isDoneForDate) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.outlineVariant,
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "🏆 Défi ${quest.dayIndex}/${quest.durationDays} : ${quest.actionLabel}",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${quest.completedDaysCount}/${quest.durationDays} jour(s) validé(s)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (quest.isDoneForDate) {
          FilledTonalButton(
            onClick = onToggleDone,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Check,
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text("Fait")
          }
        } else {
          Button(
            onClick = onToggleDone,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
          ) {
            Text("Fait ✓")
          }
        }
      }
      LinearProgressIndicator(
        progress = {
          if (quest.durationDays > 0) {
            quest.completedDaysCount.toFloat() / quest.durationDays.toFloat()
          } else 0f
        },
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(999.dp)),
      )
    }
  }
}

@Composable
private fun CompletedQuestBadgeCard(
  badge: CompletedQuestBadge,
  onOpenAnalysis: () -> Unit,
  onDismiss: () -> Unit,
) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "🏅 Défi terminé : « ${badge.title} »",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
          Icon(
            imageVector = Icons.Filled.Close,
            contentDescription = "Fermer le badge de défi",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${badge.adheredDays}/${badge.durationDays} j suivis (${badge.adherencePercent} %)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
        TextButton(
          onClick = onOpenAnalysis,
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
          Text("Voir le bilan")
        }
      }
    }
  }
}

@Composable
private fun AssistantChipsSection(
  criteria: List<Criterion>,
  isFormVisible: Boolean,
  isSyncingPassive: Boolean,
  pendingUntrackedProposal: Map<String, PassiveValueSuggestion>,
  dayRescue: com.journal.bienetre.analytics.DayRescueSimulation?,
  onAcceptUntrackedProposal: () -> Unit,
  onDeclineUntrackedProposal: () -> Unit,
  onOpenRescueSimulator: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (
      (isFormVisible && isSyncingPassive) ||
        (dayRescue != null && dayRescue.topActions.isNotEmpty())
    ) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isFormVisible && isSyncingPassive) {
          item(key = "chip_syncing") {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
              shape = RoundedCornerShape(8.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                Text(
                  text = "Capteurs en cours...",
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
        }

        if (dayRescue != null && dayRescue.topActions.isNotEmpty()) {
          item(key = "chip_rescue") {
            AssistChip(
              onClick = onOpenRescueSimulator,
              label = {
                Text("Sauver ma journée : ${dayRescue.baselineDisplay} → ${dayRescue.simulatedDisplay}")
              },
            )
          }
        }
      }
    }

    if (pendingUntrackedProposal.isNotEmpty()) {
      val criteriaById = remember(criteria) { criteria.associateBy { it.id } }
      val labels =
        pendingUntrackedProposal.keys.mapNotNull { criteriaById[it]?.label }.ifEmpty {
          pendingUntrackedProposal.keys.toList()
        }
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        shape = RoundedCornerShape(10.dp),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Suivre aussi : ${labels.joinToString(", ")} ?",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(onClick = onDeclineUntrackedProposal) { Text("Non") }
            TextButton(onClick = onAcceptUntrackedProposal) { Text("Oui") }
          }
        }
      }
    }
  }
}

@Composable
private fun TimeOfDayInputRow(
  criterion: Criterion,
  rawValue: String?,
  smartDefault: TimeDurationSmartDefault,
  quickFillHints: ObjectiveQuickFillHints,
  presets: List<QuickValuePreset> = emptyList(),
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  val view = LocalView.current
  var showTimePicker by remember { mutableStateOf(false) }
  val currentMinutes = rawValue?.let { ValueFormatters.hhMmToMinutes(it) }
  val defaultMinutes = currentMinutes ?: smartDefault.defaultMinutes

  val formatClock: (Int) -> String = { mins ->
    val norm = ((mins % 1440) + 1440) % 1440
    String.format(Locale.ROOT, "%02dh%02d", norm / 60, norm % 60)
  }

  if (showTimePicker) {
    JournalTimePickerDialog(
      title = criterion.label,
      initialHour = (defaultMinutes / 60) % 24,
      initialMinute = defaultMinutes % 60,
      onConfirm = { hourOfDay, minute ->
        performSelectionHaptic(view)
        onSetRawValue(ValueFormatters.minutesToHhMm(hourOfDay * 60 + minute))
      },
      onDismiss = { showTimePicker = false },
    )
  }

  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (presets.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(presets, key = { "tp_${it.rawValue}" }) { preset ->
          val presetMins = ValueFormatters.hhMmToMinutes(preset.rawValue)
          val isSelected = currentMinutes != null && currentMinutes == presetMins
          FilterChip(
            selected = isSelected,
            onClick = {
              performSelectionHaptic(view)
              onSetRawValue(preset.rawValue)
            },
            label = { Text(preset.label) },
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilledTonalButton(
        onClick = { showTimePicker = true },
        modifier = Modifier.weight(1f).height(44.dp),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          text =
            if (currentMinutes != null) ValueFormatters.formatForDisplay(criterion, rawValue)
            else if (presets.isNotEmpty()) "Autre heure..."
            else "Choisir l'heure",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }

      if (currentMinutes != null) {
        OutlinedButton(
          onClick = {
            val next = ((currentMinutes - 15) % 1440 + 1440) % 1440
            onSetRawValue(ValueFormatters.minutesToHhMm(next))
          },
          modifier = Modifier.height(44.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("-15m")
        }
        OutlinedButton(
          onClick = {
            val next = (currentMinutes + 15) % 1440
            onSetRawValue(ValueFormatters.minutesToHhMm(next))
          },
          modifier = Modifier.height(44.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("+15m")
        }
        IconButton(onClick = onClearValue, modifier = Modifier.size(36.dp)) {
          Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer l'heure")
        }
      }
    }

    if (currentMinutes == null) {
      val refMinutes = smartDefault.yesterdayMinutes ?: smartDefault.defaultMinutes
      ObjectiveQuickFillChipsRow(
        hints = quickFillHints,
        currentRawValue = rawValue,
        onSelectRawValue = onSetRawValue,
        fallbackChipLabel =
          if (presets.isEmpty() && quickFillHints.yesterday == null && quickFillHints.habitual == null) {
            formatClock(smartDefault.defaultMinutes) to ValueFormatters.minutesToHhMm(refMinutes)
          } else null,
        extraChips =
          if (presets.isEmpty())
            listOf(
              "-15 min" to ValueFormatters.minutesToHhMm(((refMinutes - 15) % 1440 + 1440) % 1440),
              "+15 min" to ValueFormatters.minutesToHhMm((refMinutes + 15) % 1440),
            )
          else emptyList(),
      )
    } else {
      ObjectiveQuickFillChipsRow(
        hints = quickFillHints,
        currentRawValue = rawValue,
        onSelectRawValue = onSetRawValue,
      )
    }
  }
}

@Composable
private fun DurationInputRow(
  criterion: Criterion,
  rawValue: String?,
  smartDefault: TimeDurationSmartDefault,
  quickFillHints: ObjectiveQuickFillHints,
  presets: List<QuickValuePreset> = emptyList(),
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  val view = LocalView.current
  var showDurationDialog by remember { mutableStateOf(false) }
  val currentMinutes = rawValue?.let { ValueFormatters.hhMmToMinutes(it) }

  if (showDurationDialog) {
    val startMins = (currentMinutes ?: smartDefault.defaultMinutes).coerceIn(0, 1440)
    val initialHours = (startMins / 60).coerceIn(0, 24)
    val initialMinutes =
      if (initialHours == 24) 0 else (((startMins % 60) + 2) / 5 * 5).coerceIn(0, 55)
    var hours by remember { mutableIntStateOf(initialHours) }
    var minutes by remember { mutableIntStateOf(initialMinutes) }

    AlertDialog(
      onDismissRequest = { showDurationDialog = false },
      title = { Text(criterion.label) },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Durée : ${ValueFormatters.formatMinutesAsDuration(hours * 60 + minutes)}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text("Heures (0 à 24 h)", style = MaterialTheme.typography.labelMedium)
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..24).chunked(5).forEach { rowHours ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                rowHours.forEach { h ->
                  val isSelected = hours == h
                  Surface(
                    color =
                      if (isSelected) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(8.dp),
                    modifier =
                      Modifier.weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                          val (nextH, nextM) =
                            CriterionSmartDefaults.clampDurationPickerSelection(h, minutes)
                          hours = nextH
                          minutes = nextM
                        },
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = "${h}h",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color =
                          if (isSelected) MaterialTheme.colorScheme.onPrimary
                          else MaterialTheme.colorScheme.onSurface,
                      )
                    }
                  }
                }
              }
            }
          }
          Text("Minutes (pas de 5 min)", style = MaterialTheme.typography.labelMedium)
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            (0..55 step 5).toList().chunked(6).forEach { rowMins ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                rowMins.forEach { m ->
                  val enabled = hours < 24 || m == 0
                  val isSelected = minutes == m
                  Surface(
                    color =
                      when {
                        !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                        isSelected -> MaterialTheme.colorScheme.secondary
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                      },
                    shape = RoundedCornerShape(8.dp),
                    modifier =
                      Modifier.weight(1f)
                        .height(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = enabled) { minutes = m },
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Text(
                        text = String.format(Locale.ROOT, "%02d", m),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color =
                          when {
                            !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                            isSelected -> MaterialTheme.colorScheme.onSecondary
                            else -> MaterialTheme.colorScheme.onSurface
                          },
                      )
                    }
                  }
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onSetRawValue(ValueFormatters.minutesToHhMm(hours * 60 + minutes))
            showDurationDialog = false
          }
        ) {
          Text("Valider")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDurationDialog = false }) { Text("Annuler") }
      },
    )
  }

  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (presets.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(presets, key = { "dp_${it.rawValue}" }) { preset ->
          val presetMins = ValueFormatters.hhMmToMinutes(preset.rawValue)
          val isSelected = currentMinutes != null && currentMinutes == presetMins
          FilterChip(
            selected = isSelected,
            onClick = {
              performSelectionHaptic(view)
              onSetRawValue(preset.rawValue)
            },
            label = { Text(preset.label) },
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilledTonalButton(
        onClick = { showDurationDialog = true },
        modifier = Modifier.weight(1f).height(44.dp),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          text =
            if (currentMinutes != null) ValueFormatters.formatForDisplay(criterion, rawValue)
            else if (presets.isNotEmpty()) "Autre durée..."
            else "Choisir une durée",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }

      if (currentMinutes != null) {
        OutlinedButton(
          onClick = {
            val next = (currentMinutes - 15).coerceAtLeast(0)
            onSetRawValue(ValueFormatters.minutesToHhMm(next))
          },
          modifier = Modifier.height(44.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("-15m")
        }
        OutlinedButton(
          onClick = {
            val next = (currentMinutes + 15).coerceAtMost(1440)
            onSetRawValue(ValueFormatters.minutesToHhMm(next))
          },
          modifier = Modifier.height(44.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("+15m")
        }
        IconButton(onClick = onClearValue, modifier = Modifier.size(36.dp)) {
          Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer la durée")
        }
      }
    }

    ObjectiveQuickFillChipsRow(
      hints = quickFillHints,
      currentRawValue = rawValue,
      onSelectRawValue = onSetRawValue,
    )
  }
}

@Composable
private fun NumberInputRow(
  criterion: Criterion,
  rawValue: String,
  quickFillHints: ObjectiveQuickFillHints,
  presets: List<QuickValuePreset> = emptyList(),
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  val view = LocalView.current
  val normCurrent = ValueFormatters.normalizeRawValue(CriterionValueType.NUMBER, rawValue)
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (presets.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(presets, key = { "np_${it.rawValue}" }) { preset ->
          val normPreset = ValueFormatters.normalizeRawValue(CriterionValueType.NUMBER, preset.rawValue)
          val isSelected = normCurrent != null && normCurrent == normPreset
          FilterChip(
            selected = isSelected,
            onClick = {
              performSelectionHaptic(view)
              onSetRawValue(preset.rawValue)
            },
            label = { Text(preset.label) },
          )
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedTextField(
        value = rawValue,
        onValueChange = { input ->
          if (input.isEmpty() || input.matches(Regex("^\\d*[.,]?\\d*$"))) {
            onSetRawValue(input)
          }
        },
        label = {
          Text(
            if (criterion.unit.isNotBlank()) "Valeur (${criterion.unit})" else "Valeur numérique"
          )
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = Modifier.weight(1f),
      )

      OutlinedButton(
        onClick = {
          val current = rawValue.replace(',', '.').toDoubleOrNull() ?: 0.0
          val next = (current - 1.0).coerceAtLeast(0.0)
          onSetRawValue(
            if (next == next.toLong().toDouble()) next.toLong().toString() else next.toString()
          )
        },
        modifier = Modifier.height(44.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
      ) {
        Text("-1")
      }

      OutlinedButton(
        onClick = {
          val current = rawValue.replace(',', '.').toDoubleOrNull() ?: 0.0
          val next = current + 1.0
          onSetRawValue(
            if (next == next.toLong().toDouble()) next.toLong().toString() else next.toString()
          )
        },
        modifier = Modifier.height(44.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
      ) {
        Text("+1")
      }

      if (rawValue.isNotEmpty()) {
        IconButton(onClick = onClearValue, modifier = Modifier.size(36.dp)) {
          Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer")
        }
      }
    }

    ObjectiveQuickFillChipsRow(
      hints = quickFillHints,
      currentRawValue = rawValue,
      onSelectRawValue = onSetRawValue,
    )
  }
}

@Composable
private fun TextInputBlock(
  criterion: Criterion,
  rawValue: String,
  quickFillHints: ObjectiveQuickFillHints,
  suggestions: List<String>,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    OutlinedTextField(
      value = rawValue,
      onValueChange = onSetRawValue,
      label = { Text(criterion.label) },
      placeholder = { Text("Saisir ou choisir une suggestion...") },
      singleLine = true,
      trailingIcon = {
        if (rawValue.isNotEmpty()) {
          IconButton(onClick = onClearValue) {
            Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer")
          }
        }
      },
      modifier = Modifier.fillMaxWidth(),
    )
    val hintValues =
      setOfNotNull(quickFillHints.yesterday?.rawValue, quickFillHints.habitual?.rawValue)
    val remainingSuggestions =
      suggestions.filter { sug ->
        sug !in hintValues && !sug.equals(rawValue.trim(), ignoreCase = true)
      }
    ObjectiveQuickFillChipsRow(
      hints = quickFillHints,
      currentRawValue = rawValue,
      onSelectRawValue = onSetRawValue,
      extraChips = remainingSuggestions.map { it to it },
    )
  }
}

@Composable
private fun ObjectiveQuickFillChipsRow(
  hints: ObjectiveQuickFillHints,
  currentRawValue: String?,
  onSelectRawValue: (String) -> Unit,
  fallbackChipLabel: Pair<String, String>? = null,
  extraChips: List<Pair<String, String>> = emptyList(),
) {
  val view = LocalView.current
  val trimmedCurrent = currentRawValue?.trim().orEmpty()
  val showYesterday =
    hints.yesterday != null && !hints.yesterday.rawValue.equals(trimmedCurrent, ignoreCase = true)
  val showHabitual =
    hints.habitual != null && !hints.habitual.rawValue.equals(trimmedCurrent, ignoreCase = true)
  val hasAny = showYesterday || showHabitual || fallbackChipLabel != null || extraChips.isNotEmpty()
  if (!hasAny) return

  LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
    if (showYesterday) {
      val chip = hints.yesterday
      item(key = "qf_yesterday") {
        SuggestionChip(
          onClick = {
            performSelectionHaptic(view)
            onSelectRawValue(chip.rawValue)
          },
          label = { Text(chip.label) },
        )
      }
    }
    if (showHabitual) {
      val chip = hints.habitual
      item(key = "qf_habitual") {
        SuggestionChip(
          onClick = {
            performSelectionHaptic(view)
            onSelectRawValue(chip.rawValue)
          },
          label = { Text(chip.label) },
        )
      }
    }
    if (fallbackChipLabel != null) {
      item(key = "qf_fallback") {
        SuggestionChip(
          onClick = {
            performSelectionHaptic(view)
            onSelectRawValue(fallbackChipLabel.second)
          },
          label = { Text(fallbackChipLabel.first) },
        )
      }
    }
    items(extraChips, key = { "qf_extra_${it.first}" }) { (label, raw) ->
      SuggestionChip(
        onClick = {
          performSelectionHaptic(view)
          onSelectRawValue(raw)
        },
        label = { Text(label) },
      )
    }
  }
}

@Composable
private fun SavedEntrySummaryCard(
  entry: DailyEntry,
  criteria: List<Criterion>,
  milestone: LifeMilestone? = null,
  onEditClick: () -> Unit,
  onDeleteClick: () -> Unit,
  onMilestoneClick: () -> Unit = {},
) {
  val criteriaMap = remember(criteria) { criteria.associateBy { it.id } }
  val orderedValues =
    remember(entry, criteria) {
      criteria
        .mapNotNull { crit -> entry.values[crit.id]?.let { crit to it } }
        .ifEmpty {
          entry.values.entries.mapNotNull { (id, v) -> criteriaMap[id]?.let { it to v } }
        }
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(18.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(
          modifier =
            Modifier.size(36.dp)
              .clip(RoundedCornerShape(10.dp))
              .background(MaterialTheme.colorScheme.primaryContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Filled.Check,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        val filledCount = orderedValues.count { (_, raw) -> !ValueFormatters.isUnknownMarker(raw) }
        Column {
          Text(
            text = "Journée enregistrée ✓",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Entrée unique validée ($filledCount critère(s) renseigné(s))",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (entry.metadata.isAtypical) {
        Surface(
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
          shape = RoundedCornerShape(8.dp),
        ) {
          Text(
            text = "Journée atypique · pondération réduite en analyse (×0,25)",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
          )
        }
      }

      HorizontalDivider()

      orderedValues.forEach { (criterion, rawVal) ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = criterion.label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
          )
          Spacer(modifier = Modifier.width(8.dp))
          val formatted = ValueFormatters.formatForDisplay(criterion, rawVal)
          if (ValueFormatters.isUnknownMarker(rawVal)) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = formatted,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          } else if (criterion.valueType == CriterionValueType.SCALE_5) {
            val scoreInt = rawVal.toIntOrNull() ?: 3
            Surface(
              color = themedScoreSoftBackgroundColor(scoreInt),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, scoreContainerColor(scoreInt)),
            ) {
              Text(
                text = formatted,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = themedScoreOnSoftBackgroundColor(scoreInt),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          } else {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = formatted,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }
        }
      }

      if (entry.comment.isNotBlank()) {
        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Note libre",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(text = entry.comment, style = MaterialTheme.typography.bodyMedium)
        }
      }

      // Lot 2 #6: Optional life milestone marker on a saved day
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (milestone != null) {
          Surface(
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f),
            shape = RoundedCornerShape(8.dp),
            modifier =
              Modifier.weight(1f)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onMilestoneClick() },
          ) {
            Text(
              text = "📍 Jalon : ${milestone.title}",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        } else {
          TextButton(
            onClick = onMilestoneClick,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
          ) {
            Text(
              text = "📍 Marquer comme jalon",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(4.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Button(
          onClick = onEditClick,
          modifier = Modifier.weight(1f).height(48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Icon(imageVector = Icons.Filled.Edit, contentDescription = null)
          Spacer(modifier = Modifier.width(6.dp))
          Text("Modifier l'entrée")
        }

        OutlinedButton(
          onClick = onDeleteClick,
          modifier = Modifier.height(48.dp),
          shape = RoundedCornerShape(12.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.Delete,
            contentDescription = "Supprimer l'entrée",
            tint = MaterialTheme.colorScheme.error,
          )
        }
      }
    }
  }
}

@Composable
private fun PassiveCollectionDialog(
  capabilities: PassiveCapabilitiesStatus?,
  isSyncing: Boolean,
  lastMessage: String?,
  onRefreshCapabilities: () -> Unit,
  onHealthPermissionsUpdated: () -> Unit,
  onSetWeatherCity: (String?) -> Unit,
  onSyncNow: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val hcLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
      onHealthPermissionsUpdated()
    }
  val hcPerms = remember { PassiveCollectorManager.healthConnectPermissionStrings() }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Données automatiques") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(
          text = "Pré-remplissez automatiquement vos variables objectives pour éviter l'effort de saisie et réduire le biais de halo. Tout reste 100 % local.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // 1. UsageStatsManager
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val granted = capabilities?.usageAccessGranted == true
            Text(
              text = "1. Temps d'écran, Écrans soir & Coucher/Lever",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text =
                if (granted)
                  "Accès UsageStats autorisé ✓ · Corrige aussi la veille à J+1 si vous utilisez votre téléphone après saisie (hors journal)."
                else
                  "Autorisation système nécessaire pour lire le temps d'écran, détecter les écrans le soir (hors journal) et ajuster à J+1.",
              style = MaterialTheme.typography.bodySmall,
            )
            if (!granted) {
              OutlinedButton(
                onClick = {
                  runCatching { context.startActivity(PassiveCollectorManager.buildUsageAccessSettingsIntent()) }
                }
              ) {
                Text("Autoriser dans Paramètres")
              }
            }
          }
        }

        // 2. Health Connect
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val supported = capabilities?.healthConnectSupported == true
            val hcCount = capabilities?.healthConnectGrantedCount ?: 0
            val hcTotal = capabilities?.healthConnectTotalPermissions ?: hcPerms.size
            Text(
              text = "2. Health Connect (Sommeil, Pas, Sport, Eau, Kcal)",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text =
                when {
                  !supported -> "Disponible nativement à partir d'Android 14."
                  hcCount > 0 -> "$hcCount / $hcTotal autorisation(s) santé accordée(s) ✓"
                  else -> "Importe sommeil, pas, séances de sport, FC repos, eau et apports caloriques (si suivis dans une autre appli)."
                },
              style = MaterialTheme.typography.bodySmall,
            )
            if (supported && hcPerms.isNotEmpty() && hcCount < hcTotal) {
              OutlinedButton(onClick = { hcLauncher.launch(hcPerms) }) {
                Text("Autoriser Health Connect")
              }
            }
          }
        }

        // 3. Weather / Sunshine (Open-Meteo)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "3. Météo & Ensoleillement local (facultatif)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text = "Importe durée d'ensoleillement et température max via Open-Meteo (sans GPS ni compte).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
              FilterChip(
                selected = capabilities?.weatherCity == null,
                onClick = { onSetWeatherCity(null) },
                label = { Text("Désactivée") },
              )
            }
            items(PassiveCollectorManager.weatherCities, key = { it.id }) { city ->
              FilterChip(
                selected = capabilities?.weatherCity?.id == city.id,
                onClick = { onSetWeatherCity(city.id) },
                label = { Text(city.name) },
              )
            }
          }
        }

        if (lastMessage != null) {
          Text(
            text = lastMessage,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onRefreshCapabilities()
          onSyncNow()
        },
        enabled = !isSyncing,
      ) {
        Text(if (isSyncing) "Synchronisation..." else "Synchroniser ce jour")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Fermer") }
    },
  )
}

@Composable
private fun MilestoneEditDialog(
  dateLabel: String,
  existingMilestone: LifeMilestone?,
  onSave: (String) -> Unit,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  var title by remember(existingMilestone) { mutableStateOf(existingMilestone?.title.orEmpty()) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (existingMilestone != null) "Modifier le jalon" else "Marquer comme jalon") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text =
            "Un jalon ($dateLabel) s'affiche comme un repère vertical sur votre courbe temporelle avec comparaison automatique Avant / Après.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = title,
          onValueChange = { title = it },
          label = { Text("Titre du jalon") },
          placeholder = { Text("Ex. Nouveau rythme, Reprise sport, Vacances...") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(title) },
        enabled = title.trim().isNotEmpty(),
      ) {
        Text("Enregistrer")
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (existingMilestone != null) {
          TextButton(onClick = onDelete) {
            Text("Retirer", color = MaterialTheme.colorScheme.error)
          }
        }
        TextButton(onClick = onDismiss) { Text("Annuler") }
      }
    },
  )
}

fun formatFrenchDate(date: LocalDate): String {
  val formatted = date.format(frenchDateFormatter)
  return formatted.replaceFirstChar {
    if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
  }
}
