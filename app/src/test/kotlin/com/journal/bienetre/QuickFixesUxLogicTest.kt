package com.journal.bienetre

import androidx.compose.ui.graphics.Color
import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionSmartDefaults
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DefaultCriteriaCatalog
import com.journal.bienetre.model.TrackingMode
import com.journal.bienetre.model.ValueFormatters
import com.journal.bienetre.ui.theme.scoreContainerColor
import com.journal.bienetre.ui.theme.scoreOnContainerColor
import com.journal.bienetre.ui.theme.scoreOnSoftBackgroundColor
import com.journal.bienetre.ui.theme.scoreSoftBackgroundColor
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickFixesUxLogicTest {
  private fun findDefaultCriterion(id: String): Criterion =
    DefaultCriteriaCatalog.all.first { it.id == id }

  @Test
  fun timeDefaults_useSemanticFallback_yesterdayPriority_andCircularMedian() {
    val today = LocalDate.of(2027, 1, 1)
    val wakeCrit = findDefaultCriterion("heure_lever")
    val bedCrit = findDefaultCriterion("heure_coucher")

    // Without history: wake -> 07:00, bed -> 23:00
    val wakeEmpty = CriterionSmartDefaults.computeForCriterion(wakeCrit, today, emptyMap())
    assertEquals(7 * 60, wakeEmpty.defaultMinutes)
    assertNull(wakeEmpty.yesterdayMinutes)
    assertFalse(wakeEmpty.hasHistory)

    val bedEmpty = CriterionSmartDefaults.computeForCriterion(bedCrit, today, emptyMap())
    assertEquals(23 * 60, bedEmpty.defaultMinutes)

    // Yesterday value takes priority when present
    val entriesWithYesterday =
      mapOf(
        today.minusDays(1).toString() to
          DailyEntry(today.minusDays(1).toString(), mapOf("heure_lever" to "06:45")),
        today.minusDays(3).toString() to
          DailyEntry(today.minusDays(3).toString(), mapOf("heure_lever" to "08:30")),
      )
    val wakeFromYesterday =
      CriterionSmartDefaults.computeForCriterion(wakeCrit, today, entriesWithYesterday)
    assertEquals(6 * 60 + 45, wakeFromYesterday.defaultMinutes)
    assertEquals(6 * 60 + 45, wakeFromYesterday.yesterdayMinutes)
    assertTrue(wakeFromYesterday.hasHistory)

    // Circular median around midnight: 23:45 and 00:15 -> 00:00 (0 min), not 12:00 (720 min)
    val entriesAroundMidnight =
      mapOf(
        today.minusDays(2).toString() to
          DailyEntry(today.minusDays(2).toString(), mapOf("heure_coucher" to "23:45")),
        today.minusDays(4).toString() to
          DailyEntry(today.minusDays(4).toString(), mapOf("heure_coucher" to "00:15")),
      )
    val bedCircular =
      CriterionSmartDefaults.computeForCriterion(bedCrit, today, entriesAroundMidnight)
    assertEquals(0, bedCircular.defaultMinutes)
    assertNull(bedCircular.yesterdayMinutes)
    assertTrue(bedCircular.hasHistory)
  }

  @Test
  fun durationDefaults_andPickerRangeClamp_coverPerCriterionAndFull24Hours() {
    val today = LocalDate.of(2027, 1, 1)
    assertEquals(
      45,
      CriterionSmartDefaults.computeForCriterion(
          findDefaultCriterion("duree_sport"),
          today,
          emptyMap(),
        )
        .defaultMinutes,
    )
    assertEquals(
      150,
      CriterionSmartDefaults.computeForCriterion(
          findDefaultCriterion("temps_ecran"),
          today,
          emptyMap(),
        )
        .defaultMinutes,
    )
    assertEquals(
      240,
      CriterionSmartDefaults.computeForCriterion(
          findDefaultCriterion("ensoleillement"),
          today,
          emptyMap(),
        )
        .defaultMinutes,
    )
    assertEquals(
      450,
      CriterionSmartDefaults.computeForCriterion(
          findDefaultCriterion("duree_sommeil"),
          today,
          emptyMap(),
        )
        .defaultMinutes,
    )

    // Range bug fix: 15h, 16h, and 24h00 are valid durations
    for (h in listOf(15, 16, 24)) {
      val (clampedH, clampedM) = CriterionSmartDefaults.clampDurationPickerSelection(h, 0)
      val formatted = ValueFormatters.minutesToHhMm(clampedH * 60 + clampedM)
      assertTrue(ValueFormatters.isValidValue(CriterionValueType.DURATION, formatted))
    }

    // Selecting 24h must clamp minutes to 0 so duration never exceeds 1440 min
    assertEquals(24 to 0, CriterionSmartDefaults.clampDurationPickerSelection(24, 35))
  }

  @Test
  fun passiveMerge_fillsOnlyEmptyTrackedFields_flagsConflicts_andAsksForUntracked() {
    val criteria =
      listOf(
        findDefaultCriterion("duree_sommeil").copy(trackingMode = TrackingMode.OPTIONAL),
        findDefaultCriterion("temps_ecran").copy(trackingMode = TrackingMode.OPTIONAL),
        findDefaultCriterion("duree_sport").copy(trackingMode = TrackingMode.OPTIONAL),
        findDefaultCriterion("pas").copy(trackingMode = TrackingMode.NONE),
        findDefaultCriterion("fc_repos").copy(trackingMode = TrackingMode.NONE),
      )

    val currentDraft =
      mapOf(
        "duree_sommeil" to "06:30", // user edited manually, differs from 07:15
        "duree_sport" to "1h", // semantically equal to 01:00
      )
    val suggested =
      mapOf(
        "duree_sommeil" to "07:15",
        "temps_ecran" to "02:45",
        "duree_sport" to "01:00",
        "pas" to "8200",
        "fc_repos" to "58",
      )
    val sources =
      mapOf(
        "duree_sommeil" to "Health Connect",
        "temps_ecran" to "Temps d'écran",
        "duree_sport" to "Health Connect",
        "pas" to "Health Connect",
        "fc_repos" to "Health Connect",
      )

    val plan =
      CriterionSmartDefaults.planPassiveMerge(
        criteria = criteria,
        currentDraft = currentDraft,
        suggestedValues = suggested,
        sourcesById = sources,
        declinedUntrackedIds = setOf("fc_repos"),
      )

    // Empty tracked field is filled
    assertEquals(mapOf("temps_ecran" to "02:45"), plan.autoFilledValues)
    // Semantically equal field gets source badge without conflict, empty filled gets badge
    assertEquals("Temps d'écran", plan.autoFilledBadges["temps_ecran"])
    assertEquals("Health Connect", plan.autoFilledBadges["duree_sport"])
    // Different manual value creates conflict instead of overwriting
    assertEquals(setOf("duree_sommeil"), plan.conflicts.keys)
    assertEquals("07:15", plan.conflicts["duree_sommeil"]?.rawValue)
    // Untracked criteria are proposed (excluding previously declined fc_repos)
    assertEquals(setOf("pas"), plan.untrackedProposals.keys)
  }

  @Test
  fun scoreColors_meetWcagAAContrast_forAllScores1To5() {
    for (score in 1..5) {
      val containerRatio =
        contrastRatio(scoreContainerColor(score), scoreOnContainerColor(score))
      assertTrue(
        "Score $score container contrast $containerRatio < 4.5",
        containerRatio >= 4.5,
      )

      val softRatio =
        contrastRatio(scoreSoftBackgroundColor(score), scoreOnSoftBackgroundColor(score))
      assertTrue(
        "Score $score soft badge contrast $softRatio < 4.5",
        softRatio >= 4.5,
      )
    }
  }

  private fun contrastRatio(a: Color, b: Color): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val lighter = max(la, lb)
    val darker = min(la, lb)
    return (lighter + 0.05) / (darker + 0.05)
  }

  private fun relativeLuminance(c: Color): Double {
    fun linearize(channel: Float): Double {
      val d = channel.toDouble()
      return if (d <= 0.04045) d / 12.92 else ((d + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * linearize(c.red) + 0.7152 * linearize(c.green) + 0.0722 * linearize(c.blue)
  }
}
