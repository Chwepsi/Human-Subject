package com.journal.bienetre

import com.journal.bienetre.analytics.EffectShape
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ReliabilityTier
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabularAnalyticsAndNlgTest {
  @Test
  fun demoDataset90Days_producesHighReliabilityArchetypesInfluencesAndNlg() {
    val entries = DemoDataGenerator.generate90Days(LocalDate.of(2026, 12, 31))
    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        val demoMode = DemoDataGenerator.trackingModesForDemo[c.id]
        if (demoMode != null) c.copy(trackingMode = demoMode) else c
      }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "satisfaction",
        goal = OptimizationGoal.MAXIMIZE,
      )

    assertEquals(ReliabilityTier.HIGH, report.reliability)
    assertEquals(90, report.sampleSize)
    assertTrue("Expected R^2 >= 0.40 but was ${report.rSquared}", report.rSquared >= 0.40)
    assertTrue(report.influences.isNotEmpty())
    val totalPct = report.influences.sumOf { it.influencePercent }
    assertEquals(100.0, totalPct, 1e-4)

    assertTrue(report.archetypes.isNotEmpty())
    assertTrue(report.archetypes.first().isModelOptimal)
    assertTrue(report.naturalLanguageParagraphs.size >= 3)
    assertTrue(
      report.naturalLanguageParagraphs.any { it.title.contains("Tendance", ignoreCase = true) }
    )
  }

  @Test
  fun regression_detectsSweetSpotLaggedEffectAndDetrendsLinearDrift() {
    val criteria =
      listOf(
        Criterion("target", "Énergie", "Cat", "1", "5", TrackingMode.REQUIRED, 1),
        Criterion(
          "sleep_dur",
          "Durée sommeil",
          "Cat",
          "Court",
          "Long",
          TrackingMode.REQUIRED,
          2,
          valueType = CriterionValueType.DURATION,
        ),
        Criterion(
          "late_caff",
          "Caféine tardive",
          "Cat",
          "Non",
          "Oui",
          TrackingMode.OPTIONAL,
          3,
          valueType = CriterionValueType.BOOLEAN,
        ),
        Criterion(
          "drift_noise",
          "Critère dérive",
          "Cat",
          "0",
          "100",
          TrackingMode.OPTIONAL,
          4,
          valueType = CriterionValueType.NUMBER,
        ),
      )

    val rng = Random(7)
    val startDate = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    var prevCaff = false

    for (day in 0 until 60) {
      val sleepHours = 5.2 + (day % 10) * 0.48 + rng.nextDouble(-0.1, 0.1) // 5.2h .. 9.5h
      val sleepMins = (sleepHours * 60.0).roundToInt()
      val caff = (day % 3 == 0)

      // True data-generating process: quadratic peak at 7.5h + J-1 caffeine penalty + upward drift
      val targetFloat =
        3.6 - 0.55 * (sleepHours - 7.5) * (sleepHours - 7.5) - (if (prevCaff) 1.1 else 0.0) +
          0.025 * day + rng.nextDouble(-0.08, 0.08)
      val targetScore = targetFloat.roundToInt().coerceIn(1, 5)

      entries.add(
        DailyEntry(
          date = startDate.plusDays(day.toLong()).toString(),
          values =
            mapOf(
              "target" to targetScore.toString(),
              "sleep_dur" to ValueFormatters.minutesToHhMm(sleepMins),
              "late_caff" to if (caff) "1" else "0",
              // Pure monotonic drift unrelated to target except shared trend
              "drift_noise" to (10 + day * 2).toString(),
            ),
        )
      )
      prevCaff = caff
    }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "target",
        goal = OptimizationGoal.MAXIMIZE,
      )

    val sleepFactor = report.influences.firstOrNull { it.criterion.id == "sleep_dur" && !it.isLagged }
    assertTrue("Expected sleep_dur factor in influences", sleepFactor != null)
    assertEquals(EffectShape.SWEET_SPOT, sleepFactor!!.shape)

    val lagCaff = report.influences.firstOrNull { it.criterion.id == "late_caff" && it.isLagged }
    assertTrue("Expected lagged J-1 late_caff factor", lagCaff != null)
    assertTrue("Expected negative effect of J-1 caffeine", lagCaff!!.standardizedBeta < -0.1)

    val driftFactor = report.influences.firstOrNull { it.criterion.id == "drift_noise" }
    val driftPct = driftFactor?.influencePercent ?: 0.0
    assertTrue(
      "Expected detrended noise influence to stay smaller than real drivers, got $driftPct%",
      driftPct < sleepFactor.influencePercent,
    )
  }

  @Test
  fun insufficientData_returnsHelpfulGuidanceWithoutCrash() {
    val entries =
      listOf(
        DailyEntry("2026-12-29", mapOf("satisfaction" to "4", "sommeil" to "4")),
        DailyEntry("2026-12-30", mapOf("satisfaction" to "3", "sommeil" to "2")),
      )
    val report =
      TabularAnalyticsEngine.analyze(
        criteria = DefaultCriteriaCatalog.all,
        entries = entries,
        targetCriterionId = "satisfaction",
      )
    assertEquals(ReliabilityTier.INSUFFICIENT, report.reliability)
    assertTrue(report.naturalLanguageParagraphs.isNotEmpty())
  }
}
