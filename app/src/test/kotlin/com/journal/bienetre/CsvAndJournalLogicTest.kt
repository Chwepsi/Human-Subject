package com.journal.bienetre

import com.journal.bienetre.data.CsvExporter
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvAndJournalLogicTest {
  private val sampleCriteria =
    listOf(
      Criterion("satisfaction", "Satisfaction", "Cat", "1", "5", TrackingMode.REQUIRED, 1),
      Criterion("sommeil", "Sommeil", "Cat", "1", "5", TrackingMode.REQUIRED, 2),
      Criterion(
        "duree_sport",
        "Durée sport",
        "Cat",
        "0",
        "Long",
        TrackingMode.OPTIONAL,
        3,
        valueType = CriterionValueType.DURATION,
      ),
      Criterion(
        "heure_coucher",
        "Coucher",
        "Cat",
        "Tôt",
        "Tard",
        TrackingMode.OPTIONAL,
        4,
        valueType = CriterionValueType.TIME_OF_DAY,
      ),
      Criterion(
        "cafeine",
        "Caféine",
        "Cat",
        "Non",
        "Oui",
        TrackingMode.OPTIONAL,
        5,
        valueType = CriterionValueType.BOOLEAN,
      ),
      Criterion("loisirs", "Loisirs", "Cat", "1", "5", TrackingMode.NONE, 6),
    )

  @Test
  fun generateAndParseCsv_roundTripsMultiFormatValues_andEscapesComments() {
    val entries =
      listOf(
        DailyEntry(
          date = "2026-12-31",
          values =
            mapOf(
              "satisfaction" to "5",
              "sommeil" to "4",
              "heure_coucher" to "00:15",
              "cafeine" to "0",
            ),
          comment = "Super \"journée\", très calme\navec lecture",
        ),
        DailyEntry(
          date = "2026-12-29",
          values =
            mapOf(
              "satisfaction" to "3",
              "sommeil" to "2",
              "duree_sport" to "01:15",
              "heure_coucher" to "23:30",
              "cafeine" to "1",
            ),
          comment = "Séance de course",
        ),
      )

    val csvComma = CsvExporter.generateCsv(sampleCriteria, entries, ',')
    val expectedComma =
      "date,satisfaction,sommeil,duree_sport,heure_coucher,cafeine,commentaire\n" +
        "2026-12-29,3,2,01:15,23:30,1,Séance de course\n" +
        "2026-12-31,5,4,,00:15,0,\"Super \"\"journée\"\", très calme\navec lecture\"\n"
    assertEquals(expectedComma, csvComma)

    val parsed = CsvExporter.parseCsv(csvComma, sampleCriteria)
    assertEquals(2, parsed.size)
    assertEquals("2026-12-29", parsed[0].date)
    assertEquals("01:15", parsed[0].values["duree_sport"])
    assertEquals("Super \"journée\", très calme\navec lecture", parsed[1].comment)

    val csvSemicolon = CsvExporter.generateCsv(sampleCriteria, entries, ';')
    val parsedSemi = CsvExporter.parseCsv(csvSemicolon, sampleCriteria)
    assertEquals(2, parsedSemi.size)
    assertEquals("00:15", parsedSemi[1].values["heure_coucher"])
  }

  @Test
  fun activeCsvColumns_preservesHistoricalScoredNoneCriteria() {
    val entries =
      listOf(
        DailyEntry(
          date = "2026-12-30",
          values = mapOf("satisfaction" to "4", "sommeil" to "4", "loisirs" to "5"),
        )
      )
    val cols = CsvExporter.activeCsvColumns(sampleCriteria, entries)
    assertEquals(
      listOf("satisfaction", "sommeil", "duree_sport", "heure_coucher", "cafeine", "loisirs"),
      cols.map { it.id },
    )
  }

  @Test
  fun slugifyCriterionId_stripsAccentsAvoidsReservedAndCollisions() {
    val existing = setOf("cafeine", "energie")
    assertEquals("cafeine_2", CsvExporter.slugifyCriterionId("Caféine !", existing))
    assertEquals("critere_date", CsvExporter.slugifyCriterionId("Date", existing))
    assertEquals("qualite_d_air", CsvExporter.slugifyCriterionId("Qualité d'air", existing))
  }

  @Test
  fun circularUnwrap_keeps2330And0030OneHourApart() {
    val minutes = listOf(23 * 60 + 30.0, 23 * 60 + 50.0, 0 * 60 + 30.0)
    val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(minutes)
    val h2330 = mapper(23 * 60 + 30.0)
    val h0030 = mapper(30.0)
    assertEquals(1.0, abs(h0030 - h2330), 1e-6)
  }

  @Test
  fun computeCorrelations_supportsDurationsAndCircularClockTimes() {
    val criteria =
      listOf(
        Criterion("a", "Satisfaction", "Cat", "1", "5", TrackingMode.REQUIRED, 1),
        Criterion(
          "b",
          "Durée sport",
          "Cat",
          "0",
          "Long",
          TrackingMode.OPTIONAL,
          2,
          valueType = CriterionValueType.DURATION,
        ),
        Criterion(
          "c",
          "Coucher",
          "Cat",
          "Tôt",
          "Tard",
          TrackingMode.OPTIONAL,
          3,
          valueType = CriterionValueType.TIME_OF_DAY,
        ),
      )

    val entries =
      listOf(
        DailyEntry("2026-12-01", mapOf("a" to "2", "b" to "00:30", "c" to "01:00")),
        DailyEntry("2026-12-02", mapOf("a" to "3", "b" to "01:00", "c" to "00:00")),
        DailyEntry("2026-12-03", mapOf("a" to "5", "b" to "02:00", "c" to "23:00")),
      )

    val correlations = CsvExporter.computeCorrelations(criteria, entries, minSharedDays = 3)
    val ab = correlations.first { setOf(it.criterionA.id, it.criterionB.id) == setOf("a", "b") }
    assertTrue(ab.coefficient > 0.98)

    val ac = correlations.first { setOf(it.criterionA.id, it.criterionB.id) == setOf("a", "c") }
    assertTrue(ac.coefficient < -0.98)

    // Lot 1 #2: Default minSharedDays = 7 suppresses noisy early-day correlations
    assertTrue(CsvExporter.computeCorrelations(criteria, entries).isEmpty())
  }
}
