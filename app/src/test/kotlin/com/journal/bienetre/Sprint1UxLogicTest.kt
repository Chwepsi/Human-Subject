package com.journal.bienetre

import com.journal.bienetre.model.Criterion
import com.journal.bienetre.model.CriterionValueType
import com.journal.bienetre.model.DailyEntry
import com.journal.bienetre.model.DailyFormFlowLogic
import com.journal.bienetre.model.DraftJsonCodec
import com.journal.bienetre.model.EntryDraft
import com.journal.bienetre.model.TrackingMode
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Sprint1UxLogicTest {
  private fun crit(
    id: String,
    mode: TrackingMode = TrackingMode.REQUIRED,
    type: CriterionValueType = CriterionValueType.SCALE_5,
    order: Int = 1,
  ) = Criterion(id, id, "Cat", "Bas", "Haut", mode, order, valueType = type)

  @Test
  fun draftJsonCodec_roundTripsSpecialCharactersAndMetadata() {
    val draft =
      EntryDraft(
        date = "2027-01-01",
        values =
          mapOf(
            "satisfaction" to "4",
            "contexte_journee" to "Réunion \"client\"\n& pause café\\thé",
          ),
        comment = "Journée chargée :\n\"important\" & calme",
        isEditingExisting = true,
        frozenOrderIds = listOf("humeur", "satisfaction", "sommeil"),
        orderCounterbalanced = true,
        activeDurationMs = 14_250L,
        interactionCount = 7,
        updatedAt = 1_700_000_000_000L,
      )

    val json = DraftJsonCodec.encode(draft)
    val decoded = DraftJsonCodec.decode("2027-01-01", json, 1_700_000_000_000L)
    assertNotNull(decoded)
    assertEquals(draft, decoded)
  }

  @Test
  fun shouldPersistDraft_handlesNewAndExistingEntries() {
    assertFalse(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = null,
        draftValues = emptyMap(),
        draftComment = "   ",
        isEditingExisting = false,
      )
    )
    assertTrue(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = null,
        draftValues = mapOf("satisfaction" to "4"),
        draftComment = "",
        isEditingExisting = false,
      )
    )
    assertTrue(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = null,
        draftValues = emptyMap(),
        draftComment = "Note",
        isEditingExisting = false,
      )
    )

    val existing =
      DailyEntry(
        date = "2027-01-01",
        values = mapOf("satisfaction" to "4"),
        comment = "Calme",
      )
    assertFalse(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = existing,
        draftValues = mapOf("satisfaction" to "4"),
        draftComment = " Calme ",
        isEditingExisting = true,
      )
    )
    assertTrue(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = existing,
        draftValues = mapOf("satisfaction" to "5"),
        draftComment = "Calme",
        isEditingExisting = true,
      )
    )
    assertFalse(
      DailyFormFlowLogic.shouldPersistDraft(
        existingEntry = existing,
        draftValues = mapOf("satisfaction" to "5"),
        draftComment = "Calme",
        isEditingExisting = false,
      )
    )
  }

  @Test
  fun computeOrderedCriteria_shufflesDeterministicallyAndFreezesOnceStarted() {
    val date = LocalDate.of(2027, 1, 1)
    val criteria =
      listOf(
        crit("heure_lever", type = CriterionValueType.TIME_OF_DAY, order = 1),
        crit("satisfaction", order = 2),
        crit("humeur", order = 3),
        crit("energie", order = 4),
        crit("sommeil", order = 5),
      )

    val shuffledA = DailyFormFlowLogic.computeOrderedCriteria(criteria, date, true, emptyList())
    val shuffledB = DailyFormFlowLogic.computeOrderedCriteria(criteria, date, true, emptyList())
    assertEquals(shuffledA.map { it.id }, shuffledB.map { it.id })
    // Objective criterion stays before subjective SCALE_5 criteria
    assertEquals("heure_lever", shuffledA.first().id)

    val frozenIds = shuffledA.map { it.id }
    val withExtraCriterion = criteria + crit("alimentation", order = 6)

    // Even if antiBiasEnabled is turned off mid-entry, frozen order is preserved and new item appended
    val frozenResult =
      DailyFormFlowLogic.computeOrderedCriteria(
        withExtraCriterion,
        date,
        antiBiasEnabled = false,
        frozenOrderIds = frozenIds,
      )
    assertEquals(frozenIds + "alimentation", frozenResult.map { it.id })
  }

  @Test
  fun findNextEmptyAndMissingRequired_handlesWrapAroundAndOptionalFallback() {
    val required =
      listOf(
        crit("c1", TrackingMode.REQUIRED, order = 1),
        crit("c2", TrackingMode.REQUIRED, order = 2),
        crit("c3", TrackingMode.REQUIRED, order = 3),
      )
    val optional =
      listOf(
        crit("o1", TrackingMode.OPTIONAL, order = 4),
        crit("o2", TrackingMode.OPTIONAL, order = 5),
      )

    // Filling c1 moves to c2
    assertEquals(
      "c2",
      DailyFormFlowLogic.findNextEmptyCriterionId(required, optional, "c1", mapOf("c1" to "4")),
    )

    // Filling c3 when c1 is still empty wraps around to c1
    assertEquals(
      "c1",
      DailyFormFlowLogic.findNextEmptyCriterionId(
        required,
        optional,
        "c3",
        mapOf("c2" to "3", "c3" to "4"),
      ),
    )

    // All required filled -> moves to first empty optional
    assertEquals(
      "o1",
      DailyFormFlowLogic.findNextEmptyCriterionId(
        required,
        optional,
        "c3",
        mapOf("c1" to "3", "c2" to "4", "c3" to "5"),
      ),
    )

    // Everything filled -> returns null
    assertNull(
      DailyFormFlowLogic.findNextEmptyCriterionId(
        required,
        optional,
        "o2",
        mapOf("c1" to "3", "c2" to "4", "c3" to "5", "o1" to "3", "o2" to "4"),
      )
    )

    // Missing required cycling (B4)
    val partial = mapOf("c2" to "4")
    assertEquals("c1", DailyFormFlowLogic.findNextMissingRequiredCriterionId(required, partial, null))
    assertEquals("c3", DailyFormFlowLogic.findNextMissingRequiredCriterionId(required, partial, "c1"))
    assertEquals("c1", DailyFormFlowLogic.findNextMissingRequiredCriterionId(required, partial, "c3"))
    assertNull(
      DailyFormFlowLogic.findNextMissingRequiredCriterionId(
        required,
        mapOf("c1" to "3", "c2" to "4", "c3" to "5"),
        null,
      )
    )
  }
}
