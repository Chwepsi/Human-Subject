package com.journal.bienetre

import com.journal.bienetre.analytics.NaturalLanguageInsightEngine
import com.journal.bienetre.analytics.ReliabilityTier
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.TrackingMode
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Sprint2UxLogicTest {

  private fun entry(date: LocalDate, satisfaction: Int = 4, submitMinutes: Int = -1): DailyEntry =
    DailyEntry(
      date = date.toString(),
      values = mapOf("satisfaction" to satisfaction.toString()),
      metadata = EntryMetadata(submitMinutesOfDay = submitMinutes),
    )

  @Test
  fun benevolentStreak_allowsOneJokerPerIsoWeek_andHandlesTodayUnfilled() {
    // Friday Jan 1, 2027 (ISO week 53 of 2026: Mon Dec 28 .. Sun Jan 3)
    val today = LocalDate.of(2027, 1, 1)

    // Today unfilled, Dec 31 filled, Dec 30 missed (joker in week 53), Dec 29..28 filled,
    // Dec 27 missed (joker in week 52: Dec 21..27), Dec 26 filled -> 5 filled days!
    val entries =
      listOf(
          entry(LocalDate.of(2026, 12, 26)),
          entry(LocalDate.of(2026, 12, 28)),
          entry(LocalDate.of(2026, 12, 29)),
          entry(LocalDate.of(2026, 12, 31)),
        )
        .associateBy { it.date }

    val streak = Sprint2RegularityLogic.computeBenevolentStreak(entries, today)
    assertEquals(4, streak.currentStreakDays)
    assertFalse(streak.isTodayFilled)
    assertTrue(streak.jokerUsedThisWeek)
    assertEquals(
      setOf(LocalDate.of(2026, 12, 27), LocalDate.of(2026, 12, 30)),
      streak.jokerDatesInCurrentStreak,
    )

    // Two misses in the same ISO week (Dec 29 & Dec 30) break the chain before Dec 28
    val twoMissesSameWeek =
      listOf(
          entry(LocalDate.of(2026, 12, 28)),
          entry(LocalDate.of(2026, 12, 31)),
          entry(today),
        )
        .associateBy { it.date }

    val broken = Sprint2RegularityLogic.computeBenevolentStreak(twoMissesSameWeek, today)
    assertEquals(2, broken.currentStreakDays)
    assertTrue(broken.isTodayFilled)
    assertFalse(broken.jokerUsedThisWeek)
    assertEquals(2, broken.bestStreakDays)

    // Gap before the actual streak start (yesterday missed, today filled, older isolated entry Dec 1)
    // must NOT falsely mark this week's joker as used
    val freshStart =
      listOf(
          entry(LocalDate.of(2026, 12, 1)),
          entry(today),
        )
        .associateBy { it.date }
    val fresh = Sprint2RegularityLogic.computeBenevolentStreak(freshStart, today)
    assertEquals(1, fresh.currentStreakDays)
    assertFalse(fresh.jokerUsedThisWeek)
    assertTrue(fresh.jokerDatesInCurrentStreak.isEmpty())
  }

  @Test
  fun smartReminderTime_defaultsTo2130_usesLast14Median_andUnwrapsMidnight() {
    val defaultEstimate = Sprint2RegularityLogic.computeSmartReminderTime(emptyList())
    assertEquals(21 * 60 + 30, defaultEstimate.minutesOfDay)
    assertFalse(defaultEstimate.isFromHistory)
    assertEquals(0, defaultEstimate.sampleCount)

    // Circular median around midnight: 23:45 and 00:15 -> 00:00 (0 min)
    val base = LocalDate.of(2027, 1, 1)
    val aroundMidnight =
      listOf(
        entry(base.minusDays(1), submitMinutes = 23 * 60 + 45),
        entry(base.minusDays(2), submitMinutes = 15),
      )
    val circular = Sprint2RegularityLogic.computeSmartReminderTime(aroundMidnight)
    assertEquals(0, circular.minutesOfDay)
    assertTrue(circular.isFromHistory)
    assertEquals(2, circular.sampleCount)

    // Only the 14 most recent entries are used (older outliers at 09:00 ignored)
    val recent14 =
      (0 until 14).map { idx ->
        entry(base.minusDays(idx.toLong()), submitMinutes = 20 * 60 + 30)
      }
    val olderOutliers =
      (14 until 30).map { idx ->
        entry(base.minusDays(idx.toLong()), submitMinutes = 9 * 60)
      }
    val capped = Sprint2RegularityLogic.computeSmartReminderTime(olderOutliers + recent14)
    assertEquals(14, capped.sampleCount)
    assertEquals(20 * 60 + 30, capped.minutesOfDay)
  }

  @Test
  fun analysisMilestone_tracks7_20_50_tiersAccurately() {
    val m0 = Sprint2RegularityLogic.computeAnalysisMilestone(0)
    assertEquals(ReliabilityTier.INSUFFICIENT, m0.currentTier)
    assertEquals(ReliabilityTier.EXPLORATORY, m0.nextTier)
    assertEquals(7, m0.remainingDays)
    assertTrue(m0.headlineFr.contains("Encore 7 journées"))

    val m6 = Sprint2RegularityLogic.computeAnalysisMilestone(6)
    assertEquals(1, m6.remainingDays)
    assertTrue(m6.headlineFr.contains("Encore 1 journée"))

    val m10 = Sprint2RegularityLogic.computeAnalysisMilestone(10)
    assertEquals(ReliabilityTier.EXPLORATORY, m10.currentTier)
    assertEquals(ReliabilityTier.MODERATE, m10.nextTier)
    assertEquals(10, m10.remainingDays)

    val m35 = Sprint2RegularityLogic.computeAnalysisMilestone(35)
    assertEquals(ReliabilityTier.MODERATE, m35.currentTier)
    assertEquals(ReliabilityTier.HIGH, m35.nextTier)
    assertEquals(15, m35.remainingDays)

    val m60 = Sprint2RegularityLogic.computeAnalysisMilestone(60)
    assertEquals(ReliabilityTier.HIGH, m60.currentTier)
    assertNull(m60.nextTier)
    assertEquals(0, m60.remainingDays)
    assertEquals(1f, m60.progressFraction)
  }

  @Test
  fun catchUpGuidance_distinguishesRecentShortVsLongGaps() {
    val today = LocalDate.of(2027, 1, 10)

    // No prior history -> null
    assertNull(Sprint2RegularityLogic.computeCatchUpGuidance(emptyMap(), today))
    assertNull(
      Sprint2RegularityLogic.computeCatchUpGuidance(mapOf(today.toString() to entry(today)), today)
    )

    // Only yesterday missing -> "Remplir en 20 s", recommendShortMode = false
    val yesterdayMissing =
      listOf(entry(today.minusDays(2)), entry(today.minusDays(3))).associateBy { it.date }
    val g1 = Sprint2RegularityLogic.computeCatchUpGuidance(yesterdayMissing, today)
    assertNotNull(g1)
    assertEquals(today.minusDays(1), g1!!.targetDate)
    assertFalse(g1.recommendShortMode)
    assertEquals("Hier n'est pas rempli", g1.headlineFr)
    assertEquals("Remplir en 20 s", g1.actionLabelFr)
    assertNull(g1.recallBiasNoteFr)

    // > 2 days missing -> short mode recommended with recall bias explanation
    val fourDaysMissing = mapOf(today.minusDays(6).toString() to entry(today.minusDays(6)))
    val gMany = Sprint2RegularityLogic.computeCatchUpGuidance(fourDaysMissing, today)
    assertNotNull(gMany)
    assertTrue(gMany!!.recommendShortMode)
    assertEquals(5, gMany.missingDates.size)
    assertEquals("Version courte (nécessaires seulement)", gMany.actionLabelFr)
    assertNotNull(gMany.recallBiasNoteFr)
  }

  @Test
  fun monthCalendarCells_alignMondayAndFlagMissingAndDrafts() {
    // Jan 2027 starts on Friday -> 4 leading nulls (Mon..Thu)
    val ym = YearMonth.of(2027, 1)
    val today = LocalDate.of(2027, 1, 5)
    val entries =
      mapOf(
        "2027-01-01" to entry(LocalDate.of(2027, 1, 1), satisfaction = 5),
        "2027-01-03" to entry(LocalDate.of(2027, 1, 3), satisfaction = 3),
      )
    val drafts =
      mapOf(
        "2027-01-04" to EntryDraft(date = "2027-01-04", values = mapOf("satisfaction" to "4"))
      )
    val cells =
      Sprint2RegularityLogic.buildMonthCalendarCells(
        yearMonth = ym,
        entriesByDate = entries,
        draftsByDate = drafts,
        jokerDates = setOf(LocalDate.of(2027, 1, 2)),
        today = today,
      )

    assertEquals(4 + 31, cells.size)
    assertTrue(cells.take(4).all { it == null })

    val jan1 = cells[4]!!
    assertEquals(5, jan1.satisfactionScore)
    assertTrue(jan1.hasEntry)
    assertFalse(jan1.isMissingPast)

    val jan2 = cells[5]!!
    assertTrue(jan2.isMissingPast)
    assertTrue(jan2.isJokerBridged)

    val jan4 = cells[7]!!
    assertTrue(jan4.isMissingPast)
    assertTrue(jan4.hasDraft)

    val jan5 = cells[8]!!
    assertTrue(jan5.isToday)
    assertFalse(jan5.isMissingPast)

    val jan6 = cells[9]!!
    assertTrue(jan6.isFuture)
  }

  @Test
  fun closureInsight_andPassiveSafeguard_neverAutoFillSubjectiveScales() {
    // Safeguard: SCALE_5 must never be auto-filled by passive merge
    val scaleCrit =
      Criterion(
        id = "sommeil",
        label = "Qualité du sommeil",
        category = "Corps",
        lowLabel = "Bas",
        highLabel = "Haut",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 1,
        valueType = CriterionValueType.SCALE_5,
      )
    val plan =
      CriterionSmartDefaults.planPassiveMerge(
        criteria = listOf(scaleCrit),
        currentDraft = emptyMap(),
        suggestedValues = mapOf("sommeil" to "5"),
        sourcesById = mapOf("sommeil" to "Health Connect"),
        declinedUntrackedIds = emptySet(),
      )
    assertTrue(plan.autoFilledValues.isEmpty())
    assertTrue(plan.conflicts.isEmpty())

    // Closure insight uses NLG / regression report when sufficient data exists
    val demoEntries = DemoDataGenerator.generate90Days(LocalDate.of(2026, 12, 31))
    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        DemoDataGenerator.trackingModesForDemo[c.id]?.let { c.copy(trackingMode = it) } ?: c
      }
    val report = TabularAnalyticsEngine.analyze(criteria, demoEntries, "satisfaction")
    val insight =
      NaturalLanguageInsightEngine.generateClosureInsight(
        criteria = criteria,
        entries = demoEntries,
        report = report,
        correlations = emptyList(),
        targetCriterionId = "satisfaction",
      )
    assertTrue(insight.isNotBlank())

    // Insufficient data falls back to M6 milestone guidance
    val earlyInsight =
      NaturalLanguageInsightEngine.generateClosureInsight(
        criteria = criteria,
        entries = demoEntries.take(3),
        report = null,
        correlations = emptyList(),
        targetCriterionId = "satisfaction",
      )
    assertTrue(earlyInsight.contains("Encore 4 journées"))
  }
}
