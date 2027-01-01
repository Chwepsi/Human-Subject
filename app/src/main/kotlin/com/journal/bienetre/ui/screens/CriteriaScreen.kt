package com.journal.bienetre.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.CriteriaReorderLogic
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.components.performSelectionHaptic

private const val FILTER_ALL = "Tous"
private const val FILTER_TRACKED = "Suivis"
private const val FILTER_LEVERS = "Leviers"
private const val FILTER_MEDIATORS = "Médiateurs"
private const val FILTER_OUTCOMES = "Cibles"

private val DragHandleIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "DragHandle",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f,
  )
    .apply {
      path(fill = SolidColor(Color.Black)) {
        moveTo(20f, 9f)
        horizontalLineTo(4f)
        verticalLineTo(11f)
        horizontalLineTo(20f)
        verticalLineTo(9f)
        close()
        moveTo(4f, 15f)
        horizontalLineTo(20f)
        verticalLineTo(13f)
        horizontalLineTo(4f)
        verticalLineTo(15f)
        close()
      }
    }
    .build()
}

@Composable
fun CriteriaScreen(
  uiState: JournalUiState,
  onSetTrackingMode: (String, TrackingMode) -> Unit,
  onSetCausalRole: (String, CausalRole) -> Unit,
  onReorderCriteria: (List<String>) -> Unit = {},
  onAddCustomCriterion: (String, String, String, String, TrackingMode, CriterionValueType, String, CausalRole) -> Unit,
  onDeleteCustomCriterion: (String) -> Unit,
  onShowMessage: (String) -> Unit = {},
  onNavigateBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val lazyListState = rememberLazyListState()
  var selectedFilter by remember { mutableStateOf(FILTER_ALL) }
  var showAddDialog by remember { mutableStateOf(false) }
  var criterionPendingDelete by remember { mutableStateOf<Criterion?>(null) }
  var rolePickerCriterion by remember { mutableStateOf<Criterion?>(null) }
  var detailsCriterion by remember { mutableStateOf<Criterion?>(null) }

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

  var workingList by remember(filteredCriteria) { mutableStateOf(filteredCriteria) }
  var draggedId by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }

  LaunchedEffect(filteredCriteria) {
    if (draggedId == null) {
      workingList = filteredCriteria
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

  rolePickerCriterion?.let { crit ->
    CausalRolePickerDialog(
      criterion = crit,
      onSelectRole = { newRole ->
        if (newRole != crit.causalRole) {
          onSetCausalRole(crit.id, newRole)
          onShowMessage("Rôle de « ${crit.label} » : ${newRole.labelFr}")
        }
        rolePickerCriterion = null
      },
      onDismiss = { rolePickerCriterion = null },
    )
  }

  detailsCriterion?.let { crit ->
    val liveCrit = uiState.criteria.firstOrNull { it.id == crit.id } ?: crit
    val idxInFiltered = workingList.indexOfFirst { it.id == liveCrit.id }
    CriterionDetailsDialog(
      criterion = liveCrit,
      canMoveUp = idxInFiltered > 0,
      canMoveDown = idxInFiltered >= 0 && idxInFiltered < workingList.lastIndex,
      onMoveUp = {
        val nextSub = CriteriaReorderLogic.moveItemByOffset(workingList.map { it.id }, liveCrit.id, -1)
        val merged = CriteriaReorderLogic.applyFilteredReorder(uiState.criteria.map { it.id }, nextSub)
        onReorderCriteria(merged)
      },
      onMoveDown = {
        val nextSub = CriteriaReorderLogic.moveItemByOffset(workingList.map { it.id }, liveCrit.id, 1)
        val merged = CriteriaReorderLogic.applyFilteredReorder(uiState.criteria.map { it.id }, nextSub)
        onReorderCriteria(merged)
      },
      onOpenRolePicker = {
        detailsCriterion = null
        rolePickerCriterion = liveCrit
      },
      onDismiss = { detailsCriterion = null },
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

  Column(modifier = modifier.fillMaxSize()) {
    if (onNavigateBack != null) {
      Surface(color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
        Column {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            IconButton(onClick = onNavigateBack) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "Retour",
              )
            }
            Text(
              text = "Critères",
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
      }
    }

    LazyColumn(
      state = lazyListState,
      modifier = Modifier.weight(1f).fillMaxWidth(),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item(key = "header_summary") {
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
                  text = "Glissez ≡ pour réordonner · Touchez un rôle causal pour l'ajuster.",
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

      item(key = "filter_chips") {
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

      items(workingList, key = { it.id }) { criterion ->
        val isDragging = draggedId == criterion.id
        val canDrag = workingList.size > 1

        CriterionConfigCard(
          criterion = criterion,
          canDrag = canDrag,
          isDragging = isDragging,
          dragOffsetY = if (isDragging) dragOffsetY else 0f,
          onSelectMode = { mode ->
            performSelectionHaptic(view)
            onSetTrackingMode(criterion.id, mode)
          },
          onOpenRolePicker = { rolePickerCriterion = criterion },
          onOpenDetails = { detailsCriterion = criterion },
          onDeleteCustom = { criterionPendingDelete = criterion },
          dragHandleModifier =
            if (!canDrag) Modifier
            else
              Modifier.pointerInput(criterion.id, workingList.size) {
                detectDragGestures(
                  onDragStart = {
                    draggedId = criterion.id
                    dragOffsetY = 0f
                    performSelectionHaptic(view)
                  },
                  onDragEnd = {
                    val merged =
                      CriteriaReorderLogic.applyFilteredReorder(
                        allIds = uiState.criteria.map { it.id },
                        reorderedSubsetIds = workingList.map { it.id },
                      )
                    draggedId = null
                    dragOffsetY = 0f
                    onReorderCriteria(merged)
                  },
                  onDragCancel = {
                    draggedId = null
                    dragOffsetY = 0f
                    workingList = filteredCriteria
                  },
                  onDrag = { change, dragAmount ->
                    change.consume()
                    dragOffsetY += dragAmount.y
                    val visibleItems = lazyListState.layoutInfo.visibleItemsInfo
                    val currentItemInfo =
                      visibleItems.firstOrNull { it.key == criterion.id } ?: return@detectDragGestures
                    val currentCenter =
                      currentItemInfo.offset + dragOffsetY + currentItemInfo.size / 2f
                    val targetInfo =
                      visibleItems.firstOrNull { info ->
                        info.key != criterion.id &&
                          info.key is String &&
                          workingList.any { it.id == info.key } &&
                          currentCenter >= info.offset &&
                          currentCenter <= info.offset + info.size
                      }
                    if (targetInfo != null) {
                      val fromIdx = workingList.indexOfFirst { it.id == criterion.id }
                      val toIdx = workingList.indexOfFirst { it.id == targetInfo.key }
                      if (fromIdx >= 0 && toIdx >= 0 && fromIdx != toIdx) {
                        val mutable = workingList.toMutableList()
                        val item = mutable.removeAt(fromIdx)
                        mutable.add(toIdx, item)
                        workingList = mutable
                        dragOffsetY -= (targetInfo.offset - currentItemInfo.offset)
                        performSelectionHaptic(view)
                      }
                    }
                  },
                )
              },
          modifier =
            if (isDragging) Modifier else Modifier.animateItem(),
        )
      }

      item(key = "bottom_spacer") { Spacer(modifier = Modifier.height(12.dp)) }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CriterionConfigCard(
  criterion: Criterion,
  canDrag: Boolean,
  isDragging: Boolean,
  dragOffsetY: Float,
  onSelectMode: (TrackingMode) -> Unit,
  onOpenRolePicker: () -> Unit,
  onOpenDetails: () -> Unit,
  onDeleteCustom: () -> Unit,
  dragHandleModifier: Modifier,
  modifier: Modifier = Modifier,
) {
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border =
      BorderStroke(
        width = if (isDragging) 2.dp else 1.dp,
        color =
          when {
            isDragging -> MaterialTheme.colorScheme.primary
            criterion.trackingMode == TrackingMode.NONE -> MaterialTheme.colorScheme.outlineVariant
            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
          },
      ),
    modifier =
      modifier
        .fillMaxWidth()
        .zIndex(if (isDragging) 1f else 0f)
        .graphicsLayer {
          translationY = dragOffsetY
          scaleX = if (isDragging) 1.02f else 1f
          scaleY = if (isDragging) 1.02f else 1f
          shadowElevation = if (isDragging) 12f else 0f
        },
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      // Line 1: Drag handle + Criterion label + Details + optional Delete
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (canDrag) {
          Box(
            modifier =
              dragHandleModifier
                .size(36.dp)
                .semantics { contentDescription = "Réordonner ${criterion.label}" },
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = DragHandleIcon,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Text(
          text = criterion.label,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onOpenDetails, modifier = Modifier.size(36.dp)) {
          Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = "Détails de ${criterion.label}",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
        if (criterion.isCustom) {
          IconButton(onClick = onDeleteCustom, modifier = Modifier.size(36.dp)) {
            Icon(
              imageVector = Icons.Filled.Delete,
              contentDescription = "Supprimer ${criterion.label}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      // Line 2: FlowRow badges (E2 + E4 explicit causal role menu)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(999.dp),
        ) {
          Text(
            text = criterion.valueType.shortBadgeFr,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
              .clickable { onOpenRolePicker() },
        ) {
          Text(
            text = "${criterion.causalRole.shortBadgeFr} ▾",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = roleFg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
      }

      Text(
        text = criterion.category,
        style = MaterialTheme.typography.labelSmall,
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

      Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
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
                .height(48.dp)
                .semantics {
                  contentDescription = "${criterion.label} : ${mode.labelFr}"
                }
                .clip(RoundedCornerShape(10.dp))
                .selectable(
                  selected = isSelected,
                  role = Role.RadioButton,
                  onClick = { onSelectMode(mode) },
                ),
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
private fun CausalRolePickerDialog(
  criterion: Criterion,
  onSelectRole: (CausalRole) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rôle causal · ${criterion.label}") },
    text = {
      Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Ce rôle évite les biais de sur-contrôle dans les analyses.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        CausalRole.entries.forEach { role ->
          val selected = criterion.causalRole == role
          Surface(
            color =
              if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
              else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
            shape = RoundedCornerShape(10.dp),
            modifier =
              Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .selectable(
                  selected = selected,
                  role = Role.RadioButton,
                  onClick = { onSelectRole(role) },
                ),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(selected = selected, onClick = null)
              Spacer(modifier = Modifier.width(8.dp))
              Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                  text = role.labelFr,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = role.descriptionFr,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Fermer") }
    },
  )
}

@Composable
private fun CriterionDetailsDialog(
  criterion: Criterion,
  canMoveUp: Boolean,
  canMoveDown: Boolean,
  onMoveUp: () -> Unit,
  onMoveDown: () -> Unit,
  onOpenRolePicker: () -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(criterion.label) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Catégorie : ${criterion.category}",
          style = MaterialTheme.typography.bodyMedium,
        )
        Text(
          text = "Format : ${criterion.valueType.labelFr}",
          style = MaterialTheme.typography.bodyMedium,
        )
        if (criterion.unit.isNotBlank()) {
          Text(
            text = "Unité : ${criterion.unit}",
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        if (criterion.valueType == CriterionValueType.SCALE_5) {
          Text(
            text = "Échelle : 1 (${criterion.lowLabel}) à 5 (${criterion.highLabel})",
            style = MaterialTheme.typography.bodyMedium,
          )
        }
        Text(
          text = "Rôle causal : ${criterion.causalRole.labelFr}",
          style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = onOpenRolePicker, modifier = Modifier.fillMaxWidth()) {
          Text("Modifier le rôle causal")
        }
        HorizontalDivider()
        Text(
          text = "colonne : ${criterion.id}",
          style = MaterialTheme.typography.labelSmall,
          fontFamily = FontFamily.Monospace,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onMoveUp,
            enabled = canMoveUp,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Filled.KeyboardArrowUp,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text("Monter", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
          OutlinedButton(
            onClick = onMoveDown,
            enabled = canMoveDown,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = Modifier.weight(1f),
          ) {
            Icon(
              imageVector = Icons.Filled.KeyboardArrowDown,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text("Descendre", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Fermer") }
    },
  )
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
