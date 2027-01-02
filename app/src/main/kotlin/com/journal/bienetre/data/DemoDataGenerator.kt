package com.journal.bienetre.data

import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.EntryMetadata
import com.journal.bienetre.model.ExperimentStatus
import com.journal.bienetre.model.LifeMilestone
import com.journal.bienetre.model.NOf1Experiment
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Generates a realistic 90-day multi-format synthetic dataset with causal hierarchy
 * (Levers -> Mediators -> Outcome), sleep cliff threshold (< 6h45) and 3-night sleep debt,
 * sport × sleep synergy, caffeine productivity-vs-serenity trade-off, surprise days with latent
 * activities in free-text comments ("marche", "cuisine", "réunions"), realistic submission
 * paradata, and a completed 14-day N-of-1 experiment ready for exact permutation testing.
 */
object DemoDataGenerator {
  val trackingModesForDemo: Map<String, TrackingMode> =
    mapOf(
      "satisfaction" to TrackingMode.REQUIRED,
      "humeur" to TrackingMode.REQUIRED,
      "energie" to TrackingMode.REQUIRED,
      "sommeil" to TrackingMode.REQUIRED,
      "nourriture" to TrackingMode.REQUIRED,
      "serenite" to TrackingMode.OPTIONAL,
      "sport" to TrackingMode.OPTIONAL,
      "relations" to TrackingMode.OPTIONAL,
      "productivite" to TrackingMode.OPTIONAL,
      "heure_coucher" to TrackingMode.OPTIONAL,
      "duree_sommeil" to TrackingMode.OPTIONAL,
      "duree_sport" to TrackingMode.OPTIONAL,
      "cafeine_tardive" to TrackingMode.OPTIONAL,
      "contexte_journee" to TrackingMode.OPTIONAL,
      "pas" to TrackingMode.OPTIONAL,
      "temps_ecran" to TrackingMode.OPTIONAL,
    )

  private const val DEMO_N1_SCHEDULE = "ABBAABABBAABBA"

  fun generateDemoExperiments(endDate: LocalDate = LocalDate.now()): List<NOf1Experiment> {
    val start = endDate.minusDays(27)
    return listOf(
      NOf1Experiment(
        id = "demo_n1_caffeine",
        title = "Défi 14 j : Zéro caféine après 15h",
        leverCriterionId = "cafeine_tardive",
        targetCriterionId = "satisfaction",
        controlLabelA = "Caféine autorisée (Oui)",
        interventionLabelB = "Zéro caféine après 15h (Non)",
        interventionRawValueB = "0",
        controlRawValueA = "1",
        outcomeLagDays = 1,
        startDate = start.toString(),
        durationDays = 14,
        scheduleAB = DEMO_N1_SCHEDULE,
        status = ExperimentStatus.COMPLETED,
      )
    )
  }

  fun generateDemoMilestones(endDate: LocalDate = LocalDate.now()): List<LifeMilestone> =
    listOf(
      LifeMilestone(
        date = endDate.minusDays(42).toString(),
        title = "Nouveau rythme sommeil & sport",
      )
    )

  fun generate90Days(endDate: LocalDate = LocalDate.now()): List<DailyEntry> {
    val rng = Random(42)
    val entries = mutableListOf<DailyEntry>()
    val zone = ZoneId.systemDefault()

    var prevLateCaffeine = false
    var prevBedHours = 23.0
    var prevSleepHours = 7.5
    var prevSatisfaction = 3.4
    val recentSleepDeficits = ArrayDeque<Double>()
    val recentBedHours = ArrayDeque<Double>()

    val n1Start = endDate.minusDays(27)

    // Simulate 4 realistic MNAR skipped days (outside the dayOffset 14..27 N-of-1 block)
    val totalSpan = 94
    val skippedOffsets = setOf(71, 53, 35, 10)

    for (dayOffset in (totalSpan - 1) downTo 0) {
      val date = endDate.minusDays(dayOffset.toLong())
      val isWeekend =
        date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
      val progress = (totalSpan - 1 - dayOffset) / (totalSpan - 1.0)

      val profileRoll = rng.nextDouble()
      val isActiveSocialDay = (isWeekend && profileRoll < 0.65) || (!isWeekend && profileRoll < 0.24)
      val isFocusedFlowDay = !isActiveSocialDay && profileRoll < 0.54
      val isRushWorkDay = !isWeekend && !isActiveSocialDay && !isFocusedFlowDay && rng.nextDouble() < 0.45

      val n1DayIdx = java.time.temporal.ChronoUnit.DAYS.between(n1Start, date).toInt()
      val lateCaffeine =
        if (n1DayIdx in 0..13) {
          DEMO_N1_SCHEDULE[n1DayIdx] == 'A'
        } else {
          isRushWorkDay || rng.nextDouble() < (if (isWeekend) 0.16 else 0.34 - 0.10 * progress)
        }

      // Bedtime centered around 22:30..01:30 (crossing midnight), higher jetlag on some days
      val bedOffsetMinutes =
        (55 - 15 * progress + (if (lateCaffeine) 40 else 0) + (if (isWeekend) 35 else 0) + rng.nextDouble(-45.0, 60.0))
          .roundToInt()
          .coerceIn(10, 220)
      val bedClockMinutes = (22 * 60 + bedOffsetMinutes) % 1440
      val bedHoursContinuous = 22.0 + bedOffsetMinutes / 60.0

      // Sleep duration of the night ending on `date` depends on PREVIOUS day's late caffeine!
      val inN1Outcome = n1DayIdx in 1..14
      val sleepNoise = if (inN1Outcome) rng.nextDouble(-0.45, 0.45) else rng.nextDouble(-1.35, 1.15)
      val sleepHours =
        (7.40 - (if (prevLateCaffeine) (if (inN1Outcome) 1.20 else 0.70) else 0.0) +
          (if (isWeekend) 0.25 else 0.0) + sleepNoise)
          .coerceIn(4.75, 9.5)
      val sleepMinutes = ((sleepHours * 60.0) / 15.0).roundToInt() * 15

      val sportMinutes =
        when {
          isActiveSocialDay -> listOf(45, 60, 75, 90)[rng.nextInt(4)]
          isFocusedFlowDay -> listOf(0, 30, 45)[rng.nextInt(3)]
          else -> listOf(0, 0, 15, 30)[rng.nextInt(4)]
        }
      val sportScore =
        when {
          sportMinutes >= 60 -> 5
          sportMinutes >= 45 -> 4
          sportMinutes >= 30 -> 3
          sportMinutes > 0 -> 2
          else -> 1
        }

      val relationsScore =
        when {
          isActiveSocialDay -> if (rng.nextDouble() < 0.72) 5 else 4
          isFocusedFlowDay -> if (rng.nextDouble() < 0.45) 3 else 4
          else -> listOf(1, 2, 2, 3, 4)[rng.nextInt(5)]
        }

      val contextText =
        when {
          isWeekend && isActiveSocialDay -> if (rng.nextDouble() < 0.6) "Sortie & amis" else "Famille"
          isWeekend -> "Repos & loisirs"
          isFocusedFlowDay -> "Télétravail"
          isRushWorkDay -> "Rush bureau"
          isActiveSocialDay -> "Bureau & sport"
          else -> "Bureau"
        }

      // Passive objective signals (steps & screen time)
      val stepsCount =
        (4200 + sportMinutes * 75 + (if (isActiveSocialDay) 2800 else 0) + rng.nextInt(-900, 1200))
          .coerceIn(1800, 18500)
      val screenMins =
        (295 - sportMinutes - (if (isActiveSocialDay) 55 else 0) + (if (lateCaffeine) 40 else 0) + rng.nextInt(-45, 55))
          .coerceIn(75, 480)

      // Latent unmeasured factors -> surprise days detected in free comments
      val isSurprisePositive = !isRushWorkDay && dayOffset in setOf(82, 68, 56, 44, 38, 8, 5)
      val isSurpriseNegative = !isSurprisePositive && dayOffset in setOf(76, 61, 49, 36, 11)
      val latentBonus = if (isSurprisePositive) 1.35 else if (isSurpriseNegative) -1.35 else 0.0

      // Paradata simulation
      val isBatchBackfillDay = dayOffset in setOf(65, 41, 12)
      val isBatchPrevFollowup = dayOffset in setOf(64, 40, 11)
      val isStraightlined = !isBatchBackfillDay && !isBatchPrevFollowup && !isSurprisePositive && !isSurpriseNegative &&
        dayOffset in setOf(78, 59, 47, 34, 29, 9, 4)
      val isLateNightSubmit = !isBatchBackfillDay && !isStraightlined && rng.nextDouble() < 0.14

      val submitMinutes =
        when {
          isLateNightSubmit -> rng.nextInt(15, 115)
          isBatchBackfillDay || isBatchPrevFollowup -> 19 * 60 + rng.nextInt(0, 45)
          else -> 20 * 60 + rng.nextInt(15, 195)
        }

      val submitZoned =
        when {
          isBatchBackfillDay ->
            date.plusDays(1).atTime(submitMinutes / 60, submitMinutes % 60).atZone(zone)
          isBatchPrevFollowup ->
            date.atTime(submitMinutes / 60, submitMinutes % 60).atZone(zone)
          isLateNightSubmit ->
            date.plusDays(1).atTime(submitMinutes / 60, submitMinutes % 60).atZone(zone)
          else ->
            date.atTime(submitMinutes / 60, submitMinutes % 60).atZone(zone)
        }
      val submittedAtEpochMs =
        if (isBatchBackfillDay) {
          date.plusDays(1).atTime(19, 10).atZone(zone).toInstant().toEpochMilli()
        } else if (isBatchPrevFollowup) {
          date.atTime(19, 12).atZone(zone).toInstant().toEpochMilli()
        } else {
          submitZoned.toInstant().toEpochMilli()
        }
      val delayH =
        if (isBatchBackfillDay) 15.2
        else if (isBatchPrevFollowup) 0.0
        else if (rng.nextDouble() < 0.09) 14.0 + rng.nextDouble(2.0, 22.0)
        else ValueFormatters.computeRetrospectiveDelayHours(date, submitZoned)

      val activeDurMs =
        if (isStraightlined) rng.nextLong(1400L, 2600L)
        else rng.nextLong(14_000L, 34_000L)

      if (dayOffset in skippedOffsets) {
        prevLateCaffeine = true
        prevBedHours = 24.5
        prevSleepHours = 5.5
        prevSatisfaction = 2.0
        continue
      }

      // Compute multi-day cumulative sleep debt & circadian jetlag from prior days
      val sleepDebt3d = recentSleepDeficits.sum()
      val bedJetlag =
        if (recentBedHours.size >= 3) abs(bedHoursContinuous - recentBedHours.average()) else 0.0

      // True sleep cliff below 6.75h, plateau above 7.5h
      val sleepCliffPenalty = max(0.0, 6.75 - sleepHours) * 1.45
      val sleepBonusPlateau = (sleepHours - 6.75).coerceIn(0.0, 0.85) * 0.45
      // Sport × Sleep synergy: sport boosts well-being when sleep >= 6.5h, drains when exhausted
      val sportHours = sportMinutes / 60.0
      val sportSynergyEffect =
        if (sleepHours >= 6.5) 0.85 * sportHours else -0.35 * sportHours
      val lateNightBias = if (isLateNightSubmit) -0.40 else 0.0

      val sommeilScore =
        (4.35 - sleepCliffPenalty * 0.85 + sleepBonusPlateau -
          (if (prevLateCaffeine) 0.75 else 0.0) -
          0.35 * bedJetlag +
          (if (prevBedHours > 24.2) -0.45 else 0.0) +
          rng.nextDouble(-0.35, 0.35))
          .roundToInt()
          .coerceIn(1, 5)

      val nourritureScore =
        (2.8 + 0.55 * progress + (if (isFocusedFlowDay) 0.65 else 0.15) -
          (if (lateCaffeine) 0.55 else 0.0) + rng.nextDouble(-0.45, 0.45))
          .roundToInt()
          .coerceIn(1, 5)

      // Mediators driven clearly by Levers (for clean Pillar 1 mediation decomposition)
      val sereniteScore =
        (2.7 + 0.45 * progress + 0.65 * sportSynergyEffect + (if (isWeekend) 0.45 else 0.0) -
          (if (lateCaffeine) 0.75 else 0.0) - (if (prevLateCaffeine) 0.45 else 0.0) -
          (if (isRushWorkDay) 0.65 else 0.0) + lateNightBias + rng.nextDouble(-0.35, 0.35))
          .roundToInt()
          .coerceIn(1, 5)

      // Hidden trade-off: lateCaffeine & Rush work raise productivity while hurting serenity & next-day sleep/energy
      val productiviteScore =
        (2.4 + 0.30 * sommeilScore + (if (isFocusedFlowDay) 0.85 else 0.0) +
          (if (isRushWorkDay) 0.75 else 0.0) + (if (lateCaffeine) 0.65 else 0.0) +
          rng.nextDouble(-0.35, 0.35))
          .roundToInt()
          .coerceIn(1, 5)

      val energieScore =
        (3.15 - sleepCliffPenalty * 0.80 + 0.45 * sportSynergyEffect - 0.35 * sleepDebt3d -
          0.30 * bedJetlag - (if (prevLateCaffeine) 0.70 else 0.0) -
          0.30 * max(0.0, 6.5 - prevSleepHours) + rng.nextDouble(-0.30, 0.30))
          .roundToInt()
          .coerceIn(1, 5)

      val humeurScore =
        (1.65 + 0.32 * energieScore + 0.35 * relationsScore + 0.30 * sereniteScore +
          0.35 * sportSynergyEffect + (if (isWeekend) 0.30 else 0.0) +
          0.5 * latentBonus + lateNightBias + rng.nextDouble(-0.30, 0.30))
          .roundToInt()
          .coerceIn(1, 5)

      // Causal outcome Satisfaction: driven by Levers (directly + via mediators) + surprise residual
      val catalystPeak = if (relationsScore >= 5 && sportMinutes >= 45) 0.55 else 0.0
      val n1CaffPenalty = if (n1DayIdx in 1..14) 0.95 else 0.55
      val satFloat =
        2.75 - sleepCliffPenalty + sleepBonusPlateau +
          0.75 * sportSynergyEffect +
          0.32 * (relationsScore - 3.0) +
          0.24 * (nourritureScore - 3.0) -
          n1CaffPenalty * (if (prevLateCaffeine) 1.0 else 0.0) -
          0.22 * (if (lateCaffeine) 1.0 else 0.0) -
          0.32 * sleepDebt3d -
          0.28 * bedJetlag +
          catalystPeak +
          0.30 * progress +
          0.12 * (prevSatisfaction - 3.0) +
          latentBonus +
          lateNightBias +
          rng.nextDouble(-0.28, 0.28)
      val satisfactionScore = satFloat.roundToInt().coerceIn(1, 5)

      val values =
        if (isStraightlined) {
          val flat = listOf("3", "4")[dayOffset % 2]
          buildMap {
            put("satisfaction", flat)
            put("humeur", flat)
            put("energie", flat)
            put("sommeil", flat)
            put("nourriture", flat)
            put("serenite", flat)
            put("sport", flat)
            put("relations", flat)
            put("productivite", flat)
            put("heure_coucher", ValueFormatters.minutesToHhMm(bedClockMinutes))
            put("duree_sommeil", ValueFormatters.minutesToHhMm(sleepMinutes))
            put("cafeine_tardive", if (lateCaffeine) "1" else "0")
            put("contexte_journee", contextText)
            put("pas", stepsCount.toString())
            put("temps_ecran", ValueFormatters.minutesToHhMm(screenMins))
          }
        } else {
          buildMap {
            put("satisfaction", satisfactionScore.toString())
            put("humeur", humeurScore.toString())
            put("energie", energieScore.toString())
            put("sommeil", sommeilScore.toString())
            put("nourriture", nourritureScore.toString())
            put("serenite", sereniteScore.toString())
            put("sport", sportScore.toString())
            put("relations", relationsScore.toString())
            put("productivite", productiviteScore.toString())
            put("heure_coucher", ValueFormatters.minutesToHhMm(bedClockMinutes))
            put("duree_sommeil", ValueFormatters.minutesToHhMm(sleepMinutes))
            if (sportMinutes > 0 || rng.nextDouble() < 0.55) {
              put("duree_sport", ValueFormatters.minutesToHhMm(sportMinutes))
            }
            put("cafeine_tardive", if (lateCaffeine) "1" else "0")
            put("contexte_journee", contextText)
            put("pas", stepsCount.toString())
            put("temps_ecran", ValueFormatters.minutesToHhMm(screenMins))
          }
        }

      val comment =
        when {
          isSurprisePositive ->
            if (dayOffset % 2 == 0) "Grande marche en forêt à midi et cuisine maison le soir"
            else "Belle marche au soleil puis cuisine tranquille en musique"
          isSurpriseNegative ->
            if (dayOffset % 2 == 0) "Tunnel de réunions tendues toute l'après-midi"
            else "Trop de réunions imprévues et fatigue mentale en fin de journée"
          satisfactionScore >= 4 && sportMinutes >= 60 -> "Belle séance de sport et soirée conviviale"
          satisfactionScore >= 4 && contextText == "Télétravail" -> "Journée calme, très bonne concentration"
          sommeilScore <= 2 && prevLateCaffeine -> "Nuit hachée après un café tardif la veille"
          else -> ""
        }

      val metadata =
        EntryMetadata(
          submittedAtEpochMs = submittedAtEpochMs,
          activeDurationMs = activeDurMs,
          interactionCount = values.size,
          editCount = if (dayOffset % 17 == 0) 1 else 0,
          retrospectiveDelayHours = delayH,
          submitMinutesOfDay = submitMinutes,
          orderCounterbalanced = dayOffset < 35,
          passiveSensorCount = if (dayOffset < 45) 1 else 0,
        )

      entries.add(
        DailyEntry(
          date = date.toString(),
          values = values,
          comment = comment,
          updatedAt = submittedAtEpochMs,
          metadata = metadata,
        )
      )

      recentSleepDeficits.addLast(max(0.0, 7.0 - sleepHours))
      if (recentSleepDeficits.size > 3) recentSleepDeficits.removeFirst()
      recentBedHours.addLast(bedHoursContinuous)
      if (recentBedHours.size > 7) recentBedHours.removeFirst()

      prevLateCaffeine = lateCaffeine
      prevBedHours = bedHoursContinuous
      prevSleepHours = sleepHours
      prevSatisfaction = satisfactionScore.toDouble()
    }

    return entries
  }
}
