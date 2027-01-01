package com.journal.bienetre

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.journal.bienetre.ui.JournalViewModel
import com.journal.bienetre.ui.screens.AnalysisScreen
import com.journal.bienetre.ui.screens.CriteriaScreen
import com.journal.bienetre.ui.screens.CsvExportScreen
import com.journal.bienetre.ui.screens.DailyEntryScreen
import com.journal.bienetre.ui.theme.JournalBienEtreTheme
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
  JOURNAL("Journal", Icons.Filled.Edit),
  CRITERIA("Critères", Icons.AutoMirrored.Filled.List),
  ANALYSIS("Analyse", BarChartIcon),
  CSV("CSV", Icons.Filled.Share),
}

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val showHealthRationale =
      intent?.action == "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE" ||
        intent?.action == "android.intent.action.VIEW_PERMISSION_USAGE"
    setContent {
      JournalBienEtreTheme {
        JournalApp(initialShowHealthRationale = showHealthRationale)
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JournalApp(
  viewModel: JournalViewModel = viewModel(),
  initialShowHealthRationale: Boolean = false,
) {
  val uiState by viewModel.uiState.collectAsState()
  val context = LocalContext.current
  var currentTab by rememberSaveable { mutableStateOf(AppTab.JOURNAL) }
  var requestedAnalysisSubTab by rememberSaveable { mutableIntStateOf(0) }
  var showHealthRationaleDialog by rememberSaveable { mutableStateOf(initialShowHealthRationale) }
  var showUnsavedBackDialog by remember { mutableStateOf(false) }
  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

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
          actionLabel = "Annuler",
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

  BackHandler(enabled = currentTab != AppTab.JOURNAL) {
    currentTab = AppTab.JOURNAL
  }

  val hasEditDiff =
    uiState.isEditingExisting &&
      uiState.existingEntry != null &&
      (uiState.draftValues != uiState.existingEntry!!.values ||
        uiState.draftComment.trim() != uiState.existingEntry!!.comment.trim())
  val hasNewDraft =
    uiState.existingEntry == null &&
      (uiState.draftValues.isNotEmpty() || uiState.draftComment.isNotBlank())

  BackHandler(enabled = currentTab == AppTab.JOURNAL && (uiState.isEditingExisting || hasNewDraft)) {
    if (uiState.isEditingExisting && !hasEditDiff) {
      viewModel.cancelEditingExisting()
    } else {
      showUnsavedBackDialog = true
    }
  }

  if (showUnsavedBackDialog) {
    AlertDialog(
      onDismissRequest = { showUnsavedBackDialog = false },
      title = {
        Text(
          if (uiState.isEditingExisting) "Modifications non enregistrées" else "Brouillon en cours"
        )
      },
      text = {
        Text(
          if (uiState.isEditingExisting) {
            "Souhaitez-vous enregistrer vos modifications avant de revenir au récapitulatif ?"
          } else {
            "Vous avez commencé la saisie du ${uiState.selectedDateIso}. Que souhaitez-vous faire ?"
          }
        )
      },
      confirmButton = {
        if (uiState.canSaveCurrentEntry) {
          TextButton(
            onClick = {
              showUnsavedBackDialog = false
              val wasEditing = uiState.isEditingExisting
              if (viewModel.saveCurrentEntry()) {
                if (wasEditing) {
                  showMessage("Journée enregistrée 🎉")
                } else {
                  (context as? Activity)?.finish()
                }
              }
            }
          ) {
            Text(if (uiState.isEditingExisting) "Enregistrer" else "Enregistrer et quitter")
          }
        } else {
          TextButton(onClick = { showUnsavedBackDialog = false }) {
            Text(if (uiState.isEditingExisting) "Continuer" else "Rester")
          }
        }
      },
      dismissButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          if (uiState.canSaveCurrentEntry) {
            TextButton(onClick = { showUnsavedBackDialog = false }) {
              Text(if (uiState.isEditingExisting) "Continuer" else "Rester")
            }
          }
          TextButton(
            onClick = {
              showUnsavedBackDialog = false
              if (uiState.isEditingExisting) {
                viewModel.cancelEditingExisting()
              } else {
                (context as? Activity)?.finish()
              }
            }
          ) {
            Text(
              if (uiState.isEditingExisting) "Abandonner" else "Quitter",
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
          "Journal Bien-Être peut importer votre durée de sommeil, vos pas, vos séances de sport et votre fréquence cardiaque au repos depuis Health Connect afin d'éviter la saisie manuelle et réduire les biais de rappel. Toutes ces données restent exclusivement stockées sur votre appareil (SQLite & CSV locaux) et ne sont jamais envoyées sur un serveur."
        )
      },
      confirmButton = {
        TextButton(onClick = { showHealthRationaleDialog = false }) { Text("Compris") }
      },
    )
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    topBar = {
      CenterAlignedTopAppBar(
        title = {
          Text(
            text = "Journal Bien-Être",
            fontWeight = FontWeight.Bold,
          )
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.primary,
          ),
      )
    },
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    bottomBar = {
      NavigationBar {
        AppTab.entries.forEach { tab ->
          NavigationBarItem(
            selected = currentTab == tab,
            onClick = { currentTab = tab },
            icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
            label = { Text(tab.label) },
          )
        }
      }
    },
  ) { innerPadding ->
    val screenModifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
    when (currentTab) {
      AppTab.JOURNAL ->
        DailyEntryScreen(
          uiState = uiState,
          onPreviousDay = viewModel::previousDay,
          onNextDay = viewModel::nextDay,
          onSelectDate = viewModel::selectDate,
          onToggleDiscreteValue = viewModel::toggleDiscreteValue,
          onSetRawValue = viewModel::setRawValue,
          onClearValue = viewModel::clearValue,
          onSetComment = viewModel::setComment,
          onSaveEntry = {
            if (viewModel.saveCurrentEntry()) {
              showMessage("Journée enregistrée 🎉")
            }
          },
          onStartEditing = viewModel::startEditingExisting,
          onCancelEditing = viewModel::cancelEditingExisting,
          onDeleteEntry = { dateIso ->
            viewModel.deleteEntry(dateIso)
            showMessage("Entrée supprimée")
          },
          onOpenCriteriaTab = { currentTab = AppTab.CRITERIA },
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
          onOpenRescueSimulator = {
            requestedAnalysisSubTab = 2
            currentTab = AppTab.ANALYSIS
          },
          onShowMessage = showMessage,
          modifier = screenModifier,
        )

      AppTab.CRITERIA ->
        CriteriaScreen(
          uiState = uiState,
          onSetTrackingMode = viewModel::setTrackingMode,
          onSetCausalRole = viewModel::setCausalRole,
          onAddCustomCriterion = { label, category, low, high, mode, valueType, unit, role ->
            viewModel.addCustomCriterion(label, category, low, high, mode, valueType, unit, role)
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
          onToggleAntiBiasOrder = viewModel::toggleAntiBiasOrder,
          modifier = screenModifier,
        )

      AppTab.ANALYSIS ->
        AnalysisScreen(
          uiState = uiState,
          initialSubTabIndex = requestedAnalysisSubTab,
          onSubTabChanged = { requestedAnalysisSubTab = it },
          onSelectTarget = viewModel::setAnalysisTarget,
          onSelectGoal = viewModel::setAnalysisGoal,
          onToggleBiasCorrections = viewModel::toggleApplyBiasCorrections,
          onToggleIncludeMediators = viewModel::toggleIncludeMediatorsInModel,
          onToggleAntiBiasOrder = viewModel::toggleAntiBiasOrder,
          onLoadDemoData = {
            viewModel.loadDemoData90Days()
            showMessage("Jeu de 90 journées chargé pour l'analyse")
          },
          onOpenDateInJournal = { date ->
            viewModel.selectDate(date)
            currentTab = AppTab.JOURNAL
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
            currentTab = AppTab.JOURNAL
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
          modifier = screenModifier,
        )

      AppTab.CSV ->
        CsvExportScreen(
          uiState = uiState,
          onSetDelimiter = viewModel::setDelimiter,
          onToggleIncludeMetadata = viewModel::toggleIncludeMetadataInCsv,
          onPrepareShareFile = viewModel::prepareShareFile,
          onImportCsvContent = viewModel::importCsvContent,
          onLoadDemoData = viewModel::loadDemoData90Days,
          onClearAllEntries = viewModel::clearAllEntries,
          onOpenDateInJournal = { date ->
            viewModel.selectDate(date)
            currentTab = AppTab.JOURNAL
          },
          onShowMessage = showMessage,
          modifier = screenModifier,
        )
    }
  }
}
