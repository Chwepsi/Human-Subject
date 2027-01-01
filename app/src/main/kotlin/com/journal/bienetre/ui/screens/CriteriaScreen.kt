package com.journal.bienetre.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.ui.JournalUiState

private const val FILTER_ALL = "Tous"
private const val FILTER_TRACKED = "Suivis"
private const val FILTER_LEVERS = "Leviers"
private const val FILTER_MEDIATORS = "Médiateurs"
private const val FILTER_OUTCOMES = "Cibles"

@Composable
fun CriteriaScreen(
  uiState: JournalUiState,
  onSetTrackingMode: (String, TrackingMode) -> Unit,
  onSetCausalRole: (String, CausalRole) -> Unit,
  onAddCustomCriterion: (String, String, String, String, TrackingMode, CriterionValueType, String, CausalRole) -> Unit,
  onDeleteCustomCriterion: (String) -> Unit,
  onToggleAntiBiasOrder: () -> Unit = {},
  onToggleAutoAdvance: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
  var showAddDialog by remember { mutableStateOf(false) }
  var criterionPendingDelete by remember { mutableStateOf<Criterion?>(null) }

  val filterOptions =
    remember(uiState.criteria) {
      val extraCategories =
        uiState.criteria.map { it.category }.filter { it !in DefaultCriteriaCatalog.categories }.distinct()
      listOf(FILTER_ALL, FILTER_TRACKED, FILTER_LEVERS, FILTER_MEDIATORS, FILTER_OUTCOMES) +
        DefaultCriteriaCatalog.categories +
        extraCategories
    }

  val filteredCriteria =
    remember(uiState.criteria, selectedFilter) {
      when (selectedFilter) {
        FILTER_ALL -> uiState.criteria
        FILTER_TRACKED -> uiState.criteria.filter { it.trackingMode != TrackingMode.NONE }
        FILTER_LEVERS -> uiState.criteria.filter { it.causalRole == CausalRole.LEVER }
        FILTER_MEDIATORS -> uiState.criteria.filter { it.causalRole == CausalRole.MEDIATOR }
        FILTER_OUTCOMES -> uiState.criteria.filter { it.causalRole == CausalRole.OUTCOME }
        else -> uiState.criteria.filter { it.category == selectedFilter }
      }
    }

  val requiredCount = uiState.requiredCriteria.size
  val optionalCount = uiState.optionalCriteria.size
  val trackedCount = requiredCount + optionalCount

  if (showAddDialog) {
    AddCustomCriterionDialog(
      onDismiss = { showAddDialog = false },
      onConfirm = { label, category, low, high, mode, valueType, unit, role ->
        onAddCustomCriterion(label, category, low, high, mode, valueType, unit, role)
        showAddDialog = false
      },
    )
  }

  criterionPendingDelete?.let { crit ->
    val savedValuesCount =
      remember(uiState.entriesByDate, crit.id) {
        uiState.entriesByDate.values.count { !it.values[crit.id].isNullOrBlank() }
      }
    val lossText =
      when {
        savedValuesCount > 1 ->
          "$savedValuesCount valeurs enregistrées seront définitivement supprimées."
        savedValuesCount == 1 -> "1 valeur enregistrée sera définitivement supprimée."
        else -> "Aucune valeur enregistrée ne sera perdue."
      }
    AlertDialog(
      onDismissRequest = { criterionPendingDelete = null },
      title = { Text("Supprimer « ${crit.label} » ?") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text(
            text =
              "$lossText Pour simplement le masquer du formulaire quotidien sans perdre l'historique, utilisez « Arrêter le suivi ».",
            style = MaterialTheme.typography.bodyMedium,
          )
          Button(
            onClick = {
              onSetTrackingMode(crit.id, TrackingMode.NONE)
              criterionPendingDelete = null
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Arrêter le suivi (garder les données)")
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteCustomCriterion(crit.id)
            criterionPendingDelete = null
          }
        ) {
          Text("Supprimer définitivement", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { criterionPendingDelete = null }) { Text("Annuler") }
      },
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = "$trackedCount critères suivis",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = "$requiredCount nécessaires · $optionalCount facultatifs",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              Text(
                text = "Formats : Note /5, Heure, Durée, Oui/Non, Nombre, Texte.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
              )
            }
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(onClick = { showAddDialog = true }) {
              Icon(imageVector = Icons.Filled.Add, contentDescription = null)
              Spacer(modifier = Modifier.width(4.dp))
              Text("Nouveau")
            }
          }
        }
      }
    }

    item {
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
            text = "Rigueur scientifique & Saisie",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Protocole anti-biais (ordre aléatoire)",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text =
                  "Mélange les questions subjectives chaque jour — plus rigoureux, un peu plus lent. L'ordre reste figé dès que la saisie du jour a commencé.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
              checked = uiState.antiBiasOrderEnabled,
              onCheckedChange = { onToggleAntiBiasOrder() },
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Passage automatique à la question suivante",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
              )
              Text(
                text = "Fait défiler vers le prochain critère vide après un tap sur une note ou Oui/Non.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
              checked = uiState.autoAdvanceEnabled,
              onCheckedChange = { onToggleAutoAdvance() },
            )
          }
        }
      }
    }

    item {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(filterOptions) { filter ->
          FilterChip(
            selected = selectedFilter == filter,
            onClick = { selectedFilter = filter },
            label = { Text(filter) },
          )
        }
      }
    }

    items(filteredCriteria, key = { it.id }) { criterion ->
      CriterionConfigCard(
        criterion = criterion,
        onSelectMode = { mode -> onSetTrackingMode(criterion.id, mode) },
        onCycleCausalRole = {
          val roles = CausalRole.entries
          val next = roles[(criterion.causalRole.ordinal + 1) % roles.size]
          onSetCausalRole(criterion.id, next)
        },
        onDeleteCustom = { criterionPendingDelete = criterion },
      )
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@Composable
private fun CriterionConfigCard(
  criterion: Criterion,
  onSelectMode: (TrackingMode) -> Unit,
  onCycleCausalRole: () -> Unit,
  onDeleteCustom: () -> Unit,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = 1.dp,
        color =
          if (criterion.trackingMode == TrackingMode.NONE)
            MaterialTheme.colorScheme.outlineVariant
          else MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
      ),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = criterion.label,
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = criterion.valueType.shortBadgeFr,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
            val (roleBg, roleFg) =
              when (criterion.causalRole) {
                CausalRole.LEVER ->
                  MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                CausalRole.MEDIATOR ->
                  MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
                CausalRole.OUTCOME ->
                  MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
              }
            Surface(
              color = roleBg,
              shape = RoundedCornerShape(999.dp),
              modifier =
                Modifier.clip(RoundedCornerShape(999.dp))
                  .clickable { onCycleCausalRole() },
            ) {
              Text(
                text = criterion.causalRole.shortBadgeFr,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = roleFg,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
            if (criterion.isCustom) {
              Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(999.dp),
              ) {
                Text(
                  text = "Perso",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = "${criterion.category} · colonne : ${criterion.id}",
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val hintText =
            when (criterion.valueType) {
              CriterionValueType.SCALE_5 -> "1 : ${criterion.lowLabel}  ↔  5 : ${criterion.highLabel}"
              CriterionValueType.BOOLEAN -> "Choix binaire : Non (0) / Oui (1)"
              CriterionValueType.TIME_OF_DAY -> "Heure de la journée (HH:mm)"
              CriterionValueType.DURATION -> "Durée mesurée en heures et minutes"
              CriterionValueType.NUMBER ->
                if (criterion.unit.isNotBlank()) "Valeur numérique (${criterion.unit})"
                else "Valeur numérique libre"
              CriterionValueType.TEXT -> "Texte / catégorie avec suggestions rapides"
            }
          Text(
            text = hintText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        if (criterion.isCustom) {
          IconButton(onClick = onDeleteCustom) {
            Icon(
              imageVector = Icons.Filled.Delete,
              contentDescription = "Supprimer ${criterion.label}",
              tint = MaterialTheme.colorScheme.error,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        TrackingMode.entries.forEach { mode ->
          val isSelected = criterion.trackingMode == mode
          val containerColor =
            when {
              !isSelected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
              mode == TrackingMode.REQUIRED -> MaterialTheme.colorScheme.primary
              mode == TrackingMode.OPTIONAL -> MaterialTheme.colorScheme.secondary
              else -> MaterialTheme.colorScheme.outline
            }
          val contentColor =
            if (isSelected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurface

          Surface(
            color = containerColor,
            shape = RoundedCornerShape(10.dp),
            border =
              if (isSelected) null
              else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier =
              Modifier.weight(1f)
                .height(42.dp)
                .semantics {
                  contentDescription = "${criterion.label} : ${mode.labelFr}"
                  selected = isSelected
                }
                .clip(RoundedCornerShape(10.dp))
                .clickable { onSelectMode(mode) },
          ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
              Text(
                text = mode.labelFr,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AddCustomCriterionDialog(
  onDismiss: () -> Unit,
  onConfirm: (String, String, String, String, TrackingMode, CriterionValueType, String, CausalRole) -> Unit,
) {
  var label by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(DefaultCriteriaCatalog.categories.first()) }
  var valueType by remember { mutableStateOf(CriterionValueType.SCALE_5) }
  var unit by remember { mutableStateOf("") }
  var lowLabel by remember { mutableStateOf("Très faible") }
  var highLabel by remember { mutableStateOf("Excellent") }
  var mode by remember { mutableStateOf(TrackingMode.OPTIONAL) }
  var manualRoleOverride by remember { mutableStateOf<CausalRole?>(null) }
  val resolvedRole =
    manualRoleOverride ?: CausalRole.inferDefault("", label, category, valueType)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Nouveau critère personnalisé") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = label,
          onValueChange = { label = it },
          label = { Text("Nom du critère") },
          placeholder = { Text("Ex : Heure de coucher, Lecture, Pas...") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Text(
          text = "Format de valeur",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(CriterionValueType.entries) { type ->
            FilterChip(
              selected = valueType == type,
              onClick = { valueType = type },
              label = { Text(type.labelFr) },
            )
          }
        }

        if (valueType == CriterionValueType.SCALE_5) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = lowLabel,
              onValueChange = { lowLabel = it },
              label = { Text("Note 1") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = highLabel,
              onValueChange = { highLabel = it },
              label = { Text("Note 5") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
        } else if (valueType == CriterionValueType.NUMBER) {
          OutlinedTextField(
            value = unit,
            onValueChange = { unit = it },
            label = { Text("Unité (facultatif)") },
            placeholder = { Text("Ex : L, cafés, km, kg...") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        Text(
          text = "Catégorie",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(DefaultCriteriaCatalog.categories) { cat ->
            FilterChip(
              selected = category == cat,
              onClick = { category = cat },
              label = { Text(cat) },
            )
          }
        }

        Text(
          text = "Suivi quotidien",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          listOf(TrackingMode.OPTIONAL, TrackingMode.REQUIRED).forEach { option ->
            FilterChip(
              selected = mode == option,
              onClick = { mode = option },
              label = { Text(option.labelFr) },
            )
          }
        }

        Text(
          text = "Couche causale (pour éviter le biais de sur-contrôle)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(CausalRole.entries) { roleOpt ->
            FilterChip(
              selected = resolvedRole == roleOpt,
              onClick = { manualRoleOverride = roleOpt },
              label = { Text(roleOpt.shortBadgeFr) },
            )
          }
        }
        Text(
          text = resolvedRole.descriptionFr,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val resolvedLow =
            when (valueType) {
              CriterionValueType.SCALE_5 -> lowLabel
              CriterionValueType.BOOLEAN -> "Non"
              CriterionValueType.TIME_OF_DAY -> "Tôt"
              CriterionValueType.DURATION -> "Court"
              CriterionValueType.NUMBER -> "Bas"
              CriterionValueType.TEXT -> "Libre"
            }
          val resolvedHigh =
            when (valueType) {
              CriterionValueType.SCALE_5 -> highLabel
              CriterionValueType.BOOLEAN -> "Oui"
              CriterionValueType.TIME_OF_DAY -> "Tard"
              CriterionValueType.DURATION -> "Long"
              CriterionValueType.NUMBER -> "Élevé"
              CriterionValueType.TEXT -> "Catégorie"
            }
          onConfirm(label, category, resolvedLow, resolvedHigh, mode, valueType, unit, resolvedRole)
        },
        enabled = label.isNotBlank(),
      ) {
        Text("Ajouter")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Annuler") }
    },
  )
}
