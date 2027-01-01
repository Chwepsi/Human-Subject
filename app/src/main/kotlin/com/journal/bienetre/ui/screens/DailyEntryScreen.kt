package com.journal.bienetre.ui.screens

import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.journal.bienetre.data.PassiveCapabilitiesStatus
import com.journal.bienetre.data.PassiveCollectorManager
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.PassiveValueSuggestion
import com.journal.bienetre.model.TimeDurationSmartDefault
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.theme.scoreContainerColor
import com.journal.bienetre.ui.theme.scoreOnContainerColor
import com.journal.bienetre.ui.theme.scoreOnSoftBackgroundColor
import com.journal.bienetre.ui.theme.scoreSoftBackgroundColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val frenchDateFormatter =
  DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.FRENCH)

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

@Composable
fun DailyEntryScreen(
  uiState: JournalUiState,
  onPreviousDay: () -> Unit,
  onNextDay: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
  onToggleDiscreteValue: (String, String) -> Unit,
  onSetRawValue: (String, String) -> Unit,
  onClearValue: (String) -> Unit,
  onSetComment: (String) -> Unit,
  onSaveEntry: () -> Unit,
  onStartEditing: () -> Unit,
  onCancelEditing: () -> Unit,
  onDeleteEntry: (String) -> Unit,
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
  onOpenRescueSimulator: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  var showDeleteConfirm by remember { mutableStateOf(false) }
  var showPassiveDialog by remember { mutableStateOf(false) }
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
          "Les données enregistrées pour le ${formatFrenchDate(uiState.selectedDate)} seront supprimées du journal et du CSV."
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

  LazyColumn(
    modifier = modifier.fillMaxSize().imePadding(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      DateNavigatorCard(
        selectedDate = uiState.selectedDate,
        hasEntry = uiState.existingEntry != null,
        onPreviousDay = onPreviousDay,
        onNextDay = onNextDay,
        onSelectDate = onSelectDate,
      )
    }

    item {
      val activeExp = uiState.activeExperimentForSelectedDate
      val rescue =
        if (uiState.selectedDate == LocalDate.now()) uiState.regressionReport?.dayRescueSimulation
        else null
      TodayAssistantCard(
        selectedDate = uiState.selectedDate,
        criteria = uiState.criteria,
        isFormVisible = uiState.isFormVisible,
        isSyncingPassive = uiState.isSyncingPassive,
        passiveCapabilities = uiState.passiveCapabilities,
        pendingUntrackedProposal = uiState.pendingUntrackedPassiveProposal,
        activeExperiment = activeExp,
        dayRescue = rescue,
        onOpenPassiveDialog = { showPassiveDialog = true },
        onQuickSyncPassive = onSyncPassiveSensors,
        onAcceptUntrackedProposal = onAcceptUntrackedPassiveProposal,
        onDeclineUntrackedProposal = onDeclineUntrackedPassiveProposal,
        onApplyExperiment = onApplyExperimentToDraft,
        onOpenRescueSimulator = onOpenRescueSimulator,
      )
    }

    if (!uiState.isFormVisible && uiState.existingEntry != null) {
      item {
        SavedEntrySummaryCard(
          entry = uiState.existingEntry!!,
          criteria = uiState.criteria,
          onEditClick = onStartEditing,
          onDeleteClick = { showDeleteConfirm = true },
        )
      }
    } else {
      item {
        val totalRequired = uiState.requiredCriteria.size
        val completedRequired = totalRequired - uiState.missingRequiredCount
        ProgressSummaryCard(
          completedRequired = completedRequired,
          totalRequired = totalRequired,
          optionalCount = uiState.optionalCriteria.size,
          isEditingExisting = uiState.isEditingExisting,
          onManageCriteria = onOpenCriteriaTab,
        )
      }

      if (uiState.requiredCriteria.isEmpty() && uiState.optionalCriteria.isEmpty()) {
        item {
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
      }

      if (uiState.requiredCriteria.isNotEmpty()) {
        item {
          SectionHeader(
            title = "Critères nécessaires (${uiState.requiredCriteria.size})",
            subtitle = "Obligatoires pour valider l'entrée du jour",
          )
        }
        items(uiState.requiredCriteria, key = { "req_${it.id}" }) { criterion ->
          CriterionInputCard(
            criterion = criterion,
            rawValue = uiState.draftValues[criterion.id],
            isRequired = true,
            passiveSourceBadge = uiState.passiveSourceBadgesForDraft[criterion.id],
            passiveConflictSuggestion = uiState.passiveConflictSuggestionsForDraft[criterion.id],
            smartDefault = smartDefaults[criterion.id],
            textSuggestions = textSuggestions[criterion.id].orEmpty(),
            onToggleDiscrete = { v -> onToggleDiscreteValue(criterion.id, v) },
            onSetRawValue = { v -> onSetRawValue(criterion.id, v) },
            onClearValue = { onClearValue(criterion.id) },
            onAcceptPassiveConflict = { onAcceptPassiveConflict(criterion.id) },
            onDismissPassiveConflict = { onDismissPassiveConflict(criterion.id) },
          )
        }
      }

      if (uiState.optionalCriteria.isNotEmpty()) {
        item {
          SectionHeader(
            title = "Critères facultatifs (${uiState.optionalCriteria.size})",
            subtitle = "Optionnel — laissez vide si non concerné",
          )
        }
        items(uiState.optionalCriteria, key = { "opt_${it.id}" }) { criterion ->
          CriterionInputCard(
            criterion = criterion,
            rawValue = uiState.draftValues[criterion.id],
            isRequired = false,
            passiveSourceBadge = uiState.passiveSourceBadgesForDraft[criterion.id],
            passiveConflictSuggestion = uiState.passiveConflictSuggestionsForDraft[criterion.id],
            smartDefault = smartDefaults[criterion.id],
            textSuggestions = textSuggestions[criterion.id].orEmpty(),
            onToggleDiscrete = { v -> onToggleDiscreteValue(criterion.id, v) },
            onSetRawValue = { v -> onSetRawValue(criterion.id, v) },
            onClearValue = { onClearValue(criterion.id) },
            onAcceptPassiveConflict = { onAcceptPassiveConflict(criterion.id) },
            onDismissPassiveConflict = { onDismissPassiveConflict(criterion.id) },
          )
        }
      }

      item {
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
      }

      item {
        SaveEntryActions(
          canSave = uiState.canSaveCurrentEntry,
          missingRequiredCount = uiState.missingRequiredCount,
          isEditingExisting = uiState.isEditingExisting,
          onSave = onSaveEntry,
          onCancelEditing = onCancelEditing,
        )
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@Composable
private fun DateNavigatorCard(
  selectedDate: LocalDate,
  hasEntry: Boolean,
  onPreviousDay: () -> Unit,
  onNextDay: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
) {
  val context = LocalContext.current
  val today = LocalDate.now()
  val isToday = selectedDate == today
  val isFutureBlocked = !selectedDate.isBefore(today)

  val openDatePicker = {
    DatePickerDialog(
      context,
      { _, year, month, dayOfMonth ->
        onSelectDate(LocalDate.of(year, month + 1, dayOfMonth))
      },
      selectedDate.year,
      selectedDate.monthValue - 1,
      selectedDate.dayOfMonth,
    )
      .apply {
        datePicker.maxDate = System.currentTimeMillis()
        show()
      }
  }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      IconButton(onClick = onPreviousDay) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
          contentDescription = "Jour précédent",
        )
      }

      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
          Modifier.weight(1f)
            .clip(RoundedCornerShape(12.dp))
            .clickable { openDatePicker() }
            .padding(vertical = 4.dp, horizontal = 8.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.DateRange,
            contentDescription = "Choisir une date",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text =
              when {
                isToday -> "Aujourd'hui"
                selectedDate == today.minusDays(1) -> "Hier"
                else -> "Journée sélectionnée"
              },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
          )
          if (hasEntry) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Rempli",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
          }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = formatFrenchDate(selectedDate),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(onClick = onNextDay, enabled = !isFutureBlocked) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
          contentDescription = "Jour suivant",
        )
      }
    }
  }
}

@Composable
private fun ProgressSummaryCard(
  completedRequired: Int,
  totalRequired: Int,
  optionalCount: Int,
  isEditingExisting: Boolean,
  onManageCriteria: () -> Unit,
) {
  val progress = if (totalRequired == 0) 1f else completedRequired.toFloat() / totalRequired
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (isEditingExisting) "Modifier ma journée" else "Ma journée",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          text = "Critères",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.SemiBold,
          modifier =
            Modifier.clip(RoundedCornerShape(8.dp))
              .clickable { onManageCriteria() }
              .padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }

      Text(
        text =
          if (totalRequired > 0)
            "$completedRequired / $totalRequired critères nécessaires complétés · $optionalCount facultatif(s)"
          else "Aucun critère nécessaire · $optionalCount critère(s) facultatif(s)",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
      )

      if (totalRequired > 0) {
        LinearProgressIndicator(
          progress = { progress },
          modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)),
        )
      }
    }
  }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
  Column(modifier = Modifier.padding(top = 4.dp)) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onBackground,
    )
    Text(
      text = subtitle,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CriterionInputCard(
  criterion: Criterion,
  rawValue: String?,
  isRequired: Boolean,
  passiveSourceBadge: String? = null,
  passiveConflictSuggestion: PassiveValueSuggestion? = null,
  smartDefault: TimeDurationSmartDefault? = null,
  textSuggestions: List<String>,
  onToggleDiscrete: (String) -> Unit,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
  onAcceptPassiveConflict: () -> Unit = {},
  onDismissPassiveConflict: () -> Unit = {},
) {
  val isValidFilled =
    rawValue != null && ValueFormatters.isValidValue(criterion.valueType, rawValue)
  val borderColor =
    when {
      !isValidFilled -> MaterialTheme.colorScheme.outlineVariant
      criterion.valueType == CriterionValueType.SCALE_5 ->
        scoreContainerColor(rawValue.toIntOrNull() ?: 5)
      else -> MaterialTheme.colorScheme.primary
    }

  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(width = if (isValidFilled) 1.5.dp else 1.dp, color = borderColor),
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
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = criterion.label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Text(
            text = "${criterion.category} · ${criterion.valueType.shortBadgeFr}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        if (passiveSourceBadge != null) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "Auto · $passiveSourceBadge",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          Spacer(modifier = Modifier.width(6.dp))
        }
        if (
          isValidFilled &&
            (criterion.valueType == CriterionValueType.SCALE_5 ||
              criterion.valueType == CriterionValueType.BOOLEAN)
        ) {
          IconButton(
            onClick = onClearValue,
            modifier = Modifier.size(28.dp),
          ) {
            Icon(
              imageVector = Icons.Filled.Close,
              contentDescription = "Effacer ${criterion.label}",
              modifier = Modifier.size(16.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(4.dp))
        }
        Surface(
          color =
            if (isRequired) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(999.dp),
        ) {
          Text(
            text = if (isRequired) "Nécessaire" else "Facultatif",
            style = MaterialTheme.typography.labelSmall,
            color =
              if (isRequired) MaterialTheme.colorScheme.onSecondaryContainer
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      when (criterion.valueType) {
        CriterionValueType.SCALE_5 -> {
          val selectedScore = rawValue?.toIntOrNull()
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            for (value in 1..5) {
              val isSelected = selectedScore == value
              val bgColor =
                if (isSelected) scoreContainerColor(value)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
              val textColor =
                if (isSelected) scoreOnContainerColor(value)
                else MaterialTheme.colorScheme.onSurface

              Surface(
                color = bgColor,
                shape = RoundedCornerShape(12.dp),
                border =
                  if (isSelected) null
                  else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .semantics {
                      contentDescription = "${criterion.label} note $value sur 5"
                      selected = isSelected
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                      onClick = { onToggleDiscrete(value.toString()) },
                      onLongClick = { if (isSelected) onClearValue() },
                    ),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                  )
                }
              }
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "1 : ${criterion.lowLabel}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "5 : ${criterion.highLabel}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        CriterionValueType.BOOLEAN -> {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val options = listOf("0" to "Non", "1" to "Oui")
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
                shape = RoundedCornerShape(12.dp),
                border =
                  if (isSelected) null
                  else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier =
                  Modifier.weight(1f)
                    .height(48.dp)
                    .semantics {
                      contentDescription = "${criterion.label} : $textLabel"
                      selected = isSelected
                    }
                    .clip(RoundedCornerShape(12.dp))
                    .combinedClickable(
                      onClick = { onToggleDiscrete(code) },
                      onLongClick = { if (isSelected) onClearValue() },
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
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.DURATION -> {
          DurationInputRow(
            criterion = criterion,
            rawValue = rawValue,
            smartDefault = smartDefault ?: TimeDurationSmartDefault(60, null, false),
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.NUMBER -> {
          NumberInputRow(
            criterion = criterion,
            rawValue = rawValue.orEmpty(),
            onSetRawValue = onSetRawValue,
            onClearValue = onClearValue,
          )
        }

        CriterionValueType.TEXT -> {
          TextInputBlock(
            criterion = criterion,
            rawValue = rawValue.orEmpty(),
            suggestions = textSuggestions,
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
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "${passiveConflictSuggestion.source} : $suggestedFormatted — Remplacer ?",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onAcceptPassiveConflict) {
              Text("Remplacer")
            }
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
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  val context = LocalContext.current
  val currentMinutes = rawValue?.let { ValueFormatters.hhMmToMinutes(it) }
  val defaultMinutes = currentMinutes ?: smartDefault.defaultMinutes

  val formatClock: (Int) -> String = { mins ->
    val norm = ((mins % 1440) + 1440) % 1440
    String.format(Locale.ROOT, "%02dh%02d", norm / 60, norm % 60)
  }

  val openPicker = {
    TimePickerDialog(
      context,
      { _, hourOfDay, minute ->
        onSetRawValue(ValueFormatters.minutesToHhMm(hourOfDay * 60 + minute))
      },
      (defaultMinutes / 60) % 24,
      defaultMinutes % 60,
      true,
    ).show()
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FilledTonalButton(
        onClick = openPicker,
        modifier = Modifier.weight(1f).height(48.dp),
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(
          text =
            if (currentMinutes != null) ValueFormatters.formatForDisplay(criterion, rawValue)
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
          modifier = Modifier.height(48.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("-15m")
        }
        OutlinedButton(
          onClick = {
            val next = (currentMinutes + 15) % 1440
            onSetRawValue(ValueFormatters.minutesToHhMm(next))
          },
          modifier = Modifier.height(48.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Text("+15m")
        }
        IconButton(onClick = onClearValue) {
          Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer l'heure")
        }
      }
    }

    if (currentMinutes == null) {
      val refMinutes = smartDefault.yesterdayMinutes ?: smartDefault.defaultMinutes
      val primaryChipLabel =
        when {
          smartDefault.yesterdayMinutes != null -> "Comme hier (${formatClock(smartDefault.yesterdayMinutes)})"
          smartDefault.hasHistory -> "Habituel (${formatClock(smartDefault.defaultMinutes)})"
          else -> formatClock(smartDefault.defaultMinutes)
        }
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
          SuggestionChip(
            onClick = { onSetRawValue(ValueFormatters.minutesToHhMm(refMinutes)) },
            label = { Text(primaryChipLabel) },
          )
        }
        item {
          SuggestionChip(
            onClick = {
              val prev = ((refMinutes - 15) % 1440 + 1440) % 1440
              onSetRawValue(ValueFormatters.minutesToHhMm(prev))
            },
            label = { Text("-15 min") },
          )
        }
        item {
          SuggestionChip(
            onClick = {
              val next = (refMinutes + 15) % 1440
              onSetRawValue(ValueFormatters.minutesToHhMm(next))
            },
            label = { Text("+15 min") },
          )
        }
      }
    } else if (
      smartDefault.yesterdayMinutes != null && currentMinutes != smartDefault.yesterdayMinutes
    ) {
      SuggestionChip(
        onClick = { onSetRawValue(ValueFormatters.minutesToHhMm(smartDefault.yesterdayMinutes)) },
        label = { Text("Comme hier (${formatClock(smartDefault.yesterdayMinutes)})") },
      )
    }
  }
}

@Composable
private fun DurationInputRow(
  criterion: Criterion,
  rawValue: String?,
  smartDefault: TimeDurationSmartDefault,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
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

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FilledTonalButton(
      onClick = { showDurationDialog = true },
      modifier = Modifier.weight(1f).height(48.dp),
      shape = RoundedCornerShape(12.dp),
    ) {
      Text(
        text =
          if (currentMinutes != null) ValueFormatters.formatForDisplay(criterion, rawValue)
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
        modifier = Modifier.height(48.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
      ) {
        Text("-15m")
      }
      OutlinedButton(
        onClick = {
          val next = (currentMinutes + 15).coerceAtMost(1440)
          onSetRawValue(ValueFormatters.minutesToHhMm(next))
        },
        modifier = Modifier.height(48.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
      ) {
        Text("+15m")
      }
      IconButton(onClick = onClearValue) {
        Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer la durée")
      }
    }
  }
}

@Composable
private fun NumberInputRow(
  criterion: Criterion,
  rawValue: String,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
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
        onSetRawValue(if (next == next.toLong().toDouble()) next.toLong().toString() else next.toString())
      },
      modifier = Modifier.height(48.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
      Text("-1")
    }

    OutlinedButton(
      onClick = {
        val current = rawValue.replace(',', '.').toDoubleOrNull() ?: 0.0
        val next = current + 1.0
        onSetRawValue(if (next == next.toLong().toDouble()) next.toLong().toString() else next.toString())
      },
      modifier = Modifier.height(48.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
      Text("+1")
    }

    if (rawValue.isNotEmpty()) {
      IconButton(onClick = onClearValue) {
        Icon(imageVector = Icons.Filled.Close, contentDescription = "Effacer")
      }
    }
  }
}

@Composable
private fun TextInputBlock(
  criterion: Criterion,
  rawValue: String,
  suggestions: List<String>,
  onSetRawValue: (String) -> Unit,
  onClearValue: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
    if (suggestions.isNotEmpty()) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(suggestions) { suggestion ->
          SuggestionChip(
            onClick = { onSetRawValue(suggestion) },
            label = { Text(suggestion) },
          )
        }
      }
    }
  }
}

@Composable
private fun SaveEntryActions(
  canSave: Boolean,
  missingRequiredCount: Int,
  isEditingExisting: Boolean,
  onSave: () -> Unit,
  onCancelEditing: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    if (!canSave) {
      Text(
        text =
          "Complétez encore $missingRequiredCount critère(s) nécessaire(s) pour enregistrer la journée.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Medium,
      )
    }

    Button(
      onClick = onSave,
      enabled = canSave,
      modifier = Modifier.fillMaxWidth().height(52.dp),
      shape = RoundedCornerShape(14.dp),
    ) {
      Icon(imageVector = Icons.Filled.Check, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text =
          if (isEditingExisting) "Mettre à jour l'entrée" else "Enregistrer la journée",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
    }

    if (isEditingExisting) {
      OutlinedButton(
        onClick = onCancelEditing,
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text("Annuler les modifications")
      }
    }
  }
}

@Composable
private fun SavedEntrySummaryCard(
  entry: DailyEntry,
  criteria: List<Criterion>,
  onEditClick: () -> Unit,
  onDeleteClick: () -> Unit,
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
        Column {
          Text(
            text = "Journée enregistrée ✓",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Entrée unique validée (${orderedValues.size} critère(s) renseigné(s))",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
          if (criterion.valueType == CriterionValueType.SCALE_5) {
            val scoreInt = rawVal.toIntOrNull() ?: 3
            Surface(
              color = scoreSoftBackgroundColor(scoreInt),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, scoreContainerColor(scoreInt)),
            ) {
              Text(
                text = formatted,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = scoreOnSoftBackgroundColor(scoreInt),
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

      val meta = entry.metadata
      if (meta.submittedAtEpochMs > 0L && meta.activeDurationMs > 0L) {
        val totalSecs = (meta.activeDurationMs / 1000.0).toInt().coerceAtLeast(1)
        val durationLabel =
          if (totalSecs < 60) "$totalSecs s"
          else "${totalSecs / 60} min ${totalSecs % 60} s"
        Text(
          text = "Remplie en $durationLabel ⚡",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
private fun TodayAssistantCard(
  selectedDate: LocalDate,
  criteria: List<Criterion>,
  isFormVisible: Boolean,
  isSyncingPassive: Boolean,
  passiveCapabilities: PassiveCapabilitiesStatus?,
  pendingUntrackedProposal: Map<String, PassiveValueSuggestion>,
  activeExperiment: Pair<NOf1Experiment, Char>?,
  dayRescue: com.journal.bienetre.analytics.DayRescueSimulation?,
  onOpenPassiveDialog: () -> Unit,
  onQuickSyncPassive: () -> Unit,
  onAcceptUntrackedProposal: () -> Unit,
  onDeclineUntrackedProposal: () -> Unit,
  onApplyExperiment: (String) -> Unit,
  onOpenRescueSimulator: () -> Unit,
) {
  val activeSources =
    listOfNotNull(
      if (passiveCapabilities?.usageAccessGranted == true) "Écran" else null,
      if ((passiveCapabilities?.healthConnectGrantedCount ?: 0) > 0) "Santé" else null,
      passiveCapabilities?.weatherCity?.name,
    )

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
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Données automatiques",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          Text(
            text =
              if (activeSources.isEmpty()) "Capteurs, temps d'écran & météo"
              else "Sources actives : ${activeSources.joinToString(" · ")}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (isFormVisible && activeSources.isNotEmpty()) {
            FilledTonalButton(
              onClick = onQuickSyncPassive,
              enabled = !isSyncingPassive,
              contentPadding = PaddingValues(horizontal = 10.dp),
              modifier = Modifier.height(36.dp),
            ) {
              if (isSyncingPassive) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
              } else {
                Text("Auto-remplir", style = MaterialTheme.typography.labelMedium)
              }
            }
          }
          OutlinedButton(
            onClick = onOpenPassiveDialog,
            contentPadding = PaddingValues(horizontal = 10.dp),
            modifier = Modifier.height(36.dp),
          ) {
            Text("Capteurs & Météo", style = MaterialTheme.typography.labelMedium)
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
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = "Suivre aussi : ${labels.joinToString(", ")} ?",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              FilledTonalButton(
                onClick = onAcceptUntrackedProposal,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(34.dp),
              ) {
                Text("Oui", style = MaterialTheme.typography.labelMedium)
              }
              OutlinedButton(
                onClick = onDeclineUntrackedProposal,
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.height(34.dp),
              ) {
                Text("Non", style = MaterialTheme.typography.labelMedium)
              }
            }
          }
        }
      }

      if (activeExperiment != null) {
        val (exp, assign) = activeExperiment
        val dayIdx = exp.dayIndexForDate(selectedDate) ?: 1
        val actionText = if (assign == 'B') exp.interventionLabelB else exp.controlLabelA
        val leverLabel = criteria.firstOrNull { it.id == exp.leverCriterionId }?.label
        val detailText =
          if (leverLabel != null && !actionText.contains(leverLabel, ignoreCase = true)) {
            "$leverLabel — $actionText"
          } else {
            actionText
          }
        Surface(
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Défi du jour ($dayIdx/${exp.durationDays}) : $detailText",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
            }
            TextButton(onClick = { onApplyExperiment(exp.id) }) {
              Text("Appliquer")
            }
          }
        }
      }

      if (dayRescue != null && dayRescue.topActions.isNotEmpty()) {
        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          shape = RoundedCornerShape(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Sauver ma journée : ${dayRescue.baselineDisplay} → ${dayRescue.simulatedDisplay}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
              )
              val best = dayRescue.topActions.take(2).joinToString(" · ") {
                "${it.criterion.label} (${it.recommendedDisplay})"
              }
              Text(
                text = "Leviers du jour : $best",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
            }
            TextButton(onClick = onOpenRescueSimulator) {
              Text("Simuler →")
            }
          }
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
              text = "1. Temps d'écran & Proxy coucher/lever",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = if (granted) "Accès UsageStats autorisé ✓" else "Autorisation système nécessaire pour lire le temps d'écran réel.",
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
              text = "2. Health Connect (Sommeil, Pas, Sport, FC)",
              style = MaterialTheme.typography.labelLarge,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text =
                when {
                  !supported -> "Disponible nativement à partir d'Android 14."
                  hcCount > 0 -> "$hcCount / $hcTotal autorisation(s) santé accordée(s) ✓"
                  else -> "Importe sommeil exact, pas quotidiens, séances de sport et FC au repos."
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

fun formatFrenchDate(date: LocalDate): String {
  val formatted = date.format(frenchDateFormatter)
  return formatted.replaceFirstChar {
    if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
  }
}
