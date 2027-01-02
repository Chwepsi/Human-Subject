package com.journal.bienetre.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.journal.bienetre.data.PassiveCollectorManager
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.notifications.DailyReminderManager
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.components.JournalTimePickerDialog
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
  uiState: JournalUiState,
  listState: LazyListState = rememberLazyListState(),
  onOpenCriteriaSubScreen: () -> Unit,
  onOpenCsvPreviewSubScreen: () -> Unit,
  onToggleAutoSyncSensors: () -> Unit,
  onSyncPassiveSensorsNow: () -> Unit,
  onRefreshPassiveCapabilities: () -> Unit,
  onHealthPermissionsUpdated: () -> Unit,
  onSetWeatherCity: (String?) -> Unit,
  onRefreshReminderCapabilities: () -> Unit,
  onSetReminderEnabled: (Boolean) -> Unit,
  onSetReminderManualTime: (Int?) -> Unit,
  onTriggerPreviewReminder: () -> Boolean,
  onSetMorningSleepReminderEnabled: (Boolean) -> Unit = {},
  onSetMorningSleepReminderMinutes: (Int) -> Unit = {},
  onTriggerPreviewMorningSleepReminder: () -> Boolean = { false },
  onSetWeeklyDigestEnabled: (Boolean) -> Unit = {},
  onTriggerPreviewWeeklyDigest: () -> Boolean = { false },
  onSetAutoBackupEnabled: (Boolean) -> Unit = {},
  onSetAutoBackupFolder: (Uri) -> Unit = {},
  onRunAutoBackupNow: () -> Unit = {},
  onSetDelimiter: (CsvDelimiter) -> Unit,
  onToggleIncludeMetadata: () -> Unit,
  onPrepareShareFile: suspend () -> File,
  onImportCsvContent: suspend (String) -> Int,
  onToggleAntiBiasOrder: () -> Unit,
  onToggleAutoAdvance: () -> Unit,
  onToggleBiasCorrections: () -> Unit,
  onLoadDemoData: () -> Unit,
  onExitDemoMode: () -> Unit,
  onClearAllEntries: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var showDemoConfirm by remember { mutableStateOf(false) }
  var showClearConfirm by remember { mutableStateOf(false) }
  var showReminderTimePicker by remember { mutableStateOf(false) }
  var showMorningTimePicker by remember { mutableStateOf(false) }
  var pendingPermissionPurpose by remember { mutableStateOf<String?>(null) }

  val notifPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
      onRefreshReminderCapabilities()
      when (pendingPermissionPurpose) {
        "morning" -> {
          if (granted) {
            onSetMorningSleepReminderEnabled(true)
            onShowMessage("Micro-rappel matinal (sommeil) activé")
          } else {
            onSetMorningSleepReminderEnabled(false)
            onShowMessage("Autorisez les notifications pour recevoir le micro-rappel matinal")
          }
        }
        "weekly" -> {
          if (granted) {
            onSetWeeklyDigestEnabled(true)
            onShowMessage("Bilan hebdomadaire activé")
          } else {
            onSetWeeklyDigestEnabled(false)
            onShowMessage("Autorisez les notifications pour recevoir le bilan hebdomadaire")
          }
        }
        else -> {
          if (granted) {
            onSetReminderEnabled(true)
            onShowMessage("Rappel quotidien activé")
          } else {
            onSetReminderEnabled(false)
            onShowMessage("Autorisez les notifications pour recevoir le rappel quotidien")
          }
        }
      }
      pendingPermissionPurpose = null
    }

  val backupFolderLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
      if (uri != null) {
        onSetAutoBackupFolder(uri)
        onShowMessage("Dossier de sauvegarde hebdomadaire configuré")
      }
    }

  val hcPerms = remember { PassiveCollectorManager.healthConnectPermissionStrings() }
  val hcLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
      onHealthPermissionsUpdated()
    }

  val saveDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
      if (uri != null) {
        runCatching {
          context.contentResolver.openOutputStream(uri)?.use { stream ->
            stream.write(uiState.csvText.toByteArray(Charsets.UTF_8))
          }
        }
          .onSuccess { onShowMessage("Fichier CSV enregistré avec succès") }
          .onFailure { onShowMessage("Erreur lors de l'enregistrement du CSV") }
      }
    }

  val openDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
      if (uri != null) {
        scope.launch {
          runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
              it.readText()
            } ?: ""
          }
            .onSuccess { content ->
              val count = onImportCsvContent(content)
              if (count > 0) onShowMessage("$count journée(s) importée(s) depuis le CSV")
              else onShowMessage("Aucune entrée valide détectée dans ce fichier")
            }
            .onFailure { onShowMessage("Impossible de lire ce fichier CSV") }
        }
      }
    }

  if (showDemoConfirm) {
    AlertDialog(
      onDismissRequest = { showDemoConfirm = false },
      title = { Text("Explorer 90 jours d'exemple ?") },
      text = {
        Text(
          "Ouvre un Mode démo isolé avec 90 journées réalistes multi-formats pour explorer l'onglet Analyse, le calendrier et le CSV sans modifier ni écraser vos vraies données."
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

  if (showClearConfirm) {
    AlertDialog(
      onDismissRequest = { showClearConfirm = false },
      title = { Text("Effacer toutes les entrées ?") },
      text = {
        Text(
          "Toutes les journées enregistrées seront supprimées (vos critères configurés sont conservés). Vous pourrez annuler pendant 5 secondes."
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showClearConfirm = false
            onClearAllEntries()
          }
        ) {
          Text("Tout effacer", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { showClearConfirm = false }) { Text("Annuler") }
      },
    )
  }

  val requiredCount = uiState.requiredCriteria.size
  val optionalCount = uiState.optionalCriteria.size
  val trackedCount = requiredCount + optionalCount
  val totalColumns =
    2 + uiState.activeCsvColumns.size + (if (uiState.includeMetadataInCsv) 6 else 0)
  val caps = uiState.passiveCapabilities

  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // 1. Critères
    item {
      SettingsSectionCard(title = "1. Critères") {
        Text(
          text = "$trackedCount critères suivis ($requiredCount nécessaires · $optionalCount facultatifs)",
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Medium,
        )
        Text(
          text = "Activez, personnalisez ou créez vos critères quotidiens (Note /5, Heure, Durée, Oui/Non, Nombre, Texte).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = onOpenCriteriaSubScreen,
          modifier = Modifier.fillMaxWidth().height(44.dp),
          shape = RoundedCornerShape(10.dp),
        ) {
          Text("Gérer mes critères")
        }
      }
    }

    // 2. Capteurs & météo
    item {
      SettingsSectionCard(title = "2. Capteurs & météo") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Synchronisation automatique à l'ouverture",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Pré-remplit uniquement les champs objectifs vides (jamais les notes subjectives).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Switch(
            checked = uiState.autoSyncSensorsEnabled,
            onCheckedChange = { onToggleAutoSyncSensors() },
          )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        val usageGranted = caps?.usageAccessGranted == true
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Temps d'écran (UsageStats)",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = if (usageGranted) "Autorisé ✓" else "Non autorisé",
              style = MaterialTheme.typography.labelSmall,
              color =
                if (usageGranted) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (!usageGranted) {
            OutlinedButton(
              onClick = {
                runCatching {
                  context.startActivity(PassiveCollectorManager.buildUsageAccessSettingsIntent())
                }
              }
            ) {
              Text("Autoriser")
            }
          }
        }

        val hcSupported = caps?.healthConnectSupported == true
        val hcCount = caps?.healthConnectGrantedCount ?: 0
        val hcTotal = caps?.healthConnectTotalPermissions ?: hcPerms.size
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Health Connect (Sommeil, Pas, Sport, FC, VFC)",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text =
                when {
                  !hcSupported -> "Disponible à partir d'Android 14"
                  hcCount > 0 -> "$hcCount / $hcTotal autorisation(s) ✓"
                  else -> "Non autorisé"
                },
              style = MaterialTheme.typography.labelSmall,
              color =
                if (hcCount > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (hcSupported && hcPerms.isNotEmpty() && hcCount < hcTotal) {
            OutlinedButton(onClick = { hcLauncher.launch(hcPerms) }) {
              Text("Autoriser")
            }
          }
        }

        Text(
          text = "Météo & Ensoleillement local (Open-Meteo, sans GPS)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          item {
            FilterChip(
              selected = caps?.weatherCity == null,
              onClick = { onSetWeatherCity(null) },
              label = { Text("Désactivée") },
            )
          }
          items(PassiveCollectorManager.weatherCities, key = { it.id }) { city ->
            FilterChip(
              selected = caps?.weatherCity?.id == city.id,
              onClick = { onSetWeatherCity(city.id) },
              label = { Text(city.name) },
            )
          }
        }

        FilledTonalButton(
          onClick = {
            onRefreshPassiveCapabilities()
            onSyncPassiveSensorsNow()
          },
          enabled = !uiState.isSyncingPassive,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            if (uiState.isSyncingPassive) "Synchronisation..."
            else "Synchroniser les capteurs maintenant"
          )
        }
      }
    }

    // 3. Rappels (M1 + M11)
    item {
      val effectiveMins = uiState.effectiveReminderMinutes
      val activeTimeStr = DailyReminderManager.formatMinutesClock(effectiveMins)
      val sourceDesc =
        when {
          uiState.reminderManualMinutes != null -> "heure personnalisée"
          uiState.smartReminderEstimate.isFromHistory ->
            "médiane des ${uiState.smartReminderEstimate.sampleCount} dernières saisies"
          else -> "21h30 par défaut"
        }

      if (showReminderTimePicker) {
        JournalTimePickerDialog(
          title = "Heure du rappel quotidien",
          initialHour = (effectiveMins / 60) % 24,
          initialMinute = effectiveMins % 60,
          onConfirm = { hourOfDay, minute ->
            onSetReminderManualTime(hourOfDay * 60 + minute)
            onShowMessage("Rappel réglé à ${DailyReminderManager.formatMinutesClock(hourOfDay * 60 + minute)}")
          },
          onDismiss = { showReminderTimePicker = false },
        )
      }

      SettingsSectionCard(title = "3. Rappels") {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Rappel quotidien intelligent",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Notifie uniquement si la journée n'est pas encore remplie.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Switch(
            checked = uiState.reminderEnabled && uiState.notificationPermissionGranted,
            onCheckedChange = { wantEnable ->
              if (wantEnable) {
                if (
                  Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !DailyReminderManager.hasNotificationPermission(context)
                ) {
                  pendingPermissionPurpose = "daily"
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  onSetReminderEnabled(true)
                  onShowMessage("Rappel quotidien activé à $activeTimeStr")
                }
              } else {
                onSetReminderEnabled(false)
                onShowMessage("Rappel quotidien désactivé")
              }
            },
          )
        }

        Text(
          text = "Heure active : $activeTimeStr ($sourceDesc)",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.primary,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { showReminderTimePicker = true },
            modifier = Modifier.weight(1f),
          ) {
            Text("Modifier l'heure", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(
            onClick = {
              if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                  !DailyReminderManager.hasNotificationPermission(context)
              ) {
                pendingPermissionPurpose = "daily"
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else if (onTriggerPreviewReminder()) {
                onShowMessage("Notification de test envoyée")
              } else {
                onShowMessage("Impossible d'afficher la notification")
              }
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("Tester", maxLines = 1)
          }
        }

        if (uiState.reminderManualMinutes != null) {
          val smartClock =
            DailyReminderManager.formatMinutesClock(uiState.smartReminderEstimate.minutesOfDay)
          TextButton(
            onClick = {
              onSetReminderManualTime(null)
              onShowMessage("Heure habituelle restaurée ($smartClock)")
            },
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
          ) {
            Text("Revenir à l'heure habituelle ($smartClock)")
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // Lot 3 #10: Micro-rappel matinal (qualité du sommeil au réveil, 1 à 5 inline dans le brouillon)
        val morningMins = uiState.morningSleepReminderMinutes
        val morningClock = DailyReminderManager.formatMinutesClock(morningMins)
        if (showMorningTimePicker) {
          JournalTimePickerDialog(
            title = "Heure du micro-rappel matinal",
            initialHour = (morningMins / 60) % 24,
            initialMinute = morningMins % 60,
            onConfirm = { hourOfDay, minute ->
              val nextMins = hourOfDay * 60 + minute
              onSetMorningSleepReminderMinutes(nextMins)
              onShowMessage(
                "Micro-rappel matinal réglé à ${DailyReminderManager.formatMinutesClock(nextMins)}"
              )
            },
            onDismiss = { showMorningTimePicker = false },
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Micro-rappel matinal (sommeil)",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Notez la qualité du sommeil (1 à 5) au réveil directement depuis la notification, dans le brouillon du jour.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Switch(
            checked = uiState.morningSleepReminderEnabled && uiState.notificationPermissionGranted,
            onCheckedChange = { wantEnable ->
              if (wantEnable) {
                if (
                  Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !DailyReminderManager.hasNotificationPermission(context)
                ) {
                  pendingPermissionPurpose = "morning"
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  onSetMorningSleepReminderEnabled(true)
                  onShowMessage("Micro-rappel matinal activé à $morningClock")
                }
              } else {
                onSetMorningSleepReminderEnabled(false)
                onShowMessage("Micro-rappel matinal désactivé")
              }
            },
          )
        }
        Text(
          text = "Heure matinale : $morningClock (widget adaptatif actif avant 11h)",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.primary,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { showMorningTimePicker = true },
            modifier = Modifier.weight(1f),
          ) {
            Text("Modifier l'heure", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(
            onClick = {
              if (
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                  !DailyReminderManager.hasNotificationPermission(context)
              ) {
                pendingPermissionPurpose = "morning"
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              } else if (onTriggerPreviewMorningSleepReminder()) {
                onShowMessage("Notification matinale de test envoyée")
              } else {
                onShowMessage("Impossible d'afficher la notification")
              }
            },
            modifier = Modifier.weight(1f),
          ) {
            Text("Tester", maxLines = 1)
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // M11: Bilan hebdomadaire (dimanche soir)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Bilan hebdomadaire (dimanche 20h00)",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text = "Résumé de votre semaine : jours remplis, meilleure journée et levier clé.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Switch(
            checked = uiState.weeklyDigestEnabled && uiState.notificationPermissionGranted,
            onCheckedChange = { wantEnable ->
              if (wantEnable) {
                if (
                  Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    !DailyReminderManager.hasNotificationPermission(context)
                ) {
                  pendingPermissionPurpose = "weekly"
                  notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                  onSetWeeklyDigestEnabled(true)
                  onShowMessage("Bilan hebdomadaire activé")
                }
              } else {
                onSetWeeklyDigestEnabled(false)
                onShowMessage("Bilan hebdomadaire désactivé")
              }
            },
          )
        }

        OutlinedButton(
          onClick = {
            if (
              Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !DailyReminderManager.hasNotificationPermission(context)
            ) {
              pendingPermissionPurpose = "weekly"
              notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (onTriggerPreviewWeeklyDigest()) {
              onShowMessage("Bilan hebdomadaire de test envoyé")
            } else {
              onShowMessage("Impossible d'afficher le bilan")
            }
          },
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text("Tester le bilan hebdomadaire")
        }
      }
    }

    // 4. Export / Import
    item {
      SettingsSectionCard(title = "4. Export / Import") {
        Text(
          text = "${uiState.entriesByDate.size} journée(s) · $totalColumns colonnes CSV",
          style = MaterialTheme.typography.bodySmall,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.primary,
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          CsvDelimiter.entries.forEach { delim ->
            FilterChip(
              selected = uiState.delimiter == delim,
              onClick = { onSetDelimiter(delim) },
              label = { Text(delim.shortLabel) },
            )
          }
        }
        FilterChip(
          selected = uiState.includeMetadataInCsv,
          onClick = onToggleIncludeMetadata,
          label = { Text("Colonnes paradata (_meta)") },
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = {
              saveDocumentLauncher.launch("journal_bien_etre_${LocalDate.now()}.csv")
            },
            modifier = Modifier.weight(1f).height(44.dp),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
          ) {
            Text("Enregistrer", maxLines = 1)
          }

          FilledTonalButton(
            onClick = {
              scope.launch {
                runCatching {
                  val file = onPrepareShareFile()
                  val uri =
                    FileProvider.getUriForFile(
                      context,
                      "${context.packageName}.fileprovider",
                      file,
                    )
                  val intent =
                    Intent(Intent.ACTION_SEND).apply {
                      type = "text/csv"
                      putExtra(Intent.EXTRA_STREAM, uri)
                      putExtra(Intent.EXTRA_SUBJECT, "Journal Bien-Être CSV")
                      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                  context.startActivity(Intent.createChooser(intent, "Partager le CSV"))
                }.onFailure { onShowMessage("Impossible d'ouvrir le partage") }
              }
            },
            modifier = Modifier.weight(1f).height(44.dp),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
          ) {
            Icon(imageVector = Icons.Filled.Share, contentDescription = null)
            Spacer(modifier = Modifier.width(4.dp))
            Text("Partager", maxLines = 1)
          }

          OutlinedButton(
            onClick = {
              val clipboard =
                context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              clipboard.setPrimaryClip(ClipData.newPlainText("Journal CSV", uiState.csvText))
              onShowMessage("CSV copié dans le presse-papiers")
            },
            modifier = Modifier.weight(1f).height(44.dp),
            shape = RoundedCornerShape(10.dp),
            contentPadding = PaddingValues(horizontal = 6.dp),
          ) {
            Text("Copier", maxLines = 1)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { openDocumentLauncher.launch(arrayOf("text/*", "text/csv", "*/*")) },
            modifier = Modifier.weight(1f),
          ) {
            Text("Importer CSV", maxLines = 1)
          }
          FilledTonalButton(
            onClick = onOpenCsvPreviewSubScreen,
            modifier = Modifier.weight(1f),
          ) {
            Text("Aperçu tableau", maxLines = 1)
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // H2: Sauvegarde hebdomadaire automatique
        val backupStatus = uiState.autoBackupStatus
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Sauvegarde automatique hebdomadaire",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
            )
            Text(
              text =
                if (backupStatus.folderLabel != null) "Dossier : ${backupStatus.folderLabel}"
                else "Exporte chaque dimanche vers un dossier choisi une seule fois.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
          Switch(
            checked = backupStatus.enabled && backupStatus.folderUri != null,
            onCheckedChange = { wantEnable ->
              if (wantEnable && backupStatus.folderUri == null) {
                backupFolderLauncher.launch(null)
              } else {
                onSetAutoBackupEnabled(wantEnable)
              }
            },
          )
        }

        if (backupStatus.lastBackupEpochMs > 0L) {
          val formattedLast =
            remember(backupStatus.lastBackupEpochMs) {
              val zdt =
                Instant.ofEpochMilli(backupStatus.lastBackupEpochMs)
                  .atZone(ZoneId.systemDefault())
              DateTimeFormatter.ofPattern("d MMM yyyy 'à' HH:mm", Locale.FRENCH).format(zdt)
            }
          Text(
            text = "Dernière sauvegarde : $formattedLast",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        } else if (!backupStatus.lastStatusMessage.isNullOrBlank()) {
          Text(
            text = backupStatus.lastStatusMessage,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = { backupFolderLauncher.launch(null) },
            modifier = Modifier.weight(1f),
          ) {
            Text(
              text = if (backupStatus.folderUri == null) "Choisir un dossier" else "Changer",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          FilledTonalButton(
            onClick = onRunAutoBackupNow,
            enabled = backupStatus.folderUri != null && !uiState.isRunningAutoBackup,
            modifier = Modifier.weight(1f),
          ) {
            Text(
              text = if (uiState.isRunningAutoBackup) "Sauvegarde..." else "Sauvegarder",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }
    }

    // 5. Rigueur scientifique
    item {
      SettingsSectionCard(title = "5. Rigueur scientifique") {
        SettingsSwitchRow(
          title = "Protocole anti-biais (alternance par bloc)",
          subtitle =
            "En mode Liste, alterne Cible ↔ Médiateurs un jour sur deux après les faits objectifs (sans casser vos repères). En mode Express, la rotation complète reste active par défaut.",
          checked = uiState.antiBiasOrderEnabled,
          onToggle = onToggleAntiBiasOrder,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        SettingsSwitchRow(
          title = "Passage automatique à la question suivante",
          subtitle =
            "Fait défiler vers le prochain critère vide après un tap sur une note ou Oui/Non.",
          checked = uiState.autoAdvanceEnabled,
          onToggle = onToggleAutoAdvance,
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        SettingsSwitchRow(
          title = "Correction des biais dans l'Analyse",
          subtitle =
            "Applique la pondération fraîcheur, attention et exclusion des rétro-saisies groupées.",
          checked = uiState.applyBiasCorrections,
          onToggle = onToggleBiasCorrections,
        )
      }
    }

    // 6. Démo
    item {
      SettingsSectionCard(title = "6. Démo & Maintenance") {
        Text(
          text =
            if (uiState.isDemoMode) {
              "Vous explorez actuellement 90 journées fictives isolées. Vos données réelles restent intactes."
            } else {
              "Testez les graphiques, le calendrier et les corrélations sur 90 journées réalistes dans une base séparée."
            },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (uiState.isDemoMode) {
            FilledTonalButton(
              onClick = onExitDemoMode,
              modifier = Modifier.weight(1f).height(44.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text("Quitter le mode démo", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          } else {
            FilledTonalButton(
              onClick = { showDemoConfirm = true },
              modifier = Modifier.weight(1f).height(44.dp),
              shape = RoundedCornerShape(10.dp),
            ) {
              Text("Explorer 90 j de démo", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
          OutlinedButton(
            onClick = { showClearConfirm = true },
            enabled = uiState.entriesByDate.isNotEmpty(),
            modifier = Modifier.height(44.dp),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("Vider", color = MaterialTheme.colorScheme.error)
          }
        }
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@Composable
private fun SettingsSectionCard(
  title: String,
  content: @Composable () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
      )
      content()
    }
  }
}

@Composable
private fun SettingsSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onToggle: () -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
      Text(
        text = title,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Medium,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Spacer(modifier = Modifier.width(10.dp))
    Switch(checked = checked, onCheckedChange = { onToggle() })
  }
}
