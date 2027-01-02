package com.journal.bienetre

import androidx.compose.ui.graphics.Color
import com.journal.bienetre.data.CsvExporter
import com.journal.bienetre.model.AutoBackupLogic
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.CriteriaReorderLogic
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.CsvDelimiter
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.DerivedUiStateCalculator
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.QuestLogic
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.WeeklyDigestLogic
import com.journal.bienetre.ui.theme.scoreOnSoftBackgroundColor
import com.journal.bienetre.ui.theme.scoreSoftBackgroundColor
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FinitionUxLogicTest {

  @Test
  fun darkModeSoftScoreColors_meetWcagAA_andUseDarkSurfaces() {
    for (score in 1..5) {
      val bg = scoreSoftBackgroundColor(score, darkTheme = true)
      val fg = scoreOnSoftBackgroundColor(score, darkTheme = true)
      val ratio = contrastRatio(bg, fg)
      assertTrue(
        "Dark score $score contrast $ratio < 4.5",
        ratio >= 4.5,
      )
      assertTrue(
        "Dark score $score background luminance ${relativeLuminance(bg)} >= 0.1",
        relativeLuminance(bg) < 0.1,
      )
    }
  }

  @Test
  fun derivedUiStateCalculator_computesSortedCorrelationsSuggestionsAndCsv() {
    val criteria = DefaultCriteriaCatalog.all
    val entries =
      listOf(
        DailyEntry(
          date = "2026-12-16",
          values = mapOf("satisfaction" to "2", "sommeil" to "2", "contexte_journee" to "Travail"),
        ),
        DailyEntry(
          date = "2026-12-17",
          values = mapOf("satisfaction" to "3", "sommeil" to "3", "contexte_journee" to "Travail"),
        ),
        DailyEntry(
          date = "2026-12-18",
          values = mapOf("satisfaction" to "4", "sommeil" to "4", "contexte_journee" to "Sport"),
        ),
        DailyEntry(
          date = "2026-12-19",
          values = mapOf("satisfaction" to "5", "sommeil" to "5", "contexte_journee" to "Sport"),
        ),
        DailyEntry(
          date = "2026-12-20",
          values = mapOf("satisfaction" to "2", "sommeil" to "2", "contexte_journee" to "Travail"),
        ),
        DailyEntry(
          date = "2026-12-22",
          values = mapOf("satisfaction" to "5", "sommeil" to "5", "contexte_journee" to "Sport"),
        ),
        DailyEntry(
          date = "2026-12-21",
          values = mapOf("satisfaction" to "4", "sommeil" to "4", "contexte_journee" to "Travail"),
        ),
      )
    val byDate = entries.associateBy { it.date }
    val derived = DerivedUiStateCalculator.computeDatasetDerived(criteria, byDate)

    assertEquals(
      listOf("2026-12-22", "2026-12-21", "2026-12-20", "2026-12-19", "2026-12-18", "2026-12-17", "2026-12-16"),
      derived.sortedEntriesDesc.map { it.date },
    )
    assertTrue(derived.correlations.isNotEmpty())
    assertEquals(listOf("Travail", "Sport"), derived.textSuggestionsByCriterion["contexte_journee"])

    // Below 7 shared days, default correlations stay empty to avoid noisy early links
    val sparseDerived =
      DerivedUiStateCalculator.computeDatasetDerived(criteria, entries.take(5).associateBy { it.date })
    assertTrue(sparseDerived.correlations.isEmpty())
    assertEquals(
      CsvExporter.activeCsvColumns(criteria, entries),
      derived.activeCsvColumns,
    )

    val csv =
      DerivedUiStateCalculator.computeCsvText(
        criteria = criteria,
        entries = entries,
        delimiter = CsvDelimiter.SEMICOLON,
        includeMetadata = false,
      )
    assertEquals(
      CsvExporter.generateCsv(criteria, entries, ';', false),
      csv,
    )

    val (req, opt) =
      DerivedUiStateCalculator.computeOrderedLists(
        criteria = criteria,
        selectedDate = LocalDate.of(2026, 12, 22),
        antiBiasEnabled = false,
        frozenOrderIds = emptyList(),
      )
    assertTrue(req.all { it.trackingMode == TrackingMode.REQUIRED })
    assertTrue(opt.all { it.trackingMode == TrackingMode.OPTIONAL })
  }

  @Test
  fun criteriaReorderLogic_preservesHiddenSlots_andClampsMoves() {
    val allIds = listOf("a", "b", "c", "d", "e")
    // Filtered subset: b, d, e -> reorder to e, b, d
    val merged = CriteriaReorderLogic.applyFilteredReorder(allIds, listOf("e", "b", "d"))
    assertEquals(listOf("a", "e", "c", "b", "d"), merged)

    // Move item up/down with clamping
    assertEquals(listOf("a", "c", "b", "d", "e"), CriteriaReorderLogic.moveItemByOffset(allIds, "c", -1))
    assertEquals(allIds, CriteriaReorderLogic.moveItemByOffset(allIds, "a", -1))
    assertEquals(allIds, CriteriaReorderLogic.moveItemByOffset(allIds, "e", 1))
  }

  @Test
  fun weeklyDigestLogic_summarizesWeekAndSchedulesNextSunday() {
    val criteria =
      listOf(
        Criterion(
          id = "satisfaction",
          label = "Satisfaction globale",
          category = "Bien-être",
          lowLabel = "Bas",
          highLabel = "Haut",
          trackingMode = TrackingMode.REQUIRED,
          sortOrder = 1,
          causalRole = CausalRole.OUTCOME,
        ),
        Criterion(
          id = "sport",
          label = "Sport",
          category = "Corps",
          lowLabel = "Bas",
          highLabel = "Haut",
          trackingMode = TrackingMode.OPTIONAL,
          sortOrder = 2,
          valueType = CriterionValueType.SCALE_5,
          causalRole = CausalRole.LEVER,
        ),
      )

    val refSunday = LocalDate.of(2026, 12, 27) // Sunday
    val emptySummary = WeeklyDigestLogic.computeWeeklyDigest(criteria, emptyList(), refSunday)
    assertEquals(0, emptySummary.filledDays)
    assertTrue(emptySummary.notificationBody.contains("0/7"))

    val entries =
      listOf(
        DailyEntry(date = "2026-12-21", values = mapOf("satisfaction" to "3", "sport" to "2")),
        DailyEntry(date = "2026-12-22", values = mapOf("satisfaction" to "5", "sport" to "5")), // Tuesday
        DailyEntry(date = "2026-12-23", values = mapOf("satisfaction" to "2", "sport" to "1")),
        DailyEntry(date = "2026-12-24", values = mapOf("satisfaction" to "4", "sport" to "4")),
      )
    val summary = WeeklyDigestLogic.computeWeeklyDigest(criteria, entries, refSunday)
    assertEquals(4, summary.filledDays)
    assertEquals("mardi", summary.bestDayLabelFr)
    assertEquals("sport", summary.topLeverLabelFr)
    assertTrue(summary.notificationBody.contains("4/7 jours"))
    assertTrue(summary.notificationBody.contains("mardi"))
    assertTrue(summary.notificationBody.contains("sport"))

    // Scheduling on Sunday before 20:00 -> same Sunday 20:00
    val zone = ZoneId.of("Europe/Paris")
    val sundayMorning = ZonedDateTime.of(2026, 12, 27, 10, 0, 0, 0, zone)
    val next1 = WeeklyDigestLogic.computeNextSundayEvening(sundayMorning)
    assertEquals(DayOfWeek.SUNDAY, next1.dayOfWeek)
    assertEquals(LocalDate.of(2026, 12, 27), next1.toLocalDate())
    assertEquals(20, next1.hour)

    // Scheduling on Sunday after 20:00 -> next Sunday
    val sundayNight = ZonedDateTime.of(2026, 12, 27, 20, 5, 0, 0, zone)
    val next2 = WeeklyDigestLogic.computeNextSundayEvening(sundayNight)
    assertEquals(LocalDate.of(2027, 1, 3), next2.toLocalDate())
  }

  @Test
  fun questLogic_tracksDailyQuestAndCompletedBadges() {
    val start = LocalDate.of(2026, 12, 20)
    val exp =
      NOf1Experiment(
        id = "exp_1",
        title = "Pas de caféine après 15h",
        leverCriterionId = "cafeine_tardive",
        targetCriterionId = "satisfaction",
        controlLabelA = "Caféine libre",
        interventionLabelB = "Zéro caféine après 15h",
        interventionRawValueB = "0",
        controlRawValueA = "1",
        outcomeLagDays = 1,
        startDate = start.toString(),
        durationDays = 14,
        scheduleAB = "ABBAABABBAABBA",
        manualAdherenceByDate = mapOf("2026-12-20" to true, "2026-12-21" to true),
        status = ExperimentStatus.ACTIVE,
      )

    val day2 = LocalDate.of(2026, 12, 21)
    val quest = QuestLogic.computeDailyQuest(listOf(exp), day2)
    assertNotNull(quest)
    assertEquals(2, quest!!.dayIndex)
    assertEquals(14, quest.durationDays)
    assertTrue(quest.isInterventionDay)
    assertTrue(quest.isDoneForDate)
    assertEquals(2, quest.completedDaysCount)

    // Before expiration
    assertTrue(QuestLogic.findExpiredActiveExperiments(listOf(exp), LocalDate.of(2027, 1, 2)).isEmpty())
    // On day 15 (start + 14 days = 2027-01-03) -> expired
    val endDay = start.plusDays(14)
    val expired = QuestLogic.findExpiredActiveExperiments(listOf(exp), endDay)
    assertEquals(1, expired.size)
    assertNull(QuestLogic.computeDailyQuest(listOf(exp), endDay))

    val badges = QuestLogic.computeCompletedQuestBadges(listOf(exp), endDay)
    assertEquals(1, badges.size)
    assertEquals(2, badges.first().adheredDays)
    assertEquals(14, badges.first().adherencePercent)
  }

  @Test
  fun autoBackupLogic_namesFilesAndChecksCatchUpInterval() {
    val date = LocalDate.of(2026, 12, 27)
    assertEquals("journal_bien_etre_sauvegarde_2026-12-27.csv", AutoBackupLogic.buildWeeklyBackupFileName(date))

    val now = 1_700_000_000_000L
    val sixDaysMs = 6L * 24L * 60L * 60L * 1000L
    val sevenDaysMs = 7L * 24L * 60L * 60L * 1000L

    assertTrue(AutoBackupLogic.isBackupDueForCatchUp(0L, now))
    assertFalse(AutoBackupLogic.isBackupDueForCatchUp(now - sixDaysMs, now))
    assertTrue(AutoBackupLogic.isBackupDueForCatchUp(now - sevenDaysMs, now))
  }

  private fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val lighter = max(la, lb)
    val darker = min(la, lb)
    return (lighter + 0.05) / (darker + 0.05)
  }

  private fun relativeLuminance(c: Color): Double {
    fun linearize(channel: Float): Double {
      val d = channel.toDouble()
      return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linearize(c.red) + 0.7152 * linearize(c.green) + 0.0722 * linearize(c.blue)
  }
}
