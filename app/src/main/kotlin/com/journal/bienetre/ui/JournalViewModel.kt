package com.journal.bienetre.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.journal.bienetre.analytics.CommentLexicalSignal
import com.journal.bienetre.analytics.ExperimentCandidateSuggestion
import com.journal.bienetre.analytics.NaturalLanguageInsightEngine
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.SurpriseAndNOf1Engine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.analytics.TabularRegressionReport
import com.journal.bienetre.data.AutoBackupManager
import com.journal.bienetre.data.AutoBackupStatus
import com.journal.bienetre.data.CsvExporter
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.data.JournalRepository
import com.journal.bienetre.data.PassiveCapabilitiesStatus
import com.journal.bienetre.data.PassiveCollectorManager
import com.journal.bienetre.model.AnalysisMilestoneProgress
import com.journal.bienetre.model.BenevolentStreakSummary
import com.journal.bienetre.model.CatchUpBannerState
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.CompletedQuestBadge
import com.journal.bienetre.model.CorrelationResult
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.DailyQuestState
import com.journal.bienetre.model.DerivedUiStateCalculator
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMetadataLogic
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.PassiveEveningReconciliationLogic
import com.journal.bienetre.model.PassiveMergePlan
import com.journal.bienetre.model.PassiveValueSuggestion
import com.journal.bienetre.model.QuestLogic
import com.journal.bienetre.model.SaveClosureSnapshot
import com.journal.bienetre.model.SmartReminderEstimate
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.SurveyRedundancyWarning
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.SurveyStarterProfile
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.notifications.DailyReminderManager
import com.journal.bienetre.notifications.WeeklyDigestManager
import com.journal.bienetre.widget.JournalMoodWidgetProvider
import java.io.File
import java.time.LocalDate
import java.time.ZonedDateTime
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DeletedCustomCriterionBackup(
  val criterion: Criterion,
  val valuesByDate: Map<String, String>,
  val draftValue: String?,
)

data class ClearedJournalBackup(
  val entries: List<DailyEntry>,
  val drafts: Map<String, EntryDraft>,
)

data class JournalUiState(
  val isInitialLoading: Boolean = true,
  val selectedDate: LocalDate = LocalDate.now(),
  val criteria: List<Criterion> = emptyList(),
  val entriesByDate: Map<String, DailyEntry> = emptyMap(),
  val draftsByDate: Map<String, EntryDraft> = emptyMap(),
  val draftValues: Map<String, String> = emptyMap(),
  val draftComment: String = "",
  val draftIsAtypical: Boolean = false,
  val isEditingExisting: Boolean = false,
  val currentFrozenOrderIds: List<String> = emptyList(),
  val currentOrderCounterbalanced: Boolean? = null,
  val showMissingRequiredErrors: Boolean = false,
  val delimiter: CsvDelimiter = CsvDelimiter.COMMA,
  val includeMetadataInCsv: Boolean = false,
  val antiBiasOrderEnabled: Boolean = false,
  val plannedMissingnessEnabled: Boolean = false,
  val autoAdvanceEnabled: Boolean = true,
  val isDemoMode: Boolean = false,
  val analysisTargetId: String = "satisfaction",
  val analysisGoal: OptimizationGoal = OptimizationGoal.MAXIMIZE,
  val applyBiasCorrections: Boolean = true,
  val includeMediatorsInModel: Boolean = false,
  val experiments: List<NOf1Experiment> = emptyList(),
  val milestonesByDate: Map<String, LifeMilestone> = emptyMap(),
  val simulatorOverrides: Map<String, String> = emptyMap(),
  val passiveCapabilities: PassiveCapabilitiesStatus? = null,
  val passiveSourceBadgesForDraft: Map<String, String> = emptyMap(),
  val passiveConflictSuggestionsForDraft: Map<String, PassiveValueSuggestion> = emptyMap(),
  val pendingUntrackedPassiveProposal: Map<String, PassiveValueSuggestion> = emptyMap(),
  val isSyncingPassive: Boolean = false,
  val lastPassiveSyncMessage: String? = null,
  val regressionReport: TabularRegressionReport? = null,
  val isAnalyzing: Boolean = false,
  val streakSummary: BenevolentStreakSummary = BenevolentStreakSummary(),
  val lastSaveClosure: SaveClosureSnapshot? = null,
  val isShortCatchUpMode: Boolean = false,
  val catchUpBannerDismissed: Boolean = false,
  val autoSyncSensorsEnabled: Boolean = true,
  val reminderEnabled: Boolean = false,
  val reminderManualMinutes: Int? = null,
  val morningSleepReminderEnabled: Boolean = false,
  val morningSleepReminderMinutes: Int = 8 * 60 + 30,
  val smartReminderEstimate: SmartReminderEstimate = SmartReminderEstimate(),
  val notificationPermissionGranted: Boolean = true,
  val activeEntryMode: EntryMode = EntryMode.FULL,
  // G3: Stored derived fields (recomputed only when underlying inputs change)
  val requiredCriteria: List<Criterion> = emptyList(),
  val optionalCriteria: List<Criterion> = emptyList(),
  val hiddenOptionalCriteria: List<Criterion> = emptyList(),
  val allOptionalCriteria: List<Criterion> = emptyList(),
  val sortedEntriesDesc: List<DailyEntry> = emptyList(),
  val activeCsvColumns: List<Criterion> = emptyList(),
  val csvText: String = "",
  val correlations: List<CorrelationResult> = emptyList(),
  val analyzableTargets: List<Criterion> = emptyList(),
  val textSuggestionsByCriterion: Map<String, List<String>> = emptyMap(),
  val analysisMilestone: AnalysisMilestoneProgress =
    Sprint2RegularityLogic.computeAnalysisMilestone(0),
  val catchUpGuidance: CatchUpBannerState? = null,
  val quickNoteTags: List<String> = emptyList(),
  // M12: Quests
  val dailyQuest: DailyQuestState? = null,
  val completedQuestBadges: List<CompletedQuestBadge> = emptyList(),
  val dismissedCompletedQuestIds: Set<String> = emptySet(),
  // M11 & H2: Weekly digest & Auto-backup
  val weeklyDigestEnabled: Boolean = false,
  val autoBackupStatus: AutoBackupStatus = AutoBackupStatus(),
  val isRunningAutoBackup: Boolean = false,
) {
  val selectedDateIso: String
    get() = selectedDate.toString()

  val existingEntry: DailyEntry?
    get() = entriesByDate[selectedDateIso]

  val isFormVisible: Boolean
    get() = existingEntry == null || isEditingExisting

  val isEffectiveOrderRandomized: Boolean
    get() = currentOrderCounterbalanced ?: antiBiasOrderEnabled

  val hasUnsavedDraft: Boolean
    get() =
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = existingEntry,
        draftValues = draftValues,
        draftComment = draftComment,
        isEditingExisting = isEditingExisting,
        draftIsAtypical = draftIsAtypical,
      )

  val missingRequiredCount: Int
    get() =
      requiredCriteria.count { crit ->
        !ValueFormatters.isSatisfiedForDraft(
          type = crit.valueType,
          raw = draftValues[crit.id],
          allowUnknownSkip = SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
        )
      }

  val canSaveCurrentEntry: Boolean
    get() = missingRequiredCount == 0

  val effectiveReminderMinutes: Int
    get() = reminderManualMinutes ?: smartReminderEstimate.minutesOfDay
}

@OptIn(ExperimentalCoroutinesApi::class)
class JournalViewModel(application: Application) : AndroidViewModel(application) {
  private val repository = JournalRepository(application)
  private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

  private val dbDispatcher = Dispatchers.IO.limitedParallelism(1)
  private val ioFlushScope = CoroutineScope(SupervisorJob() + dbDispatcher)
  private val initialLoadComplete = CompletableDeferred<Unit>()

  private val _uiState =
    MutableStateFlow(
      JournalUiState(
        delimiter =
          prefs.getString(KEY_CSV_DELIMITER, null)?.let {
            runCatching { CsvDelimiter.valueOf(it) }.getOrNull()
          } ?: CsvDelimiter.COMMA,
        includeMetadataInCsv = prefs.getBoolean(KEY_CSV_INCLUDE_METADATA, false),
        antiBiasOrderEnabled = prefs.getBoolean(KEY_ANTI_BIAS_ORDER, false),
        plannedMissingnessEnabled = prefs.getBoolean(KEY_PLANNED_MISSINGNESS, false),
        autoAdvanceEnabled = prefs.getBoolean(KEY_AUTO_ADVANCE, true),
        isDemoMode = repository.isDemoMode,
        passiveCapabilities = PassiveCollectorManager.getCapabilitiesStatus(application),
        autoSyncSensorsEnabled = prefs.getBoolean(KEY_AUTO_SYNC_SENSORS, true),
        reminderEnabled = DailyReminderManager.isReminderEnabled(application),
        reminderManualMinutes = DailyReminderManager.getManualReminderMinutes(application),
        morningSleepReminderEnabled = DailyReminderManager.isMorningSleepReminderEnabled(application),
        morningSleepReminderMinutes = DailyReminderManager.getMorningSleepReminderMinutes(application),
        notificationPermissionGranted = DailyReminderManager.hasNotificationPermission(application),
        weeklyDigestEnabled = WeeklyDigestManager.isEnabled(application),
        autoBackupStatus = AutoBackupManager.getStatus(application),
        dismissedCompletedQuestIds =
          prefs.getStringSet(KEY_DISMISSED_QUEST_BADGES, emptySet()).orEmpty(),
      )
    )
  val uiState: StateFlow<JournalUiState> = _uiState.asStateFlow()

  private var analysisJob: Job? = null
  private var draftSaveJob: Job? = null
  private var csvSyncJob: Job? = null
  private var csvSyncDirty: Boolean = false
  private var isAnalysisTabVisible: Boolean = false
  private var analysisDirty: Boolean = true
  private val autoSyncedDatesInSession = mutableSetOf<String>()

  // Passive form paradata session tracking
  private var sessionActiveDurationMs: Long = 0L
  private var sessionInteractionCount: Int = 0
  private var lastInteractionElapsedMs: Long = 0L
  private var sessionPassiveSensorCount: Int = 0

  init {
    viewModelScope.launch {
      reloadAllInternal(keepDraft = false, isInitial = true)
      withContext(dbDispatcher) {
        val state = _uiState.value
        repository.syncInternalCsv(state.delimiter, state.includeMetadataInCsv)
        DailyReminderManager.syncSchedule(getApplication(), state.entriesByDate.values.toList())
        DailyReminderManager.syncMorningSchedule(getApplication())
        WeeklyDigestManager.syncSchedule(getApplication())
        AutoBackupManager.syncSchedule(getApplication())
      }
      if (!initialLoadComplete.isCompleted) {
        initialLoadComplete.complete(Unit)
      }
      maybeAutoSyncPassiveForCurrentDate()
      reconcileYesterdayPassiveIfNeeded()
    }
  }

  override fun onCleared() {
    flushPendingDraft()
    super.onCleared()
  }

  private fun resetSessionTelemetry() {
    sessionActiveDurationMs = 0L
    sessionInteractionCount = 0
    lastInteractionElapsedMs = SystemClock.elapsedRealtime()
    sessionPassiveSensorCount = 0
  }

  private fun recordFormInteraction() {
    val now = SystemClock.elapsedRealtime()
    if (lastInteractionElapsedMs == 0L) {
      sessionActiveDurationMs += 600L
    } else {
      val delta = (now - lastInteractionElapsedMs).coerceIn(250L, 30_000L)
      sessionActiveDurationMs += delta
    }
    lastInteractionElapsedMs = now
    sessionInteractionCount++
  }

  private fun freezeOrderIfStarting(state: JournalUiState): Pair<List<String>, Boolean> {
    if (state.currentFrozenOrderIds.isNotEmpty()) {
      return state.currentFrozenOrderIds to state.isEffectiveOrderRandomized
    }
    val ids = (state.requiredCriteria + state.allOptionalCriteria).map { it.id }
    return ids to state.antiBiasOrderEnabled
  }

  private fun withOrderedCriteria(state: JournalUiState): JournalUiState {
    val passiveOrFilledOptionalIds =
      buildSet {
        addAll(state.passiveSourceBadgesForDraft.keys)
        state.draftValues.forEach { (id, v) ->
          if (v.isNotBlank()) add(id)
        }
      }
    val bundle =
      DerivedUiStateCalculator.computeOrderedListsWithRotation(
        criteria = state.criteria,
        selectedDate = state.selectedDate,
        antiBiasEnabled = state.isEffectiveOrderRandomized,
        frozenOrderIds = state.currentFrozenOrderIds,
        plannedMissingnessEnabled = state.plannedMissingnessEnabled,
        passiveOrFilledOptionalIds = passiveOrFilledOptionalIds,
      )
    return state.copy(
      requiredCriteria = bundle.required,
      optionalCriteria = bundle.optionalVisible,
      hiddenOptionalCriteria = bundle.optionalHidden,
      allOptionalCriteria = bundle.allOptional,
    )
  }

  private fun withCsvText(state: JournalUiState): JournalUiState {
    val csv =
      DerivedUiStateCalculator.computeCsvText(
        criteria = state.criteria,
        entries = state.entriesByDate.values,
        delimiter = state.delimiter,
        includeMetadata = state.includeMetadataInCsv,
      )
    return state.copy(csvText = csv)
  }

  private fun buildDraftForState(state: JournalUiState): EntryDraft? {
    val shouldPersist =
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = state.existingEntry,
        draftValues = state.draftValues,
        draftComment = state.draftComment,
        isEditingExisting = state.isEditingExisting,
        draftIsAtypical = state.draftIsAtypical,
      )
    if (!shouldPersist) return null
    return EntryDraft(
      date = state.selectedDateIso,
      values = state.draftValues,
      comment = state.draftComment,
      isEditingExisting = state.isEditingExisting,
      frozenOrderIds = state.currentFrozenOrderIds,
      orderCounterbalanced = state.isEffectiveOrderRandomized,
      activeDurationMs = sessionActiveDurationMs,
      interactionCount = sessionInteractionCount,
      updatedAt = System.currentTimeMillis(),
      isAtypical = state.draftIsAtypical,
    )
  }

  private fun applyDraftStateAndSyncMap(
    current: JournalUiState,
    nextValues: Map<String, String>,
    nextComment: String,
    nextIsAtypical: Boolean = current.draftIsAtypical,
    isEditingExisting: Boolean = current.isEditingExisting,
    frozenOrderIds: List<String> = current.currentFrozenOrderIds,
    orderCounterbalanced: Boolean? = current.currentOrderCounterbalanced,
    passiveSourceBadgesForDraft: Map<String, String> = current.passiveSourceBadgesForDraft,
    passiveConflictSuggestionsForDraft: Map<String, PassiveValueSuggestion> =
      current.passiveConflictSuggestionsForDraft,
  ): JournalUiState {
    val shouldPersist =
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = current.existingEntry,
        draftValues = nextValues,
        draftComment = nextComment,
        isEditingExisting = isEditingExisting,
        draftIsAtypical = nextIsAtypical,
      )
    val resetFreezeForEmptyNew = current.existingEntry == null && !shouldPersist
    val resolvedFrozenIds = if (resetFreezeForEmptyNew) emptyList() else frozenOrderIds
    val resolvedCounterbalanced = if (resetFreezeForEmptyNew) null else orderCounterbalanced

    val candidate =
      current.copy(
        draftValues = nextValues,
        draftComment = nextComment,
        draftIsAtypical = nextIsAtypical,
        isEditingExisting = isEditingExisting,
        currentFrozenOrderIds = resolvedFrozenIds,
        currentOrderCounterbalanced = resolvedCounterbalanced,
        passiveSourceBadgesForDraft = passiveSourceBadgesForDraft,
        passiveConflictSuggestionsForDraft = passiveConflictSuggestionsForDraft,
      )
    val draft = buildDraftForState(candidate)
    val nextDraftsMap =
      if (draft != null) current.draftsByDate + (current.selectedDateIso to draft)
      else current.draftsByDate - current.selectedDateIso
    val withDrafts = candidate.copy(draftsByDate = nextDraftsMap)
    val needsReorder =
      resolvedFrozenIds != current.currentFrozenOrderIds ||
        resolvedCounterbalanced != current.currentOrderCounterbalanced ||
        (current.plannedMissingnessEnabled &&
          (nextValues.keys != current.draftValues.keys ||
            passiveSourceBadgesForDraft.keys != current.passiveSourceBadgesForDraft.keys))
    return if (needsReorder) {
      withOrderedCriteria(withDrafts)
    } else {
      withDrafts
    }
  }

  private fun persistDraftSnapshotOnCurrentThread(state: JournalUiState) {
    val draft = buildDraftForState(state)
    if (draft != null) {
      repository.saveDraft(draft)
    } else {
      repository.deleteDraft(state.selectedDateIso)
    }
  }

  private fun scheduleDraftSave(debounceMs: Long = 300L) {
    draftSaveJob?.cancel()
    draftSaveJob =
      viewModelScope.launch {
        delay(debounceMs)
        val snapshot = _uiState.value
        withContext(dbDispatcher) {
          persistDraftSnapshotOnCurrentThread(snapshot)
        }
      }
  }

  fun flushPendingDraft() {
    draftSaveJob?.cancel()
    draftSaveJob = null
    val snapshot = _uiState.value
    val flushCsv = csvSyncDirty
    if (flushCsv) {
      csvSyncJob?.cancel()
      csvSyncJob = null
      csvSyncDirty = false
    }
    ioFlushScope.launch {
      persistDraftSnapshotOnCurrentThread(snapshot)
      if (flushCsv) {
        repository.syncInternalCsv(snapshot.delimiter, snapshot.includeMetadataInCsv)
      }
    }
  }

  private fun scheduleInternalCsvSync(debounceMs: Long = 1500L) {
    csvSyncDirty = true
    csvSyncJob?.cancel()
    csvSyncJob =
      viewModelScope.launch {
        delay(debounceMs)
        val snapshot = _uiState.value
        withContext(dbDispatcher) {
          repository.syncInternalCsv(snapshot.delimiter, snapshot.includeMetadataInCsv)
        }
        csvSyncDirty = false
      }
  }

  private fun reloadAllAsync(keepDraft: Boolean) {
    viewModelScope.launch { reloadAllInternal(keepDraft = keepDraft, isInitial = false) }
  }

  private suspend fun reloadAllInternal(keepDraft: Boolean, isInitial: Boolean) {
    val today = LocalDate.now()
    val loaded =
      withContext(dbDispatcher) {
        val criteria = repository.getAllCriteria()
        val entries = repository.getAllEntries().associateBy { it.date }
        val drafts = repository.getAllDrafts()
        var experiments = repository.getAllExperiments()

        // M12: Auto-complete expired N-of-1 experiments
        val expired = QuestLogic.findExpiredActiveExperiments(experiments, today)
        if (expired.isNotEmpty()) {
          expired.forEach { exp ->
            repository.saveExperiment(exp.copy(status = ExperimentStatus.COMPLETED))
          }
          experiments = repository.getAllExperiments()
        }

        val caps = PassiveCollectorManager.getCapabilitiesStatus(getApplication())
        val milestones = repository.getAllMilestones().associateBy { it.date }
        val demoMode = repository.isDemoMode
        LoadedDbSnapshot(
          criteria = criteria,
          entries = entries,
          drafts = drafts,
          experiments = experiments,
          milestones = milestones,
          caps = caps,
          demoMode = demoMode,
        )
      }

    val currentSnapshot = _uiState.value
    val validTargetId =
      if (loaded.criteria.any { it.id == currentSnapshot.analysisTargetId && it.valueType.isQuantitative }) {
        currentSnapshot.analysisTargetId
      } else {
        loaded.criteria.firstOrNull { it.valueType.isQuantitative }?.id ?: "satisfaction"
      }

    val derived =
      withContext(Dispatchers.Default) {
        val datasetDerived =
          DerivedUiStateCalculator.computeDatasetDerived(loaded.criteria, loaded.entries)
        val streakSummary =
          Sprint2RegularityLogic.computeBenevolentStreak(loaded.entries, today)
        val smartReminderEstimate =
          Sprint2RegularityLogic.computeSmartReminderTime(loaded.entries.values)
        val csvText =
          DerivedUiStateCalculator.computeCsvText(
            criteria = loaded.criteria,
            entries = loaded.entries.values,
            delimiter = currentSnapshot.delimiter,
            includeMetadata = currentSnapshot.includeMetadataInCsv,
          )
        val milestone =
          DerivedUiStateCalculator.computeAnalysisMilestone(
            criteria = loaded.criteria,
            entriesByDate = loaded.entries,
            analysisTargetId = validTargetId,
          )
        val catchUp =
          DerivedUiStateCalculator.computeCatchUpGuidance(
            entriesByDate = loaded.entries,
            selectedDate = currentSnapshot.selectedDate,
            dismissed = currentSnapshot.catchUpBannerDismissed,
            today = today,
          )
        val quickTags =
          DerivedUiStateCalculator.computeQuickNoteTags(
            entries = loaded.entries.values,
            surpriseReport = currentSnapshot.regressionReport?.surpriseReport,
            criteria = loaded.criteria,
          )
        val dailyQuest =
          QuestLogic.computeDailyQuest(loaded.experiments, currentSnapshot.selectedDate)
        val completedBadges =
          QuestLogic.computeCompletedQuestBadges(loaded.experiments, today)
        DerivedReloadBundle(
          datasetDerived = datasetDerived,
          streakSummary = streakSummary,
          smartReminderEstimate = smartReminderEstimate,
          csvText = csvText,
          milestone = milestone,
          catchUp = catchUp,
          quickTags = quickTags,
          dailyQuest = dailyQuest,
          completedBadges = completedBadges,
        )
      }

    var restoredDraftForSelected: EntryDraft? = null
    if (!keepDraft) {
      resetSessionTelemetry()
      restoredDraftForSelected = loaded.drafts[_uiState.value.selectedDateIso]
      if (restoredDraftForSelected != null) {
        sessionActiveDurationMs = restoredDraftForSelected.activeDurationMs
        sessionInteractionCount = restoredDraftForSelected.interactionCount
        lastInteractionElapsedMs = SystemClock.elapsedRealtime()
      }
    }

    _uiState.update { current ->
      val existing = loaded.entries[current.selectedDateIso]
      val baseUpdated =
        if (keepDraft) {
          current.copy(
            isInitialLoading = false,
            criteria = loaded.criteria,
            entriesByDate = loaded.entries,
            draftsByDate = loaded.drafts,
            experiments = loaded.experiments,
            milestonesByDate = loaded.milestones,
            passiveCapabilities = loaded.caps,
            isDemoMode = loaded.demoMode,
            analysisTargetId = validTargetId,
            streakSummary = derived.streakSummary,
            smartReminderEstimate = derived.smartReminderEstimate,
            sortedEntriesDesc = derived.datasetDerived.sortedEntriesDesc,
            activeCsvColumns = derived.datasetDerived.activeCsvColumns,
            csvText = derived.csvText,
            correlations = derived.datasetDerived.correlations,
            analyzableTargets = derived.datasetDerived.analyzableTargets,
            textSuggestionsByCriterion = derived.datasetDerived.textSuggestionsByCriterion,
            analysisMilestone = derived.milestone,
            catchUpGuidance = derived.catchUp,
            quickNoteTags = derived.quickTags,
            dailyQuest = derived.dailyQuest,
            completedQuestBadges = derived.completedBadges,
          )
        } else if (restoredDraftForSelected != null) {
          current.copy(
            isInitialLoading = false,
            criteria = loaded.criteria,
            entriesByDate = loaded.entries,
            draftsByDate = loaded.drafts,
            experiments = loaded.experiments,
            milestonesByDate = loaded.milestones,
            passiveCapabilities = loaded.caps,
            isDemoMode = loaded.demoMode,
            draftValues = restoredDraftForSelected.values,
            draftComment = restoredDraftForSelected.comment,
            draftIsAtypical = restoredDraftForSelected.isAtypical,
            isEditingExisting = existing != null,
            currentFrozenOrderIds = restoredDraftForSelected.frozenOrderIds,
            currentOrderCounterbalanced = restoredDraftForSelected.orderCounterbalanced,
            showMissingRequiredErrors = false,
            passiveSourceBadgesForDraft = emptyMap(),
            passiveConflictSuggestionsForDraft = emptyMap(),
            pendingUntrackedPassiveProposal = emptyMap(),
            analysisTargetId = validTargetId,
            streakSummary = derived.streakSummary,
            smartReminderEstimate = derived.smartReminderEstimate,
            sortedEntriesDesc = derived.datasetDerived.sortedEntriesDesc,
            activeCsvColumns = derived.datasetDerived.activeCsvColumns,
            csvText = derived.csvText,
            correlations = derived.datasetDerived.correlations,
            analyzableTargets = derived.datasetDerived.analyzableTargets,
            textSuggestionsByCriterion = derived.datasetDerived.textSuggestionsByCriterion,
            analysisMilestone = derived.milestone,
            catchUpGuidance = derived.catchUp,
            quickNoteTags = derived.quickTags,
            dailyQuest = derived.dailyQuest,
            completedQuestBadges = derived.completedBadges,
          )
        } else {
          current.copy(
            isInitialLoading = false,
            criteria = loaded.criteria,
            entriesByDate = loaded.entries,
            draftsByDate = loaded.drafts,
            experiments = loaded.experiments,
            milestonesByDate = loaded.milestones,
            passiveCapabilities = loaded.caps,
            isDemoMode = loaded.demoMode,
            draftValues = existing?.values ?: emptyMap(),
            draftComment = existing?.comment ?: "",
            draftIsAtypical = existing?.metadata?.isAtypical ?: false,
            isEditingExisting = false,
            currentFrozenOrderIds = emptyList(),
            currentOrderCounterbalanced = null,
            showMissingRequiredErrors = false,
            passiveSourceBadgesForDraft = emptyMap(),
            passiveConflictSuggestionsForDraft = emptyMap(),
            pendingUntrackedPassiveProposal = emptyMap(),
            analysisTargetId = validTargetId,
            streakSummary = derived.streakSummary,
            smartReminderEstimate = derived.smartReminderEstimate,
            sortedEntriesDesc = derived.datasetDerived.sortedEntriesDesc,
            activeCsvColumns = derived.datasetDerived.activeCsvColumns,
            csvText = derived.csvText,
            correlations = derived.datasetDerived.correlations,
            analyzableTargets = derived.datasetDerived.analyzableTargets,
            textSuggestionsByCriterion = derived.datasetDerived.textSuggestionsByCriterion,
            analysisMilestone = derived.milestone,
            catchUpGuidance = derived.catchUp,
            quickNoteTags = derived.quickTags,
            dailyQuest = derived.dailyQuest,
            completedQuestBadges = derived.completedBadges,
          )
        }
      withOrderedCriteria(baseUpdated)
    }

    scheduleRegressionAnalysis(debounceMs = if (isInitial) 0L else 1500L)
  }

  fun setAnalysisTabVisible(visible: Boolean) {
    isAnalysisTabVisible = visible
    if (visible) {
      if (analysisDirty || _uiState.value.regressionReport == null) {
        scheduleRegressionAnalysis(debounceMs = 0L)
      }
    } else {
      analysisJob?.cancel()
      analysisJob = null
    }
  }

  private fun scheduleRegressionAnalysis(debounceMs: Long = 1200L) {
    analysisDirty = true
    if (!isAnalysisTabVisible) {
      return
    }
    val initialSnap = _uiState.value
    val targetExists =
      initialSnap.criteria.any { it.id == initialSnap.analysisTargetId && it.valueType.isQuantitative }
    if (!targetExists) return

    analysisJob?.cancel()
    analysisJob =
      viewModelScope.launch {
        if (debounceMs > 0L) {
          delay(debounceMs)
        }
        val snapshot = _uiState.value
        _uiState.update { it.copy(isAnalyzing = true) }
        val report =
          withContext(Dispatchers.Default) {
            val today = LocalDate.now()
            val todayEntryValues = snapshot.entriesByDate[today.toString()]?.values.orEmpty()
            val effectiveTodayValues =
              if (snapshot.selectedDate == today) snapshot.draftValues else todayEntryValues
            val entryList = snapshot.entriesByDate.values.toList()
            val primary =
              TabularAnalyticsEngine.analyze(
                criteria = snapshot.criteria,
                entries = entryList,
                targetCriterionId = snapshot.analysisTargetId,
                goal = snapshot.analysisGoal,
                applyBiasCorrections = snapshot.applyBiasCorrections,
                includeMediatorsInModel = snapshot.includeMediatorsInModel,
                todayDate = today,
                todayDraftValues = effectiveTodayValues,
                simulatorOverrides = snapshot.simulatorOverrides,
                experiments = snapshot.experiments,
                milestones = snapshot.milestonesByDate.values.toList(),
              )
            if (snapshot.applyBiasCorrections && primary.sampleSize >= 7) {
              val rawBaseline =
                TabularAnalyticsEngine.analyze(
                  criteria = snapshot.criteria,
                  entries = entryList,
                  targetCriterionId = snapshot.analysisTargetId,
                  goal = snapshot.analysisGoal,
                  applyBiasCorrections = false,
                  includeMediatorsInModel = snapshot.includeMediatorsInModel,
                  todayDate = today,
                  todayDraftValues = effectiveTodayValues,
                  simulatorOverrides = snapshot.simulatorOverrides,
                  experiments = snapshot.experiments,
                  milestones = snapshot.milestonesByDate.values.toList(),
                )
              primary.copy(rawComparisonRSquared = rawBaseline.rSquared)
            } else {
              primary
            }
          }
        val quickTags =
          withContext(Dispatchers.Default) {
            DerivedUiStateCalculator.computeQuickNoteTags(
              entries = snapshot.entriesByDate.values,
              surpriseReport = report.surpriseReport,
              criteria = snapshot.criteria,
            )
          }
        analysisDirty = false
        _uiState.update {
          it.copy(
            regressionReport = report,
            isAnalyzing = false,
            quickNoteTags = quickTags,
          )
        }
      }
  }

  fun selectDate(date: LocalDate) {
    val today = LocalDate.now()
    val clamped = if (date.isAfter(today)) today else date
    if (clamped == _uiState.value.selectedDate) return

    flushPendingDraft()
    resetSessionTelemetry()

    val targetIso = clamped.toString()
    val restoredDraft = _uiState.value.draftsByDate[targetIso]
    if (restoredDraft != null) {
      sessionActiveDurationMs = restoredDraft.activeDurationMs
      sessionInteractionCount = restoredDraft.interactionCount
      lastInteractionElapsedMs = SystemClock.elapsedRealtime()
    }

    _uiState.update { current ->
      val existing = current.entriesByDate[targetIso]
      val nextCatchUp =
        DerivedUiStateCalculator.computeCatchUpGuidance(
          entriesByDate = current.entriesByDate,
          selectedDate = clamped,
          dismissed = current.catchUpBannerDismissed,
          today = today,
        )
      val nextQuest = QuestLogic.computeDailyQuest(current.experiments, clamped)
      val updated =
        if (restoredDraft != null) {
          current.copy(
            selectedDate = clamped,
            draftValues = restoredDraft.values,
            draftComment = restoredDraft.comment,
            draftIsAtypical = restoredDraft.isAtypical,
            isEditingExisting = existing != null,
            currentFrozenOrderIds = restoredDraft.frozenOrderIds,
            currentOrderCounterbalanced = restoredDraft.orderCounterbalanced,
            showMissingRequiredErrors = false,
            passiveSourceBadgesForDraft = emptyMap(),
            passiveConflictSuggestionsForDraft = emptyMap(),
            pendingUntrackedPassiveProposal = emptyMap(),
            lastSaveClosure = null,
            isShortCatchUpMode = false,
            catchUpGuidance = nextCatchUp,
            dailyQuest = nextQuest,
          )
        } else {
          current.copy(
            selectedDate = clamped,
            draftValues = existing?.values ?: emptyMap(),
            draftComment = existing?.comment ?: "",
            draftIsAtypical = existing?.metadata?.isAtypical ?: false,
            isEditingExisting = false,
            currentFrozenOrderIds = emptyList(),
            currentOrderCounterbalanced = null,
            showMissingRequiredErrors = false,
            passiveSourceBadgesForDraft = emptyMap(),
            passiveConflictSuggestionsForDraft = emptyMap(),
            pendingUntrackedPassiveProposal = emptyMap(),
            lastSaveClosure = null,
            isShortCatchUpMode = false,
            catchUpGuidance = nextCatchUp,
            dailyQuest = nextQuest,
          )
        }
      withOrderedCriteria(updated)
    }
    maybeAutoSyncPassiveForCurrentDate()
  }

  fun previousDay() {
    selectDate(_uiState.value.selectedDate.minusDays(1))
  }

  fun nextDay() {
    val tomorrow = _uiState.value.selectedDate.plusDays(1)
    if (!tomorrow.isAfter(LocalDate.now())) {
      selectDate(tomorrow)
    }
  }

  fun toggleDiscreteValue(criterionId: String, rawValue: String) {
    if (_uiState.value.draftValues[criterionId] == rawValue) return
    recordFormInteraction()
    _uiState.update { current ->
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      val nextValues = current.draftValues.toMutableMap()
      nextValues[criterionId] = rawValue
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = nextValues,
        nextComment = current.draftComment,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
        passiveSourceBadgesForDraft = current.passiveSourceBadgesForDraft - criterionId,
        passiveConflictSuggestionsForDraft =
          current.passiveConflictSuggestionsForDraft - criterionId,
      )
    }
    scheduleDraftSave()
  }

  fun setRawValue(criterionId: String, rawValue: String) {
    recordFormInteraction()
    _uiState.update { current ->
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      val nextValues = current.draftValues.toMutableMap()
      if (rawValue.isEmpty()) {
        nextValues.remove(criterionId)
      } else {
        nextValues[criterionId] = rawValue
      }
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = nextValues,
        nextComment = current.draftComment,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
        passiveSourceBadgesForDraft = current.passiveSourceBadgesForDraft - criterionId,
        passiveConflictSuggestionsForDraft =
          current.passiveConflictSuggestionsForDraft - criterionId,
      )
    }
    scheduleDraftSave()
  }

  fun clearValue(criterionId: String) {
    recordFormInteraction()
    _uiState.update { current ->
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = current.draftValues - criterionId,
        nextComment = current.draftComment,
        passiveSourceBadgesForDraft = current.passiveSourceBadgesForDraft - criterionId,
        passiveConflictSuggestionsForDraft =
          current.passiveConflictSuggestionsForDraft - criterionId,
      )
    }
    scheduleDraftSave()
  }

  fun markCriterionUnknown(criterionId: String) {
    setRawValue(criterionId, ValueFormatters.UNKNOWN_VALUE_MARKER)
  }

  fun setComment(comment: String) {
    recordFormInteraction()
    _uiState.update { current ->
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = current.draftValues,
        nextComment = comment,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
      )
    }
    scheduleDraftSave()
  }

  fun toggleDraftAtypical() {
    recordFormInteraction()
    _uiState.update { current ->
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = current.draftValues,
        nextComment = current.draftComment,
        nextIsAtypical = !current.draftIsAtypical,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
      )
    }
    scheduleDraftSave()
  }

  fun flagMissingRequiredFields() {
    _uiState.update { it.copy(showMissingRequiredErrors = true) }
  }

  fun startEditingExisting() {
    resetSessionTelemetry()
    _uiState.update { current ->
      val existing = current.existingEntry ?: return@update current
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      withOrderedCriteria(
        current.copy(
          draftValues = existing.values,
          draftComment = existing.comment,
          draftIsAtypical = existing.metadata.isAtypical,
          isEditingExisting = true,
          currentFrozenOrderIds = frozenIds,
          currentOrderCounterbalanced = counterbalanced,
          showMissingRequiredErrors = false,
          lastSaveClosure = null,
        )
      )
    }
  }

  fun cancelEditingExisting() {
    draftSaveJob?.cancel()
    draftSaveJob = null
    val dateIso = _uiState.value.selectedDateIso
    viewModelScope.launch(dbDispatcher) {
      repository.deleteDraft(dateIso)
    }
    resetSessionTelemetry()
    _uiState.update { current ->
      val existing = current.existingEntry
      withOrderedCriteria(
        current.copy(
          draftValues = existing?.values ?: emptyMap(),
          draftComment = existing?.comment ?: "",
          draftIsAtypical = existing?.metadata?.isAtypical ?: false,
          draftsByDate = current.draftsByDate - dateIso,
          passiveSourceBadgesForDraft = emptyMap(),
          passiveConflictSuggestionsForDraft = emptyMap(),
          pendingUntrackedPassiveProposal = emptyMap(),
          isEditingExisting = false,
          currentFrozenOrderIds = emptyList(),
          currentOrderCounterbalanced = null,
          showMissingRequiredErrors = false,
        )
      )
    }
  }

  fun saveCurrentEntry(entryModeOverride: EntryMode? = null): Boolean {
    val state = _uiState.value
    if (!state.canSaveCurrentEntry) {
      flagMissingRequiredFields()
      return false
    }

    draftSaveJob?.cancel()
    draftSaveJob = null

    val resolvedMode = entryModeOverride ?: state.activeEntryMode
    val criteriaById = state.criteria.associateBy { it.id }
    val trackedIds =
      state.criteria.filter { it.trackingMode != TrackingMode.NONE }.map { it.id }.toSet()

    val normalizedValues = mutableMapOf<String, String>()
    for ((id, raw) in state.draftValues) {
      val crit = criteriaById[id] ?: continue
      val isAllowed = id in trackedIds || state.existingEntry?.values?.containsKey(id) == true
      if (!isAllowed) continue
      if (ValueFormatters.isUnknownMarker(raw)) {
        if (SurveyScienceCatalog.specFor(crit).allowUnknownSkip) {
          normalizedValues[id] = ValueFormatters.UNKNOWN_VALUE_MARKER
        }
        continue
      }
      val normalized = ValueFormatters.normalizeRawValue(crit.valueType, raw) ?: continue
      normalizedValues[id] = normalized
    }

    val nowZoned = ZonedDateTime.now()
    val nowMs = nowZoned.toInstant().toEpochMilli()
    val effectiveOrderRandomized =
      state.isEffectiveOrderRandomized ||
        resolvedMode == EntryMode.EXPRESS ||
        resolvedMode == EntryMode.WIDGET
    val metadata =
      EntryMetadataLogic.buildMetadataForSave(
        selectedDate = state.selectedDate,
        nowZoned = nowZoned,
        existingEntry = state.existingEntry,
        sessionActiveDurationMs = sessionActiveDurationMs,
        sessionInteractionCount = sessionInteractionCount,
        normalizedValuesCount = normalizedValues.size,
        isEffectiveOrderRandomized = effectiveOrderRandomized,
        sessionPassiveSensorCount = sessionPassiveSensorCount,
        resolvedMode = resolvedMode,
        isAtypical = state.draftIsAtypical,
      )

    val entry =
      DailyEntry(
        date = state.selectedDateIso,
        values = normalizedValues,
        comment = state.draftComment.trim(),
        updatedAt = nowMs,
        metadata = metadata,
      )

    val nextEntriesByDate = state.entriesByDate + (entry.date to entry)
    val nextDraftsByDate = state.draftsByDate - entry.date
    val nextStreak = Sprint2RegularityLogic.computeBenevolentStreak(nextEntriesByDate, LocalDate.now())
    val outcomeCriterion =
      state.criteria.firstOrNull { it.id == "satisfaction" }
        ?: state.criteria.firstOrNull { it.id == state.analysisTargetId }
        ?: state.criteria.firstOrNull { it.valueType.isQuantitative }
    val todayRaw = outcomeCriterion?.let { entry.values[it.id] }
    val todayScoreDisplay =
      if (outcomeCriterion != null && todayRaw != null) {
        ValueFormatters.formatForDisplay(outcomeCriterion, todayRaw)
      } else {
        null
      }
    val historicalMeanDisplay =
      if (outcomeCriterion != null && outcomeCriterion.valueType.isQuantitative) {
        val histNums =
          nextEntriesByDate.values.mapNotNull { e ->
            e.values[outcomeCriterion.id]?.let { raw ->
              ValueFormatters.toScalarOrMinutes(outcomeCriterion.valueType, raw)
            }
          }
        if (histNums.isNotEmpty() && outcomeCriterion.valueType != CriterionValueType.TIME_OF_DAY) {
          ValueFormatters.formatNumericPrediction(outcomeCriterion, histNums.average())
        } else {
          null
        }
      } else {
        null
      }
    val completionSeconds = ((metadata.activeDurationMs / 1000.0).roundToInt()).coerceAtLeast(1)
    val nextCorrelations =
      CsvExporter.computeCorrelations(state.criteria, nextEntriesByDate.values.toList())
    val hasActiveExperiment = state.experiments.any { it.status == ExperimentStatus.ACTIVE }
    val isSoberClosure =
      Sprint2RegularityLogic.shouldUseSoberClosure(
        outcomeCriterion = outcomeCriterion,
        rawOutcomeValue = todayRaw,
        hasActiveExperiment = hasActiveExperiment,
      )
    val insightText =
      if (isSoberClosure) {
        ""
      } else {
        NaturalLanguageInsightEngine.generateClosureInsight(
          criteria = state.criteria,
          entries = nextEntriesByDate.values,
          report = state.regressionReport,
          correlations = nextCorrelations,
          targetCriterionId = outcomeCriterion?.id ?: "satisfaction",
        )
      }

    resetSessionTelemetry()
    _uiState.update { current ->
      withOrderedCriteria(
        current.copy(
          entriesByDate = nextEntriesByDate,
          draftsByDate = nextDraftsByDate,
          draftValues = entry.values,
          draftComment = entry.comment,
          draftIsAtypical = entry.metadata.isAtypical,
          isEditingExisting = false,
          currentFrozenOrderIds = emptyList(),
          currentOrderCounterbalanced = null,
          showMissingRequiredErrors = false,
          passiveSourceBadgesForDraft = emptyMap(),
          passiveConflictSuggestionsForDraft = emptyMap(),
          pendingUntrackedPassiveProposal = emptyMap(),
          streakSummary = nextStreak,
          correlations = nextCorrelations,
          lastSaveClosure =
            SaveClosureSnapshot(
              dateIso = entry.date,
              completionSeconds = completionSeconds,
              streakDays = nextStreak.currentStreakDays,
              outcomeLabel = outcomeCriterion?.label ?: "Satisfaction",
              todayScoreDisplay = todayScoreDisplay,
              historicalMeanDisplay = historicalMeanDisplay,
              insightText = insightText,
              isSoberMode = isSoberClosure,
            ),
          isShortCatchUpMode = false,
          activeEntryMode = EntryMode.FULL,
        )
      )
    }

    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveDailyEntry(entry, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        repository.deleteDraft(entry.date)
        if (!repository.isDemoMode) {
          val allEntries = nextEntriesByDate.values.toList()
          if (entry.date == LocalDate.now().toString()) {
            DailyReminderManager.onTodayEntrySaved(getApplication(), allEntries)
          } else {
            DailyReminderManager.syncSchedule(getApplication(), allEntries)
          }
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
    return true
  }

  fun dismissSaveClosure() {
    _uiState.update { it.copy(lastSaveClosure = null) }
  }

  fun startGuidedCatchUp(date: LocalDate, shortMode: Boolean) {
    selectDate(date)
    _uiState.update {
      it.copy(isShortCatchUpMode = shortMode && date.isBefore(LocalDate.now()))
    }
  }

  fun setShortCatchUpMode(enabled: Boolean) {
    _uiState.update { it.copy(isShortCatchUpMode = enabled) }
  }

  fun dismissCatchUpBanner() {
    _uiState.update {
      it.copy(
        catchUpBannerDismissed = true,
        catchUpGuidance = null,
      )
    }
  }

  fun deleteEntryWithBackup(dateIso: String): DailyEntry? {
    flushPendingDraft()
    val state = _uiState.value
    val backup = state.entriesByDate[dateIso] ?: return null
    _uiState.update { it.copy(lastSaveClosure = null) }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.deleteDraft(dateIso)
        repository.deleteDailyEntry(dateIso, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        if (!repository.isDemoMode) {
          DailyReminderManager.syncSchedule(getApplication())
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
    return backup
  }

  fun deleteEntry(dateIso: String) {
    deleteEntryWithBackup(dateIso)
  }

  fun restoreDeletedEntry(entry: DailyEntry) {
    val state = _uiState.value
    val keepDraft = state.selectedDateIso != entry.date
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveDailyEntry(entry, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        if (!repository.isDemoMode) {
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = keepDraft, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun setTrackingMode(criterionId: String, mode: TrackingMode) {
    val state = _uiState.value
    if (mode != TrackingMode.NONE) {
      val declined = prefs.getStringSet(KEY_DECLINED_PASSIVE_CRITERIA, emptySet()).orEmpty()
      if (criterionId in declined) {
        prefs.edit().putStringSet(KEY_DECLINED_PASSIVE_CRITERIA, declined - criterionId).apply()
      }
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateTrackingMode(criterionId, mode, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun applyStarterProfileWithBackup(profile: SurveyStarterProfile): Map<String, TrackingMode> {
    val state = _uiState.value
    val previousModes = state.criteria.associate { it.id to it.trackingMode }
    val nextModes = SurveyScienceCatalog.buildTrackingModesForProfile(profile, state.criteria)
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateTrackingModesBatch(
          modesById = nextModes,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
    return previousModes
  }

  fun restoreTrackingModes(modesById: Map<String, TrackingMode>) {
    if (modesById.isEmpty()) return
    val state = _uiState.value
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateTrackingModesBatch(
          modesById = modesById,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun resolveRedundancyWarning(warning: SurveyRedundancyWarning) {
    val state = _uiState.value
    val updates =
      if (warning.id == "subjective_sport") {
        mapOf(
          "duree_sport" to warning.recommendedMode,
          "sport" to TrackingMode.NONE,
        )
      } else {
        mapOf(warning.criterionIdToAdjust to warning.recommendedMode)
      }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateTrackingModesBatch(
          modesById = updates,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun setCausalRole(criterionId: String, role: CausalRole) {
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateCausalRole(criterionId, role)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
    }
  }

  // E5: Reorder criteria via drag-and-drop or accessible move up/down
  fun reorderCriteria(orderedIds: List<String>) {
    if (orderedIds.isEmpty()) return
    val currentCriteria = _uiState.value.criteria
    val byId = currentCriteria.associateBy { it.id }
    val reordered =
      orderedIds.mapIndexedNotNull { idx, id ->
        byId[id]?.copy(sortOrder = idx + 1)
      }
    val remaining =
      currentCriteria
        .filter { it.id !in orderedIds.toSet() }
        .mapIndexed { idx, crit -> crit.copy(sortOrder = reordered.size + idx + 1) }
    val finalList = reordered + remaining

    _uiState.update { current ->
      withOrderedCriteria(current.copy(criteria = finalList))
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.updateCriteriaSortOrder(finalList.map { it.id })
      }
      scheduleInternalCsvSync()
    }
  }

  fun addCustomCriterion(
    label: String,
    category: String,
    lowLabel: String,
    highLabel: String,
    trackingMode: TrackingMode,
    valueType: CriterionValueType,
    unit: String,
    causalRole: CausalRole = CausalRole.inferDefault("", label, category, valueType),
    questionPrompt: String = "",
  ) {
    if (label.isBlank()) return
    val state = _uiState.value
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.addCustomCriterion(
          label = label,
          category = category,
          lowLabel = lowLabel,
          highLabel = highLabel,
          trackingMode = trackingMode,
          valueType = valueType,
          unit = unit,
          causalRole = causalRole,
          questionPrompt = questionPrompt,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun quickCreateCriterionFromLexicalSignal(signal: CommentLexicalSignal): Criterion? {
    val label = signal.suggestedCriterionLabel
    val state = _uiState.value
    val existing = state.criteria.firstOrNull { it.label.equals(label, ignoreCase = true) }
    if (existing != null) {
      if (existing.trackingMode == TrackingMode.NONE) {
        setTrackingMode(existing.id, TrackingMode.OPTIONAL)
      }
      return existing
    }
    val placeholderId = CsvExporter.slugifyCriterionId(label, state.criteria.map { it.id }.toSet())
    val previewCriterion =
      Criterion(
        id = placeholderId,
        label = label,
        category = "Loisirs & Environnement",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = (state.criteria.maxOfOrNull { it.sortOrder } ?: 0) + 1,
        isCustom = true,
        valueType = signal.suggestedValueType,
        unit = "",
        causalRole = CausalRole.LEVER,
      )
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.addCustomCriterion(
          label = label,
          category = "Loisirs & Environnement",
          lowLabel = "Non",
          highLabel = "Oui",
          trackingMode = TrackingMode.OPTIONAL,
          valueType = signal.suggestedValueType,
          unit = "",
          causalRole = CausalRole.LEVER,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
    return previewCriterion
  }

  fun deleteCustomCriterionWithBackup(criterionId: String): DeletedCustomCriterionBackup? {
    val state = _uiState.value
    val criterion =
      state.criteria.firstOrNull { it.id == criterionId && it.isCustom } ?: return null
    val valuesByDate =
      state.entriesByDate
        .mapNotNull { (date, entry) -> entry.values[criterionId]?.let { date to it } }
        .toMap()
    val backup =
      DeletedCustomCriterionBackup(
        criterion = criterion,
        valuesByDate = valuesByDate,
        draftValue = state.draftValues[criterionId],
      )
    _uiState.update {
      it.copy(
        draftValues = it.draftValues - criterionId,
        passiveSourceBadgesForDraft = it.passiveSourceBadgesForDraft - criterionId,
        passiveConflictSuggestionsForDraft = it.passiveConflictSuggestionsForDraft - criterionId,
      )
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.deleteCustomCriterion(criterionId, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
    return backup
  }

  fun deleteCustomCriterion(criterionId: String) {
    deleteCustomCriterionWithBackup(criterionId)
  }

  fun restoreCustomCriterion(backup: DeletedCustomCriterionBackup) {
    val state = _uiState.value
    if (backup.draftValue != null) {
      _uiState.update { current ->
        current.copy(draftValues = current.draftValues + (backup.criterion.id to backup.draftValue))
      }
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.restoreCustomCriterion(
          criterion = backup.criterion,
          valuesByDate = backup.valuesByDate,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun setDelimiter(delimiter: CsvDelimiter) {
    prefs.edit().putString(KEY_CSV_DELIMITER, delimiter.name).apply()
    _uiState.update { current -> withCsvText(current.copy(delimiter = delimiter)) }
    scheduleInternalCsvSync(debounceMs = 400L)
  }

  fun toggleIncludeMetadataInCsv() {
    val next = !_uiState.value.includeMetadataInCsv
    prefs.edit().putBoolean(KEY_CSV_INCLUDE_METADATA, next).apply()
    _uiState.update { current -> withCsvText(current.copy(includeMetadataInCsv = next)) }
    scheduleInternalCsvSync(debounceMs = 400L)
  }

  fun toggleAntiBiasOrder() {
    val next = !_uiState.value.antiBiasOrderEnabled
    prefs.edit().putBoolean(KEY_ANTI_BIAS_ORDER, next).apply()
    _uiState.update { current -> withOrderedCriteria(current.copy(antiBiasOrderEnabled = next)) }
  }

  fun togglePlannedMissingness() {
    val next = !_uiState.value.plannedMissingnessEnabled
    prefs.edit().putBoolean(KEY_PLANNED_MISSINGNESS, next).apply()
    _uiState.update { current ->
      withOrderedCriteria(current.copy(plannedMissingnessEnabled = next))
    }
  }

  fun saveMilestone(dateIso: String, title: String) {
    val cleanTitle = title.trim()
    if (cleanTitle.isEmpty()) return
    val milestone = LifeMilestone(date = dateIso, title = cleanTitle)
    _uiState.update { current ->
      current.copy(milestonesByDate = current.milestonesByDate + (dateIso to milestone))
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveMilestone(milestone)
      }
      scheduleRegressionAnalysis(debounceMs = 0L)
    }
  }

  fun deleteMilestone(dateIso: String) {
    _uiState.update { current ->
      current.copy(milestonesByDate = current.milestonesByDate - dateIso)
    }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.deleteMilestone(dateIso)
      }
      scheduleRegressionAnalysis(debounceMs = 0L)
    }
  }

  fun toggleAutoAdvance() {
    val next = !_uiState.value.autoAdvanceEnabled
    prefs.edit().putBoolean(KEY_AUTO_ADVANCE, next).apply()
    _uiState.update { it.copy(autoAdvanceEnabled = next) }
  }

  fun toggleApplyBiasCorrections() {
    _uiState.update { it.copy(applyBiasCorrections = !it.applyBiasCorrections) }
    scheduleRegressionAnalysis(debounceMs = 0L)
  }

  fun toggleIncludeMediatorsInModel() {
    _uiState.update { it.copy(includeMediatorsInModel = !it.includeMediatorsInModel) }
    scheduleRegressionAnalysis(debounceMs = 0L)
  }

  fun setSimulatorOverride(criterionId: String, rawValue: String?) {
    _uiState.update { current ->
      val next = current.simulatorOverrides.toMutableMap()
      if (rawValue == null) next.remove(criterionId) else next[criterionId] = rawValue
      current.copy(simulatorOverrides = next)
    }
    scheduleRegressionAnalysis(debounceMs = 300L)
  }

  fun clearSimulatorOverrides() {
    if (_uiState.value.simulatorOverrides.isEmpty()) return
    _uiState.update { it.copy(simulatorOverrides = emptyMap()) }
    scheduleRegressionAnalysis(debounceMs = 0L)
  }

  fun applyRescueActionToToday(criterionId: String, rawValue: String) {
    val today = LocalDate.now()
    if (_uiState.value.selectedDate != today) {
      selectDate(today)
    }
    recordFormInteraction()
    _uiState.update { current ->
      val existingToday = current.entriesByDate[today.toString()]
      val isEditing = existingToday != null
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      val nextValues = current.draftValues + (criterionId to rawValue)
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = nextValues,
        nextComment = current.draftComment,
        isEditingExisting = isEditing,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
      )
    }
    scheduleDraftSave()
    scheduleRegressionAnalysis(debounceMs = 1200L)
  }

  fun startExperimentFromSuggestion(suggestion: ExperimentCandidateSuggestion) {
    val startDate = LocalDate.now()
    val blockSize =
      if (
        SurpriseAndNOf1Engine.requiresTwoDayBlocks(
          suggestion.leverCriterion.id,
          suggestion.outcomeLagDays,
        )
      ) {
        2
      } else {
        1
      }
    val exp =
      NOf1Experiment(
        id = "exp_${UUID.randomUUID().toString().take(8)}",
        title = suggestion.title,
        leverCriterionId = suggestion.leverCriterion.id,
        targetCriterionId = _uiState.value.analysisTargetId,
        controlLabelA = suggestion.controlLabelA,
        interventionLabelB = suggestion.interventionLabelB,
        interventionRawValueB = suggestion.interventionRawValueB,
        controlRawValueA = suggestion.controlRawValueA,
        outcomeLagDays = suggestion.outcomeLagDays,
        startDate = startDate.toString(),
        durationDays = 14,
        scheduleAB =
          SurpriseAndNOf1Engine.generateCounterbalancedSchedule(
            durationDays = 14,
            seed = startDate.toEpochDay(),
            blockSize = blockSize,
          ),
        status = ExperimentStatus.ACTIVE,
      )
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveExperiment(exp)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
    }
  }

  fun recordExperimentAdherence(experimentId: String, dateIso: String, adhered: Boolean) {
    val exp = _uiState.value.experiments.firstOrNull { it.id == experimentId } ?: return
    val nextMap = exp.manualAdherenceByDate + (dateIso to adhered)
    val updatedExp = exp.copy(manualAdherenceByDate = nextMap)
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveExperiment(updatedExp)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
    }
  }

  fun applyExperimentAssignmentToDraft(experimentId: String, date: LocalDate) {
    val state = _uiState.value
    val exp = state.experiments.firstOrNull { it.id == experimentId } ?: return
    if (exp.assignmentForDate(date) == null) return
    val leverCriterion = state.criteria.firstOrNull { it.id == exp.leverCriterionId }
    val valueToApply =
      SurpriseAndNOf1Engine.resolveDraftAutoFillValue(exp, leverCriterion, date)
    if (valueToApply != null) {
      if (_uiState.value.selectedDate != date) {
        selectDate(date)
      }
      recordFormInteraction()
      _uiState.update { current ->
        val existing = current.entriesByDate[date.toString()]
        val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
        val nextValues = current.draftValues + (exp.leverCriterionId to valueToApply)
        applyDraftStateAndSyncMap(
          current = current,
          nextValues = nextValues,
          nextComment = current.draftComment,
          isEditingExisting = existing != null,
          frozenOrderIds = frozenIds,
          orderCounterbalanced = counterbalanced,
        )
      }
      scheduleDraftSave()
    }
    recordExperimentAdherence(experimentId, date.toString(), true)
  }

  // M12: One-tap quest toggle & badge dismissal
  fun toggleQuestDoneForSelectedDate(experimentId: String) {
    val state = _uiState.value
    val quest = state.dailyQuest ?: return
    if (quest.experiment.id != experimentId) return
    val date = state.selectedDate
    val dateIso = date.toString()
    if (!quest.isDoneForDate) {
      applyExperimentAssignmentToDraft(experimentId, date)
    } else {
      recordExperimentAdherence(experimentId, dateIso, false)
    }
  }

  fun dismissCompletedQuestBadge(experimentId: String) {
    val next = _uiState.value.dismissedCompletedQuestIds + experimentId
    prefs.edit().putStringSet(KEY_DISMISSED_QUEST_BADGES, next).apply()
    _uiState.update { it.copy(dismissedCompletedQuestIds = next) }
  }

  fun deleteExperiment(experimentId: String) {
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.deleteExperiment(experimentId)
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
    }
  }

  fun toggleAutoSyncSensors() {
    val next = !_uiState.value.autoSyncSensorsEnabled
    prefs.edit().putBoolean(KEY_AUTO_SYNC_SENSORS, next).apply()
    _uiState.update { it.copy(autoSyncSensorsEnabled = next) }
    if (next) {
      maybeAutoSyncPassiveForCurrentDate()
    }
  }

  fun refreshReminderCapabilities() {
    val granted = DailyReminderManager.hasNotificationPermission(getApplication())
    _uiState.update { it.copy(notificationPermissionGranted = granted) }
    if (_uiState.value.reminderEnabled) {
      DailyReminderManager.syncSchedule(getApplication())
    }
    if (_uiState.value.morningSleepReminderEnabled) {
      DailyReminderManager.syncMorningSchedule(getApplication())
    }
    if (_uiState.value.weeklyDigestEnabled) {
      WeeklyDigestManager.syncSchedule(getApplication())
    }
  }

  fun setReminderEnabled(enabled: Boolean) {
    DailyReminderManager.setReminderEnabled(getApplication(), enabled)
    val granted = DailyReminderManager.hasNotificationPermission(getApplication())
    _uiState.update {
      it.copy(
        reminderEnabled = enabled,
        notificationPermissionGranted = granted,
      )
    }
    DailyReminderManager.syncSchedule(getApplication())
  }

  fun setReminderManualTime(minutesOfDay: Int?) {
    DailyReminderManager.setManualReminderMinutes(getApplication(), minutesOfDay)
    _uiState.update { it.copy(reminderManualMinutes = minutesOfDay?.coerceIn(0, 1439)) }
    DailyReminderManager.syncSchedule(getApplication())
  }

  fun triggerPreviewReminderNotification(): Boolean =
    DailyReminderManager.showReminderNotificationIfUnfilled(getApplication(), forcePreview = true)

  // Lot 3 #10: Morning sleep micro-reminder with inline 1..5 draft actions
  fun setMorningSleepReminderEnabled(enabled: Boolean) {
    DailyReminderManager.setMorningSleepReminderEnabled(getApplication(), enabled)
    val granted = DailyReminderManager.hasNotificationPermission(getApplication())
    _uiState.update {
      it.copy(
        morningSleepReminderEnabled = enabled,
        notificationPermissionGranted = granted,
      )
    }
    DailyReminderManager.syncMorningSchedule(getApplication())
  }

  fun setMorningSleepReminderMinutes(minutesOfDay: Int) {
    val clamped = minutesOfDay.coerceIn(0, 1439)
    DailyReminderManager.setMorningSleepReminderMinutes(getApplication(), clamped)
    _uiState.update { it.copy(morningSleepReminderMinutes = clamped) }
    DailyReminderManager.syncMorningSchedule(getApplication())
  }

  fun triggerPreviewMorningSleepReminder(): Boolean =
    DailyReminderManager.showMorningSleepNotification(getApplication(), forcePreview = true)

  // M11: Weekly digest settings
  fun setWeeklyDigestEnabled(enabled: Boolean) {
    WeeklyDigestManager.setEnabled(getApplication(), enabled)
    val granted = DailyReminderManager.hasNotificationPermission(getApplication())
    _uiState.update {
      it.copy(
        weeklyDigestEnabled = enabled,
        notificationPermissionGranted = granted,
      )
    }
    WeeklyDigestManager.syncSchedule(getApplication())
  }

  fun triggerPreviewWeeklyDigest(): Boolean =
    WeeklyDigestManager.showWeeklyDigestNotification(getApplication(), forcePreview = true)

  // H2: Auto-backup settings & manual trigger
  fun setAutoBackupEnabled(enabled: Boolean) {
    AutoBackupManager.setEnabled(getApplication(), enabled)
    AutoBackupManager.syncSchedule(getApplication())
    _uiState.update { it.copy(autoBackupStatus = AutoBackupManager.getStatus(getApplication())) }
  }

  fun setAutoBackupFolder(uri: Uri) {
    viewModelScope.launch {
      withContext(dbDispatcher) {
        AutoBackupManager.saveFolderTreeUri(getApplication(), uri)
        AutoBackupManager.syncSchedule(getApplication())
      }
      _uiState.update { it.copy(autoBackupStatus = AutoBackupManager.getStatus(getApplication())) }
    }
  }

  fun runAutoBackupNow(onResult: (String) -> Unit) {
    val state = _uiState.value
    viewModelScope.launch {
      _uiState.update { it.copy(isRunningAutoBackup = true) }
      val result =
        withContext(dbDispatcher) {
          AutoBackupManager.performBackupNow(
            context = getApplication(),
            delimiter = state.delimiter,
            includeMetadata = state.includeMetadataInCsv,
          )
        }
      _uiState.update {
        it.copy(
          isRunningAutoBackup = false,
          autoBackupStatus = AutoBackupManager.getStatus(getApplication()),
        )
      }
      val msg =
        result.fold(
          onSuccess = { fileName -> "Sauvegarde créée : $fileName" },
          onFailure = { err -> err.localizedMessage ?: "Échec de la sauvegarde" },
        )
      onResult(msg)
    }
  }

  suspend fun handleOpenedFromReminder() {
    prepareExpressLaunch(launchMode = EntryMode.EXPRESS)
  }

  suspend fun prepareExpressLaunch(
    prefilledSatisfactionScore: Int? = null,
    launchMode: EntryMode = EntryMode.EXPRESS,
  ): Boolean {
    initialLoadComplete.await()
    DailyReminderManager.dismissNotification(getApplication())
    if (repository.isDemoMode && launchMode == EntryMode.WIDGET) {
      exitDemoModeSync()
    }
    val today = LocalDate.now()
    if (_uiState.value.selectedDate != today) {
      selectDate(today)
    }

    val validScore = prefilledSatisfactionScore?.takeIf { it in 1..5 }
    if (validScore != null) {
      if (_uiState.value.existingEntry != null && !_uiState.value.isEditingExisting) {
        startEditingExisting()
      }
      recordFormInteraction()
      _uiState.update { current ->
        val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
        val nextValues = current.draftValues + ("satisfaction" to validScore.toString())
        applyDraftStateAndSyncMap(
          current = current,
          nextValues = nextValues,
          nextComment = current.draftComment,
          frozenOrderIds = frozenIds,
          orderCounterbalanced = counterbalanced,
        ).copy(activeEntryMode = launchMode)
      }
      val snap = _uiState.value
      withContext(dbDispatcher) {
        persistDraftSnapshotOnCurrentThread(snap)
      }
    } else {
      _uiState.update { it.copy(activeEntryMode = launchMode) }
    }

    val after = _uiState.value
    return after.requiredCriteria.isNotEmpty() && after.isFormVisible
  }

  fun appendQuickNoteAfterExpressSave(addition: String, isTag: Boolean = false) {
    val clean = addition.trim()
    if (clean.isEmpty()) return
    val state = _uiState.value
    val existing = state.existingEntry ?: return
    val nextComment =
      if (isTag) {
        Sprint3ZeroFrictionLogic.appendQuickTagToNote(existing.comment, clean)
      } else {
        val base = existing.comment.trimEnd()
        when {
          base.isEmpty() -> clean
          base.endsWith(".") || base.endsWith("!") || base.endsWith("?") -> "$base $clean"
          else -> "$base. $clean"
        }
      }
    if (nextComment == existing.comment) return
    val updated = existing.copy(comment = nextComment, updatedAt = System.currentTimeMillis())
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.saveDailyEntry(updated, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        if (!repository.isDemoMode) {
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  private fun maybeAutoSyncPassiveForCurrentDate() {
    val state = _uiState.value
    if (
      !state.autoSyncSensorsEnabled ||
        state.isDemoMode ||
        state.existingEntry != null ||
        state.isSyncingPassive
    ) {
      return
    }
    val caps = state.passiveCapabilities ?: return
    val hasActiveSources =
      caps.usageAccessGranted || caps.healthConnectGrantedCount > 0 || caps.weatherCity != null
    if (!hasActiveSources) return
    val dateIso = state.selectedDateIso
    if (dateIso in autoSyncedDatesInSession) return
    autoSyncedDatesInSession.add(dateIso)
    syncPassiveSensorsForSelectedDate(silentAuto = true)
  }

  fun refreshPassiveCapabilities() {
    val caps = PassiveCollectorManager.getCapabilitiesStatus(getApplication())
    _uiState.update { it.copy(passiveCapabilities = caps) }
  }

  fun onAppResumed(onAutoSynced: (String) -> Unit = {}) {
    val prevCaps = _uiState.value.passiveCapabilities
    val newCaps = PassiveCollectorManager.getCapabilitiesStatus(getApplication())
    val notifGranted = DailyReminderManager.hasNotificationPermission(getApplication())
    _uiState.update {
      it.copy(
        passiveCapabilities = newCaps,
        notificationPermissionGranted = notifGranted,
        autoBackupStatus = AutoBackupManager.getStatus(getApplication()),
      )
    }
    if (_uiState.value.reminderEnabled) {
      DailyReminderManager.syncSchedule(getApplication())
    }
    if (_uiState.value.morningSleepReminderEnabled) {
      DailyReminderManager.syncMorningSchedule(getApplication())
    }
    if (_uiState.value.weeklyDigestEnabled) {
      WeeklyDigestManager.syncSchedule(getApplication())
    }
    // Sync any background draft updates written by the morning sleep widget or inline notification
    if (!repository.isDemoMode) {
      viewModelScope.launch {
        val dbDrafts = withContext(dbDispatcher) { repository.getAllDrafts() }
        val todayIso = LocalDate.now().toString()
        val dbTodayDraft = dbDrafts[todayIso]
        if (dbTodayDraft != null) {
          _uiState.update { current ->
            val memDraft = current.draftsByDate[todayIso]
            if (memDraft != null && memDraft.updatedAt >= dbTodayDraft.updatedAt) {
              return@update current
            }
            val nextDraftsMap = current.draftsByDate + (todayIso to dbTodayDraft)
            if (current.selectedDateIso == todayIso && current.existingEntry == null) {
              val mergedValues = dbTodayDraft.values + current.draftValues
              val withMerged = current.copy(draftValues = mergedValues, draftsByDate = nextDraftsMap)
              if (current.plannedMissingnessEnabled) withOrderedCriteria(withMerged) else withMerged
            } else {
              current.copy(draftsByDate = nextDraftsMap)
            }
          }
        }
      }
    }
    val delim = _uiState.value.delimiter
    val includeMeta = _uiState.value.includeMetadataInCsv
    viewModelScope.launch {
      val ranBackup =
        withContext(dbDispatcher) {
          AutoBackupManager.runCatchUpIfDue(getApplication(), delim, includeMeta)
        }
      if (ranBackup) {
        _uiState.update { it.copy(autoBackupStatus = AutoBackupManager.getStatus(getApplication())) }
      }
    }
    val gainedPermission =
      prevCaps != null &&
        ((!prevCaps.usageAccessGranted && newCaps.usageAccessGranted) ||
          newCaps.healthConnectGrantedCount > prevCaps.healthConnectGrantedCount)
    if (gainedPermission && _uiState.value.isFormVisible && !_uiState.value.isSyncingPassive) {
      syncPassiveSensorsForSelectedDate(silentAuto = false, onResult = onAutoSynced)
    } else {
      maybeAutoSyncPassiveForCurrentDate()
    }
    reconcileYesterdayPassiveIfNeeded(onReconciled = onAutoSynced)
  }

  private fun reconcileYesterdayPassiveIfNeeded(onReconciled: (String) -> Unit = {}) {
    val state = _uiState.value
    if (!state.autoSyncSensorsEnabled || state.isDemoMode) return
    val caps = state.passiveCapabilities ?: return
    val hasActiveSources =
      caps.usageAccessGranted || caps.healthConnectGrantedCount > 0 || caps.weatherCity != null
    if (!hasActiveSources) return

    val yesterday = LocalDate.now().minusDays(1)
    val yesterdayIso = yesterday.toString()
    val yesterdayEntry = state.entriesByDate[yesterdayIso] ?: return
    val reconciledSet = prefs.getStringSet(KEY_RECONCILED_PASSIVE_DATES, emptySet()).orEmpty()
    val nowMs = System.currentTimeMillis()
    if (
      !PassiveEveningReconciliationLogic.isEligibleForNextDayReconciliation(
        entryDate = yesterday,
        nowEpochMs = nowMs,
        alreadyReconciledDates = reconciledSet,
      )
    ) {
      return
    }

    viewModelScope.launch {
      val submittedAt = yesterdayEntry.metadata.submittedAtEpochMs.takeIf { it > 0L }
      val collected =
        PassiveCollectorManager.collectForDate(
          context = getApplication(),
          date = yesterday,
          journalSubmittedAtMs = submittedAt,
        )
      val currentState = _uiState.value
      val liveYesterday = currentState.entriesByDate[yesterdayIso] ?: return@launch
      val reconciliation =
        PassiveEveningReconciliationLogic.planNextDayReconciliation(
          existingEntry = liveYesterday,
          criteria = currentState.criteria,
          freshPassiveValues = collected.suggestedValues,
        )

      val updatedReconciled =
        (prefs.getStringSet(KEY_RECONCILED_PASSIVE_DATES, emptySet()).orEmpty() + yesterdayIso)
          .sortedDescending()
          .take(14)
          .toSet()
      prefs.edit().putStringSet(KEY_RECONCILED_PASSIVE_DATES, updatedReconciled).apply()

      if (reconciliation.changedCriterionIds.isNotEmpty()) {
        val patchedEntry =
          reconciliation.updatedEntry.copy(
            updatedAt = System.currentTimeMillis(),
            metadata =
              reconciliation.updatedEntry.metadata.copy(
                passiveSensorCount =
                  maxOf(reconciliation.updatedEntry.metadata.passiveSensorCount, collected.sensorCountUsed),
              ),
          )
        withContext(dbDispatcher) {
          repository.saveDailyEntry(
            entry = patchedEntry,
            delimiter = currentState.delimiter,
            includeMetadata = currentState.includeMetadataInCsv,
            syncCsvNow = false,
          )
        }
        reloadAllInternal(keepDraft = true, isInitial = false)
        scheduleInternalCsvSync()
        val criteriaById = currentState.criteria.associateBy { it.id }
        val names = reconciliation.changedCriterionIds.mapNotNull { criteriaById[it]?.label }
        if (names.isNotEmpty()) {
          onReconciled("Hier actualisé automatiquement : ${names.joinToString(", ")}")
        }
      }
    }
  }

  fun onHealthPermissionsUpdated(onAutoSynced: (String) -> Unit = {}) {
    onAppResumed(onAutoSynced)
  }

  fun setWeatherCityPreset(cityId: String?) {
    PassiveCollectorManager.setSelectedWeatherCity(getApplication(), cityId)
    refreshPassiveCapabilities()
    autoSyncedDatesInSession.remove(_uiState.value.selectedDateIso)
    maybeAutoSyncPassiveForCurrentDate()
  }

  fun syncPassiveSensorsForSelectedDate(
    silentAuto: Boolean = false,
    onResult: (String) -> Unit = {},
  ) {
    val targetDate = _uiState.value.selectedDate
    viewModelScope.launch {
      _uiState.update { it.copy(isSyncingPassive = true, lastPassiveSyncMessage = null) }
      val res =
        PassiveCollectorManager.collectForDate(
          context = getApplication(),
          date = targetDate,
          journalSubmittedAtMs = _uiState.value.existingEntry?.metadata?.submittedAtEpochMs?.takeIf { it > 0L },
        )
      if (res.sensorCountUsed > 0) {
        sessionPassiveSensorCount = maxOf(sessionPassiveSensorCount, res.sensorCountUsed)
      }
      val declinedIds = prefs.getStringSet(KEY_DECLINED_PASSIVE_CRITERIA, emptySet()).orEmpty()
      val caps = PassiveCollectorManager.getCapabilitiesStatus(getApplication())

      var planResult: PassiveMergePlan? = null
      _uiState.update { current ->
        if (current.selectedDate != targetDate) {
          return@update current.copy(passiveCapabilities = caps, isSyncingPassive = false)
        }
        val plan =
          CriterionSmartDefaults.planPassiveMerge(
            criteria = current.criteria,
            currentDraft = current.draftValues,
            suggestedValues = res.suggestedValues,
            sourcesById = res.sourcesByCriterionId,
            declinedUntrackedIds = declinedIds,
          )
        planResult = plan

        val nextDraft = current.draftValues.toMutableMap()
        nextDraft.putAll(plan.autoFilledValues)
        val nextBadges = current.passiveSourceBadgesForDraft.toMutableMap()
        nextBadges.putAll(plan.autoFilledBadges)
        val nextConflicts =
          if (silentAuto) {
            current.passiveConflictSuggestionsForDraft
          } else {
            current.passiveConflictSuggestionsForDraft.toMutableMap().apply {
              plan.conflicts.forEach { (id, sug) -> this[id] = sug }
              plan.autoFilledValues.keys.forEach { id -> remove(id) }
            }
          }

        val updated =
          if (plan.autoFilledValues.isNotEmpty()) {
            val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
            applyDraftStateAndSyncMap(
              current = current,
              nextValues = nextDraft,
              nextComment = current.draftComment,
              frozenOrderIds = frozenIds,
              orderCounterbalanced = counterbalanced,
              passiveSourceBadgesForDraft = nextBadges,
              passiveConflictSuggestionsForDraft = nextConflicts,
            )
          } else {
            current.copy(
              passiveSourceBadgesForDraft = nextBadges,
              passiveConflictSuggestionsForDraft = nextConflicts,
            )
          }

        updated.copy(
          passiveCapabilities = caps,
          pendingUntrackedPassiveProposal =
            if (silentAuto) current.pendingUntrackedPassiveProposal else plan.untrackedProposals,
          isSyncingPassive = false,
          lastPassiveSyncMessage = buildPassiveSyncSummary(res.diagnosticsMessage, plan),
        )
      }
      if (planResult?.autoFilledValues?.isNotEmpty() == true) {
        scheduleDraftSave()
      }
      val finalMessage =
        planResult?.let { buildPassiveSyncSummary(res.diagnosticsMessage, it) }
          ?: res.diagnosticsMessage
      if (!silentAuto) {
        onResult(finalMessage)
      }
    }
  }

  private fun buildPassiveSyncSummary(baseMessage: String, plan: PassiveMergePlan): String {
    if (
      plan.autoFilledValues.isEmpty() &&
        plan.conflicts.isEmpty() &&
        plan.untrackedProposals.isEmpty()
    ) {
      return baseMessage
    }
    val parts = mutableListOf<String>()
    if (plan.autoFilledValues.isNotEmpty()) {
      parts.add("${plan.autoFilledValues.size} champ(s) vide(s) complété(s)")
    }
    if (plan.conflicts.isNotEmpty()) {
      parts.add("${plan.conflicts.size} suggestion(s) de remplacement")
    }
    if (plan.untrackedProposals.isNotEmpty()) {
      parts.add("${plan.untrackedProposals.size} nouveau(x) critère(s) proposé(s)")
    }
    return parts.joinToString(" · ") + "."
  }

  fun acceptPassiveConflictSuggestion(criterionId: String) {
    val suggestion = _uiState.value.passiveConflictSuggestionsForDraft[criterionId] ?: return
    recordFormInteraction()
    _uiState.update { current ->
      val (frozenIds, counterbalanced) = freezeOrderIfStarting(current)
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = current.draftValues + (criterionId to suggestion.rawValue),
        nextComment = current.draftComment,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
        passiveSourceBadgesForDraft =
          current.passiveSourceBadgesForDraft + (criterionId to suggestion.source),
        passiveConflictSuggestionsForDraft =
          current.passiveConflictSuggestionsForDraft - criterionId,
      )
    }
    scheduleDraftSave()
  }

  fun dismissPassiveConflictSuggestion(criterionId: String) {
    _uiState.update { current ->
      current.copy(
        passiveConflictSuggestionsForDraft =
          current.passiveConflictSuggestionsForDraft - criterionId
      )
    }
  }

  fun acceptUntrackedPassiveProposal() {
    val proposals = _uiState.value.pendingUntrackedPassiveProposal
    if (proposals.isEmpty()) return
    val state = _uiState.value
    val declined = prefs.getStringSet(KEY_DECLINED_PASSIVE_CRITERIA, emptySet()).orEmpty()
    val updatedDeclined = declined - proposals.keys
    prefs.edit().putStringSet(KEY_DECLINED_PASSIVE_CRITERIA, updatedDeclined).apply()

    _uiState.update { current ->
      val nextDraft = current.draftValues.toMutableMap()
      val nextBadges = current.passiveSourceBadgesForDraft.toMutableMap()
      var changed = false
      proposals.forEach { (id, sug) ->
        if (nextDraft[id].isNullOrBlank()) {
          nextDraft[id] = sug.rawValue
          nextBadges[id] = sug.source
          changed = true
        }
      }
      val (frozenIds, counterbalanced) =
        if (changed) freezeOrderIfStarting(current)
        else current.currentFrozenOrderIds to current.currentOrderCounterbalanced
      applyDraftStateAndSyncMap(
        current = current,
        nextValues = nextDraft,
        nextComment = current.draftComment,
        frozenOrderIds = frozenIds,
        orderCounterbalanced = counterbalanced,
        passiveSourceBadgesForDraft = nextBadges,
      ).copy(pendingUntrackedPassiveProposal = emptyMap())
    }
    scheduleDraftSave()
    viewModelScope.launch {
      withContext(dbDispatcher) {
        proposals.keys.forEach { critId ->
          repository.updateTrackingMode(
            critId,
            TrackingMode.OPTIONAL,
            state.delimiter,
            state.includeMetadataInCsv,
            syncCsvNow = false,
          )
        }
      }
      reloadAllInternal(keepDraft = true, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  fun declineUntrackedPassiveProposal() {
    val proposals = _uiState.value.pendingUntrackedPassiveProposal
    if (proposals.isEmpty()) return
    val declined = prefs.getStringSet(KEY_DECLINED_PASSIVE_CRITERIA, emptySet()).orEmpty()
    prefs.edit().putStringSet(KEY_DECLINED_PASSIVE_CRITERIA, declined + proposals.keys).apply()
    _uiState.update { it.copy(pendingUntrackedPassiveProposal = emptyMap()) }
  }

  fun setAnalysisTarget(criterionId: String) {
    _uiState.update { current ->
      current.copy(
        analysisTargetId = criterionId,
        analysisMilestone =
          DerivedUiStateCalculator.computeAnalysisMilestone(
            criteria = current.criteria,
            entriesByDate = current.entriesByDate,
            analysisTargetId = criterionId,
          ),
      )
    }
    scheduleRegressionAnalysis(debounceMs = 0L)
  }

  fun setAnalysisGoal(goal: OptimizationGoal) {
    _uiState.update { it.copy(analysisGoal = goal) }
    scheduleRegressionAnalysis(debounceMs = 0L)
  }

  suspend fun importCsvContent(csvContent: String): Int {
    val state = _uiState.value
    val count =
      withContext(dbDispatcher) {
        val imported =
          repository.importCsv(csvContent, state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        if (imported > 0 && !repository.isDemoMode) {
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
        imported
      }
    if (count > 0) {
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
    return count
  }

  fun loadDemoData90Days() {
    if (!repository.isDemoMode) {
      flushPendingDraft()
    } else {
      draftSaveJob?.cancel()
      draftSaveJob = null
    }
    val today = LocalDate.now()
    val state = _uiState.value
    _uiState.update { it.copy(lastSaveClosure = null, isShortCatchUpMode = false) }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        val demoEntries = DemoDataGenerator.generate90Days(today)
        val demoExps = DemoDataGenerator.generateDemoExperiments(today)
        val demoMilestones = DemoDataGenerator.generateDemoMilestones(today)
        repository.activateDemoMode(
          entries = demoEntries,
          trackingModesToUpdate = DemoDataGenerator.trackingModesForDemo,
          demoExperiments = demoExps,
          demoMilestones = demoMilestones,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  private suspend fun exitDemoModeSync() {
    if (!repository.isDemoMode) return
    draftSaveJob?.cancel()
    draftSaveJob = null
    val state = _uiState.value
    withContext(dbDispatcher) {
      repository.deactivateDemoMode(
        delimiter = state.delimiter,
        includeMetadata = state.includeMetadataInCsv,
        syncCsvNow = false,
      )
    }
    _uiState.update { it.copy(lastSaveClosure = null, isShortCatchUpMode = false) }
    reloadAllInternal(keepDraft = false, isInitial = false)
    scheduleInternalCsvSync()
  }

  fun exitDemoMode() {
    if (!repository.isDemoMode) return
    viewModelScope.launch { exitDemoModeSync() }
  }

  fun clearAllEntriesWithBackup(): ClearedJournalBackup? {
    flushPendingDraft()
    val state = _uiState.value
    if (state.entriesByDate.isEmpty() && state.draftsByDate.isEmpty()) return null
    val backup =
      ClearedJournalBackup(
        entries = state.entriesByDate.values.toList(),
        drafts = state.draftsByDate,
      )
    _uiState.update { it.copy(lastSaveClosure = null, isShortCatchUpMode = false) }
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.clearAllEntries(state.delimiter, state.includeMetadataInCsv, syncCsvNow = false)
        if (!repository.isDemoMode) {
          DailyReminderManager.syncSchedule(getApplication(), emptyList())
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
    return backup
  }

  fun clearAllEntries() {
    clearAllEntriesWithBackup()
  }

  fun restoreClearedEntries(backup: ClearedJournalBackup) {
    val state = _uiState.value
    viewModelScope.launch {
      withContext(dbDispatcher) {
        repository.restoreDailyEntries(
          entries = backup.entries,
          drafts = backup.drafts.values,
          delimiter = state.delimiter,
          includeMetadata = state.includeMetadataInCsv,
          syncCsvNow = false,
        )
        if (!repository.isDemoMode) {
          JournalMoodWidgetProvider.refreshAllWidgets(getApplication())
        }
      }
      reloadAllInternal(keepDraft = false, isInitial = false)
      scheduleInternalCsvSync()
    }
  }

  suspend fun prepareShareFile(): File {
    val state = _uiState.value
    return withContext(dbDispatcher) {
      repository.prepareShareFile(state.delimiter, state.includeMetadataInCsv)
    }
  }

  private data class LoadedDbSnapshot(
    val criteria: List<Criterion>,
    val entries: Map<String, DailyEntry>,
    val drafts: Map<String, EntryDraft>,
    val experiments: List<NOf1Experiment>,
    val milestones: Map<String, LifeMilestone>,
    val caps: PassiveCapabilitiesStatus,
    val demoMode: Boolean,
  )

  private data class DerivedReloadBundle(
    val datasetDerived: com.journal.bienetre.model.DatasetDerivedState,
    val streakSummary: BenevolentStreakSummary,
    val smartReminderEstimate: SmartReminderEstimate,
    val csvText: String,
    val milestone: AnalysisMilestoneProgress,
    val catchUp: CatchUpBannerState?,
    val quickTags: List<String>,
    val dailyQuest: DailyQuestState?,
    val completedBadges: List<CompletedQuestBadge>,
  )

  companion object {
    private const val PREFS_NAME = "journal_prefs"
    private const val KEY_ANTI_BIAS_ORDER = "anti_bias_order"
    private const val KEY_PLANNED_MISSINGNESS = "planned_missingness_optional"
    private const val KEY_AUTO_ADVANCE = "auto_advance_on_tap"
    private const val KEY_AUTO_SYNC_SENSORS = "auto_sync_sensors"
    private const val KEY_CSV_DELIMITER = "csv_delimiter"
    private const val KEY_CSV_INCLUDE_METADATA = "csv_include_metadata"
    private const val KEY_DECLINED_PASSIVE_CRITERIA = "declined_passive_criteria"
    private const val KEY_DISMISSED_QUEST_BADGES = "dismissed_quest_badges"
    private const val KEY_RECONCILED_PASSIVE_DATES = "reconciled_passive_dates"
  }
}
