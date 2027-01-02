package com.journal.bienetre

import com.journal.bienetre.analytics.BiasSeverity
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ScientificBiasEngine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.data.CsvExporter
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMetadataLogic
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScientificBiasEngineTest {
  @Test
  fun computeRetrospectiveDelayHours_handlesLateNightGracePeriodAndDelayedDays() {
    val entryDate = LocalDate.of(2026, 12, 30)
    val sameEvening = ZonedDateTime.of(2026, 12, 30, 23, 50, 0, 0, ZoneOffset.UTC)
    val afterMidnightGrace = ZonedDateTime.of(2026, 12, 31, 1, 30, 0, 0, ZoneOffset.UTC)
    val twoDaysLater = ZonedDateTime.of(2027, 1, 1, 16, 0, 0, 0, ZoneOffset.UTC)

    assertEquals(0.0, ValueFormatters.computeRetrospectiveDelayHours(entryDate, sameEvening), 1e-6)
    assertEquals(0.0, ValueFormatters.computeRetrospectiveDelayHours(entryDate, afterMidnightGrace), 1e-6)
    assertEquals(36.0, ValueFormatters.computeRetrospectiveDelayHours(entryDate, twoDaysLater), 1e-6)
  }

  @Test
  fun straightliningAndSpeeding_reducesEntryQualityWeight() {
    val criteria =
      listOf(
        Criterion("c1", "Satisfaction", "Mental", "1", "5", TrackingMode.REQUIRED, 1),
        Criterion("c2", "Humeur", "Mental", "1", "5", TrackingMode.REQUIRED, 2),
        Criterion("c3", "Énergie", "Mental", "1", "5", TrackingMode.REQUIRED, 3),
        Criterion("c4", "Sommeil", "Santé", "1", "5", TrackingMode.REQUIRED, 4),
        Criterion("c5", "Alimentation", "Santé", "1", "5", TrackingMode.REQUIRED, 5),
      )

    val flatFastEntry =
      DailyEntry(
        date = "2026-12-01",
        values = mapOf("c1" to "3", "c2" to "3", "c3" to "3", "c4" to "3", "c5" to "3"),
        metadata =
          EntryMetadata(
            submittedAtEpochMs = 1_700_000_000_000L,
            activeDurationMs = 1200L,
            interactionCount = 5,
            retrospectiveDelayHours = 0.0,
            submitMinutesOfDay = 21 * 60,
          ),
      )

    val normalEntry =
      DailyEntry(
        date = "2026-12-02",
        values = mapOf("c1" to "5", "c2" to "4", "c3" to "2", "c4" to "4", "c5" to "3"),
        metadata =
          EntryMetadata(
            submittedAtEpochMs = 1_700_086_400_000L,
            activeDurationMs = 22_000L,
            interactionCount = 6,
            retrospectiveDelayHours = 0.0,
            submitMinutesOfDay = 21 * 60 + 15,
          ),
      )

    val audit = ScientificBiasEngine.auditPreliminary(criteria, listOf(flatFastEntry, normalEntry), criteria[0])
    val flatWeight = audit.entryQualityWeights["2026-12-01"]!!
    val normalWeight = audit.entryQualityWeights["2026-12-02"]!!

    assertTrue("Expected flat fast weight < 0.65, got $flatWeight", flatWeight < 0.65)
    assertEquals(1.0, normalWeight, 1e-6)
    assertEquals(1, audit.telemetry.straightlinedEntriesCount)
  }

  @Test
  fun simultaneousBackfillPairs_arePurgedFromLaggedCausalPredictors() {
    val criteria =
      listOf(
        Criterion("y", "Satisfaction", "Mental", "1", "5", TrackingMode.REQUIRED, 1),
        Criterion("z", "Sommeil", "Santé", "1", "5", TrackingMode.REQUIRED, 2),
        Criterion("x", "Sport", "Santé", "1", "5", TrackingMode.REQUIRED, 3),
      )

    // z is a genuine same-day driver of y.
    // x is completely independent of y on normal days, EXCEPT on 5 delayed backfill pairs
    // submitted 2 minutes apart where x_{t-1} and y_t artificially move together (5->5 or 1->1).
    val entries = mutableListOf<DailyEntry>()
    val start = LocalDate.of(2026, 11, 1)
    for (d in 0 until 24) {
      val date = start.plusDays(d.toLong())
      val isDelayedPairFirst = d in setOf(2, 6, 10, 14, 18)
      val isDelayedPairSecond = d in setOf(3, 7, 11, 15, 19)

      val zVal = if (d % 2 == 0) 4 else 2
      val (xVal, yVal) =
        when {
          isDelayedPairFirst -> {
            val v = if (d % 4 == 2) 5 else 1
            v to zVal
          }
          isDelayedPairSecond -> {
            val prevV = if ((d - 1) % 4 == 2) 5 else 1
            val unrelatedX = if (d % 3 == 0) 2 else 4
            unrelatedX to prevV
          }
          else -> {
            val x = listOf(2, 4, 3, 5, 1)[d % 5]
            x to zVal
          }
        }

      val submitMs =
        when {
          isDelayedPairFirst -> 1_700_000_000_000L + d * 86_400_000L
          isDelayedPairSecond -> 1_700_000_000_000L + (d - 1) * 86_400_000L + 120_000L // +2 min!
          else -> 1_700_000_000_000L + d * 86_400_000L
        }

      entries.add(
        DailyEntry(
          date = date.toString(),
          values = mapOf("x" to xVal.toString(), "y" to yVal.toString(), "z" to zVal.toString()),
          metadata =
            EntryMetadata(
              submittedAtEpochMs = submitMs,
              activeDurationMs = 15_000L,
              interactionCount = 3,
              retrospectiveDelayHours = if (isDelayedPairFirst) 18.0 else 0.0,
              submitMinutesOfDay = 20 * 60,
            ),
        )
      )
    }

    val audit = ScientificBiasEngine.auditPreliminary(criteria, entries, criteria[0])
    assertEquals(5, audit.telemetry.batchBackfilledPairsCount)
    assertTrue("2026-11-04" in audit.simultaneousBackfillDates)

    val debiasedReport =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "y",
        goal = OptimizationGoal.MAXIMIZE,
        applyBiasCorrections = true,
      )
    val rawReport =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "y",
        goal = OptimizationGoal.MAXIMIZE,
        applyBiasCorrections = false,
      )

    val debiasedLag = debiasedReport.influences.firstOrNull { it.criterion.id == "x" && it.isLagged }
    val rawLag = rawReport.influences.firstOrNull { it.criterion.id == "x" && it.isLagged }
    assertTrue("Expected raw report to pick up spurious J-1 lag from backfill", rawLag != null)
    val debiasedBeta = kotlin.math.abs(debiasedLag?.standardizedBeta ?: 0.0)
    val rawBeta = kotlin.math.abs(rawLag!!.standardizedBeta)
    assertTrue(
      "Expected debiased lagged beta ($debiasedBeta) to be smaller than raw ($rawBeta)",
      debiasedBeta < rawBeta,
    )
  }

  @Test
  fun demoDataset90Days_producesCompleteBiasAuditAndMetadataCsvRoundTrip() {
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
        applyBiasCorrections = true,
      )

    val audit = report.biasAudit!!
    assertTrue("Rigor score should be realistic (40..95), got ${audit.scientificRigorScore}", audit.scientificRigorScore in 40..95)
    assertTrue(audit.detectedBiases.isNotEmpty())
    assertTrue(audit.telemetry.batchBackfilledPairsCount >= 3)
    assertTrue(audit.telemetry.straightlinedEntriesCount >= 5)
    assertTrue(
      report.naturalLanguageParagraphs.any { it.title.contains("Rigueur", ignoreCase = true) }
    )

    // Verify default CSV excludes meta_* and includeMetadata=true includes and round-trips them
    val plainCsv = CsvExporter.generateCsv(criteria, entries, ',', includeMetadata = false)
    assertFalse(plainCsv.lines().first().contains("meta_delai_retro_h"))

    val metaCsv = CsvExporter.generateCsv(criteria, entries, ',', includeMetadata = true)
    assertTrue(metaCsv.lines().first().contains("meta_delai_retro_h"))
    val reparsed = CsvExporter.parseCsv(metaCsv, criteria)
    assertEquals(entries.size, reparsed.size)
    assertTrue(reparsed.any { it.metadata.retrospectiveDelayHours >= 10.0 })
  }

  @Test
  fun lot1_editingExistingEntry_preservesInitialParadataAndIncrementsEditCount() {
    val entryDate = LocalDate.of(2026, 12, 20)
    val initialZoned = ZonedDateTime.of(2026, 12, 20, 21, 30, 0, 0, ZoneOffset.UTC)
    val nextMorningEdit = ZonedDateTime.of(2026, 12, 21, 9, 15, 0, 0, ZoneOffset.UTC)

    val initialMeta =
      EntryMetadataLogic.buildMetadataForSave(
        selectedDate = entryDate,
        nowZoned = initialZoned,
        existingEntry = null,
        sessionActiveDurationMs = 24_000L,
        sessionInteractionCount = 8,
        normalizedValuesCount = 6,
        isEffectiveOrderRandomized = true,
        sessionPassiveSensorCount = 1,
        resolvedMode = EntryMode.EXPRESS,
        isAtypical = false,
      )
    val existing =
      DailyEntry(
        date = entryDate.toString(),
        values = mapOf("satisfaction" to "4"),
        metadata = initialMeta,
      )

    val editedMeta =
      EntryMetadataLogic.buildMetadataForSave(
        selectedDate = entryDate,
        nowZoned = nextMorningEdit,
        existingEntry = existing,
        sessionActiveDurationMs = 500L, // quick morning note edit
        sessionInteractionCount = 1,
        normalizedValuesCount = 6,
        isEffectiveOrderRandomized = false,
        sessionPassiveSensorCount = 0,
        resolvedMode = EntryMode.FULL,
        isAtypical = true,
      )

    assertEquals(initialMeta.submittedAtEpochMs, editedMeta.submittedAtEpochMs)
    assertEquals(21 * 60 + 30, editedMeta.submitMinutesOfDay)
    assertEquals(24_000L, editedMeta.activeDurationMs)
    assertEquals(8, editedMeta.interactionCount)
    assertEquals(EntryMode.EXPRESS, editedMeta.entryMode)
    assertEquals(0.0, editedMeta.retrospectiveDelayHours, 1e-6)
    assertTrue(editedMeta.orderCounterbalanced)
    assertEquals(1, editedMeta.editCount)
    assertEquals(1, editedMeta.passiveSensorCount)
    assertTrue(editedMeta.isAtypical)
  }

  @Test
  fun lot1_explicitUnknownMarker_isExcludedFromMnarMissingnessAndRoundTripsCsvAsNA() {
    val criteria =
      listOf(
        DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }.copy(trackingMode = TrackingMode.REQUIRED),
        DefaultCriteriaCatalog.all.first { it.id == "satisfaction_travail" }.copy(trackingMode = TrackingMode.OPTIONAL),
      )

    val start = LocalDate.of(2026, 11, 1)
    // On weekends (score 5/5) the user marks satisfaction_travail as "?" (explicit N/A: no work!).
    // On weekdays (score 2/5) the user rates satisfaction_travail = 3.
    // Because "?" is MCAR (not MNAR), Detector 6 informative_missingness must NOT fire!
    val entriesWithExplicitNA =
      (0 until 14).map { d ->
        val isSundayOrSat = d % 7 >= 5
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "satisfaction" to if (isSundayOrSat) "5" else "2",
              "satisfaction_travail" to if (isSundayOrSat) ValueFormatters.UNKNOWN_VALUE_MARKER else "3",
            ),
          metadata = EntryMetadata(isAtypical = d == 0),
        )
      }

    val auditExplicit = ScientificBiasEngine.auditPreliminary(criteria, entriesWithExplicitNA, criteria[0])
    assertFalse(
      "Explicit '?' N/A must NOT trigger informative_missingness",
      "satisfaction_travail" in auditExplicit.informativeMissingCriteriaIds,
    )

    // Contrast: leaving it blank (omission) on the exact same days DOES trigger informative_missingness
    val entriesWithOmission =
      entriesWithExplicitNA.map { e ->
        if (e.values["satisfaction_travail"] == ValueFormatters.UNKNOWN_VALUE_MARKER) {
          e.copy(values = e.values - "satisfaction_travail")
        } else e
      }
    val auditOmission = ScientificBiasEngine.auditPreliminary(criteria, entriesWithOmission, criteria[0])
    assertTrue(
      "Blank MNAR omissions must still trigger informative_missingness",
      "satisfaction_travail" in auditOmission.informativeMissingCriteriaIds,
    )

    // CSV export: plain CSV turns "?" into empty cell; paradata CSV turns "?" into "NA" & exports meta_journee_atypique
    val plainCsv = CsvExporter.generateCsv(criteria, entriesWithExplicitNA, ',', includeMetadata = false)
    assertFalse("Plain CSV must not leak raw '?'", plainCsv.contains(",?,"))

    val metaCsv = CsvExporter.generateCsv(criteria, entriesWithExplicitNA, ',', includeMetadata = true)
    assertTrue(metaCsv.lines().first().contains("meta_journee_atypique"))
    assertTrue("Paradata CSV should export '?' as NA", metaCsv.contains(",NA,"))

    val reparsed = CsvExporter.parseCsv(metaCsv, criteria)
    assertEquals(entriesWithExplicitNA.size, reparsed.size)
    assertEquals(ValueFormatters.UNKNOWN_VALUE_MARKER, reparsed[5].values["satisfaction_travail"])
    assertTrue(reparsed[0].metadata.isAtypical)
    assertFalse(reparsed[1].metadata.isAtypical)
  }
}
