package com.journal.bienetre.model

/**
 * Pure Kotlin logic for Lot 3 #10: separated Morning / Evening micro-capture to eliminate
 * Peak-End / mood-congruent recall bias on subjective sleep quality (`sommeil`).
 */
enum class WidgetCaptureMode {
  MORNING_SLEEP,
  MORNING_SLEEP_RECORDED,
  EVENING_SATISFACTION,
  ALREADY_COMPLETED,
}

data class AdaptiveWidgetState(
  val mode: WidgetCaptureMode,
  val targetCriterionId: String,
  val titleText: String,
  val morningSleepScore: Int?,
  val todaySatisfactionScore: Int?,
)

object MorningCaptureLogic {
  const val MORNING_CUTOFF_HOUR = 11
  const val EVENING_START_HOUR = 17
  const val DEFAULT_MORNING_REMINDER_MINUTES = 8 * 60 + 30 // 08h30

  fun isSleepQualityTracked(criteria: List<Criterion>): Boolean =
    criteria.any { it.id == "sommeil" && it.trackingMode != TrackingMode.NONE }

  fun resolveAdaptiveWidgetState(
    hourOfDay: Int,
    criteria: List<Criterion>,
    todayEntry: DailyEntry?,
    todayDraft: EntryDraft?,
  ): AdaptiveWidgetState {
    val todaySatisfaction =
      todayEntry?.values?.get("satisfaction")?.toIntOrNull()?.takeIf { it in 1..5 }
    val recordedSleep =
      (todayEntry?.values?.get("sommeil") ?: todayDraft?.values?.get("sommeil"))
        ?.toIntOrNull()
        ?.takeIf { it in 1..5 }

    if (todaySatisfaction != null) {
      val emoji = Sprint3ZeroFrictionLogic.scaleEmoji(todaySatisfaction)
      return AdaptiveWidgetState(
        mode = WidgetCaptureMode.ALREADY_COMPLETED,
        targetCriterionId = "satisfaction",
        titleText = "Aujourd'hui : $emoji $todaySatisfaction/5 · Modifier",
        morningSleepScore = recordedSleep,
        todaySatisfactionScore = todaySatisfaction,
      )
    }

    val sleepTracked = isSleepQualityTracked(criteria)
    if (hourOfDay < MORNING_CUTOFF_HOUR && sleepTracked) {
      return if (recordedSleep == null) {
        AdaptiveWidgetState(
          mode = WidgetCaptureMode.MORNING_SLEEP,
          targetCriterionId = "sommeil",
          titleText = "Sommeil réparateur au réveil ?",
          morningSleepScore = null,
          todaySatisfactionScore = null,
        )
      } else {
        val emoji = Sprint3ZeroFrictionLogic.scaleEmoji(recordedSleep)
        AdaptiveWidgetState(
          mode = WidgetCaptureMode.MORNING_SLEEP_RECORDED,
          targetCriterionId = "sommeil",
          titleText = "Sommeil : $emoji $recordedSleep/5 ✓ · Bilan ce soir",
          morningSleepScore = recordedSleep,
          todaySatisfactionScore = null,
        )
      }
    }

    val eveningTitle =
      if (recordedSleep != null && hourOfDay < EVENING_START_HOUR) {
        val emoji = Sprint3ZeroFrictionLogic.scaleEmoji(recordedSleep)
        "Sommeil : $emoji $recordedSleep/5 · Bilan du jour ?"
      } else {
        "Comment s'est passée ta journée ?"
      }
    return AdaptiveWidgetState(
      mode = WidgetCaptureMode.EVENING_SATISFACTION,
      targetCriterionId = "satisfaction",
      titleText = eveningTitle,
      morningSleepScore = recordedSleep,
      todaySatisfactionScore = null,
    )
  }

  fun mergeMorningSleepIntoDraft(
    dateIso: String,
    score: Int,
    existingDraft: EntryDraft?,
    nowMs: Long = System.currentTimeMillis(),
  ): EntryDraft {
    val clamped = score.coerceIn(1, 5).toString()
    return if (existingDraft != null && existingDraft.date == dateIso) {
      existingDraft.copy(
        values = existingDraft.values + ("sommeil" to clamped),
        updatedAt = nowMs,
      )
    } else {
      EntryDraft(
        date = dateIso,
        values = mapOf("sommeil" to clamped),
        updatedAt = nowMs,
      )
    }
  }

  fun shouldTriggerMorningSleepReminder(
    criteria: List<Criterion>,
    todayEntry: DailyEntry?,
    todayDraft: EntryDraft?,
  ): Boolean {
    if (!isSleepQualityTracked(criteria)) return false
    if (todayEntry != null) return false
    val draftSleep = todayDraft?.values?.get("sommeil")?.toIntOrNull()
    return draftSleep == null || draftSleep !in 1..5
  }
}
