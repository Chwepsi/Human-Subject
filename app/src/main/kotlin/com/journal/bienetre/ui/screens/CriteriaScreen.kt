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
import androidx.compose.material3.Switch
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
import com.journal.bienetre.model.CatalogTier
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.CriteriaReorderLogic
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.SurveyLoadStatus
import com.journal.bienetre.model.SurveyRedundancyWarning
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.SurveyStarterProfile
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.components.performSelectionHaptic

private const val FILTER_RECOMMENDED = "Recommandés"
private const val FILTER_TRACKED = "Suivis"
private const val FILTER_FEELINGS = "Cible & Ressentis"
private const val FILTER_HABITS = "Habitudes & Faits"
private const val FILTER_ALL = "Tous"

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
  onApplyStarterProfile: (SurveyStarterProfile) -> Unit = {},
  onResolveRedundancyWarning: (SurveyRedundancyWarning) -> Unit = {},
  onTogglePlannedMissingness: () -> Unit = {},
  onAddCustomCriterion: (String, String, String, String, TrackingMode, CriterionValueType, String, CausalRole, String) -> Unit,
  onDeleteCustomCriterion: (String) -> Unit,
  onShowMessage: (String) -> Unit = {},
  onNavigateBack: (() -> Unit)? = null,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val lazyListState = rememberLazyListState()
  var selectedFilter by remember { mutableStateOf(FILTER_RECOMMENDED) }
  var showAddDialog by remember { mutableStateOf(false) }
  var criterionPendingDelete by remember { mutableStateOf<Criterion?>(null) }
  var rolePickerCriterion by remember { mutableStateOf<Criterion?>(null) }
  var detailsCriterion by remember { mutableStateOf<Criterion?>(null) }

  val loadAssessment =
    remember(uiState.criteria) { SurveyScienceCatalog.assessSurveyLoad(uiState.criteria) }
  val redundancyWarnings =
    remember(uiState.criteria) { SurveyScienceCatalog.detectRedundancies(uiState.criteria) }

  val filterOptions =
    remember(uiState.criteria) {
      val extraCategories =
        uiState.criteria.map { it.category }.filter { it !in DefaultCriteriaCatalog.categories }.distinct()
      listOf(
        FILTER_RECOMMENDED,
        FILTER_TRACKED,
        FILTER_FEELINGS,
        FILTER_HABITS,
      ) +
        DefaultCriteriaCatalog.categories +
        extraCategories +
        listOf(FILTER_ALL)
    }

  val filteredCriteria =
    remember(uiState.criteria, selectedFilter) {
      when (selectedFilter) {
        FILTER_RECOMMENDED ->
          uiState.criteria.filter { crit ->
            crit.trackingMode != TrackingMode.NONE ||
              crit.isCustom ||
              SurveyScienceCatalog.specFor(crit).tier != CatalogTier.LEGACY_SUBJECTIVE
          }
        FILTER_ALL -> uiState.criteria
        FILTER_TRACKED -> uiState.criteria.filter { it.trackingMode != TrackingMode.NONE }
        FILTER_FEELINGS ->
          uiState.criteria.filter {
            (it.causalRole == CausalRole.OUTCOME || it.causalRole == CausalRole.MEDIATOR) &&
              (it.trackingMode != TrackingMode.NONE ||
                SurveyScienceCatalog.specFor(it).tier != CatalogTier.LEGACY_SUBJECTIVE)
          }
        FILTER_HABITS ->
          uiState.criteria.filter {
            it.causalRole == CausalRole.LEVER &&
              (it.trackingMode != TrackingMode.NONE ||
                SurveyScienceCatalog.specFor(it).tier != CatalogTier.LEGACY_SUBJECTIVE)
          }
        else ->
          uiState.criteria.filter {
            it.category == selectedFilter &&
              (it.trackingMode != TrackingMode.NONE ||
                SurveyScienceCatalog.specFor(it).tier != CatalogTier.LEGACY_SUBJECTIVE)
          }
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
  val optionalCount = uiState.allOptionalCriteria.size.takeIf { it > 0 }
    ?: uiState.criteria.count { it.trackingMode == TrackingMode.OPTIONAL }
  val trackedCount = requiredCount + optionalCount

  if (showAddDialog) {
    AddCustomCriterionDialog(
      onDismiss = { showAddDialog = false },
      onConfirm = { label, category, low, high, mode, valueType, unit, role, questionPrompt ->
        onAddCustomCriterion(label, category, low, high, mode, valueType, unit, role, questionPrompt)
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
        uiState.entriesByDate.values.count {
          val raw = it.values[crit.id]
          !raw.isNullOrBlank() && !com.journal.bienetre.model.ValueFormatters.isUnknownMarker(raw)
        }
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
        val (statusBg, statusFg) =
          when (loadAssessment.status) {
            SurveyLoadStatus.OPTIMAL ->
              MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
            SurveyLoadStatus.TOO_SPARSE, SurveyLoadStatus.SUBJECTIVE_HEAVY ->
              MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.onTertiary
            SurveyLoadStatus.OVERLOADED ->
              MaterialTheme.colorScheme.error to MaterialTheme.colorScheme.onError
          }
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = loadAssessment.headlineFr,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                  Surface(
                    color = statusBg,
                    shape = RoundedCornerShape(999.dp),
                  ) {
                    Text(
                      text = loadAssessment.status.badgeFr,
                      style = MaterialTheme.typography.labelSmall,
                      fontWeight = FontWeight.Bold,
                      color = statusFg,
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                }
                Text(
                  text = "$requiredCount nécessaires · $optionalCount facultatifs · ${loadAssessment.factualTrackedCount} fait(s) objectif(s)",
                  style = MaterialTheme.typography.bodySmall,
                  fontWeight = FontWeight.Medium,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
              Spacer(modifier = Modifier.width(8.dp))
              FilledTonalButton(
                onClick = { showAddDialog = true },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
              ) {
                Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Nouveau")
              }
            }
            Text(
              text = loadAssessment.guidanceFr,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.88f),
            )
          }
        }
      }

      // Lot 2 #5: Planned Missingness switch (activatable from >= 4 optional criteria)
      item(key = "planned_missingness_switch") {
        val canEnableRotation = optionalCount >= 4 || uiState.plannedMissingnessEnabled
        Card(
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = "Rotation douce des facultatifs (2 / jour)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
              Text(
                text =
                  if (optionalCount >= 4) {
                    "Propose 2 facultatifs par jour (couverture équilibrée sur 14 j, zéro biais MNAR)."
                  } else {
                    "Activable dès 4 critères facultatifs ($optionalCount / 4 actuellement)."
                  },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Switch(
              checked = uiState.plannedMissingnessEnabled && optionalCount >= 4,
              enabled = canEnableRotation,
              onCheckedChange = {
                performSelectionHaptic(view)
                onTogglePlannedMissingness()
              },
            )
          }
        }
      }

      item(key = "starter_profiles") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Profils rapides (1 tap, sans doublon)",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SurveyScienceCatalog.starterProfiles, key = { it.id }) { profile ->
              val currentReq = uiState.requiredCriteria.map { it.id }.toSet()
              val currentOpt =
                uiState.criteria.filter { it.trackingMode == TrackingMode.OPTIONAL }.map { it.id }.toSet()
              val isActive =
                currentReq == profile.requiredIds.toSet() &&
                  currentOpt == profile.optionalIds.toSet()
              Card(
                colors =
                  CardDefaults.cardColors(
                    containerColor =
                      if (isActive) MaterialTheme.colorScheme.secondaryContainer
                      else MaterialTheme.colorScheme.surface,
                  ),
                border =
                  BorderStroke(
                    width = if (isActive) 1.5.dp else 1.dp,
                    color =
                      if (isActive) MaterialTheme.colorScheme.primary
                      else MaterialTheme.colorScheme.outlineVariant,
                  ),
                modifier =
                  Modifier.width(205.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                      performSelectionHaptic(view)
                      onApplyStarterProfile(profile)
                    },
              ) {
                Column(
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Text(
                    text = "${profile.emoji} ${profile.name}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = profile.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }
      }

      if (redundancyWarnings.isNotEmpty()) {
        item(key = "redundancy_warnings") {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            redundancyWarnings.forEach { warning ->
              Card(
                colors =
                  CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                  ),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = "⚠️ ${warning.title}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                  Text(
                    text = warning.explanation,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                  ) {
                    FilledTonalButton(
                      onClick = {
                        performSelectionHaptic(view)
                        onResolveRedundancyWarning(warning)
                      },
                      contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                      Text(warning.recommendedActionLabel, style = MaterialTheme.typography.labelMedium)
                    }
                  }
                }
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

      // Line 2: Actual survey question & badges
      val spec = remember(criterion) { SurveyScienceCatalog.specFor(criterion) }

      Text(
        text = "« ${spec.questionPrompt} »",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
      )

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
        if (spec.supportsPassiveCollection) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "Auto / Capteur",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
        if (spec.tier == CatalogTier.LEGACY_SUBJECTIVE) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "Variante /5",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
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

      val hintText =
        when {
          criterion.valueType == CriterionValueType.SCALE_5 && spec.scaleAnchors.size == 5 ->
            "1 : ${spec.scaleAnchors[0]} · 3 : ${spec.scaleAnchors[2]} · 5 : ${spec.scaleAnchors[4]}"
          criterion.valueType == CriterionValueType.SCALE_5 ->
            "1 : ${criterion.lowLabel}  ↔  5 : ${criterion.highLabel}"
          criterion.valueType == CriterionValueType.BOOLEAN ->
            "1 tap : ${spec.booleanLabels.first} / ${spec.booleanLabels.second}"
          spec.quickPresets.isNotEmpty() ->
            "1 tap : ${spec.quickPresets.take(5).joinToString(" · ") { it.label }}"
          criterion.valueType == CriterionValueType.TIME_OF_DAY -> "Heure de la journée (HH:mm)"
          criterion.valueType == CriterionValueType.DURATION -> "Durée mesurée en heures et minutes"
          criterion.valueType == CriterionValueType.NUMBER ->
            if (criterion.unit.isNotBlank()) "Valeur numérique (${criterion.unit})"
            else "Valeur numérique libre"
          else -> "Texte / catégorie avec suggestions rapides"
        }
      Text(
        text = "${criterion.category} · $hintText",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (spec.shortRationale.isNotBlank()) {
        Text(
          text = spec.shortRationale,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
      }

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
  onConfirm: (String, String, String, String, TrackingMode, CriterionValueType, String, CausalRole, String) -> Unit,
) {
  var label by remember { mutableStateOf("") }
  var questionPrompt by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(DefaultCriteriaCatalog.categories.first()) }
  var manualTypeOverride by remember { mutableStateOf<CriterionValueType?>(null) }
  var manualUnitEdited by remember { mutableStateOf(false) }
  var unit by remember { mutableStateOf("") }
  var lowLabel by remember { mutableStateOf("Très faible") }
  var highLabel by remember { mutableStateOf("Excellent") }
  var mode by remember { mutableStateOf(TrackingMode.OPTIONAL) }
  var manualRoleOverride by remember { mutableStateOf<CausalRole?>(null) }

  val recommendation = remember(label) { SurveyScienceCatalog.inferRecommendedFormat(label) }
  val valueType = manualTypeOverride ?: recommendation.valueType
  val effectiveUnit = if (manualUnitEdited) unit else recommendation.suggestedUnit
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
          placeholder = { Text("Ex : Lecture, Alcool, Heure du dîner, Verres d'eau...") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
          value = questionPrompt,
          onValueChange = { questionPrompt = it },
          label = { Text("Question posée (facultatif)") },
          placeholder = { Text("Ex : Combien de temps avez-vous lu aujourd'hui ?") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )

        Text(
          text = "Format de réponse (privilégiez un format factuel)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          items(CriterionValueType.entries) { type ->
            FilterChip(
              selected = valueType == type,
              onClick = { manualTypeOverride = type },
              label = { Text(type.labelFr) },
            )
          }
        }
        Text(
          text = "💡 ${recommendation.reasonFr}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )

        if (valueType == CriterionValueType.SCALE_5) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = lowLabel,
              onValueChange = { lowLabel = it },
              label = { Text("Repère 1") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = highLabel,
              onValueChange = { highLabel = it },
              label = { Text("Repère 5") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
        } else if (valueType == CriterionValueType.NUMBER) {
          OutlinedTextField(
            value = effectiveUnit,
            onValueChange = {
              manualUnitEdited = true
              unit = it
            },
            label = { Text("Unité (facultatif)") },
            placeholder = { Text("Ex : L, verres, cafés, km, pages...") },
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
          onConfirm(
            label,
            category,
            resolvedLow,
            resolvedHigh,
            mode,
            valueType,
            effectiveUnit,
            resolvedRole,
            questionPrompt,
          )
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
