package com.journal.bienetre

import com.journal.bienetre.analytics.HabitEvolutionEngine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.DerivedUiStateCalculator
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.Sprint2RegularityLogic
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.TrackingMode
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot2UxAndEvolutionTest {

  private fun optCrit(id: String, sortOrder: Int): Criterion =
    Criterion(
      id = id,
      label = id,
      category = "Test",
      lowLabel = "Bas",
      highLabel = "Haut",
      trackingMode = TrackingMode.OPTIONAL,
      sortOrder = sortOrder,
      valueType = CriterionValueType.BOOLEAN,
      causalRole = CausalRole.LEVER,
    )

  // --- #5: Planned Missingness ---

  @Test
  fun plannedMissingness_requiresAtLeastFourOptional_andBalancesCoverageOver14Days() {
    val startDate = LocalDate.of(2027, 1, 1)

    // With 3 optional criteria, rotation stays inactive even if switch is enabled
    val threeOpt = (1..3).map { optCrit("opt_$it", it) }
    val bundle3 =
      DerivedUiStateCalculator.computeOrderedListsWithRotation(
        criteria = threeOpt,
        selectedDate = startDate,
        antiBiasEnabled = false,
        frozenOrderIds = emptyList(),
        plannedMissingnessEnabled = true,
      )
    assertEquals(3, bundle3.optionalVisible.size)
    assertTrue(bundle3.optionalHidden.isEmpty())

    // With 4 optional criteria (28 picks over 14 days -> exact 7 each)
    val fourOpt = (1..4).map { optCrit("opt_$it", it) }
    val counts4 = HashMap<String, Int>()
    for (d in 0L until 14L) {
      val date = startDate.plusDays(d)
      val bundle =
        DerivedUiStateCalculator.computeOrderedListsWithRotation(
          criteria = fourOpt,
          selectedDate = date,
          antiBiasEnabled = false,
          frozenOrderIds = emptyList(),
          plannedMissingnessEnabled = true,
        )
      assertEquals(2, bundle.optionalVisible.size)
      assertEquals(2, bundle.optionalHidden.size)
      assertEquals(2, bundle.optionalVisible.map { it.id }.toSet().size)
      bundle.optionalVisible.forEach { counts4[it.id] = (counts4[it.id] ?: 0) + 1 }
    }
    assertEquals(setOf(7), counts4.values.toSet())

    // With 7 optional criteria (28 picks over 14 days -> exact 4 each)
    val sevenOpt = (1..7).map { optCrit("opt_$it", it) }
    val counts7 = HashMap<String, Int>()
    for (d in 0L until 14L) {
      val date = startDate.plusDays(d)
      val bundle =
        DerivedUiStateCalculator.computeOrderedListsWithRotation(
          criteria = sevenOpt,
          selectedDate = date,
          antiBiasEnabled = false,
          frozenOrderIds = emptyList(),
          plannedMissingnessEnabled = true,
        )
      assertEquals(2, bundle.optionalVisible.size)
      assertEquals(5, bundle.optionalHidden.size)
      bundle.optionalVisible.forEach { counts7[it.id] = (counts7[it.id] ?: 0) + 1 }
    }
    assertEquals(setOf(4), counts7.values.toSet())

    // With 5 optional criteria -> max count - min count <= 1
    val fiveOpt = (1..5).map { optCrit("opt_$it", it) }
    val counts5 = HashMap<String, Int>()
    for (d in 0L until 14L) {
      val picked =
        DerivedUiStateCalculator.selectPlannedMissingnessIdsForDate(
          canonicalOptionalIds = fiveOpt.map { it.id },
          date = startDate.plusDays(d),
        )
      assertEquals(2, picked.size)
      picked.forEach { counts5[it] = (counts5[it] ?: 0) + 1 }
    }
    assertTrue(counts5.values.max() - counts5.values.min() <= 1)

    // Passive / already filled optional criteria are ALWAYS kept visible
    val bundleWithPassive =
      DerivedUiStateCalculator.computeOrderedListsWithRotation(
        criteria = sevenOpt,
        selectedDate = startDate,
        antiBiasEnabled = false,
        frozenOrderIds = emptyList(),
        plannedMissingnessEnabled = true,
        passiveOrFilledOptionalIds = setOf("opt_1", "opt_2", "opt_3"),
      )
    val visibleIds = bundleWithPassive.optionalVisible.map { it.id }.toSet()
    assertTrue(setOf("opt_1", "opt_2", "opt_3").all { it in visibleIds })
    assertEquals(7, bundleWithPassive.optionalVisible.size + bundleWithPassive.optionalHidden.size)
  }

  // --- #6: Multi-criteria calendar, HabitEvolutionEngine & Milestones ---

  @Test
  fun multiCriteriaCalendar_supportsBooleanAndPersonalQuintilesWithCircularTime() {
    val ym = YearMonth.of(2027, 1)
    val today = LocalDate.of(2027, 1, 15)
    val boolCrit = DefaultCriteriaCatalog.all.first { it.id == "cafeine_tardive" }
    val durCrit = DefaultCriteriaCatalog.all.first { it.id == "duree_sommeil" }
    val bedCrit = DefaultCriteriaCatalog.all.first { it.id == "heure_coucher" }

    val entries =
      mapOf(
        "2027-01-01" to DailyEntry("2027-01-01", mapOf("cafeine_tardive" to "1", "duree_sommeil" to "05:30", "heure_coucher" to "22:00")),
        "2027-01-02" to DailyEntry("2027-01-02", mapOf("cafeine_tardive" to "0", "duree_sommeil" to "06:30", "heure_coucher" to "22:45")),
        "2027-01-03" to DailyEntry("2027-01-03", mapOf("cafeine_tardive" to "1", "duree_sommeil" to "07:15", "heure_coucher" to "23:15")),
        "2027-01-04" to DailyEntry("2027-01-04", mapOf("cafeine_tardive" to "0", "duree_sommeil" to "08:00", "heure_coucher" to "00:00")),
        "2027-01-05" to DailyEntry("2027-01-05", mapOf("cafeine_tardive" to "0", "duree_sommeil" to "09:00", "heure_coucher" to "01:00")),
      )

    // Boolean cells
    val boolCells =
      Sprint2RegularityLogic.buildMonthCalendarCells(
        yearMonth = ym,
        entriesByDate = entries,
        draftsByDate = emptyMap(),
        today = today,
        outcomeCriterionId = boolCrit.id,
        selectedCriterion = boolCrit,
      ).filterNotNull()
    assertEquals(true, boolCells[0].booleanValue)
    assertEquals(false, boolCells[1].booleanValue)
    assertNull(boolCells[0].displayColorLevel)

    // Duration quintiles: 5h30 < 6h30 < 7h15 < 8h00 < 9h00 -> ascending 1..5
    val durCells =
      Sprint2RegularityLogic.buildMonthCalendarCells(
        yearMonth = ym,
        entriesByDate = entries,
        draftsByDate = emptyMap(),
        today = today,
        outcomeCriterionId = durCrit.id,
        selectedCriterion = durCrit,
      ).filterNotNull()
    assertEquals(1, durCells[0].displayColorLevel)
    assertEquals(5, durCells[4].displayColorLevel)
    assertTrue(durCells[0].displayColorLevel!! < durCells[4].displayColorLevel!!)

    // Circular bedtime quintiles: 22:00 earliest (level 1), 01:00 latest (level 5)
    val bedCells =
      Sprint2RegularityLogic.buildMonthCalendarCells(
        yearMonth = ym,
        entriesByDate = entries,
        draftsByDate = emptyMap(),
        today = today,
        outcomeCriterionId = bedCrit.id,
        selectedCriterion = bedCrit,
      ).filterNotNull()
    assertEquals(1, bedCells[0].displayColorLevel)
    assertEquals(5, bedCells[4].displayColorLevel)
  }

  @Test
  fun habitEvolutionEngine_detectsRegimeShiftWithAssociatedTargetDelta_andComputesMilestoneIts() {
    val start = LocalDate.of(2026, 10, 1)
    val caffeineCrit =
      DefaultCriteriaCatalog.all.first { it.id == "cafeine_tardive" }.copy(trackingMode = TrackingMode.OPTIONAL)
    val sleepCrit =
      DefaultCriteriaCatalog.all.first { it.id == "sommeil" }.copy(trackingMode = TrackingMode.REQUIRED)
    val satCrit =
      DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }.copy(trackingMode = TrackingMode.REQUIRED)
    val criteria = listOf(satCrit, sleepCrit, caffeineCrit)

    // 50 days: days 0..24 have high late caffeine (76%) & lower sleep (~2.8),
    // days 25..49 drop late caffeine to 8% & sleep rises (~3.9).
    val entries =
      (0 until 50).map { i ->
        val date = start.plusDays(i.toLong())
        val isPost = i >= 25
        val hadCaffeine = if (!isPost) (i % 4 != 0) else (i == 30 || i == 42)
        val sleepScore =
          if (!isPost) (if (i % 3 == 0) 2 else 3)
          else (if (i % 4 == 0) 3 else 4)
        val satScore = if (!isPost) 3 else 4
        DailyEntry(
          date = date.toString(),
          values =
            mapOf(
              "cafeine_tardive" to if (hadCaffeine) "1" else "0",
              "sommeil" to sleepScore.toString(),
              "satisfaction" to satScore.toString(),
            ),
        )
      }

    val milestoneDate = start.plusDays(25).toString()
    val milestones = listOf(LifeMilestone(date = milestoneDate, title = "Arrêt caféine après 15h"))

    val report =
      HabitEvolutionEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterion = sleepCrit,
        milestones = milestones,
      )

    assertTrue(report.habitSummaries.any { it.criterion.id == "cafeine_tardive" })
    assertTrue("Expected a detected change-point on cafeine_tardive", report.changePoints.isNotEmpty())
    val cp = report.changePoints.first { it.criterion.id == "cafeine_tardive" }
    val detectedDate = LocalDate.parse(cp.changeDate)
    val expectedDate = start.plusDays(25)
    assertTrue(
      "Detected change date $detectedDate should be close to $expectedDate",
      abs(java.time.temporal.ChronoUnit.DAYS.between(expectedDate, detectedDate)) <= 3L,
    )
    assertTrue(cp.beforeMean > 0.6)
    assertTrue(cp.afterMean < 0.2)
    assertNotNull(cp.associatedTargetDelta)
    assertTrue(cp.associatedTargetDelta!! > 0.5)
    assertTrue(cp.isRecent)
    assertTrue(cp.summaryFr.contains("Changement détecté"))
    assertTrue(cp.summaryFr.contains("associé à"))

    // Milestone Before/After + ITS level shift
    assertEquals(1, report.milestoneImpacts.size)
    val msImpact = report.milestoneImpacts.first()
    assertTrue(msImpact.beforeDays >= 10 && msImpact.afterDays >= 10)
    assertNotNull(msImpact.deltaValue)
    assertTrue(msImpact.deltaValue!! > 0.5)
    assertNotNull(msImpact.levelShiftIts)
    assertTrue(msImpact.summaryFr.contains("Arrêt caféine après 15h"))

    // PlainAnalysisSummary surfaces recentChangePointLine while preserving 3 sentences
    val fullReport =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = sleepCrit.id,
        milestones = milestones,
      )
    val plain = Sprint3ZeroFrictionLogic.buildPlainAnalysisSummary(fullReport)
    assertEquals(3, plain.sentences.size)
    assertNotNull(plain.recentChangePointLine)
  }

  @Test
  fun habitEvolutionEngine_ignoresStationaryHabitWithoutFalseChangePoint() {
    val start = LocalDate.of(2026, 10, 1)
    val caffeineCrit =
      DefaultCriteriaCatalog.all.first { it.id == "cafeine_tardive" }.copy(trackingMode = TrackingMode.OPTIONAL)
    val satCrit =
      DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }.copy(trackingMode = TrackingMode.REQUIRED)
    // Strictly alternating 0, 1, 0, 1... -> zero regime shift
    val entries =
      (0 until 40).map { i ->
        DailyEntry(
          date = start.plusDays(i.toLong()).toString(),
          values =
            mapOf(
              "cafeine_tardive" to (i % 2).toString(),
              "satisfaction" to (3 + (i % 2)).toString(),
            ),
        )
      }
    val report = HabitEvolutionEngine.analyze(listOf(satCrit, caffeineCrit), entries, satCrit)
    assertTrue("Stationary habit must not fire a false change-point", report.changePoints.isEmpty())
  }

  // --- #8: Anti-bias order without breaking muscle memory & entryMode control ---

  @Test
  fun antiBiasOrdering_putsFactualFirst_alternatesBlocksInListMode_andShufflesInExpressMode() {
    val sat = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" } // OUTCOME, SCALE_5
    val energie = DefaultCriteriaCatalog.all.first { it.id == "energie" } // MEDIATOR, SCALE_5
    val serenite = DefaultCriteriaCatalog.all.first { it.id == "serenite" } // MEDIATOR, SCALE_5
    val sleepDur = DefaultCriteriaCatalog.all.first { it.id == "duree_sommeil" } // LEVER, DURATION
    val sportDur = DefaultCriteriaCatalog.all.first { it.id == "duree_sport" } // LEVER, DURATION
    val list = listOf(sat, energie, serenite, sleepDur, sportDur)

    val evenDay = LocalDate.ofEpochDay(20000) // even
    val oddDay = LocalDate.ofEpochDay(20001) // odd

    // Default (antiBias = false, List mode): factual first -> mediators -> outcome (stable!)
    val defEven = DailyFormFlowLogic.computeOrderedCriteria(list, evenDay, antiBiasEnabled = false, frozenOrderIds = emptyList())
    val defOdd = DailyFormFlowLogic.computeOrderedCriteria(list, oddDay, antiBiasEnabled = false, frozenOrderIds = emptyList())
    assertEquals(listOf("duree_sommeil", "duree_sport", "energie", "serenite", "satisfaction"), defEven.map { it.id })
    assertEquals(defEven.map { it.id }, defOdd.map { it.id })

    // List mode with antiBias = true: factual first, then gentle block alternation (even: Outcome -> Mediators; odd: Mediators -> Outcome)
    val abEven = DailyFormFlowLogic.computeOrderedCriteria(list, evenDay, antiBiasEnabled = true, frozenOrderIds = emptyList())
    val abOdd = DailyFormFlowLogic.computeOrderedCriteria(list, oddDay, antiBiasEnabled = true, frozenOrderIds = emptyList())
    assertEquals(listOf("duree_sommeil", "duree_sport", "satisfaction", "energie", "serenite"), abEven.map { it.id })
    assertEquals(listOf("duree_sommeil", "duree_sport", "energie", "serenite", "satisfaction"), abOdd.map { it.id })

    // Express mode: factual first, full deterministic shuffle of subjective scales by default
    val expA = DailyFormFlowLogic.computeExpressOrderedCriteria(list, evenDay)
    val expB = DailyFormFlowLogic.computeExpressOrderedCriteria(list, evenDay)
    assertEquals(expA.map { it.id }, expB.map { it.id })
    assertEquals(listOf("duree_sommeil", "duree_sport"), expA.take(2).map { it.id })
    // Across 15 days in Express mode, subjective scales should produce > 2 distinct orderings
    val expressSubjectiveOrders =
      (0L until 15L)
        .map { d -> DailyFormFlowLogic.computeExpressOrderedCriteria(list, evenDay.plusDays(d)).drop(2).map { it.id } }
        .toSet()
    assertTrue("Express mode should rotate subjective scales across days", expressSubjectiveOrders.size >= 3)
  }

  @Test
  fun entryModeWidgetControl_activatesAt15PercentThresholdAndStabilizesRegression() {
    val start = LocalDate.of(2026, 9, 1)
    val rng = Random(123)
    val sat = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }.copy(trackingMode = TrackingMode.REQUIRED)
    val sport = DefaultCriteriaCatalog.all.first { it.id == "duree_sport" }.copy(trackingMode = TrackingMode.REQUIRED)
    val criteria = listOf(sat, sport)

    // 40 days, 30% entered via WIDGET with a systematic mode shift +0.8, sport positively drives satisfaction
    val entries =
      (0 until 40).map { i ->
        val date = start.plusDays(i.toLong())
        val isWidget = i % 3 == 0 // ~33% >= 15%
        val sportMins = if (i % 2 == 0) 60 else 0
        val score =
          (2.6 + (if (sportMins > 0) 1.2 else 0.0) + (if (isWidget) 0.7 else 0.0) + rng.nextDouble(-0.2, 0.2))
            .roundToInt()
            .coerceIn(1, 5)
        DailyEntry(
          date = date.toString(),
          values =
            mapOf(
              "satisfaction" to score.toString(),
              "duree_sport" to if (sportMins > 0) "01:00" else "00:00",
            ),
          metadata =
            EntryMetadata(
              submittedAtEpochMs = 1700000000000L + i * 86_400_000L,
              activeDurationMs = 12_000L,
              interactionCount = 4,
              submitMinutesOfDay = 21 * 60,
              entryMode = if (isWidget) EntryMode.WIDGET else EntryMode.FULL,
            ),
        )
      }

    val report = TabularAnalyticsEngine.analyze(criteria, entries, "satisfaction", applyBiasCorrections = true)
    assertTrue(report.sampleSize == 40)
    assertTrue(report.influences.any { it.criterion.id == "duree_sport" && it.standardizedBeta > 0.0 })
    // ctrl_entry_mode_widget is an internal control covariate and must never leak into actionable influences
    assertTrue(report.influences.none { it.featureKey == "ctrl_entry_mode_widget" })
  }

  // --- #9: Visible micro-anchors & serene adaptive closure ---

  @Test
  fun microAnchorsAndSoberClosure_coverAllScale5CriteriaAndProtectLowScoreOrActiveNOf1() {
    for (crit in DefaultCriteriaCatalog.all.filter { it.valueType == CriterionValueType.SCALE_5 }) {
      for (score in 1..5) {
        val micro = SurveyScienceCatalog.shortScaleAnchorFor(crit, score)
        assertTrue("Blank micro-anchor for ${crit.id} score $score", micro.isNotBlank())
        val wordCount = micro.split(Regex("\\s+")).size
        assertTrue("Micro-anchor '$micro' for ${crit.id} score $score should be 1-2 words", wordCount in 1..2)
      }
    }

    val sat = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }
    // Low score <= 2/5 triggers sober closure
    assertTrue(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "1", hasActiveExperiment = false))
    assertTrue(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "2", hasActiveExperiment = false))
    // Active N-of-1 experiment triggers sober closure even on a 5/5 day
    assertTrue(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "5", hasActiveExperiment = true))
    // Normal day (>= 3/5 and no active experiment) shows normal closure
    assertFalse(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "3", hasActiveExperiment = false))
    assertFalse(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "4", hasActiveExperiment = false))
    assertFalse(Sprint2RegularityLogic.shouldUseSoberClosure(sat, "5", hasActiveExperiment = false))
  }
}
