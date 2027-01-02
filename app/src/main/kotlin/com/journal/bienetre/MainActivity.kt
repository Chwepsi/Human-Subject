package com.journal.bienetre

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.notifications.DailyReminderManager
import com.journal.bienetre.notifications.WeeklyDigestManager
import com.journal.bienetre.ui.JournalViewModel
import com.journal.bienetre.ui.screens.AnalysisScreen
import com.journal.bienetre.ui.screens.AnalysisTabIndex
import com.journal.bienetre.ui.screens.CriteriaScreen
import com.journal.bienetre.ui.screens.CsvExportScreen
import com.journal.bienetre.ui.screens.DailyEntryScreen
import com.journal.bienetre.ui.screens.ExpressEntryScreen
import com.journal.bienetre.ui.screens.HistoryScreen
import com.journal.bienetre.ui.screens.SettingsScreen
import com.journal.bienetre.ui.theme.JournalBienEtreTheme
import com.journal.bienetre.widget.JournalMoodWidgetProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BarChartIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "BarChart",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  )
    .apply {
      path(fill = SolidColor(Color.Black)) {
        // Left bar
        moveTo(4f, 13f)
        horizontalLineTo(8f)
        verticalLineTo(20f)
        horizontalLineTo(4f)
        close()
        // Middle tall bar
        moveTo(10f, 4f)
        horizontalLineTo(14f)
        verticalLineTo(20f)
        horizontalLineTo(10f)
        close()
        // Right bar
        moveTo(16f, 9f)
        horizontalLineTo(20f)
        verticalLineTo(20f)
        horizontalLineTo(16f)
        close()
      }
    }
    .build()
}

private enum class AppTab(val label: String, val icon: ImageVector) {
  TODAY("Aujourd'hui", Icons.Filled.Edit),
  HISTORY("Historique", Icons.Filled.DateRange),
  ANALYSIS("Analyse", BarChartIcon),
  SETTINGS("Réglages", Icons.Filled.Settings),
}

private enum class SettingsSubScreen {
  NONE,
  CRITERIA,
  CSV_PREVIEW,
}

data class ExpressLaunchRequest(
  val tick: Int = 0,
  val prefilledScore: Int? = null,
  val entryMode: EntryMode = EntryMode.EXPRESS,
)

class MainActivity : ComponentActivity() {
  private var launchRequest by mutableStateOf(ExpressLaunchRequest())
  private var weeklyDigestTick by mutableIntStateOf(0)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val showHealthRationale =
      intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
        intent?.action == "android.intent.action.VIEW_PERMISSION_USAGE"
    consumeExpressLaunchIntent(intent)
    setContent {
      JournalBienEtreTheme {
        JournalApp(
          initialShowHealthRationale = showHealthRationale,
          expressLaunchRequest = launchRequest,
          weeklyDigestTick = weeklyDigestTick,
        )
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    consumeExpressLaunchIntent(intent)
  }

  private fun consumeExpressLaunchIntent(intent: Intent?) {
    if (intent == null) return
    if (intent.getBooleanExtra(WeeklyDigestManager.EXTRA_OPEN_WEEKLY_DIGEST, false)) {
      weeklyDigestTick++
    }
    val fromReminder =
      intent.getBooleanExtra(DailyReminderManager.EXTRA_OPEN_TODAY_FROM_REMINDER, false)
    val fromExpressExtra =
      intent.getBooleanExtra(JournalMoodWidgetProvider.EXTRA_OPEN_EXPRESS_MODE, false)
    val fromShortcutOrTile =
      intent.action == JournalMoodWidgetProvider.ACTION_OPEN_EXPRESS_TODAY ||
        intent.action?.startsWith("com.journal.bienetre.action.WIDGET_SCORE_") == true
    if (!fromReminder && !fromExpressExtra && !fromShortcutOrTile) return

    val widgetScore =
      intent.getIntExtra(JournalMoodWidgetProvider.EXTRA_WIDGET_SATISFACTION_SCORE, -1)
        .takeIf { it in 1..5 }
    val modeWire = intent.getStringExtra(JournalMoodWidgetProvider.EXTRA_LAUNCH_ENTRY_MODE)
    val resolvedMode =
      if (widgetScore != null) EntryMode.WIDGET
      else if (modeWire != null) EntryMode.fromWire(modeWire)
      else EntryMode.EXPRESS

    launchRequest =
      ExpressLaunchRequest(
        tick = launchRequest.tick + 1,
        prefilledScore = widgetScore,
        entryMode = resolvedMode,
      )
  }
}

@Composable
fun JournalApp(
  viewModel: JournalViewModel = viewModel(),
  initialShowHealthRationale: Boolean = false,
  expressLaunchRequest: ExpressLaunchRequest = ExpressLaunchRequest(),
  weeklyDigestTick: Int = 0,
) {
  val uiState by viewModel.uiState.collectAsState()
  var currentTab by rememberSaveable { mutableStateOf(AppTab.TODAY) }
  var settingsSubScreen by rememberSaveable { mutableStateOf(SettingsSubScreen.NONE) }
  var criteriaOpenedFromToday by rememberSaveable { mutableStateOf(false) }
  var requestedAnalysisSubTab by rememberSaveable { mutableIntStateOf(AnalysisTabIndex.SUMMARY) }
  var showHealthRationaleDialog by rememberSaveable { mutableStateOf(initialShowHealthRationale) }
  var showUnsavedEditBackDialog by remember { mutableStateOf(false) }
  var showExpressMode by rememberSaveable { mutableStateOf(false) }
  var expressStartIndex by rememberSaveable { mutableIntStateOf(0) }
  var expressEntryMode by rememberSaveable { mutableStateOf(EntryMode.EXPRESS) }
  var scrollToOptionalTick by rememberSaveable { mutableIntStateOf(0) }
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  // D5: Persistent scroll positions per top-level tab
  val todayListState = rememberLazyListState()
  val historyListState = rememberLazyListState()
  val analysisListState = rememberLazyListState()
  val settingsListState = rememberLazyListState()

  // G2: Only compute full regression analysis when the Analysis tab is visible
  LaunchedEffect(currentTab, showExpressMode) {
    viewModel.setAnalysisTabVisible(currentTab == AppTab.ANALYSIS && !showExpressMode)
  }

  LaunchedEffect(weeklyDigestTick) {
    if (weeklyDigestTick > 0) {
      showExpressMode = false
      settingsSubScreen = SettingsSubScreen.NONE
      criteriaOpenedFromToday = false
      requestedAnalysisSubTab = AnalysisTabIndex.SUMMARY
      currentTab = AppTab.ANALYSIS
    }
  }

  LaunchedEffect(expressLaunchRequest.tick) {
    if (expressLaunchRequest.tick > 0) {
      val ready =
        viewModel.prepareExpressLaunch(
          prefilledSatisfactionScore = expressLaunchRequest.prefilledScore,
          launchMode = expressLaunchRequest.entryMode,
        )
      settingsSubScreen = SettingsSubScreen.NONE
      criteriaOpenedFromToday = false
      currentTab = AppTab.TODAY
      if (ready) {
        val after = viewModel.uiState.value
        val skipId =
          if (expressLaunchRequest.prefilledScore != null) "satisfaction" else null
        val expressOrdered =
          DailyFormFlowLogic.computeExpressOrderedCriteria(
            list = after.requiredCriteria,
            date = after.selectedDate,
            frozenOrderIds = after.currentFrozenOrderIds,
          )
        expressStartIndex =
          Sprint3ZeroFrictionLogic.resolveExpressStartIndex(
            requiredCriteria = expressOrdered,
            draftValues = after.draftValues,
            skipCriterionId = skipId,
          )
        expressEntryMode = expressLaunchRequest.entryMode
        showExpressMode = true
      } else {
        showExpressMode = false
      }
    }
  }

  val showMessage: (String) -> Unit = { msg ->
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      snackbarHostState.showSnackbar(msg)
    }
  }

  val showUndoableMessage: (String, () -> Unit) -> Unit = { msg, onUndo ->
    scope.launch {
      snackbarHostState.currentSnackbarData?.dismiss()
      val dismissJob = launch {
        delay(5_000L)
        snackbarHostState.currentSnackbarData?.dismiss()
      }
      val result =
        snackbarHostState.showSnackbar(
          message = msg,
          actionLabel = "ANNULER",
          duration = SnackbarDuration.Indefinite,
        )
      dismissJob.cancel()
      if (result == SnackbarResult.ActionPerformed) {
        onUndo()
      }
    }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
    viewModel.onAppResumed { msg -> showMessage(msg) }
  }

  LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
    viewModel.flushPendingDraft()
  }

  val navigateBackFromSettingsSub: () -> Unit = {
    val returnToToday =
      settingsSubScreen == SettingsSubScreen.CRITERIA && criteriaOpenedFromToday
    settingsSubScreen = SettingsSubScreen.NONE
    criteriaOpenedFromToday = false
    if (returnToToday) {
      currentTab = AppTab.TODAY
    }
  }

  BackHandler(
    enabled = currentTab == AppTab.SETTINGS && settingsSubScreen != SettingsSubScreen.NONE
  ) {
    navigateBackFromSettingsSub()
  }

  BackHandler(
    enabled =
      currentTab != AppTab.TODAY &&
        !(currentTab == AppTab.SETTINGS && settingsSubScreen != SettingsSubScreen.NONE)
  ) {
    currentTab = AppTab.TODAY
  }

  val hasEditDiff =
    uiState.isEditingExisting &&
      uiState.existingEntry != null &&
      (uiState.draftValues != uiState.existingEntry!!.values ||
        uiState.draftComment.trim() != uiState.existingEntry!!.comment.trim())

  BackHandler(enabled = currentTab == AppTab.TODAY && uiState.isEditingExisting) {
    if (!hasEditDiff) {
      viewModel.cancelEditingExisting()
    } else {
      showUnsavedEditBackDialog = true
    }
  }

  if (showUnsavedEditBackDialog) {
    AlertDialog(
      onDismissRequest = { showUnsavedEditBackDialog = false },
      title = { Text("Modifications non enregistrées") },
      text = {
        Text(
          "Souhaitez-vous enregistrer vos modifications avant de revenir au récapitulatif ?"
        )
      },
      confirmButton = {
        if (uiState.canSaveCurrentEntry) {
          TextButton(
            onClick = {
              showUnsavedEditBackDialog = false
              viewModel.saveCurrentEntry()
            }
          ) {
            Text("Enregistrer")
          }
        } else {
          TextButton(onClick = { showUnsavedEditBackDialog = false }) {
            Text("Continuer")
          }
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (uiState.canSaveCurrentEntry) {
            TextButton(onClick = { showUnsavedEditBackDialog = false }) {
              Text("Continuer")
            }
          }
          TextButton(
            onClick = {
              showUnsavedEditBackDialog = false
              viewModel.cancelEditingExisting()
            }
          ) {
            Text(
              "Abandonner",
              color = MaterialTheme.colorScheme.error,
            )
          }
        }
      },
    )
  }

  if (showHealthRationaleDialog) {
    AlertDialog(
      onDismissRequest = { showHealthRationaleDialog = false },
      title = { Text("Données de santé locales") },
      text = {
        Text(
          "Journal Bien-Être peut importer votre durée de sommeil, vos pas, vos séances de sport, votre fréquence cardiaque au repos et votre variabilité cardiaque (VFC) depuis Health Connect afin d'éviter la saisie manuelle et réduire les biais de rappel. Toutes ces données restent exclusivement stockées sur votre appareil (SQLite & CSV locaux) et ne sont jamais envoyées sur un serveur."
        )
      },
      confirmButton = {
        TextButton(onClick = { showHealthRationaleDialog = false }) { Text("Compris") }
      },
    )
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      if (!showExpressMode) {
        NavigationBar {
          AppTab.entries.forEach { tab ->
            NavigationBarItem(
              selected = currentTab == tab,
              onClick = {
                if (tab == AppTab.SETTINGS && currentTab == AppTab.SETTINGS) {
                  settingsSubScreen = SettingsSubScreen.NONE
                  criteriaOpenedFromToday = false
                } else {
                  if (tab != AppTab.SETTINGS) {
                    criteriaOpenedFromToday = false
                  }
                  currentTab = tab
                }
              },
              icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
              label = { Text(tab.label) },
            )
          }
        }
      }
    },
  ) { innerPadding ->
    val screenModifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
    Column(modifier = screenModifier.fillMaxSize()) {
      if (uiState.isDemoMode) {
        DemoModeBanner(
          onExitDemo = {
            viewModel.exitDemoMode()
            showMessage("Mode démo quitté — vos données réelles sont intactes")
          }
        )
      }

      val contentModifier = Modifier.weight(1f).fillMaxWidth()
      if (showExpressMode) {
        ExpressEntryScreen(
          uiState = uiState,
          initialStepIndex = expressStartIndex,
          entryMode = expressEntryMode,
          onSelectDiscreteValue = viewModel::toggleDiscreteValue,
          onSetRawValue = viewModel::setRawValue,
          onAutoSave = { mode -> viewModel.saveCurrentEntry(entryModeOverride = mode) },
          onOpenOptionalCriteria = {
            showExpressMode = false
            viewModel.startEditingExisting()
            scrollToOptionalTick++
          },
          onAppendPostSaveNote = { text, isTag ->
            viewModel.appendQuickNoteAfterExpressSave(text, isTag = isTag)
          },
          onExitToFullForm = { showExpressMode = false },
          onFinish = { showExpressMode = false },
          onShowMessage = showMessage,
          modifier = contentModifier,
        )
      } else {
        when (currentTab) {
          AppTab.TODAY ->
            DailyEntryScreen(
              uiState = uiState,
              listState = todayListState,
              onPreviousDay = viewModel::previousDay,
              onNextDay = viewModel::nextDay,
              onSelectDate = viewModel::selectDate,
              onToggleDiscreteValue = viewModel::toggleDiscreteValue,
              onSetRawValue = viewModel::setRawValue,
              onClearValue = viewModel::clearValue,
              onSetComment = viewModel::setComment,
              onToggleAtypical = viewModel::toggleDraftAtypical,
              onFlagMissingRequired = viewModel::flagMissingRequiredFields,
              onSaveEntry = { viewModel.saveCurrentEntry() },
              onStartEditing = viewModel::startEditingExisting,
              onCancelEditing = viewModel::cancelEditingExisting,
              onDeleteEntry = { dateIso ->
                val deleted = viewModel.deleteEntryWithBackup(dateIso)
                if (deleted != null) {
                  showUndoableMessage("Entrée supprimée") {
                    viewModel.restoreDeletedEntry(deleted)
                  }
                }
              },
              onSaveMilestone = { dateIso, title ->
                viewModel.saveMilestone(dateIso, title)
                showMessage("Jalon « $title » enregistré")
              },
              onDeleteMilestone = { dateIso ->
                viewModel.deleteMilestone(dateIso)
                showMessage("Jalon retiré")
              },
              onOpenCriteriaTab = {
                criteriaOpenedFromToday = true
                settingsSubScreen = SettingsSubScreen.CRITERIA
                currentTab = AppTab.SETTINGS
              },
              onSyncPassiveSensors = {
                viewModel.syncPassiveSensorsForSelectedDate { msg -> showMessage(msg) }
              },
              onRefreshPassiveCapabilities = viewModel::refreshPassiveCapabilities,
              onHealthPermissionsUpdated = {
                viewModel.onHealthPermissionsUpdated { msg -> showMessage(msg) }
              },
              onSetWeatherCity = viewModel::setWeatherCityPreset,
              onAcceptPassiveConflict = viewModel::acceptPassiveConflictSuggestion,
              onDismissPassiveConflict = viewModel::dismissPassiveConflictSuggestion,
              onAcceptUntrackedPassiveProposal = viewModel::acceptUntrackedPassiveProposal,
              onDeclineUntrackedPassiveProposal = viewModel::declineUntrackedPassiveProposal,
              onApplyExperimentToDraft = { expId ->
                viewModel.applyExperimentAssignmentToDraft(expId, uiState.selectedDate)
                showMessage("Défi du jour appliqué")
              },
              onToggleQuestDone = viewModel::toggleQuestDoneForSelectedDate,
              onDismissCompletedQuestBadge = viewModel::dismissCompletedQuestBadge,
              onOpenRescueSimulator = {
                requestedAnalysisSubTab = AnalysisTabIndex.N_OF_1_LAB
                currentTab = AppTab.ANALYSIS
              },
              onShowMessage = showMessage,
              onOpenHistoryTab = { currentTab = AppTab.HISTORY },
              onOpenAnalysisTab = { currentTab = AppTab.ANALYSIS },
              onStartGuidedCatchUp = viewModel::startGuidedCatchUp,
              onToggleShortCatchUpMode = viewModel::setShortCatchUpMode,
              onDismissCatchUpBanner = viewModel::dismissCatchUpBanner,
              onDismissSaveClosure = viewModel::dismissSaveClosure,
              onOpenExpressMode = {
                val expressOrdered =
                  DailyFormFlowLogic.computeExpressOrderedCriteria(
                    list = uiState.requiredCriteria,
                    date = uiState.selectedDate,
                    frozenOrderIds = uiState.currentFrozenOrderIds,
                  )
                expressStartIndex =
                  Sprint3ZeroFrictionLogic.resolveExpressStartIndex(
                    requiredCriteria = expressOrdered,
                    draftValues = uiState.draftValues,
                  )
                expressEntryMode = EntryMode.EXPRESS
                showExpressMode = true
              },
              scrollToOptionalTick = scrollToOptionalTick,
              modifier = contentModifier,
            )

        AppTab.HISTORY ->
          HistoryScreen(
            uiState = uiState,
            listState = historyListState,
            onOpenDateInJournal = { date ->
              viewModel.selectDate(date)
              currentTab = AppTab.TODAY
            },
            modifier = contentModifier,
          )

        AppTab.ANALYSIS ->
          AnalysisScreen(
            uiState = uiState,
            listState = analysisListState,
            initialSubTabIndex = requestedAnalysisSubTab,
            onSubTabChanged = { requestedAnalysisSubTab = it },
            onSelectTarget = viewModel::setAnalysisTarget,
            onSelectGoal = viewModel::setAnalysisGoal,
            onToggleBiasCorrections = viewModel::toggleApplyBiasCorrections,
            onToggleIncludeMediators = viewModel::toggleIncludeMediatorsInModel,
            onToggleAntiBiasOrder = viewModel::toggleAntiBiasOrder,
            onLoadDemoData = {
              viewModel.loadDemoData90Days()
              showMessage("Mode démo activé (90 journées fictives)")
            },
            onOpenDateInJournal = { date ->
              viewModel.selectDate(date)
              currentTab = AppTab.TODAY
            },
            onCreateCriterionFromLexicalSignal = { signal ->
              val created = viewModel.quickCreateCriterionFromLexicalSignal(signal)
              if (created != null) {
                showMessage("Critère « ${created.label} » activé dans le Journal")
              }
            },
            onSetSimulatorOverride = viewModel::setSimulatorOverride,
            onClearSimulatorOverrides = viewModel::clearSimulatorOverrides,
            onApplyRescueActionToToday = { critId, rawVal ->
              viewModel.applyRescueActionToToday(critId, rawVal)
              currentTab = AppTab.TODAY
              showMessage("Action pré-remplie dans le Journal d'aujourd'hui")
            },
            onStartExperiment = { suggestion ->
              viewModel.startExperimentFromSuggestion(suggestion)
              showMessage("Expérience N-of-1 démarrée pour 14 jours")
            },
            onRecordExperimentAdherence = viewModel::recordExperimentAdherence,
            onDeleteExperiment = { expId ->
              viewModel.deleteExperiment(expId)
              showMessage("Expérience supprimée")
            },
            modifier = contentModifier,
          )

            AppTab.SETTINGS ->
              when (settingsSubScreen) {
                SettingsSubScreen.NONE ->
                  SettingsScreen(
                    uiState = uiState,
                    listState = settingsListState,
                    onOpenCriteriaSubScreen = {
                      criteriaOpenedFromToday = false
                      settingsSubScreen = SettingsSubScreen.CRITERIA
                    },
                    onOpenCsvPreviewSubScreen = {
                      settingsSubScreen = SettingsSubScreen.CSV_PREVIEW
                    },
                    onToggleAutoSyncSensors = viewModel::toggleAutoSyncSensors,
                    onSyncPassiveSensorsNow = {
                      viewModel.syncPassiveSensorsForSelectedDate { msg -> showMessage(msg) }
                    },
                    onRefreshPassiveCapabilities = viewModel::refreshPassiveCapabilities,
                    onHealthPermissionsUpdated = {
                      viewModel.onHealthPermissionsUpdated { msg -> showMessage(msg) }
                    },
                    onSetWeatherCity = viewModel::setWeatherCityPreset,
                    onRefreshReminderCapabilities = viewModel::refreshReminderCapabilities,
                    onSetReminderEnabled = viewModel::setReminderEnabled,
                    onSetReminderManualTime = viewModel::setReminderManualTime,
                    onTriggerPreviewReminder = viewModel::triggerPreviewReminderNotification,
                    onSetMorningSleepReminderEnabled = viewModel::setMorningSleepReminderEnabled,
                    onSetMorningSleepReminderMinutes = viewModel::setMorningSleepReminderMinutes,
                    onTriggerPreviewMorningSleepReminder =
                      viewModel::triggerPreviewMorningSleepReminder,
                    onSetWeeklyDigestEnabled = viewModel::setWeeklyDigestEnabled,
                    onTriggerPreviewWeeklyDigest = viewModel::triggerPreviewWeeklyDigest,
                    onSetAutoBackupEnabled = viewModel::setAutoBackupEnabled,
                    onSetAutoBackupFolder = viewModel::setAutoBackupFolder,
                    onRunAutoBackupNow = {
                      viewModel.runAutoBackupNow { msg -> showMessage(msg) }
                    },
                    onSetDelimiter = viewModel::setDelimiter,
                    onToggleIncludeMetadata = viewModel::toggleIncludeMetadataInCsv,
                    onPrepareShareFile = viewModel::prepareShareFile,
                    onImportCsvContent = viewModel::importCsvContent,
                    onToggleAntiBiasOrder = viewModel::toggleAntiBiasOrder,
                    onToggleAutoAdvance = viewModel::toggleAutoAdvance,
                    onToggleBiasCorrections = viewModel::toggleApplyBiasCorrections,
                    onLoadDemoData = {
                      viewModel.loadDemoData90Days()
                      showMessage("Mode démo activé (90 journées fictives)")
                    },
                    onExitDemoMode = {
                      viewModel.exitDemoMode()
                      showMessage("Mode démo quitté — vos données réelles sont intactes")
                    },
                    onClearAllEntries = {
                      val backup = viewModel.clearAllEntriesWithBackup()
                      if (backup != null) {
                        showUndoableMessage("Entrées supprimées") {
                          viewModel.restoreClearedEntries(backup)
                        }
                      }
                    },
                    onShowMessage = showMessage,
                    modifier = contentModifier,
                  )

                SettingsSubScreen.CRITERIA ->
                  CriteriaScreen(
                    uiState = uiState,
                    onSetTrackingMode = viewModel::setTrackingMode,
                    onSetCausalRole = viewModel::setCausalRole,
                    onReorderCriteria = viewModel::reorderCriteria,
                    onApplyStarterProfile = { profile ->
                      val previousModes = viewModel.applyStarterProfileWithBackup(profile)
                      showUndoableMessage("Profil « ${profile.name} » appliqué") {
                        viewModel.restoreTrackingModes(previousModes)
                        showMessage("Sélection précédente restaurée")
                      }
                    },
                    onResolveRedundancyWarning = { warning ->
                      viewModel.resolveRedundancyWarning(warning)
                      showMessage("Sondage simplifié : ${warning.recommendedActionLabel}")
                    },
                    onTogglePlannedMissingness = viewModel::togglePlannedMissingness,
                    onAddCustomCriterion = { label, category, low, high, mode, valueType, unit, role, prompt ->
                      viewModel.addCustomCriterion(
                        label = label,
                        category = category,
                        lowLabel = low,
                        highLabel = high,
                        trackingMode = mode,
                        valueType = valueType,
                        unit = unit,
                        causalRole = role,
                        questionPrompt = prompt,
                      )
                      showMessage("Critère « $label » ajouté")
                    },
                    onDeleteCustomCriterion = { id ->
                      val backup = viewModel.deleteCustomCriterionWithBackup(id)
                      if (backup != null) {
                        showUndoableMessage("Critère « ${backup.criterion.label} » supprimé") {
                          viewModel.restoreCustomCriterion(backup)
                          showMessage("Critère « ${backup.criterion.label} » restauré")
                        }
                      }
                    },
                    onShowMessage = showMessage,
                    onNavigateBack = navigateBackFromSettingsSub,
                    modifier = contentModifier,
                  )

                SettingsSubScreen.CSV_PREVIEW ->
                  CsvExportScreen(
                    uiState = uiState,
                    onSetDelimiter = viewModel::setDelimiter,
                    onToggleIncludeMetadata = viewModel::toggleIncludeMetadataInCsv,
                    onPrepareShareFile = viewModel::prepareShareFile,
                    onImportCsvContent = viewModel::importCsvContent,
                    onShowMessage = showMessage,
                    onNavigateBack = navigateBackFromSettingsSub,
                    modifier = contentModifier,
                  )
              }
          }
      }
    }
  }
}

@Composable
private fun DemoModeBanner(onExitDemo: () -> Unit) {
  Surface(
    color = MaterialTheme.colorScheme.tertiaryContainer,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = "Vous explorez des données fictives",
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onTertiaryContainer,
        modifier = Modifier.weight(1f),
      )
      TextButton(
        onClick = onExitDemo,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
      ) {
        Text(
          text = "Quitter",
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onTertiaryContainer,
        )
      }
    }
  }
}
