package com.journal.bienetre

import com.journal.bienetre.analytics.CommentLexicalSignal
import com.journal.bienetre.analytics.ResidualSurpriseReport
import com.journal.bienetre.analytics.ScientificBiasEngine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.data.CsvExporter
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.EntryMode
import com.journal.bienetre.model.Sprint3ZeroFrictionLogic
import com.journal.bienetre.model.TrackingMode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Sprint3UxLogicTest {

  @Test
  fun entryMode_wireRoundTrip_csvParadata_andBiasAuditRecognition() {
    assertEquals(EntryMode.FULL, EntryMode.fromWire(null))
    assertEquals(EntryMode.FULL, EntryMode.fromWire("unknown"))
    assertEquals(EntryMode.EXPRESS, EntryMode.fromWire("express"))
    assertEquals(EntryMode.WIDGET, EntryMode.fromWire("WIDGET"))

    val criteria = DefaultCriteriaCatalog.all.filter { it.id in setOf("satisfaction", "humeur") }
    val entry =
      DailyEntry(
        date = "2027-01-01",
        values = mapOf("satisfaction" to "4", "humeur" to "4"),
        comment = "Belle journée",
        metadata =
          EntryMetadata(
            submittedAtEpochMs = 1700000000000L,
            activeDurationMs = 8_000L,
            interactionCount = 5,
            editCount = 0,
            retrospectiveDelayHours = 0.0,
            submitMinutesOfDay = 21 * 60 + 30,
            orderCounterbalanced = false,
            passiveSensorCount = 0,
            entryMode = EntryMode.EXPRESS,
          ),
      )
    val csv = CsvExporter.generateCsv(criteria, listOf(entry), delimiter = ',', includeMetadata = true)
    assertTrue(csv.contains("meta_mode_saisie"))
    assertTrue(csv.contains("express"))

    val parsed = CsvExporter.parseCsv(csv, criteria)
    assertEquals(1, parsed.size)
    assertEquals(EntryMode.EXPRESS, parsed.first().metadata.entryMode)

    // Verify ScientificBiasEngine recognizes express/widget entries cleanly
    val entries =
      (0 until 6).map { offset ->
        DailyEntry(
          date = LocalDate.of(2027, 1, 1).minusDays(offset.toLong()).toString(),
          values = mapOf("satisfaction" to ((offset % 3) + 3).toString(), "humeur" to ((offset % 4) + 2).toString()),
          metadata =
            EntryMetadata(
              submittedAtEpochMs = 1700000000000L,
              activeDurationMs = 6_000L,
              interactionCount = 2,
              entryMode = if (offset % 2 == 0) EntryMode.EXPRESS else EntryMode.WIDGET,
            ),
        )
      }
    val satCrit = criteria.first { it.id == "satisfaction" }
    val audit = ScientificBiasEngine.auditPreliminary(criteria, entries, satCrit)
    val speedingBias = audit.detectedBiases.firstOrNull { it.id == "speeding_straightlining" }
    assertNotNull(speedingBias)
    assertTrue(speedingBias!!.evidenceText.contains("mode express/widget"))
  }

  @Test
  fun expressiveScale_providesEmojisAndShortLabels() {
    assertEquals("😞", Sprint3ZeroFrictionLogic.scaleEmoji(1))
    assertEquals("🙁", Sprint3ZeroFrictionLogic.scaleEmoji(2))
    assertEquals("😐", Sprint3ZeroFrictionLogic.scaleEmoji(3))
    assertEquals("🙂", Sprint3ZeroFrictionLogic.scaleEmoji(4))
    assertEquals("😄", Sprint3ZeroFrictionLogic.scaleEmoji(5))
    assertEquals("Excellent", Sprint3ZeroFrictionLogic.scaleShortLabel(5))
  }

  @Test
  fun objectiveQuickFill_computesYesterdayAndHabitual_andNeverFillsSubjectiveScales() {
    val today = LocalDate.of(2027, 1, 15)

    // Scientific safeguard: SCALE_5 and BOOLEAN must NEVER get quick-fill chips
    val scaleCrit = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }
    val boolCrit = DefaultCriteriaCatalog.all.first { it.id == "cafeine_tardive" }
    val timeCrit = DefaultCriteriaCatalog.all.first { it.id == "heure_coucher" }
    val durCrit = DefaultCriteriaCatalog.all.first { it.id == "duree_sommeil" }
    val numCrit = DefaultCriteriaCatalog.all.first { it.id == "pas" }
    val textCrit = DefaultCriteriaCatalog.all.first { it.id == "contexte_journee" }

    val entries =
      mapOf(
        today.minusDays(1).toString() to
          DailyEntry(
            date = today.minusDays(1).toString(),
            values =
              mapOf(
                "satisfaction" to "5",
                "cafeine_tardive" to "1",
                "heure_coucher" to "00:15",
                "duree_sommeil" to "06:30",
                "pas" to "9200",
                "contexte_journee" to "Sport",
              ),
          ),
        today.minusDays(2).toString() to
          DailyEntry(
            date = today.minusDays(2).toString(),
            values =
              mapOf(
                "heure_coucher" to "23:15",
                "duree_sommeil" to "07:30",
                "pas" to "7000",
                "contexte_journee" to "Travail",
              ),
          ),
        today.minusDays(3).toString() to
          DailyEntry(
            date = today.minusDays(3).toString(),
            values =
              mapOf(
                "heure_coucher" to "23:15",
                "duree_sommeil" to "07:30",
                "pas" to "7000",
                "contexte_journee" to "Travail",
              ),
          ),
      )

    val scaleHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(scaleCrit, today, entries)
    assertNull(scaleHints.yesterday)
    assertNull(scaleHints.habitual)

    val boolHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(boolCrit, today, entries)
    assertNull(boolHints.yesterday)
    assertNull(boolHints.habitual)

    val timeHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(timeCrit, today, entries)
    assertEquals("00:15", timeHints.yesterday?.rawValue)
    assertTrue(timeHints.yesterday?.label?.startsWith("Comme hier") == true)
    assertEquals("23:15", timeHints.habitual?.rawValue)
    assertTrue(timeHints.habitual?.label?.startsWith("Habituel") == true)

    val durHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(durCrit, today, entries)
    assertEquals("06:30", durHints.yesterday?.rawValue)
    assertEquals("07:30", durHints.habitual?.rawValue)

    val numHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(numCrit, today, entries)
    assertEquals("9200", numHints.yesterday?.rawValue)
    assertEquals("7000", numHints.habitual?.rawValue)

    val textHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(textCrit, today, entries)
    assertEquals("Sport", textHints.yesterday?.rawValue)
    assertEquals("Travail", textHints.habitual?.rawValue)

    // Deduplication when yesterday == habitual
    val sameEntries =
      mapOf(
        today.minusDays(1).toString() to
          DailyEntry(date = today.minusDays(1).toString(), values = mapOf("pas" to "8000")),
        today.minusDays(2).toString() to
          DailyEntry(date = today.minusDays(2).toString(), values = mapOf("pas" to "8000")),
      )
    val dedupHints = Sprint3ZeroFrictionLogic.computeObjectiveQuickFill(numCrit, today, sameEntries)
    assertEquals("8000", dedupHints.yesterday?.rawValue)
    assertNull(dedupHints.habitual)
  }

  @Test
  fun quickNoteTags_prioritizesLexicalSignals_andDeduplicatesAppends() {
    val signal =
      CommentLexicalSignal(
        term = "rando",
        logOddsResidualScore = 1.8,
        occurrenceCount = 4,
        meanResidualZ = 1.2,
        isPositive = true,
        sampleExcerpts = listOf("Super rando"),
        suggestedCriterionLabel = "Rando",
        suggestedValueType = CriterionValueType.BOOLEAN,
      )
    val surpriseReport =
      ResidualSurpriseReport(
        positiveSurprises = emptyList(),
        negativeSurprises = emptyList(),
        positiveSignals = listOf(signal),
        negativeSignals = emptyList(),
        analyzedCommentCount = 10,
      )
    val entries =
      listOf(
        DailyEntry("2027-01-01", emptyMap(), comment = "Réunion longue et café"),
        DailyEntry("2027-01-02", emptyMap(), comment = "Réunion matin"),
      )

    val tags =
      Sprint3ZeroFrictionLogic.extractQuickNoteTags(
        entries = entries,
        surpriseReport = surpriseReport,
        criteria = DefaultCriteriaCatalog.all,
        maxTags = 6,
      )
    assertEquals(6, tags.size)
    assertEquals("Rando", tags.first())
    assertTrue(tags.any { it.equals("Reunion", ignoreCase = true) || it.equals("Réunion", ignoreCase = true) })

    val note1 = Sprint3ZeroFrictionLogic.appendQuickTagToNote("", "Sport")
    assertEquals("Sport", note1)
    val note2 = Sprint3ZeroFrictionLogic.appendQuickTagToNote(note1, "Amis")
    assertEquals("Sport, Amis", note2)
    // Duplicate (even with different case/accents) must be ignored
    val note3 = Sprint3ZeroFrictionLogic.appendQuickTagToNote(note2, "sport")
    assertEquals("Sport, Amis", note3)
    assertTrue(Sprint3ZeroFrictionLogic.isQuickTagPresent(note2, "amis"))
  }

  @Test
  fun plainAnalysisSummary_generatesThreeJargonFreeSentencesAndChallenge() {
    val demoEntries = DemoDataGenerator.generate90Days(LocalDate.of(2026, 12, 31))
    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        DemoDataGenerator.trackingModesForDemo[c.id]?.let { c.copy(trackingMode = it) } ?: c
      }
    val report = TabularAnalyticsEngine.analyze(criteria, demoEntries, "satisfaction")
    val summary = Sprint3ZeroFrictionLogic.buildPlainAnalysisSummary(report)

    assertEquals(3, summary.sentences.size)
    summary.sentences.forEach { sentence ->
      assertTrue(sentence.isNotBlank())
      assertFalse("Must not contain R² jargon: $sentence", sentence.contains("R²"))
      assertFalse("Must not contain Ridge jargon: $sentence", sentence.contains("Ridge", ignoreCase = true))
      assertFalse("Must not contain Harman jargon: $sentence", sentence.contains("Harman", ignoreCase = true))
      assertFalse("Must not contain permutation jargon: $sentence", sentence.contains("permutation", ignoreCase = true))
    }
    assertNotNull(summary.suggestedChallenge)
  }

  @Test
  fun resolveExpressStartIndex_skipsFilledAndSupportsWidgetSkip() {
    val c1 = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }
    val c2 = DefaultCriteriaCatalog.all.first { it.id == "humeur" }
    val c3 = DefaultCriteriaCatalog.all.first { it.id == "energie" }
    val req = listOf(c1, c2, c3)

    assertEquals(0, Sprint3ZeroFrictionLogic.resolveExpressStartIndex(req, emptyMap()))
    assertEquals(
      1,
      Sprint3ZeroFrictionLogic.resolveExpressStartIndex(
        requiredCriteria = req,
        draftValues = mapOf("satisfaction" to "4"),
        skipCriterionId = "satisfaction",
      ),
    )
    assertEquals(
      2,
      Sprint3ZeroFrictionLogic.resolveExpressStartIndex(
        requiredCriteria = req,
        draftValues = mapOf("satisfaction" to "4", "humeur" to "5"),
        skipCriterionId = "satisfaction",
      ),
    )
  }
}
