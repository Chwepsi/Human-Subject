package com.journal.bienetre

import com.journal.bienetre.analytics.BiasSeverity
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ScientificBiasEngine
import com.journal.bienetre.analytics.SurpriseAndNOf1Engine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.ForegroundScreenInterval
import com.journal.bienetre.model.MorningCaptureLogic
import com.journal.bienetre.model.PassiveEveningReconciliationLogic
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.model.WidgetCaptureMode
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Lot3PassiveMorningAndLongitudinalTest {

  // --- #7: Capteurs passifs fins ---
  @Test
  fun lot3_7_passiveCriteriaCatalogSpecsAndReconciliationAreValid() {
    val expectedIds =
      listOf("ecran_social", "deverrouillages", "vfc_hrv", "variation_pression", "precipitations")
    val byId = DefaultCriteriaCatalog.all.associateBy { it.id }

    for (id in expectedIds) {
      val crit = byId[id]
      assertNotNull("Missing criterion $id in DefaultCriteriaCatalog", crit)
      assertEquals(TrackingMode.NONE, crit!!.trackingMode)
      assertEquals(CausalRole.LEVER, crit.causalRole)
      val spec = SurveyScienceCatalog.specFor(crit)
      assertTrue("$id must support passive collection", spec.supportsPassiveCollection)
      assertTrue("$id must allow unknown skip", spec.allowUnknownSkip)
    }

    // Untracked passive criteria are proposed automatically only when a sensor returns a value
    val mergePlan =
      CriterionSmartDefaults.planPassiveMerge(
        criteria = DefaultCriteriaCatalog.all,
        currentDraft = emptyMap(),
        suggestedValues =
          mapOf(
            "ecran_social" to "01:15",
            "deverrouillages" to "42",
            "vfc_hrv" to "58.4",
            "variation_pression" to "-7.5",
          ),
        sourcesById =
          mapOf(
            "ecran_social" to "Temps d'écran",
            "deverrouillages" to "Temps d'écran",
            "vfc_hrv" to "Health Connect",
            "variation_pression" to "Météo Paris",
          ),
        declinedUntrackedIds = emptySet(),
      )
    assertEquals(4, mergePlan.untrackedProposals.size)
    assertTrue(ValueFormatters.isValidValue(CriterionValueType.NUMBER, "-7.5"))

    // Categorized social/video screen aggregation ignores utility/reading apps
    val intervals =
      listOf(
        ForegroundScreenInterval(0L, 45L * 60_000L, "com.social.insta"),
        ForegroundScreenInterval(50L * 60_000L, 110L * 60_000L, "com.maps.gps"),
        ForegroundScreenInterval(120L * 60_000L, 150L * 60_000L, "com.video.tube"),
      )
    val socialMins =
      PassiveEveningReconciliationLogic.computeCategorizedScreenMinutes(intervals) { pkg ->
        pkg.contains("social") || pkg.contains("video")
      }
    assertEquals(75, socialMins)

    // 24h atmospheric pressure delta (signed hPa)
    val ts = mutableListOf<String>()
    val press = mutableListOf<Double?>()
    for (h in 0 until 24) {
      ts.add("2027-01-01T%02d:00".format(h))
      press.add(1018.0)
    }
    for (h in 0 until 24) {
      ts.add("2027-01-02T%02d:00".format(h))
      press.add(1009.5)
    }
    val deltaHpa =
      PassiveEveningReconciliationLogic.computePressureDeltaHpa(
        targetDateIso = "2027-01-02",
        previousDateIso = "2027-01-01",
        hourlyTimestamps = ts,
        hourlyPressures = press,
      )
    assertNotNull(deltaHpa)
    assertEquals(-8.5, deltaHpa!!, 1e-6)
  }

  // --- #7: Dynamiques multi-jours généralisées (freq7_, cum3_, lag2_, delta7_ + FDR) ---
  @Test
  fun lot3_7_generalizedMultiDayLag2AndDelta7ScreenSignalAndRejectNoise() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion(
          id = "custom_stretch",
          label = "Étirements",
          category = "Santé",
          lowLabel = "Non",
          highLabel = "Oui",
          trackingMode = TrackingMode.OPTIONAL,
          sortOrder = 2,
          isCustom = true,
          valueType = CriterionValueType.BOOLEAN,
          causalRole = CausalRole.LEVER,
        ),
        Criterion(
          id = "custom_intense",
          label = "Séance intense",
          category = "Santé",
          lowLabel = "0",
          highLabel = "Long",
          trackingMode = TrackingMode.OPTIONAL,
          sortOrder = 3,
          isCustom = true,
          valueType = CriterionValueType.NUMBER,
          unit = "pts",
          causalRole = CausalRole.LEVER,
        ),
        Criterion(
          id = "custom_noise",
          label = "Bruit pur",
          category = "Santé",
          lowLabel = "0",
          highLabel = "10",
          trackingMode = TrackingMode.OPTIONAL,
          sortOrder = 4,
          isCustom = true,
          valueType = CriterionValueType.NUMBER,
          causalRole = CausalRole.LEVER,
        ),
      )

    val rng = Random(2027)
    val start = LocalDate.of(2026, 9, 1)
    val n = 60
    val stretchSeries = BooleanArray(n) { d -> (d / 7) % 2 == 0 } // alternating 7-day streaks
    val intenseSeries = DoubleArray(n) { d -> if (d % 5 == 0) 10.0 else 1.0 }
    val noiseSeries = DoubleArray(n) { rng.nextDouble(0.0, 10.0) }

    val entries = mutableListOf<DailyEntry>()
    for (d in 0 until n) {
      val prior7Freq =
        if (d >= 7) (1..7).count { stretchSeries[d - it] }.toDouble() / 7.0 else 0.5
      val lag2Intense = if (d >= 2) intenseSeries[d - 2] else 1.0
      // Satisfaction depends strongly on 7-day stretch frequency AND J-2 delayed fatigue from intense session
      val yCont = 3.2 + 1.8 * (prior7Freq - 0.5) - 0.16 * (lag2Intense - 3.0) + rng.nextDouble(-0.15, 0.15)
      val sat = yCont.roundToInt().coerceIn(1, 5)
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "custom_stretch" to if (stretchSeries[d]) "1" else "0",
              "custom_intense" to intenseSeries[d].roundToInt().toString(),
              "custom_noise" to "%.1f".format(java.util.Locale.ROOT, noiseSeries[d]),
            ),
        )
      )
    }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "sat",
      )

    val keys = report.influences.map { it.featureKey }.toSet()
    assertTrue(
      "Expected lag2_custom_intense to pass FDR screening, got keys=$keys",
      "lag2_custom_intense" in keys,
    )
    assertTrue(
      "Expected freq7_custom_stretch to pass FDR screening, got keys=$keys",
      "freq7_custom_stretch" in keys,
    )
    assertFalse(
      "Pure noise lever should not produce screened generalized features",
      keys.any { it.endsWith("custom_noise") && (it.startsWith("lag2_") || it.startsWith("delta7_") || it.startsWith("cum3_")) },
    )
  }

  // --- #10: Micro-capture Matin / Soir ---
  @Test
  fun lot3_10_adaptiveWidgetAndMorningSleepDraftLogic() {
    val criteriaWithSleep = DefaultCriteriaCatalog.all
    val criteriaNoSleep =
      DefaultCriteriaCatalog.all.map {
        if (it.id == "sommeil") it.copy(trackingMode = TrackingMode.NONE) else it
      }

    // 1. Morning (08:30) with sleep tracked and empty -> proposes 1-tap morning sleep
    val morningEmpty =
      MorningCaptureLogic.resolveAdaptiveWidgetState(
        hourOfDay = 8,
        criteria = criteriaWithSleep,
        todayEntry = null,
        todayDraft = null,
      )
    assertEquals(WidgetCaptureMode.MORNING_SLEEP, morningEmpty.mode)
    assertEquals("sommeil", morningEmpty.targetCriterionId)
    assertTrue(
      MorningCaptureLogic.shouldTriggerMorningSleepReminder(criteriaWithSleep, null, null)
    )

    // 2. Tapping score 4 merges into today's draft preserving existing draft fields
    val existingDraft =
      EntryDraft(
        date = "2027-01-02",
        values = mapOf("duree_sommeil" to "07:45"),
        comment = "Réveil calme",
      )
    val merged =
      MorningCaptureLogic.mergeMorningSleepIntoDraft(
        dateIso = "2027-01-02",
        score = 4,
        existingDraft = existingDraft,
        nowMs = 123456L,
      )
    assertEquals("4", merged.values["sommeil"])
    assertEquals("07:45", merged.values["duree_sommeil"])
    assertEquals("Réveil calme", merged.comment)

    // 3. Morning after sleep recorded -> confirms recorded sleep and suppresses morning reminder
    val morningDone =
      MorningCaptureLogic.resolveAdaptiveWidgetState(
        hourOfDay = 9,
        criteria = criteriaWithSleep,
        todayEntry = null,
        todayDraft = merged,
      )
    assertEquals(WidgetCaptureMode.MORNING_SLEEP_RECORDED, morningDone.mode)
    assertEquals(4, morningDone.morningSleepScore)
    assertFalse(
      MorningCaptureLogic.shouldTriggerMorningSleepReminder(criteriaWithSleep, null, merged)
    )

    // 4. Evening (19:00) -> switches to satisfaction
    val evening =
      MorningCaptureLogic.resolveAdaptiveWidgetState(
        hourOfDay = 19,
        criteria = criteriaWithSleep,
        todayEntry = null,
        todayDraft = merged,
      )
    assertEquals(WidgetCaptureMode.EVENING_SATISFACTION, evening.mode)
    assertEquals("satisfaction", evening.targetCriterionId)

    // 5. Morning when sommeil is NOT tracked -> stays in evening/satisfaction mode & no reminder
    val morningNoSleep =
      MorningCaptureLogic.resolveAdaptiveWidgetState(
        hourOfDay = 8,
        criteria = criteriaNoSleep,
        todayEntry = null,
        todayDraft = null,
      )
    assertEquals(WidgetCaptureMode.EVENING_SATISFACTION, morningNoSleep.mode)
    assertFalse(
      MorningCaptureLogic.shouldTriggerMorningSleepReminder(criteriaNoSleep, null, null)
    )
  }

  // --- #11: Response Shift + contrôles Lundi/Vendredi & Saisonnalité ---
  @Test
  fun lot3_11_responseShiftDetectorCatchesScaleDriftAndIgnoresStableCalibration() {
    val criteria =
      listOf(
        DefaultCriteriaCatalog.all.first { it.id == "satisfaction" },
        DefaultCriteriaCatalog.all.first { it.id == "duree_sommeil" },
        DefaultCriteriaCatalog.all.first { it.id == "sommeil" }.copy(trackingMode = TrackingMode.REQUIRED),
      )

    val start = LocalDate.of(2026, 10, 1)
    val rng = Random(42)
    val driftingEntries = mutableListOf<DailyEntry>()
    val stableEntries = mutableListOf<DailyEntry>()

    for (d in 0 until 60) {
      val sleepHours = listOf(6.5, 7.0, 7.5, 8.0, 7.25)[d % 5]
      val baseSubj = 3.0 + 0.7 * (sleepHours - 7.25)
      // Drifting: same sleep duration produces progressively lower subjective scores over 60 days (-1.8 pts)
      val drift = -1.8 * (d / 59.0)
      val driftedScore = (baseSubj + 0.9 + drift + rng.nextDouble(-0.2, 0.2)).roundToInt().coerceIn(1, 5)
      val stableScore = (baseSubj + rng.nextDouble(-0.2, 0.2)).roundToInt().coerceIn(1, 5)

      val dateIso = start.plusDays(d.toLong()).toString()
      val sleepHhMm = ValueFormatters.minutesToHhMm((sleepHours * 60).roundToInt())
      driftingEntries.add(
        DailyEntry(
          date = dateIso,
          values = mapOf("satisfaction" to "3", "duree_sommeil" to sleepHhMm, "sommeil" to driftedScore.toString()),
        )
      )
      stableEntries.add(
        DailyEntry(
          date = dateIso,
          values = mapOf("satisfaction" to "3", "duree_sommeil" to sleepHhMm, "sommeil" to stableScore.toString()),
        )
      )
    }

    val driftAudit =
      ScientificBiasEngine.auditPreliminary(criteria, driftingEntries, criteria[0])
    val shiftBias = driftAudit.detectedBiases.firstOrNull { it.id == "response_shift" }
    assertNotNull("Expected response_shift detector to fire on drifting subjective sleep", shiftBias)
    assertTrue(
      "Expected MODERATE or HIGH severity, got ${shiftBias!!.severity}",
      shiftBias.severity == BiasSeverity.MODERATE || shiftBias.severity == BiasSeverity.HIGH,
    )

    val stableAudit =
      ScientificBiasEngine.auditPreliminary(criteria, stableEntries, criteria[0])
    assertNull(
      "Stable subjective/objective relationship must NOT trigger response_shift",
      stableAudit.detectedBiases.firstOrNull { it.id == "response_shift" },
    )
  }

  @Test
  fun lot3_11_mondayFridayAndSeasonalHarmonicControlsPreventConfoundedLeverBias() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sport", "Sport", "Santé", "Non", "Oui", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
        Criterion("seasonal_proxy", "Proxy saisonnier", "Loisirs", "0", "10", TrackingMode.OPTIONAL, 3, valueType = CriterionValueType.NUMBER, causalRole = CausalRole.LEVER),
      )

    val start = LocalDate.of(2026, 7, 1)
    val rng = Random(99)
    val entries = mutableListOf<DailyEntry>()
    // 120 days (>= 90 day span -> seasonal sin/cos active; N >= 35 -> Monday/Friday active)
    for (d in 0 until 120) {
      val date = start.plusDays(d.toLong())
      val theta = 2.0 * PI * (date.dayOfYear - 1) / 365.25
      val seasonalWave = sin(theta)
      val isMon = date.dayOfWeek == DayOfWeek.MONDAY
      val isFri = date.dayOfWeek == DayOfWeek.FRIDAY
      val sport = (d % 2 == 0)
      val y =
        (3.0 +
          (if (sport) 0.9 else -0.4) +
          (if (isMon) -0.8 else 0.0) +
          (if (isFri) 0.7 else 0.0) +
          0.9 * seasonalWave +
          rng.nextDouble(-0.2, 0.2))
          .roundToInt()
          .coerceIn(1, 5)
      entries.add(
        DailyEntry(
          date = date.toString(),
          values =
            mapOf(
              "sat" to y.toString(),
              "sport" to if (sport) "1" else "0",
              "seasonal_proxy" to "%.2f".format(java.util.Locale.ROOT, 5.0 + 3.0 * seasonalWave + rng.nextDouble(-0.1, 0.1)),
            ),
        )
      )
    }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "sat",
        goal = OptimizationGoal.MAXIMIZE,
        todayDate = start.plusDays(120),
      )
    assertTrue("Expected high R^2 with seasonal & day-of-week controls", report.rSquared > 0.35)
    val sportInf = report.influences.firstOrNull { it.criterion.id == "sport" && !it.isLagged }
    assertNotNull(sportInf)
    assertTrue("True sport lever must remain positive", sportInf!!.standardizedBeta > 0.25)
    assertNotNull("Day rescue simulator must evaluate fine temporal controls cleanly", report.dayRescueSimulation)
  }

  // --- #12: Négations & racinisation légère en français ---
  @Test
  fun lot3_12_frenchTokenizerDetectsNegationWindowAndLightStemming() {
    val tokens1 =
      SurpriseAndNOf1Engine.tokenizeFrenchWords(
        "Pas de sport ce soir, sans café, évité le sucre !",
      )
    assertTrue("Expected sans_sport in $tokens1", "sans_sport" in tokens1)
    assertTrue("Expected sans_cafe in $tokens1", "sans_cafe" in tokens1)
    assertTrue("Expected sans_sucre in $tokens1", "sans_sucre" in tokens1)
    assertFalse("Must NOT emit positive 'sport' for 'pas de sport'", "sport" in tokens1)
    assertFalse("Must NOT emit positive 'cafe' for 'sans café'", "cafe" in tokens1)

    // Punctuation boundary stops negation from leaking to the next clause
    val tokens2 = SurpriseAndNOf1Engine.tokenizeFrenchWords("Pas top, marche rapide ensuite")
    assertTrue("Expected positive 'marche' after comma in $tokens2", "marche" in tokens2)
    assertFalse("Negation must not leak across comma", "sans_marche" in tokens2)

    // Lightweight French stemming merges plurals & -er/-ee/-ees/-es variants
    assertEquals(
      SurpriseAndNOf1Engine.stemFrenchToken("migraine"),
      SurpriseAndNOf1Engine.stemFrenchToken("migraines"),
    )
    val walkForms = listOf("marcher", "marche", "marches", "marchee", "marchees")
    val walkStems = walkForms.map { SurpriseAndNOf1Engine.stemFrenchToken(it) }.toSet()
    assertEquals("All walk variants should collapse to 1 stem: $walkStems", 1, walkStems.size)
    assertEquals("marche", walkStems.first())
    assertEquals("stress", SurpriseAndNOf1Engine.stemFrenchToken("stress"))
    assertEquals("temps", SurpriseAndNOf1Engine.stemFrenchToken("temps"))

    // End-to-end surprise lexical discovery aggregates stemmed forms & negations
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sleep", "Sommeil", "Santé", "Non", "Oui", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
      )
    val start = LocalDate.of(2026, 11, 1)
    val entries = mutableListOf<DailyEntry>()
    for (d in 0 until 24) {
      val (sat, comment) =
        when (d) {
          2 -> 1 to "Grosse migraine au bureau"
          6 -> 1 to "Encore des migraines aujourd'hui"
          10 -> 1 to "Forte migraine après midi"
          14 -> 5 to "Super marcher en forêt"
          18 -> 5 to "Longue marche dehors"
          22 -> 5 to "J'ai marché longtemps"
          3 -> 1 to "Pas de lecture et sans caféine"
          7 -> 1 to "Sans caféine difficile"
          11 -> 1 to "Zéro caféine ce matin"
          else -> 3 to ""
        }
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values = mapOf("sat" to sat.toString(), "sleep" to if (d % 2 == 0) "1" else "0"),
          comment = comment,
        )
      )
    }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "sat",
      )
    val surprise = report.surpriseReport
    assertNotNull(surprise)
    assertTrue(
      "Expected stemmed 'migraine' in negative signals: ${surprise!!.negativeSignals}",
      surprise.negativeSignals.any { it.term == "migraine" && it.occurrenceCount == 3 },
    )
    assertTrue(
      "Expected negated 'sans_cafeine' in negative signals: ${surprise.negativeSignals}",
      surprise.negativeSignals.any { it.term == "sans_cafeine" && it.suggestedCriterionLabel == "Sans cafeine" },
    )
    assertTrue(
      "Expected stemmed 'marche' in positive signals: ${surprise.positiveSignals}",
      surprise.positiveSignals.any { it.term == "marche" && it.occurrenceCount == 3 },
    )
  }
}
