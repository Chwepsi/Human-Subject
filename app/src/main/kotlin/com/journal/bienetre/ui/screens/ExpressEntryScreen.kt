package com.journal.bienetre.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.ObjectiveQuickFillHints
import com.journal.bienetre.model.QuickValuePreset
import com.journal.bienetre.model.SaveClosureSnapshot
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.components.JournalTimePickerDialog
import com.journal.bienetre.ui.components.performConfirmHaptic
import com.journal.bienetre.ui.components.performSelectionHaptic
import com.journal.bienetre.ui.theme.scoreContainerColor
import com.journal.bienetre.ui.theme.scoreOnContainerColor
import com.journal.bienetre.ui.theme.themedScoreSoftBackgroundColor
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val ExpressMicIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "ExpressMic",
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpressEntryScreen(
  uiState: JournalUiState,
  initialStepIndex: Int,
  entryMode: EntryMode,
  onSelectDiscreteValue: (String, String) -> Unit,
  onSetRawValue: (String, String) -> Unit,
  onAutoSave: (EntryMode) -> Boolean,
  onOpenOptionalCriteria: () -> Unit,
  onAppendPostSaveNote: (String, Boolean) -> Unit,
  onExitToFullForm: () -> Unit,
  onFinish: () -> Unit,
  onShowMessage: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val required =
    remember(uiState.requiredCriteria, uiState.selectedDate, uiState.currentFrozenOrderIds) {
      DailyFormFlowLogic.computeExpressOrderedCriteria(
        list = uiState.requiredCriteria,
        date = uiState.selectedDate,
        frozenOrderIds = uiState.currentFrozenOrderIds,
      )
    }
  val view = LocalView.current
  val scope = rememberCoroutineScope()

  var currentIndex by rememberSaveable(uiState.selectedDateIso) {
    mutableIntStateOf(initialStepIndex.coerceIn(0, (required.size - 1).coerceAtLeast(0)))
  }
  var isSaved by rememberSaveable(uiState.selectedDateIso) { mutableStateOf(false) }
  var isAdvancing by remember { mutableStateOf(false) }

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
          onAppendPostSaveNote(capitalized, false)
          onShowMessage("Note vocale ajoutée")
        }
      }
    }

  BackHandler {
    when {
      isSaved -> onFinish()
      currentIndex > 0 -> currentIndex--
      else -> onExitToFullForm()
    }
  }

  if (required.isEmpty() && !isSaved) {
    onExitToFullForm()
    return
  }

  Surface(
    color = MaterialTheme.colorScheme.background,
    modifier = modifier.fillMaxSize().imePadding(),
  ) {
    if (isSaved) {
      val totalOptionalCount =
        uiState.allOptionalCriteria.size.takeIf { it > 0 } ?: uiState.optionalCriteria.size
      ExpressPostSaveScreen(
        closure = uiState.lastSaveClosure,
        optionalCount = totalOptionalCount,
        currentComment = uiState.existingEntry?.comment.orEmpty(),
        quickNoteTags = uiState.quickNoteTags.take(6),
        onOpenOptional = onOpenOptionalCriteria,
        onLaunchVoiceNote = {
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
        },
        onTapQuickTag = { tag ->
          performSelectionHaptic(view)
          onAppendPostSaveNote(tag, true)
        },
        onFinish = onFinish,
      )
    } else {
      val safeIndex = currentIndex.coerceIn(0, required.lastIndex)
      val criterion = required[safeIndex]
      val currentRaw = uiState.draftValues[criterion.id]

      val advanceAfterSelection: (Map<String, String>) -> Unit = { updatedValues ->
        if (!isAdvancing) {
          isAdvancing = true
          scope.launch {
            delay(140L)
            val allRequiredFilled =
              required.all { crit ->
                ValueFormatters.isSatisfiedForDraft(
                  type = crit.valueType,
                  raw = updatedValues[crit.id],
                  allowUnknownSkip = SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
                )
              }
            if (allRequiredFilled && safeIndex >= required.lastIndex) {
              val saved = onAutoSave(entryMode)
              if (saved) {
                performConfirmHaptic(view)
                isSaved = true
              }
            } else if (safeIndex < required.lastIndex) {
              currentIndex = safeIndex + 1
            } else {
              val firstMissing =
                required.indexOfFirst { crit ->
                  !ValueFormatters.isSatisfiedForDraft(
                    type = crit.valueType,
                    raw = updatedValues[crit.id],
                    allowUnknownSkip = SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
                  )
                }
              if (firstMissing >= 0) {
                currentIndex = firstMissing
              } else {
                val saved = onAutoSave(entryMode)
                if (saved) {
                  performConfirmHaptic(view)
                  isSaved = true
                }
              }
            }
            isAdvancing = false
          }
        }
      }

      Column(modifier = Modifier.fillMaxSize()) {
        // Top bar: Back arrow, step counter, switch to standard list
        Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = {
              if (safeIndex > 0) currentIndex = safeIndex - 1
              else onExitToFullForm()
            }
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
              contentDescription = if (safeIndex > 0) "Question précédente" else "Retour au formulaire",
            )
          }

          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
              text = "Mode express · ${safeIndex + 1} / ${required.size}",
              style = MaterialTheme.typography.titleSmall,
              fontWeight = FontWeight.Bold,
            )
            Text(
              text = formatFrenchDate(uiState.selectedDate),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          TextButton(onClick = onExitToFullForm) {
            Text("Liste")
          }
        }

        LinearProgressIndicator(
          progress = { (safeIndex + 1f) / required.size.toFloat() },
          modifier = Modifier.fillMaxWidth().height(5.dp),
        )

        AnimatedContent(
          targetState = criterion,
          transitionSpec = { fadeIn() togetherWith fadeOut() },
          label = "express_question",
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { activeCrit ->
          val quickHints =
            remember(activeCrit.id, uiState.selectedDateIso, uiState.entriesByDate) {
              Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(
                criterion = activeCrit,
                selectedDate = uiState.selectedDate,
                entriesByDate = uiState.entriesByDate,
              )
            }
          val smartDefault =
            remember(activeCrit.id, uiState.selectedDateIso, uiState.entriesByDate) {
              CriterionSmartDefaults.computeForCriterion(
                criterion = activeCrit,
                selectedDate = uiState.selectedDate,
                entriesByDate = uiState.entriesByDate,
              )
            }

          val spec = remember(activeCrit) { SurveyScienceCatalog.specFor(activeCrit) }

          Column(
            modifier =
              Modifier.fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "${activeCrit.category} · ${activeCrit.label}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
              )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Lot 2 #9: Display natural questionPrompt as main heading in Express Mode
            Text(
              text = spec.questionPrompt.ifBlank { activeCrit.label },
              style = MaterialTheme.typography.headlineSmall,
              fontWeight = FontWeight.Bold,
              textAlign = TextAlign.Center,
            )

            if (spec.shortCue.isNotBlank()) {
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = spec.shortCue,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
              )
            }

            Spacer(modifier = Modifier.height(24.dp))

            when (activeCrit.valueType) {
              CriterionValueType.SCALE_5 -> {
                val selectedScore = currentRaw?.toIntOrNull()
                val useEmojis = spec.useAffectiveEmojis
                Row(
                  modifier = Modifier.fillMaxWidth().selectableGroup(),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  for (score in 1..5) {
                    val isSelected = selectedScore == score
                    val anchorText = SurveyScienceCatalog.scaleAnchorFor(activeCrit, score)
                    val shortAnchor = SurveyScienceCatalog.shortScaleAnchorFor(activeCrit, score)
                    val bgColor =
                      when {
                        useEmojis && isSelected -> scoreContainerColor(score)
                        useEmojis -> themedScoreSoftBackgroundColor(score).copy(alpha = 0.6f)
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                      }
                    val fgColor =
                      when {
                        useEmojis && isSelected -> scoreOnContainerColor(score)
                        !useEmojis && isSelected -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurface
                      }
                    val borderColor =
                      when {
                        useEmojis -> scoreContainerColor(score).copy(alpha = if (isSelected) 1f else 0.45f)
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outlineVariant
                      }
                    Column(
                      modifier = Modifier.weight(1f),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      Surface(
                        color = bgColor,
                        shape = RoundedCornerShape(14.dp),
                        border =
                          BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = borderColor,
                          ),
                        modifier =
                          Modifier.fillMaxWidth()
                            .height(if (useEmojis) 64.dp else 56.dp)
                            .semantics {
                              contentDescription = "${activeCrit.label} note $score sur 5 : $anchorText"
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .selectable(
                              selected = isSelected,
                              role = Role.RadioButton,
                              onClick = {
                                performSelectionHaptic(view)
                                val rawStr = score.toString()
                                onSelectDiscreteValue(activeCrit.id, rawStr)
                                advanceAfterSelection(uiState.draftValues + (activeCrit.id to rawStr))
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
                              text = Sprint3ZeroFrictionLogic.scaleEmoji(score),
                              fontSize = 22.sp,
                            )
                          }
                          Text(
                            text = score.toString(),
                            style =
                              if (useEmojis) MaterialTheme.typography.labelLarge
                              else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = fgColor,
                          )
                        }
                      }
                      // Lot 2 #9: Visible micro-label under every score 1..5 before tapping
                      Text(
                        text = shortAnchor,
                        fontSize = 10.sp,
                        lineHeight = 12.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color =
                          if (isSelected) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }

                if (selectedScore != null && selectedScore in 1..5) {
                  Spacer(modifier = Modifier.height(10.dp))
                  Text(
                    text = "$selectedScore / 5 · ${SurveyScienceCatalog.scaleAnchorFor(activeCrit, selectedScore)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center,
                  )
                }
              }

              CriterionValueType.BOOLEAN -> {
                Row(
                  modifier = Modifier.fillMaxWidth().selectableGroup(),
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  listOf("0" to spec.booleanLabels.first, "1" to spec.booleanLabels.second).forEach { (code, label) ->
                    val isSelected = currentRaw == code
                    val bgColor =
                      when {
                        !isSelected -> MaterialTheme.colorScheme.surfaceVariant
                        code == "1" -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.secondary
                      }
                    val fgColor =
                      if (isSelected) MaterialTheme.colorScheme.onPrimary
                      else MaterialTheme.colorScheme.onSurface
                    Surface(
                      color = bgColor,
                      shape = RoundedCornerShape(14.dp),
                      border =
                        if (isSelected) null
                        else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                      modifier =
                        Modifier.weight(1f)
                          .height(64.dp)
                          .semantics {
                            contentDescription = "${activeCrit.label} : $label"
                          }
                          .clip(RoundedCornerShape(14.dp))
                          .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = {
                              performSelectionHaptic(view)
                              onSelectDiscreteValue(activeCrit.id, code)
                              advanceAfterSelection(uiState.draftValues + (activeCrit.id to code))
                            },
                          ),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Text(
                          text = label,
                          style = MaterialTheme.typography.titleMedium,
                          fontWeight = FontWeight.Bold,
                          color = fgColor,
                        )
                      }
                    }
                  }
                }
              }

              CriterionValueType.TIME_OF_DAY,
              CriterionValueType.DURATION,
              CriterionValueType.NUMBER,
              CriterionValueType.TEXT -> {
                ExpressObjectiveInputBlock(
                  criterion = activeCrit,
                  rawValue = if (ValueFormatters.isUnknownMarker(currentRaw)) null else currentRaw,
                  quickHints = quickHints,
                  presets = spec.quickPresets,
                  defaultMinutes = smartDefault.defaultMinutes,
                  onSetAndAdvance = { raw ->
                    onSetRawValue(activeCrit.id, raw)
                    advanceAfterSelection(uiState.draftValues + (activeCrit.id to raw))
                  },
                  onSetRaw = { raw -> onSetRawValue(activeCrit.id, raw) },
                )
              }
            }

            if (spec.allowUnknownSkip) {
              Spacer(modifier = Modifier.height(14.dp))
              TextButton(
                onClick = {
                  performSelectionHaptic(view)
                  onSetRawValue(activeCrit.id, ValueFormatters.UNKNOWN_VALUE_MARKER)
                  advanceAfterSelection(
                    uiState.draftValues + (activeCrit.id to ValueFormatters.UNKNOWN_VALUE_MARKER)
                  )
                }
              ) {
                Text(
                  text = "Je ne sais pas · Passer sans biaiser",
                  style = MaterialTheme.typography.labelMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpressObjectiveInputBlock(
  criterion: Criterion,
  rawValue: String?,
  quickHints: ObjectiveQuickFillHints,
  presets: List<QuickValuePreset>,
  defaultMinutes: Int,
  onSetAndAdvance: (String) -> Unit,
  onSetRaw: (String) -> Unit,
) {
  val view = LocalView.current
  var showTimePicker by remember { mutableStateOf(false) }
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    when (criterion.valueType) {
      CriterionValueType.TIME_OF_DAY -> {
        val currentMinutes = rawValue?.let { ValueFormatters.hhMmToMinutes(it) }
        val seed = currentMinutes ?: defaultMinutes
        if (showTimePicker) {
          JournalTimePickerDialog(
            title = criterion.label,
            initialHour = (seed / 60) % 24,
            initialMinute = seed % 60,
            onConfirm = { h, m -> onSetAndAdvance(ValueFormatters.minutesToHhMm(h * 60 + m)) },
            onDismiss = { showTimePicker = false },
          )
        }
        if (presets.isNotEmpty()) {
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            presets.forEach { preset ->
              val pMins = ValueFormatters.hhMmToMinutes(preset.rawValue)
              FilterChip(
                selected = currentMinutes != null && currentMinutes == pMins,
                onClick = {
                  performSelectionHaptic(view)
                  onSetAndAdvance(preset.rawValue)
                },
                label = { Text(preset.label) },
              )
            }
          }
        }
        FilledTonalButton(
          onClick = { showTimePicker = true },
          modifier = Modifier.fillMaxWidth().height(52.dp),
          shape = RoundedCornerShape(14.dp),
        ) {
          Text(
            text =
              if (currentMinutes != null) ValueFormatters.formatForDisplay(criterion, rawValue)
              else if (presets.isNotEmpty()) "Autre heure..."
              else "Choisir l'heure",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
          )
        }
      }

      CriterionValueType.DURATION -> {
        val currentMinutes = rawValue?.let { ValueFormatters.hhMmToMinutes(it) }
        val effectivePresets =
          if (presets.isNotEmpty()) presets
          else
            listOf(15, 30, 45, 60, 90, 120).map { mins ->
              QuickValuePreset(
                label = ValueFormatters.formatMinutesAsDuration(mins),
                rawValue = ValueFormatters.minutesToHhMm(mins),
              )
            }
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          effectivePresets.forEach { preset ->
            val pMins = ValueFormatters.hhMmToMinutes(preset.rawValue)
            FilterChip(
              selected = currentMinutes != null && currentMinutes == pMins,
              onClick = {
                performSelectionHaptic(view)
                onSetAndAdvance(preset.rawValue)
              },
              label = { Text(preset.label) },
            )
          }
        }
      }

      CriterionValueType.NUMBER -> {
        if (presets.isNotEmpty()) {
          val normCurrent = ValueFormatters.normalizeRawValue(CriterionValueType.NUMBER, rawValue.orEmpty())
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            presets.forEach { preset ->
              val normPreset = ValueFormatters.normalizeRawValue(CriterionValueType.NUMBER, preset.rawValue)
              FilterChip(
                selected = normCurrent != null && normCurrent == normPreset,
                onClick = {
                  performSelectionHaptic(view)
                  onSetAndAdvance(preset.rawValue)
                },
                label = { Text(preset.label) },
              )
            }
          }
        }
        OutlinedTextField(
          value = rawValue.orEmpty(),
          onValueChange = { input ->
            if (input.isEmpty() || input.matches(Regex("^\\d*[.,]?\\d*$"))) {
              onSetRaw(input)
            }
          },
          label = {
            Text(if (criterion.unit.isNotBlank()) "Valeur (${criterion.unit})" else "Valeur")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      CriterionValueType.TEXT -> {
        if (presets.isNotEmpty()) {
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            presets.forEach { preset ->
              FilterChip(
                selected = rawValue.equals(preset.rawValue, ignoreCase = true),
                onClick = {
                  performSelectionHaptic(view)
                  onSetAndAdvance(preset.rawValue)
                },
                label = { Text(preset.label) },
              )
            }
          }
        }
        OutlinedTextField(
          value = rawValue.orEmpty(),
          onValueChange = onSetRaw,
          label = { Text(criterion.label) },
          keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }

      else -> {}
    }

    if (quickHints.yesterday != null || quickHints.habitual != null) {
      LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        quickHints.yesterday?.let { chip ->
          item {
            SuggestionChip(
              onClick = { onSetAndAdvance(chip.rawValue) },
              label = { Text(chip.label) },
            )
          }
        }
        quickHints.habitual?.let { chip ->
          item {
            SuggestionChip(
              onClick = { onSetAndAdvance(chip.rawValue) },
              label = { Text(chip.label) },
            )
          }
        }
      }
    }

    val isValid = rawValue != null && ValueFormatters.isValidValue(criterion.valueType, rawValue)
    Button(
      onClick = { if (rawValue != null && isValid) onSetAndAdvance(rawValue) },
      enabled = isValid,
      modifier = Modifier.fillMaxWidth().height(52.dp),
      shape = RoundedCornerShape(14.dp),
    ) {
      Text("Suivant", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpressPostSaveScreen(
  closure: SaveClosureSnapshot?,
  optionalCount: Int,
  currentComment: String,
  quickNoteTags: List<String>,
  onOpenOptional: () -> Unit,
  onLaunchVoiceNote: () -> Unit,
  onTapQuickTag: (String) -> Unit,
  onFinish: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 28.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Spacer(modifier = Modifier.height(12.dp))

    Surface(
      color = MaterialTheme.colorScheme.primaryContainer,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.size(64.dp),
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = Icons.Filled.Check,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.size(34.dp),
        )
      }
    }

    // Lot 2 #9: Remove speed timer ("en X s ⚡") and keep closure sober on low score / active N-of-1
    val isSober = closure?.isSoberMode == true
    val streakText =
      if (!isSober && (closure?.streakDays ?: 0) > 0) " · 🔥 Série : ${closure!!.streakDays} j" else ""
    Text(
      text = "Journée enregistrée ✓$streakText",
      style = MaterialTheme.typography.titleLarge,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center,
    )

    if (closure != null && !isSober) {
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
          if (closure.todayScoreDisplay != null) {
            val meanPart =
              closure.historicalMeanDisplay?.let { " (votre moyenne : $it)" }.orEmpty()
            Text(
              text =
                "Aujourd'hui : ${closure.outcomeLabel.lowercase(Locale.FRENCH)} ${closure.todayScoreDisplay}$meanPart",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.SemiBold,
            )
          }
          if (closure.insightText.isNotBlank()) {
            Text(
              text = "💡 ${closure.insightText}",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      }
    }

    if (optionalCount > 0) {
      FilledTonalButton(
        onClick = onOpenOptional,
        modifier = Modifier.fillMaxWidth().height(50.dp),
        shape = RoundedCornerShape(14.dp),
      ) {
        Text(
          text = "Ajouter les facultatifs ? ($optionalCount)",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }

    OutlinedButton(
      onClick = onLaunchVoiceNote,
      modifier = Modifier.fillMaxWidth().height(50.dp),
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
      Icon(imageVector = ExpressMicIcon, contentDescription = null)
      Spacer(modifier = Modifier.width(8.dp))
      Text("Note vocale ?", style = MaterialTheme.typography.titleSmall)
    }

    if (quickNoteTags.isNotEmpty()) {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = "Ou ajouter un tag rapide :",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          quickNoteTags.forEach { tag ->
            val present = Sprint3ZeroFrictionLogic.isQuickTagPresent(currentComment, tag)
            FilterChip(
              selected = present,
              onClick = { onTapQuickTag(tag) },
              label = { Text(if (present) "✓ $tag" else "+ $tag") },
            )
          }
        }
      }
    }

    if (currentComment.isNotBlank()) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = "Note : $currentComment",
          style = MaterialTheme.typography.bodySmall,
          maxLines = 3,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(10.dp),
        )
      }
    }

    Spacer(modifier = Modifier.weight(1f, fill = false))

    Button(
      onClick = onFinish,
      modifier = Modifier.fillMaxWidth().height(52.dp),
      shape = RoundedCornerShape(14.dp),
    ) {
      Text("Terminer", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
  }
}
