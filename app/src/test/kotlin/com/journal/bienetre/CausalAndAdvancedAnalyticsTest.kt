package com.journal.bienetre

import com.journal.bienetre.analytics.AsymmetricAndNonLinearEngine
import com.journal.bienetre.analytics.AsymmetricQuadrant
import com.journal.bienetre.analytics.EffectShape
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ReliabilityTier
import com.journal.bienetre.analytics.SurpriseAndNOf1Engine
import com.journal.bienetre.analytics.TabularAnalyticsEngine
import com.journal.bienetre.data.DemoDataGenerator
import com.journal.bienetre.model.CausalRole
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CausalAndAdvancedAnalyticsTest {

  @Test
  fun pillar1_separatesLeversFromMediators_andDecomposesMediation() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("mood", "Humeur", "Bien-être", "1", "5", TrackingMode.REQUIRED, 2, causalRole = CausalRole.MEDIATOR),
        Criterion("prod", "Productivité", "Activité", "1", "5", TrackingMode.OPTIONAL, 3, causalRole = CausalRole.MEDIATOR),
        Criterion("sport", "Durée sport", "Santé", "0", "Long", TrackingMode.OPTIONAL, 4, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
        Criterion("caff", "Caféine tardive", "Habitudes", "Non", "Oui", TrackingMode.OPTIONAL, 5, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
      )

    val rng = Random(101)
    val start = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    for (d in 0 until 45) {
      val sportHours = listOf(0.0, 0.5, 1.0, 1.25)[d % 4]
      val caff = d % 3 == 0
      // Sport strongly raises mood (+), has zero effect on prod (orthogonal modulo 3 vs modulo 4); mood drives sat.
      val mood = (2.2 + 1.9 * sportHours - (if (caff) 0.5 else 0.0) + rng.nextDouble(-0.25, 0.25)).roundToInt().coerceIn(1, 5)
      val prod = (3.0 + (if (rng.nextBoolean()) 0.8 else -0.8) + rng.nextDouble(-0.2, 0.2)).roundToInt().coerceIn(1, 5)
      val sat = (1.1 + 0.85 * mood + rng.nextDouble(-0.25, 0.25)).roundToInt().coerceIn(1, 5)
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "mood" to mood.toString(),
              "prod" to prod.toString(),
              "sport" to ValueFormatters.minutesToHhMm((sportHours * 60).roundToInt()),
              "caff" to if (caff) "1" else "0",
            ),
        )
      )
    }

    val debiasedReport =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "sat",
        includeMediatorsInModel = false,
      )
    assertEquals(2, debiasedReport.excludedMediatorCount)
    assertFalse("Mediators must be excluded from Lever ranking", debiasedReport.influences.any { it.criterion.id == "mood" })
    val sportInf = debiasedReport.influences.first { it.criterion.id == "sport" }
    assertTrue("Sport should be top lever, beta=${sportInf.standardizedBeta}", sportInf.standardizedBeta > 0.35)

    val sportMed = debiasedReport.mediationInsights.firstOrNull { it.leverCriterion.id == "sport" }
    assertNotNull("Expected mediation breakdown for sport", sportMed)
    assertTrue("Expected mood pathway in mediation", sportMed!!.pathways.any { it.mediator.id == "mood" && it.sharePercent >= 40.0 })
    assertTrue("Expected prod in non-impacted mediators", sportMed.nonImpactedMediators.any { it.id == "prod" })
  }

  @Test
  fun pillar2_asymmetricModelsDistinguishGuardrailFromCatalyst() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sleep", "Sommeil suffisant", "Santé", "Non", "Oui", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
        Criterion("creative", "Sortie créative", "Loisirs", "Non", "Oui", TrackingMode.OPTIONAL, 3, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
      )

    val start = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    // 48 days: sleep=0 drops satisfaction to 1/5 (guardrail), sleep=1 alone sits at 3/5;
    // creative=1 (with sleep=1) pushes satisfaction to 5/5 (catalyst).
    for (d in 0 until 48) {
      val sleepOk = d % 4 != 0
      val creativeOk = d % 3 == 0
      val sat =
        when {
          !sleepOk -> 1
          creativeOk -> 5
          else -> 3
        }
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "sleep" to if (sleepOk) "1" else "0",
              "creative" to if (creativeOk) "1" else "0",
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
      )
    val asym = report.asymmetricReport
    assertNotNull(asym)
    val sleepProfile = asym!!.factors.first { it.criterion.id == "sleep" }
    val creativeProfile = asym.factors.first { it.criterion.id == "creative" }
    assertEquals(AsymmetricQuadrant.GUARDRAIL, sleepProfile.quadrant)
    assertEquals(AsymmetricQuadrant.CATALYST, creativeProfile.quadrant)
  }

  @Test
  fun pillar3_detectsThresholdCliffAndConditionalSynergy() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sleep_dur", "Temps de sommeil", "Santé", "Court", "Long", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
        Criterion("sport_dur", "Durée de sport", "Santé", "0", "Long", TrackingMode.OPTIONAL, 3, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
      )

    val rng = Random(77)
    val start = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    for (d in 0 until 56) {
      val sleepH = listOf(5.0, 5.5, 6.0, 6.5, 7.25, 7.75, 8.25, 8.75)[d % 8]
      val sportH = if (d % 3 == 0) 1.0 else 0.0
      // Cliff: below 6.75h sharp drop (-1.5/h), flat above 7h.
      // Synergy: sport gives +1.2 when sleep >= 7h, -0.5 when sleep < 6.5h.
      val cliffTerm = -1.6 * max(0.0, 6.75 - sleepH)
      val synTerm =
        when {
          sportH > 0.5 && sleepH >= 7.0 -> 1.15
          sportH > 0.5 && sleepH < 6.5 -> -0.55
          else -> 0.0
        }
      val sat = (3.4 + cliffTerm + synTerm + rng.nextDouble(-0.08, 0.08)).roundToInt().coerceIn(1, 5)
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "sleep_dur" to ValueFormatters.minutesToHhMm((sleepH * 60).roundToInt()),
              "sport_dur" to ValueFormatters.minutesToHhMm((sportH * 60).roundToInt()),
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
    val sleepThr = report.thresholdInsights.firstOrNull { it.criterion.id == "sleep_dur" }
    assertNotNull("Expected sleep threshold cliff insight", sleepThr)
    assertTrue("Expected cliff knot around 6.0..7.5h, got ${sleepThr!!.knotRawValue}", sleepThr.knotRawValue in 5.8..7.6)

    val sleepInf = report.influences.first { it.criterion.id == "sleep_dur" && !it.isLagged }
    assertEquals(EffectShape.THRESHOLD_CLIFF, sleepInf.shape)

    assertTrue("Expected synergy interaction between sleep_dur and sport_dur", report.synergies.any {
      setOf(it.criterionA.id, it.criterionB.id) == setOf("sleep_dur", "sport_dur")
    })
  }

  @Test
  fun pillar4_tracksMultiDayDebtCircadianJetlagAndHiddenTradeOffs() {
    val criteria =
      listOf(
        Criterion("prod", "Productivité", "Activité", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("serenite", "Sérénité", "Mental", "1", "5", TrackingMode.OPTIONAL, 2, causalRole = CausalRole.MEDIATOR),
        Criterion("duree_sommeil", "Temps de sommeil", "Santé", "Court", "Long", TrackingMode.OPTIONAL, 3, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
        Criterion("heure_coucher", "Heure coucher", "Santé", "Tôt", "Tard", TrackingMode.OPTIONAL, 4, valueType = CriterionValueType.TIME_OF_DAY, causalRole = CausalRole.LEVER),
        Criterion("cafeine_tardive", "Caféine tardive", "Habitudes", "Non", "Oui", TrackingMode.OPTIONAL, 5, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
      )

    val start = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    val rng = Random(33)
    val sleepHistory = ArrayDeque<Double>()

    for (d in 0 until 36) {
      val caffeine = (d % 3 == 0)
      val sleepH = if (d % 9 in 0..2) 5.5 else 7.75
      val bedMins = if (d % 4 == 0) 24 * 60 + 50 else 22 * 60 + 30
      val debt3 = sleepHistory.sumOf { max(0.0, 7.25 - it) }

      // Caffeine raises prod (+), hurts serenite (-). Sleep debt lowers prod.
      val prod = (3.4 + (if (caffeine) 1.1 else -0.4) - 0.35 * debt3 + rng.nextDouble(-0.15, 0.15)).roundToInt().coerceIn(1, 5)
      val serenite = (4.2 - (if (caffeine) 1.8 else 0.0) + rng.nextDouble(-0.15, 0.15)).roundToInt().coerceIn(1, 5)

      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "prod" to prod.toString(),
              "serenite" to serenite.toString(),
              "duree_sommeil" to ValueFormatters.minutesToHhMm((sleepH * 60).roundToInt()),
              "heure_coucher" to ValueFormatters.minutesToHhMm(bedMins % 1440),
              "cafeine_tardive" to if (caffeine) "1" else "0",
            ),
        )
      )
      sleepHistory.addLast(sleepH)
      if (sleepHistory.size > 3) sleepHistory.removeFirst()
    }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "prod",
      )
    val md = report.multiDayDynamics
    assertNotNull(md)
    assertTrue("Expected circadian irregularity metric for heure_coucher", md!!.circadianMetrics.any { it.criterion.id == "heure_coucher" })
    assertTrue("Expected trade-off warning on serenite from cafeine_tardive", md.tradeOffs.any {
      it.leverCriterion.id == "cafeine_tardive" && it.harmedDimension.id == "serenite"
    })
  }

  @Test
  fun pillar5_surpriseDaysAndCommentLexicalDiscoveryFindLatentActivity() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sleep", "Sommeil", "Santé", "Court", "Long", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
      )
    val start = LocalDate.of(2026, 9, 1)
    val entries = mutableListOf<DailyEntry>()
    for (d in 0 until 32) {
      val sleepH = if (d % 2 == 0) 7.5 else 6.5
      val isWalkDay = d in setOf(4, 9, 15, 22, 28)
      val baseSat = if (d % 2 == 0) 3 else 2
      val sat = if (isWalkDay) 5 else baseSat
      val comment =
        if (isWalkDay) "Super journée avec grande marche au parc"
        else if (d % 5 == 0) "Journée calme et reposante"
        else ""
      entries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "sleep" to ValueFormatters.minutesToHhMm((sleepH * 60).roundToInt()),
            ),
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
    val sr = report.surpriseReport
    assertNotNull(sr)
    assertTrue("Expected positive surprise days", sr!!.positiveSurprises.isNotEmpty())
    assertTrue(
      "Expected 'marche' signal and NOT stopword/generic 'super'",
      sr.positiveSignals.any { it.term == "marche" } && sr.positiveSignals.none { it.term == "super" },
    )
  }

  @Test
  fun pillar6_nOf1PermutationTestAndDayRescueSimulatorWorkAccurately() {
    // 1. Exact permutation test on 14-day N-of-1 block schedule (N = 14)
    val trueEffectP =
      SurpriseAndNOf1Engine.exactOrMonteCarloPermutationPValue(
        groupA = listOf(2.0, 3.0, 2.0, 3.0, 2.0, 2.0, 3.0),
        groupB = listOf(4.0, 5.0, 4.0, 5.0, 5.0, 4.0, 4.0),
      )
    assertTrue("Expected p < 0.01 for strong causal difference, got $trueEffectP", trueEffectP < 0.01)

    val noiseP =
      SurpriseAndNOf1Engine.exactOrMonteCarloPermutationPValue(
        groupA = listOf(3.0, 4.0, 3.0, 4.0, 3.0, 4.0, 3.0),
        groupB = listOf(3.0, 4.0, 4.0, 3.0, 3.0, 4.0, 4.0),
      )
    assertTrue("Expected p > 0.30 for pure noise, got $noiseP", noiseP > 0.30)

    // 2. Counterbalanced 14-day schedule balance (7 A, 7 B)
    val sched = SurpriseAndNOf1Engine.generateCounterbalancedSchedule(14, 2026L)
    assertEquals(14, sched.length)
    assertEquals(7, sched.count { it == 'A' })
    assertEquals(7, sched.count { it == 'B' })

    // 3. Rescue simulator freezes past night duration and suggests remaining modifiable today levers
    val end = LocalDate.of(2026, 12, 31)
    val entries = DemoDataGenerator.generate90Days(end)
    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        val m = DemoDataGenerator.trackingModesForDemo[c.id]
        if (m != null) c.copy(trackingMode = m) else c
      }
    val simReport =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "satisfaction",
        todayDate = end,
        todayDraftValues = mapOf("duree_sommeil" to "05:30"),
        experiments = DemoDataGenerator.generateDemoExperiments(end),
      )
    val sim = simReport.dayRescueSimulation
    assertNotNull(sim)
    assertTrue("Simulated score should improve over baseline", sim!!.simulatedPredictedScore >= sim.baselinePredictedScore)
    assertFalse(
      "Past night sleep duration must remain frozen and not suggested as an action today",
      sim.topActions.any { it.criterion.id == "duree_sommeil" },
    )
    assertTrue(sim.frozenContextLabels.any { it.contains("Temps de sommeil") })
  }

  @Test
  fun demo90DaysAndDemoExperiment_integrateAllSixPillarsCleanly() {
    val end = LocalDate.of(2026, 12, 31)
    val entries = DemoDataGenerator.generate90Days(end)
    val exps = DemoDataGenerator.generateDemoExperiments(end)
    val criteria =
      DefaultCriteriaCatalog.all.map { c ->
        val m = DemoDataGenerator.trackingModesForDemo[c.id]
        if (m != null) c.copy(trackingMode = m) else c
      }

    val report =
      TabularAnalyticsEngine.analyze(
        criteria = criteria,
        entries = entries,
        targetCriterionId = "satisfaction",
        goal = OptimizationGoal.MAXIMIZE,
        applyBiasCorrections = true,
        includeMediatorsInModel = false,
        todayDate = end,
        experiments = exps,
      )

    assertEquals(ReliabilityTier.HIGH, report.reliability)
    assertTrue("R² with levers alone should be >= 0.40, got ${report.rSquared}", report.rSquared >= 0.40)
    assertTrue(report.excludedMediatorCount >= 3)
    assertNotNull(report.asymmetricReport)
    assertTrue("Expected mediation insights on demo", report.mediationInsights.isNotEmpty())
    assertTrue(
      "Expected lexical discovery ('marche', 'cuisine' or 'reunions') in demo comments",
      report.surpriseReport?.let { it.positiveSignals.isNotEmpty() || it.negativeSignals.isNotEmpty() } == true,
    )
    assertEquals(1, report.experimentEvaluations.size)
    val expEval = report.experimentEvaluations.first()
    assertTrue("Expected demo N-of-1 exact p-value <= 0.15, got ${expEval.exactPermutationPValue}", (expEval.exactPermutationPValue ?: 1.0) <= 0.15)
  }

  @Test
  fun lot1_nOf1BlockPermutation_washout_adherence_andDraftAutoFill() {
    // 1. Block-stratified sign-flip exact permutation cancels linear drift across blocks
    // 7 blocks where B = A + 1.0 in every block, despite strong +0.5/block upward drift
    val diffs = List(7) { 1.0 }
    val pExact = SurpriseAndNOf1Engine.exactOrMonteCarloBlockPermutationPValue(diffs)
    assertEquals(2.0 / 128.0, pExact, 1e-6)

    // 2. Inertia levers use 2-day blocks (AABB / BBAA)
    assertTrue(SurpriseAndNOf1Engine.requiresTwoDayBlocks("duree_sommeil", 0))
    assertTrue(SurpriseAndNOf1Engine.requiresTwoDayBlocks("cafeine_tardive", 0))
    assertTrue(SurpriseAndNOf1Engine.requiresTwoDayBlocks("custom_lever", 1))
    assertFalse(SurpriseAndNOf1Engine.requiresTwoDayBlocks("meditation_gratitude", 0))

    val sched2 = SurpriseAndNOf1Engine.generateCounterbalancedSchedule(16, seed = 99L, blockSize = 2)
    assertEquals(16, sched2.length)
    assertEquals(2, SurpriseAndNOf1Engine.inferBlockArmSize(sched2))
    assertEquals(8, sched2.count { it == 'A' })
    assertEquals(8, sched2.count { it == 'B' })

    // 3. Washout exclusion & unverified adherence not forced to 100% + ITT low-adherence note
    val start = LocalDate.of(2026, 11, 1)
    val sportCrit = DefaultCriteriaCatalog.all.first { it.id == "duree_sport" }
    val satCrit = DefaultCriteriaCatalog.all.first { it.id == "satisfaction" }
    val boolCrit = DefaultCriteriaCatalog.all.first { it.id == "cafeine_tardive" }
    val expDur =
      NOf1Experiment(
        id = "exp_washout",
        title = "Défi 16 j : Sport",
        leverCriterionId = "duree_sport",
        targetCriterionId = "satisfaction",
        controlLabelA = "Habituel",
        interventionLabelB = "Sport 45m",
        interventionRawValueB = "00:45",
        controlRawValueA = "",
        outcomeLagDays = 0,
        startDate = start.toString(),
        durationDays = 16,
        scheduleAB = "AABBBBAABBAABBAA",
        // Only 4 days manually verified: 2 true, 2 false -> 50% adherence (< 70%), NOT 100%
        manualAdherenceByDate =
          mapOf(
            start.toString() to true,
            start.plusDays(1).toString() to false,
            start.plusDays(2).toString() to true,
            start.plusDays(3).toString() to false,
          ),
        status = ExperimentStatus.COMPLETED,
      )

    // Entries only contain satisfaction (no duree_sport recorded), so auto-adherence is null.
    // On transition days, carryover gives noisy score 3; on steady days, A=2 and B=5.
    val entriesMap =
      (0 until 16).associate { idx ->
        val d = start.plusDays(idx.toLong())
        val assign = expDur.scheduleAB[idx]
        val isTransition = idx > 0 && expDur.scheduleAB[idx - 1] != assign
        val score =
          when {
            isTransition -> 3
            assign == 'B' -> 5
            else -> 2
          }
        d.toString() to DailyEntry(date = d.toString(), values = mapOf("satisfaction" to score.toString()))
      }

    val evalRes = SurpriseAndNOf1Engine.evaluateExperiment(expDur, listOf(satCrit, sportCrit), entriesMap)
    assertEquals(4, evalRes.verifiedAdherenceDays)
    assertEquals(50, evalRes.adherencePercent)
    assertTrue("Expected transition washout days excluded, got ${evalRes.washoutExcludedDays}", evalRes.washoutExcludedDays >= 4)
    assertEquals(4, evalRes.completeBlocksCount)
    assertEquals(5.0, evalRes.meanB!!, 1e-6)
    assertEquals(2.0, evalRes.meanA!!, 1e-6)
    assertTrue("Expected ITT verdict", evalRes.verdictFr.contains("ITT"))
    assertTrue("Expected low adherence note", evalRes.verdictFr.contains("50 %"))

    // 4. Draft auto-fill: NEVER auto-fill DURATION, ONLY auto-fill BOOLEAN
    assertEquals(null, SurpriseAndNOf1Engine.resolveDraftAutoFillValue(expDur, sportCrit, start.plusDays(2)))
    val expBool = expDur.copy(leverCriterionId = "cafeine_tardive", interventionRawValueB = "0", controlRawValueA = "1")
    assertEquals("0", SurpriseAndNOf1Engine.resolveDraftAutoFillValue(expBool, boolCrit, start.plusDays(2)))
    assertEquals("1", SurpriseAndNOf1Engine.resolveDraftAutoFillValue(expBool, boolCrit, start))
  }

  @Test
  fun lot1_fdrAndWeekendControl_suppressFalsePositivesInTradeOffsAndSynergies() {
    // 1. Verify Student-t p-value and Benjamini-Hochberg FDR helpers
    val pClose05 = AsymmetricAndNonLinearEngine.twoSidedStudentTPValue(1.984, 100.0)
    assertEquals(0.05, pClose05, 0.005)
    val passing =
      AsymmetricAndNonLinearEngine.benjaminiHochbergPassingIndices(
        listOf(0.002, 0.04, 0.20, 0.45, 0.80, 0.90),
        fdrQ = 0.15,
      )
    assertEquals(setOf(0, 1), passing)

    // 2. Weekend confounding in detectCrossTargetTradeOffs:
    // A weekday-only lever ("work_focus" = 1 on weekdays, 0 on weekends) appears correlated with
    // higher target ("prod") and lower "serenite" ONLY because weekends have lower prod and higher serenite.
    // Once isWeekend is controlled, it must NOT be flagged as a false trade-off!
    val criteria =
      listOf(
        Criterion("prod", "Productivité", "Activité", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("serenite", "Sérénité", "Mental", "1", "5", TrackingMode.OPTIONAL, 2, causalRole = CausalRole.MEDIATOR),
        Criterion("work_focus", "Session bureau", "Activité", "Non", "Oui", TrackingMode.OPTIONAL, 3, valueType = CriterionValueType.BOOLEAN, causalRole = CausalRole.LEVER),
      )
    val rng = Random(515)
    val start = LocalDate.of(2026, 9, 7) // Monday
    val entries =
      (0 until 42).map { d ->
        val date = start.plusDays(d.toLong())
        val isWeekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        // work_focus happens on 90% of weekdays and 10% of weekends, with ZERO true effect on serenite
        val workFocus = if (!isWeekend) (d % 10 != 0) else (d % 13 == 0)
        val prod = (if (workFocus) 4.5 else 2.2) + rng.nextDouble(-0.2, 0.2)
        val serenite = (if (isWeekend) 4.6 else 2.4) + rng.nextDouble(-0.2, 0.2)
        DailyEntry(
          date = date.toString(),
          values =
            mapOf(
              "prod" to prod.roundToInt().coerceIn(1, 5).toString(),
              "serenite" to serenite.roundToInt().coerceIn(1, 5).toString(),
              "work_focus" to if (workFocus) "1" else "0",
            ),
        )
      }

    val report = TabularAnalyticsEngine.analyze(criteria, entries, "prod")
    val spuriousTradeOff =
      report.multiDayDynamics?.tradeOffs?.any {
        it.leverCriterion.id == "work_focus" && it.harmedDimension.id == "serenite"
      } == true
    assertFalse("Weekend-confounded lever must NOT trigger a false hidden trade-off", spuriousTradeOff)
  }

  @Test
  fun lot1_huberIrlsAndAtypicalWeight_protectSleepSlopeFromFluOutliers() {
    val criteria =
      listOf(
        Criterion("sat", "Satisfaction", "Bien-être", "1", "5", TrackingMode.REQUIRED, 1, causalRole = CausalRole.OUTCOME),
        Criterion("sleep", "Temps de sommeil", "Santé", "Court", "Long", TrackingMode.REQUIRED, 2, valueType = CriterionValueType.DURATION, causalRole = CausalRole.LEVER),
      )

    val start = LocalDate.of(2026, 9, 1)
    val rng = Random(2027)
    val normalEntries = mutableListOf<DailyEntry>()
    for (d in 0 until 40) {
      val sleepH = 5.5 + (d % 6) * 0.5 // 5.5h .. 8.0h
      // True positive linear relationship: more sleep -> higher satisfaction
      val sat = (1.2 + 0.48 * sleepH + rng.nextDouble(-0.15, 0.15)).roundToInt().coerceIn(1, 5)
      normalEntries.add(
        DailyEntry(
          date = start.plusDays(d.toLong()).toString(),
          values =
            mapOf(
              "sat" to sat.toString(),
              "sleep" to ValueFormatters.minutesToHhMm((sleepH * 60).roundToInt()),
            ),
        )
      )
    }

    // Inject 3 severe flu days (11h sleep, satisfaction = 1/5) WITHOUT atypical flag -> Huber-IRLS must protect slope
    val withUnmarkedFlu =
      normalEntries +
        (0 until 3).map { k ->
          DailyEntry(
            date = start.plusDays(40L + k).toString(),
            values = mapOf("sat" to "1", "sleep" to "11:00"),
          )
        }

    // Direct comparison inside fitBestRidgeGcv: Huber-IRLS vs plain L2 on contaminated data
    val n = withUnmarkedFlu.size
    val sleepArr = DoubleArray(n) { ValueFormatters.hhMmToMinutes(withUnmarkedFlu[it].values["sleep"]!!)!! / 60.0 }
    val satArr = DoubleArray(n) { withUnmarkedFlu[it].values["sat"]!!.toDouble() }
    val unitW = DoubleArray(n) { 1.0 }
    val (mx, sx) = TabularAnalyticsEngine.weightedMeanAndStd(sleepArr, unitW)
    val (my, sy) = TabularAnalyticsEngine.weightedMeanAndStd(satArr, unitW)
    val zMat = Array(n) { i -> doubleArrayOf((sleepArr[i] - mx) / sx) }
    val yStd = DoubleArray(n) { i -> (satArr[i] - my) / sy }

    val l2Sol = TabularAnalyticsEngine.fitBestRidgeGcv(zMat, yStd, unitW, doubleArrayOf(1.0), useHuberIrls = false)
    val huberSol = TabularAnalyticsEngine.fitBestRidgeGcv(zMat, yStd, unitW, doubleArrayOf(1.0), useHuberIrls = true)
    assertTrue(
      "Expected Huber-IRLS slope (${huberSol.beta[0]}) to be stronger/more positive than L2 (${l2Sol.beta[0]}) under flu outliers",
      huberSol.beta[0] > l2Sol.beta[0] + 0.15,
    )

    // Marking flu days as atypical (x0.25 weight) further preserves positive sleep slope in full analyze()
    val withMarkedFlu =
      normalEntries +
        (0 until 3).map { k ->
          DailyEntry(
            date = start.plusDays(40L + k).toString(),
            values = mapOf("sat" to "1", "sleep" to "11:00"),
            metadata = EntryMetadata(isAtypical = true),
          )
        }
    val reportMarked = TabularAnalyticsEngine.analyze(criteria, withMarkedFlu, "sat")
    val sleepBetaMarked = reportMarked.influences.first { it.criterion.id == "sleep" && !it.isLagged }.standardizedBeta
    assertTrue("Expected positive sleep beta with atypical flag + Huber-IRLS, got $sleepBetaMarked", sleepBetaMarked > 0.35)
  }
}
