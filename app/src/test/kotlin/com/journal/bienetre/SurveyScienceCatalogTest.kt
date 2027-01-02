package com.journal.bienetre

import com.journal.bienetre.model.CatalogTier
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.ForegroundScreenInterval
import com.journal.bienetre.model.PassiveEveningReconciliationLogic
import com.journal.bienetre.model.SurveyLoadStatus
import com.journal.bienetre.model.SurveyScienceCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurveyScienceCatalogTest {

  @Test
  fun defaultCatalog_isPsychometricallyCleanNonRedundantAndValid() {
    val all = DefaultCriteriaCatalog.all
    assertEquals(all.size, all.map { it.id }.toSet().size)

    for (criterion in all) {
      val spec = SurveyScienceCatalog.specFor(criterion)
      assertTrue("Missing questionPrompt for ${criterion.id}", spec.questionPrompt.isNotBlank())

      if (criterion.valueType == CriterionValueType.SCALE_5) {
        assertEquals("Expected 5 BARS anchors for ${criterion.id}", 5, spec.scaleAnchors.size)
        spec.scaleAnchors.forEach { anchor ->
          assertTrue("Blank anchor on ${criterion.id}", anchor.isNotBlank())
        }
      }

      for (preset in spec.quickPresets) {
        assertTrue(
          "Invalid preset ${preset.rawValue} for ${criterion.id} (${criterion.valueType})",
          ValueFormatters.isValidValue(criterion.valueType, preset.rawValue),
        )
      }
    }

    // Behavioral scales must NOT show guilt-inducing affective emojis
    for (behavioralId in listOf("nourriture", "relations", "productivite", "sport", "ordre_environnement")) {
      val crit = all.first { it.id == behavioralId }
      assertFalse(
        "Behavioral criterion $behavioralId must not use affective emojis",
        SurveyScienceCatalog.specFor(crit).useAffectiveEmojis,
      )
    }

    // Core affective states SHOULD keep expressive emojis
    for (affectiveId in listOf("satisfaction", "energie", "serenite", "sommeil", "humeur")) {
      val crit = all.first { it.id == affectiveId }
      assertTrue(
        "Affective criterion $affectiveId should use affective emojis",
        SurveyScienceCatalog.specFor(crit).useAffectiveEmojis,
      )
    }

    // Default active set must have zero redundancies and optimal load
    val warnings = SurveyScienceCatalog.detectRedundancies(all)
    assertTrue("Default catalog should have no redundancies: $warnings", warnings.isEmpty())

    val load = SurveyScienceCatalog.assessSurveyLoad(all)
    assertEquals(SurveyLoadStatus.OPTIMAL, load.status)
    assertTrue("Default catalog should track >= 2 factual criteria", load.factualTrackedCount >= 2)

    // Physical activity default must be DURATION (duree_sport), not SCALE_5 (sport)
    val dureeSport = all.first { it.id == "duree_sport" }
    val legacySport = all.first { it.id == "sport" }
    assertEquals(TrackingMode.REQUIRED, dureeSport.trackingMode)
    assertEquals(CriterionValueType.DURATION, dureeSport.valueType)
    assertEquals(TrackingMode.NONE, legacySport.trackingMode)
    assertEquals(CatalogTier.LEGACY_SUBJECTIVE, SurveyScienceCatalog.specFor(legacySport).tier)
  }

  @Test
  fun starterProfiles_areValidOptimalAndZeroRedundancy() {
    val all = DefaultCriteriaCatalog.all
    val validIds = all.map { it.id }.toSet()

    assertTrue(SurveyScienceCatalog.starterProfiles.size >= 4)
    for (profile in SurveyScienceCatalog.starterProfiles) {
      profile.requiredIds.forEach { assertTrue("Unknown required id $it", it in validIds) }
      profile.optionalIds.forEach { assertTrue("Unknown optional id $it", it in validIds) }
      assertTrue(
        "Profile ${profile.id} overlaps required and optional",
        profile.requiredIds.intersect(profile.optionalIds.toSet()).isEmpty(),
      )

      val modeMap = SurveyScienceCatalog.buildTrackingModesForProfile(profile, all)
      val configured = all.map { it.copy(trackingMode = modeMap[it.id] ?: TrackingMode.NONE) }

      val warnings = SurveyScienceCatalog.detectRedundancies(configured)
      assertTrue("Profile ${profile.id} should have zero redundancies: $warnings", warnings.isEmpty())

      val load = SurveyScienceCatalog.assessSurveyLoad(configured)
      assertEquals("Profile ${profile.id} should be OPTIMAL", SurveyLoadStatus.OPTIMAL, load.status)
      assertTrue("Profile ${profile.id} should have >= 2 factual items", load.factualTrackedCount >= 2)
    }
  }

  @Test
  fun detectRedundancies_catchesKnownOverlapsAndSubjectiveDuplicates() {
    val baseNone = DefaultCriteriaCatalog.all.map { it.copy(trackingMode = TrackingMode.NONE) }
    fun withModes(modes: Map<String, TrackingMode>) =
      baseNone.map { c -> modes[c.id]?.let { c.copy(trackingMode = it) } ?: c }

    val dupSport =
      SurveyScienceCatalog.detectRedundancies(
        withModes(mapOf("sport" to TrackingMode.OPTIONAL, "duree_sport" to TrackingMode.REQUIRED))
      )
    assertTrue(dupSport.any { it.id == "dup_sport" && it.criterionIdToAdjust == "sport" })

    val subjectiveSportOnly =
      SurveyScienceCatalog.detectRedundancies(
        withModes(mapOf("sport" to TrackingMode.OPTIONAL))
      )
    assertTrue(subjectiveSportOnly.any { it.id == "subjective_sport" && it.criterionIdToAdjust == "duree_sport" })

    val satAndMoodReq =
      SurveyScienceCatalog.detectRedundancies(
        withModes(mapOf("satisfaction" to TrackingMode.REQUIRED, "humeur" to TrackingMode.REQUIRED))
      )
    assertTrue(satAndMoodReq.any { it.id == "overlap_sat_mood" && it.criterionIdToAdjust == "humeur" })

    val dupScreens =
      SurveyScienceCatalog.detectRedundancies(
        withModes(mapOf("sobriete_ecrans" to TrackingMode.OPTIONAL, "temps_ecran" to TrackingMode.OPTIONAL))
      )
    assertTrue(dupScreens.any { it.id == "dup_ecrans" && it.criterionIdToAdjust == "sobriete_ecrans" })

    val dupStress =
      SurveyScienceCatalog.detectRedundancies(
        withModes(mapOf("serenite" to TrackingMode.REQUIRED, "charge_mentale" to TrackingMode.OPTIONAL))
      )
    assertTrue(dupStress.any { it.id == "overlap_stress" && it.criterionIdToAdjust == "charge_mentale" })
  }

  @Test
  fun assessSurveyLoad_classifiesSparseSubjectiveHeavyAndOverloadedStates() {
    val baseNone = DefaultCriteriaCatalog.all.map { it.copy(trackingMode = TrackingMode.NONE) }
    fun withModes(modes: Map<String, TrackingMode>) =
      baseNone.map { c -> modes[c.id]?.let { c.copy(trackingMode = it) } ?: c }

    val sparse =
      SurveyScienceCatalog.assessSurveyLoad(
        withModes(mapOf("satisfaction" to TrackingMode.REQUIRED))
      )
    assertEquals(SurveyLoadStatus.TOO_SPARSE, sparse.status)

    val allSubjective =
      SurveyScienceCatalog.assessSurveyLoad(
        withModes(
          mapOf(
            "satisfaction" to TrackingMode.REQUIRED,
            "energie" to TrackingMode.REQUIRED,
            "serenite" to TrackingMode.REQUIRED,
            "sommeil" to TrackingMode.REQUIRED,
            "nourriture" to TrackingMode.OPTIONAL,
          )
        )
      )
    assertEquals(SurveyLoadStatus.SUBJECTIVE_HEAVY, allSubjective.status)

    val overloaded =
      SurveyScienceCatalog.assessSurveyLoad(
        DefaultCriteriaCatalog.all.mapIndexed { idx, c ->
          c.copy(trackingMode = if (idx < 14) TrackingMode.REQUIRED else TrackingMode.NONE)
        }
      )
    assertEquals(SurveyLoadStatus.OVERLOADED, overloaded.status)
  }

  @Test
  fun inferRecommendedFormat_guidesUsersToFactualFormatsForBehaviors() {
    assertEquals(
      CriterionValueType.DURATION,
      SurveyScienceCatalog.inferRecommendedFormat("Temps de lecture").valueType,
    )
    assertEquals(
      CriterionValueType.TIME_OF_DAY,
      SurveyScienceCatalog.inferRecommendedFormat("Heure du dîner").valueType,
    )
    val water = SurveyScienceCatalog.inferRecommendedFormat("Verres d'eau")
    assertEquals(CriterionValueType.NUMBER, water.valueType)
    assertEquals("verres", water.suggestedUnit)

    assertEquals(
      CriterionValueType.BOOLEAN,
      SurveyScienceCatalog.inferRecommendedFormat("Alcool ce soir").valueType,
    )
    assertEquals(
      CriterionValueType.SCALE_5,
      SurveyScienceCatalog.inferRecommendedFormat("Clarté mentale").valueType,
    )
    val kcal = SurveyScienceCatalog.inferRecommendedFormat("Calories du jour")
    assertEquals(CriterionValueType.NUMBER, kcal.valueType)
    assertEquals("kcal", kcal.suggestedUnit)
  }

  @Test
  fun eveningScreenDetection_excludesJournalAppAndShortAlarmChecks_butCatchesPostSubmitScrolling() {
    val zone = ZoneId.of("Europe/Paris")
    val day = LocalDate.of(2027, 1, 5)
    val journalPkg = "com.journal.bienetre"

    fun epochAt(hour: Int, minute: Int, nextDay: Boolean = false): Long =
      (if (nextDay) day.plusDays(1) else day).atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()

    val bedtime = epochAt(23, 0)
    val submitTime = epochAt(22, 45)

    // Case 1: Only filled Journal Bien-Être (15 min) + 2 min alarm check -> must be FALSE (no false positive!)
    val onlyJournalAndAlarm =
      listOf(
        ForegroundScreenInterval(epochAt(22, 30), epochAt(22, 45), journalPkg),
        ForegroundScreenInterval(epochAt(22, 55), epochAt(22, 57), "com.google.android.deskclock"),
      )
    val res1 =
      PassiveEveningReconciliationLogic.evaluateEveningScreenUsage(
        entryDate = day,
        intervals = onlyJournalAndAlarm,
        journalPackageName = journalPkg,
        bedtimeEpochMs = bedtime,
        journalSubmittedAtMs = submitTime,
        zone = zone,
      )
    assertNotNull(res1)
    assertFalse("Filling the journal + 2 min alarm must NOT flag ecrans_soir", res1!!.detectedEveningScreen)
    assertEquals(2L * 60_000L, res1.preBedNonJournalMs)

    // Case 2: Filled Journal at 21:30, then scrolled another app for 20 min after submit -> TRUE
    val scrolledAfterSubmit =
      listOf(
        ForegroundScreenInterval(epochAt(21, 25), epochAt(21, 30), journalPkg),
        ForegroundScreenInterval(epochAt(21, 40), epochAt(22, 0), "com.social.app"),
      )
    val res2 =
      PassiveEveningReconciliationLogic.evaluateEveningScreenUsage(
        entryDate = day,
        intervals = scrolledAfterSubmit,
        journalPackageName = journalPkg,
        bedtimeEpochMs = epochAt(23, 30),
        journalSubmittedAtMs = epochAt(21, 30),
        zone = zone,
      )
    assertNotNull(res2)
    assertTrue("20 min post-submit evening scrolling must flag ecrans_soir", res2!!.detectedEveningScreen)
    assertEquals(20L * 60_000L, res2.postSubmitNonJournalMs)
  }

  @Test
  fun nextDayPassiveReconciliation_updatesEveningDeltasWithoutTouchingSubjectiveRatings() {
    val zone = ZoneId.of("Europe/Paris")
    val yesterday = LocalDate.of(2027, 1, 5)
    val beforeNightEnd = yesterday.plusDays(1).atTime(2, 0).atZone(zone).toInstant().toEpochMilli()
    val nextMorning = yesterday.plusDays(1).atTime(8, 30).atZone(zone).toInstant().toEpochMilli()

    assertFalse(
      PassiveEveningReconciliationLogic.isEligibleForNextDayReconciliation(
        entryDate = yesterday,
        nowEpochMs = beforeNightEnd,
        alreadyReconciledDates = emptySet(),
        zone = zone,
      )
    )
    assertTrue(
      PassiveEveningReconciliationLogic.isEligibleForNextDayReconciliation(
        entryDate = yesterday,
        nowEpochMs = nextMorning,
        alreadyReconciledDates = emptySet(),
        zone = zone,
      )
    )
    assertFalse(
      PassiveEveningReconciliationLogic.isEligibleForNextDayReconciliation(
        entryDate = yesterday,
        nowEpochMs = nextMorning,
        alreadyReconciledDates = setOf(yesterday.toString()),
        zone = zone,
      )
    )

    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        when (c.id) {
          "ecrans_soir", "pas", "apports_kcal" -> c.copy(trackingMode = TrackingMode.OPTIONAL)
          else -> c
        }
      }
    val savedAt2130 =
      DailyEntry(
        date = yesterday.toString(),
        values =
          mapOf(
            "satisfaction" to "4",
            "temps_ecran" to "02:30",
            "ecrans_soir" to "0",
            "pas" to "6000",
          ),
      )

    val result =
      PassiveEveningReconciliationLogic.planNextDayReconciliation(
        existingEntry = savedAt2130,
        criteria = criteria,
        freshPassiveValues =
          mapOf(
            "satisfaction" to "1", // must NEVER touch SCALE_5
            "temps_ecran" to "03:45", // user kept scrolling after 21:30
            "ecrans_soir" to "1", // post-submit evening screen detected
            "pas" to "7400", // more steps after 21:30
            "apports_kcal" to "2150", // synced from Health Connect
          ),
      )

    assertEquals("4", result.updatedEntry.values["satisfaction"])
    assertEquals("03:45", result.updatedEntry.values["temps_ecran"])
    assertEquals("1", result.updatedEntry.values["ecrans_soir"])
    assertEquals("7400", result.updatedEntry.values["pas"])
    assertEquals("2150", result.updatedEntry.values["apports_kcal"])
    assertEquals(
      setOf("temps_ecran", "ecrans_soir", "pas", "apports_kcal"),
      result.changedCriterionIds.toSet(),
    )
  }

  @Test
  fun unknownSkipMarker_unblocksFactualDrafts_isNeverNormalizedAsFakeValue_andCanBeFilledBySensors() {
    val sleepDur = DefaultCriteriaCatalog.all.first { it.id == "duree_sommeil" }
    val sat = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }
    val marker = ValueFormatters.UNKNOWN_VALUE_MARKER

    // Unknown marker is NEVER a valid persisted value
    assertFalse(ValueFormatters.isValidValue(CriterionValueType.DURATION, marker))
    assertNull(ValueFormatters.normalizeRawValue(CriterionValueType.DURATION, marker))
    assertNull(ValueFormatters.normalizeRawValue(CriterionValueType.TEXT, marker))

    // Satisfies factual drafts (allowUnknownSkip = true) without forcing a guess, but NOT satisfaction
    assertTrue(
      ValueFormatters.isSatisfiedForDraft(
        sleepDur.valueType,
        marker,
        SurveyScienceCatalog.specFor(sleepDur).allowUnknownSkip,
      )
    )
    assertFalse(
      ValueFormatters.isSatisfiedForDraft(
        sat.valueType,
        marker,
        SurveyScienceCatalog.specFor(sat).allowUnknownSkip,
      )
    )

    // Form flow skips factual criterion already marked as unknown
    val missing =
      DailyFormFlowLogic.findNextMissingRequiredCriterionId(
        requiredCriteria = listOf(sat, sleepDur),
        draftValues = mapOf("satisfaction" to "4", "duree_sommeil" to marker),
      )
    assertNull(missing)

    // Passive sensor CAN overwrite an unknown marker cleanly without conflict
    val merge =
      CriterionSmartDefaults.planPassiveMerge(
        criteria = listOf(sleepDur),
        currentDraft = mapOf("duree_sommeil" to marker),
        suggestedValues = mapOf("duree_sommeil" to "07:30"),
        sourcesById = mapOf("duree_sommeil" to "Health Connect"),
        declinedUntrackedIds = emptySet(),
      )
    assertEquals("07:30", merge.autoFilledValues["duree_sommeil"])
    assertTrue(merge.conflicts.isEmpty())

    // Lot 1 #3: Contextual SCALE_5 criteria allow explicit N/A skip, displayed as "N/A"
    for (ctxId in listOf("satisfaction_travail", "famille", "amities", "relations")) {
      val crit = DefaultCriteriaCatalog.all.first { it.id == ctxId }
      assertTrue(
        "Contextual scale $ctxId must have allowUnknownSkip = true",
        SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
      )
      assertEquals("N/A", ValueFormatters.formatForDisplay(crit, marker))
    }
  }
}
