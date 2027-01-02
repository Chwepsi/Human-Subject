package com.journal.bienetre.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journal.bienetre.analytics.HabitEvolutionEngine
import com.journal.bienetre.model.BenevolentStreakSummary
import com.journal.bienetre.model.CalendarDayCellState
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.PersonalQuintileScale
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.JournalUiState
import com.journal.bienetre.ui.theme.scoreContainerColor
import com.journal.bienetre.ui.theme.scoreOnContainerColor
import com.journal.bienetre.ui.theme.themedScoreOnSoftBackgroundColor
import com.journal.bienetre.ui.theme.themedScoreSoftBackgroundColor
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class CalendarViewMode(val label: String) {
  MONTH("Mois"),
  YEAR_IN_PIXELS("Année en pixels"),
}

private val monthYearFormatter =
  DateTimeFormatter.ofPattern("MMMM yyyy", Locale.FRENCH)

private val monthShortHeaders =
  listOf("J", "F", "M", "A", "M", "J", "J", "A", "S", "O", "N", "D")

@Composable
fun HistoryScreen(
  uiState: JournalUiState,
  onOpenDateInJournal: (LocalDate) -> Unit,
  listState: LazyListState = rememberLazyListState(),
  modifier: Modifier = Modifier,
) {
  val today = LocalDate.now()
  val currentMonth = YearMonth.from(today)
  var viewMode by rememberSaveable { mutableStateOf(CalendarViewMode.MONTH) }
  var displayedMonthKey by rememberSaveable { mutableStateOf(currentMonth.toString()) }
  var displayedYear by rememberSaveable { mutableIntStateOf(today.year) }
  var selectedCriterionId by rememberSaveable { mutableStateOf("satisfaction") }

  val selectableCriteria =
    remember(uiState.analyzableTargets, uiState.criteria) {
      val base =
        uiState.analyzableTargets.ifEmpty {
          uiState.criteria.filter { it.valueType.isQuantitative }
        }
      val sat = base.firstOrNull { it.id == "satisfaction" }
      if (sat != null) listOf(sat) + base.filter { it.id != "satisfaction" } else base
    }
  val selectedCriterion =
    remember(selectableCriteria, selectedCriterionId) {
      selectableCriteria.firstOrNull { it.id == selectedCriterionId }
        ?: selectableCriteria.firstOrNull()
    }
  val personalQuintiles =
    remember(selectedCriterion, uiState.entriesByDate) {
      selectedCriterion?.let {
        Sprint2RegularityLogic.computePersonalQuintiles(it, uiState.entriesByDate)
      }
    }
  val selectedHabitSummary =
    remember(selectedCriterion, uiState.entriesByDate) {
      selectedCriterion?.let {
        HabitEvolutionEngine.summarizeSingleCriterion(it, uiState.entriesByDate.values)
      }
    }

  val displayedMonth =
    remember(displayedMonthKey) {
      runCatching { YearMonth.parse(displayedMonthKey) }.getOrDefault(currentMonth)
    }

  val pendingUnsavedDrafts =
    remember(uiState.draftsByDate, uiState.entriesByDate) {
      uiState.draftsByDate.values
        .filter { it.date !in uiState.entriesByDate && (it.values.isNotEmpty() || it.comment.isNotBlank()) }
        .sortedByDescending { it.date }
    }

  LazyColumn(
    state = listState,
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      BenevolentStreakCard(streak = uiState.streakSummary)
    }

    item {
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
            modifier = Modifier.fillMaxWidth().selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            CalendarViewMode.entries.forEach { mode ->
              val isSelected = viewMode == mode
              Surface(
                color =
                  if (isSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(10.dp),
                modifier =
                  Modifier.weight(1f)
                    .height(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .selectable(
                      selected = isSelected,
                      role = Role.RadioButton,
                      onClick = { viewMode = mode },
                    ),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = mode.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color =
                      if (isSelected) MaterialTheme.colorScheme.onPrimary
                      else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }

          // Lot 2 #6: Compact single-line criterion selector above the calendar
          if (selectableCriteria.size > 1) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              items(selectableCriteria, key = { it.id }) { crit ->
                FilterChip(
                  selected = crit.id == selectedCriterion?.id,
                  onClick = { selectedCriterionId = crit.id },
                  label = {
                    Text(
                      text = crit.label,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                )
              }
            }
          }

          if (selectedHabitSummary != null) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              shape = RoundedCornerShape(8.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text =
                  "30 derniers j : ${selectedHabitSummary.recent30dDisplay} (avant ${selectedHabitSummary.priorDisplay}) · ${selectedHabitSummary.regularityDisplay}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }

          when (viewMode) {
            CalendarViewMode.MONTH -> {
              MonthCalendarContent(
                yearMonth = displayedMonth,
                today = today,
                entriesByDate = uiState.entriesByDate,
                draftsByDate = uiState.draftsByDate,
                jokerDates = uiState.streakSummary.jokerDatesInCurrentStreak,
                selectedCriterion = selectedCriterion,
                quintiles = personalQuintiles,
                onPreviousMonth = {
                  displayedMonthKey = displayedMonth.minusMonths(1).toString()
                },
                onNextMonth = {
                  val next = displayedMonth.plusMonths(1)
                  if (!next.isAfter(currentMonth)) {
                    displayedMonthKey = next.toString()
                  }
                },
                onJumpToCurrentMonth = { displayedMonthKey = currentMonth.toString() },
                onSelectDate = onOpenDateInJournal,
              )
            }

            CalendarViewMode.YEAR_IN_PIXELS -> {
              YearInPixelsContent(
                year = displayedYear,
                today = today,
                entriesByDate = uiState.entriesByDate,
                draftsByDate = uiState.draftsByDate,
                selectedCriterion = selectedCriterion,
                quintiles = personalQuintiles,
                onPreviousYear = { displayedYear -= 1 },
                onNextYear = {
                  if (displayedYear < today.year) displayedYear += 1
                },
                onSelectDate = onOpenDateInJournal,
              )
            }
          }
        }
      }
    }

    if (pendingUnsavedDrafts.isNotEmpty()) {
      item {
        Text(
          text = "Brouillons en attente (${pendingUnsavedDrafts.size})",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.tertiary,
        )
      }
      items(pendingUnsavedDrafts, key = { "draft_${it.date}" }) { draft ->
        DraftHistoryCard(
          draft = draft,
          onClick = { onOpenDateInJournal(LocalDate.parse(draft.date)) },
        )
      }
    }

    item {
      Text(
        text = "Journées enregistrées (${uiState.sortedEntriesDesc.size})",
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    if (uiState.sortedEntriesDesc.isEmpty()) {
      item {
        Card(
          colors =
            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Aucune journée enregistrée pour le moment. Touchez un jour dans le calendrier ou ouvrez l'onglet Aujourd'hui pour démarrer.",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(18.dp),
          )
        }
      }
    } else {
      items(uiState.sortedEntriesDesc, key = { it.date }) { entry ->
        HistoryListEntryCard(
          entry = entry,
          selectedCriterion = selectedCriterion,
          milestone = uiState.milestonesByDate[entry.date],
          onClick = { onOpenDateInJournal(LocalDate.parse(entry.date)) },
        )
      }
    }

    item { Spacer(modifier = Modifier.height(12.dp)) }
  }
}

@Composable
private fun BenevolentStreakCard(streak: BenevolentStreakSummary) {
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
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
        Column {
          val streakText =
            if (streak.currentStreakDays == 1) "🔥 1 jour"
            else "🔥 ${streak.currentStreakDays} jours"
          Text(
            text = streakText,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Text(
            text =
              if (streak.currentStreakDays == 0) "Série bienveillante prête à démarrer"
              else if (streak.isTodayFilled) "Aujourd'hui validé ✓"
              else "Aujourd'hui reste à remplir",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
          )
        }

        Column(horizontalAlignment = Alignment.End) {
          Surface(
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text(
              text = "Record : ${streak.bestStreakDays} j · Total : ${streak.totalFilledDays} j",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      Surface(
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
        shape = RoundedCornerShape(10.dp),
      ) {
        Text(
          text =
            if (streak.jokerUsedThisWeek) {
              "Joker de la semaine utilisé — votre série reste protégée sans culpabilité."
            } else {
              "1 joker / semaine disponible — un oubli ne casse pas la série."
            },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
        )
      }
    }
  }
}

@Composable
private fun MonthCalendarContent(
  yearMonth: YearMonth,
  today: LocalDate,
  entriesByDate: Map<String, DailyEntry>,
  draftsByDate: Map<String, EntryDraft>,
  jokerDates: Set<LocalDate>,
  selectedCriterion: Criterion?,
  quintiles: PersonalQuintileScale?,
  onPreviousMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onJumpToCurrentMonth: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
) {
  val currentMonth = YearMonth.from(today)
  val isCurrentMonth = yearMonth == currentMonth
  val monthTitle =
    remember(yearMonth) {
      yearMonth
        .atDay(1)
        .format(monthYearFormatter)
        .replaceFirstChar {
          if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
        }
    }

  val cells =
    remember(yearMonth, entriesByDate, draftsByDate, jokerDates, today, selectedCriterion, quintiles) {
      Sprint2RegularityLogic.buildMonthCalendarCells(
        yearMonth = yearMonth,
        entriesByDate = entriesByDate,
        draftsByDate = draftsByDate,
        jokerDates = jokerDates,
        today = today,
        outcomeCriterionId = selectedCriterion?.id ?: "satisfaction",
        selectedCriterion = selectedCriterion,
        quintiles = quintiles,
      )
    }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onPreviousMonth, modifier = Modifier.size(36.dp)) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
          contentDescription = "Mois précédent",
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Text(
          text = monthTitle,
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.Bold,
        )
        if (!isCurrentMonth) {
          TextButton(
            onClick = onJumpToCurrentMonth,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
          ) {
            Text("Ce mois", style = MaterialTheme.typography.labelMedium)
          }
        }
      }

      IconButton(
        onClick = onNextMonth,
        enabled = !isCurrentMonth,
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
          contentDescription = "Mois suivant",
        )
      }
    }

    Row(modifier = Modifier.fillMaxWidth()) {
      listOf("L", "M", "M", "J", "V", "S", "D").forEach { dayName ->
        Text(
          text = dayName,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }

    val rows = cells.chunked(7)
    rows.forEach { rowCells ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        for (col in 0 until 7) {
          val cell = rowCells.getOrNull(col)
          if (cell == null) {
            Spacer(modifier = Modifier.weight(1f).height(42.dp))
          } else {
            CalendarDayCell(
              cell = cell,
              onClick = { onSelectDate(cell.date) },
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    CalendarScoreLegend(selectedCriterion = selectedCriterion, quintiles = quintiles)
  }
}

@Composable
private fun CalendarDayCell(
  cell: CalendarDayCellState,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val outlineColor =
    if (cell.hasDraft) MaterialTheme.colorScheme.tertiary
    else if (cell.isJokerBridged) MaterialTheme.colorScheme.secondary
    else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
  val todayRingColor = MaterialTheme.colorScheme.primary

  val bgColor: Color =
    when {
      cell.hasEntry && cell.booleanValue == true -> scoreContainerColor(5)
      cell.hasEntry && cell.booleanValue == false -> MaterialTheme.colorScheme.surfaceVariant
      cell.hasEntry && cell.displayColorLevel != null -> scoreContainerColor(cell.displayColorLevel)
      cell.hasEntry -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
      cell.hasDraft -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
      else -> Color.Transparent
    }

  val textColor: Color =
    when {
      cell.isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f)
      cell.hasEntry && cell.booleanValue == true -> scoreOnContainerColor(5)
      cell.hasEntry && cell.booleanValue == false -> MaterialTheme.colorScheme.onSurfaceVariant
      cell.hasEntry && cell.displayColorLevel != null -> scoreOnContainerColor(cell.displayColorLevel)
      cell.hasEntry -> MaterialTheme.colorScheme.onSurfaceVariant
      cell.hasDraft -> MaterialTheme.colorScheme.onTertiaryContainer
      else -> MaterialTheme.colorScheme.onSurface
    }

  val accessibilityDesc =
    buildString {
      append("${cell.date}")
      when {
        cell.hasEntry && cell.formattedValue != null ->
          append(", ${cell.formattedValue}")
        cell.hasEntry -> append(", journée remplie")
        cell.hasDraft -> append(", brouillon")
        cell.isMissingPast -> append(", journée manquante")
        cell.isFuture -> append(", futur")
      }
    }

  Box(
    modifier =
      modifier
        .height(42.dp)
        .clip(RoundedCornerShape(10.dp))
        .background(bgColor)
        .then(
          if (cell.isMissingPast) {
            Modifier.drawBehind {
              drawRoundRect(
                color = outlineColor,
                style =
                  Stroke(
                    width = 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f),
                  ),
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
              )
            }
          } else if (cell.isToday && !cell.hasEntry) {
            Modifier.border(
              width = 1.5.dp,
              color = todayRingColor,
              shape = RoundedCornerShape(10.dp),
            )
          } else if (cell.isToday && cell.hasEntry) {
            Modifier.border(
              width = 2.dp,
              color = MaterialTheme.colorScheme.onSurface,
              shape = RoundedCornerShape(10.dp),
            )
          } else {
            Modifier
          }
        )
        .semantics { contentDescription = accessibilityDesc }
        .clickable(enabled = !cell.isFuture, onClick = onClick),
    contentAlignment = Alignment.Center,
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = cell.date.dayOfMonth.toString(),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (cell.hasEntry || cell.isToday) FontWeight.Bold else FontWeight.Medium,
        color = textColor,
      )
      if (cell.isJokerBridged && !cell.hasEntry) {
        Text(
          text = "joker",
          fontSize = 8.sp,
          lineHeight = 9.sp,
          color = MaterialTheme.colorScheme.secondary,
          fontWeight = FontWeight.SemiBold,
        )
      }
    }
  }
}

@Composable
private fun YearInPixelsContent(
  year: Int,
  today: LocalDate,
  entriesByDate: Map<String, DailyEntry>,
  draftsByDate: Map<String, EntryDraft>,
  selectedCriterion: Criterion?,
  quintiles: PersonalQuintileScale?,
  onPreviousYear: () -> Unit,
  onNextYear: () -> Unit,
  onSelectDate: (LocalDate) -> Unit,
) {
  val isCurrentYear = year >= today.year
  val missingStrokeColor = MaterialTheme.colorScheme.outlineVariant
  val todayStrokeColor = MaterialTheme.colorScheme.primary

  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onPreviousYear, modifier = Modifier.size(36.dp)) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
          contentDescription = "Année précédente",
        )
      }
      Text(
        text = "Année $year",
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
      IconButton(
        onClick = onNextYear,
        enabled = !isCurrentYear,
        modifier = Modifier.size(36.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
          contentDescription = "Année suivante",
        )
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Spacer(modifier = Modifier.width(20.dp))
      monthShortHeaders.forEach { label ->
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.weight(1f),
        )
      }
    }

    for (day in 1..31) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = if (day == 1 || day % 5 == 0 || day == 31) day.toString() else "",
          style = MaterialTheme.typography.labelSmall,
          fontSize = 9.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.End,
          modifier = Modifier.width(18.dp).padding(end = 2.dp),
        )
        for (month in 1..12) {
          val ym = YearMonth.of(year, month)
          if (day > ym.lengthOfMonth()) {
            Box(modifier = Modifier.weight(1f).height(13.dp))
          } else {
            val date = ym.atDay(day)
            val iso = date.toString()
            val entry = entriesByDate[iso]
            val isFuture = date.isAfter(today)
            val isMissingPast = date.isBefore(today) && entry == null
            val hasDraft = iso in draftsByDate
            val (colorLevel, boolVal, _) =
              Sprint2RegularityLogic.resolveCalendarCellVisual(
                entry = entry,
                outcomeCriterionId = selectedCriterion?.id ?: "satisfaction",
                selectedCriterion = selectedCriterion,
                quintiles = quintiles,
              )
            val cellColor =
              when {
                entry != null && boolVal == true -> scoreContainerColor(5)
                entry != null && boolVal == false -> MaterialTheme.colorScheme.surfaceVariant
                entry != null && colorLevel != null -> scoreContainerColor(colorLevel)
                entry != null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                hasDraft -> MaterialTheme.colorScheme.tertiaryContainer
                isFuture -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                else -> Color.Transparent
              }

            Box(
              modifier =
                Modifier.weight(1f)
                  .height(13.dp)
                  .clip(RoundedCornerShape(3.dp))
                  .background(cellColor)
                  .then(
                    when {
                      date == today ->
                        Modifier.border(1.5.dp, todayStrokeColor, RoundedCornerShape(3.dp))
                      isMissingPast ->
                        Modifier.drawBehind {
                          drawRoundRect(
                            color = missingStrokeColor,
                            style =
                              Stroke(
                                width = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f),
                              ),
                            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                          )
                        }
                      else -> Modifier
                    }
                  )
                  .clickable(enabled = !isFuture) { onSelectDate(date) }
            )
          }
        }
      }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    CalendarScoreLegend(selectedCriterion = selectedCriterion, quintiles = quintiles)
  }
}

@Composable
private fun CalendarScoreLegend(
  selectedCriterion: Criterion? = null,
  quintiles: PersonalQuintileScale? = null,
) {
  val dashColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
  val valueType = selectedCriterion?.valueType ?: CriterionValueType.SCALE_5
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    when (valueType) {
      CriterionValueType.BOOLEAN -> {
        Row(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(14.dp)
                  .clip(CircleShape)
                  .background(scoreContainerColor(5))
            )
            Text(
              text = "Oui",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier =
                Modifier.size(14.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.surfaceVariant)
            )
            Text(
              text = "Non",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
      CriterionValueType.DURATION,
      CriterionValueType.NUMBER,
      CriterionValueType.TIME_OF_DAY -> {
        Row(
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = quintiles?.minDisplay ?: "Bas",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          for (lvl in 1..5) {
            Box(
              modifier =
                Modifier.size(14.dp)
                  .clip(CircleShape)
                  .background(scoreContainerColor(lvl))
            )
          }
          Text(
            text = quintiles?.maxDisplay ?: "Haut",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      else -> {
        Row(
          horizontalArrangement = Arrangement.spacedBy(5.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Note :",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          for (score in 1..5) {
            Box(
              modifier =
                Modifier.size(16.dp)
                  .clip(CircleShape)
                  .background(scoreContainerColor(score)),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = score.toString(),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = scoreOnContainerColor(score),
              )
            }
          }
        }
      }
    }

    Row(
      horizontalArrangement = Arrangement.spacedBy(4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier =
          Modifier.size(14.dp).drawBehind {
            drawCircle(
              color = dashColor,
              style =
                Stroke(
                  width = 1.4.dp.toPx(),
                  pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f),
                ),
            )
          }
      )
      Text(
        text = "Manquant",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun DraftHistoryCard(
  draft: EntryDraft,
  onClick: () -> Unit,
) {
  val date = LocalDate.parse(draft.date)
  Card(
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f)
      ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary),
    modifier = Modifier.fillMaxWidth().clickable { onClick() },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = formatFrenchDate(date),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Text(
          text = "Brouillon · ${draft.values.size} valeur(s) en cours",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.tertiary,
          fontWeight = FontWeight.Medium,
        )
      }
      Text(
        text = "Reprendre",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}

@Composable
private fun HistoryListEntryCard(
  entry: DailyEntry,
  selectedCriterion: Criterion? = null,
  milestone: LifeMilestone? = null,
  onClick: () -> Unit,
) {
  val date = LocalDate.parse(entry.date)
  val rawSelected = selectedCriterion?.let { entry.values[it.id] }
  val satisfactionScore = entry.values["satisfaction"]?.toIntOrNull()?.takeIf { it in 1..5 }
  Card(
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth().clickable { onClick() },
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(14.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (selectedCriterion != null && selectedCriterion.id != "satisfaction" && !rawSelected.isNullOrBlank() && !ValueFormatters.isUnknownMarker(rawSelected)) {
        val badgeText = ValueFormatters.formatForDisplay(selectedCriterion, rawSelected)
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(10.dp),
        ) {
          Text(
            text = badgeText,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
          )
        }
        Spacer(modifier = Modifier.width(10.dp))
      } else if (satisfactionScore != null) {
        Surface(
          color = themedScoreSoftBackgroundColor(satisfactionScore),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, scoreContainerColor(satisfactionScore)),
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "$satisfactionScore/5",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
              color = themedScoreOnSoftBackgroundColor(satisfactionScore),
            )
          }
        }
        Spacer(modifier = Modifier.width(12.dp))
      }

      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = formatFrenchDate(date),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        if (milestone != null) {
          Text(
            text = "📍 ${milestone.title}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        val filledCount =
          entry.values.values.count { !ValueFormatters.isUnknownMarker(it) }
        val atypicalSuffix = if (entry.metadata.isAtypical) " · Atypique" else ""
        Text(
          text = "$filledCount critère(s) renseigné(s)$atypicalSuffix",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
        if (entry.comment.isNotBlank()) {
          Text(
            text = entry.comment,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = "Ouvrir",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
      )
    }
  }
}
