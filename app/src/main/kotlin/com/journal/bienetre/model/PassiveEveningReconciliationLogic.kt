package com.journal.bienetre.model

import java.time.LocalDate
import java.time.ZoneId

data class ForegroundScreenInterval(
  val startMs: Long,
  val endMs: Long,
  val packageName: String,
)

data class EveningScreenAssessment(
  val preBedNonJournalMs: Long,
  val postSubmitNonJournalMs: Long,
  val detectedEveningScreen: Boolean,
)

data class PassiveReconciliationResult(
  val updatedEntry: DailyEntry,
  val changedCriterionIds: List<String>,
)

/**
 * Pure Kotlin logic for:
 * 1) Detecting genuine evening screen use (`ecrans_soir`) from UsageStats foreground intervals,
 *    excluding time spent filling Journal Bien-Être itself and short alarm/clock checks (< 10 min).
 * 2) Reconciling yesterday's (J-1) already-saved entry at J+1 when the person kept using their
 *    phone, walking, or logging nutrition/hydration after submitting their evening entry.
 */
object PassiveEveningReconciliationLogic {
  /** Minimum non-journal evening screen time (10 min) to avoid clock/alarm false positives. */
  const val EVENING_SCREEN_THRESHOLD_MS: Long = 10L * 60_000L

  /** Minimum cumulative increase (5 min) before updating `temps_ecran` / `duree_sport` at J+1. */
  private const val MIN_DURATION_DELTA_MINUTES: Int = 5

  private val cumulativeDurationIds = setOf("temps_ecran", "duree_sport", "ecran_social")
  private val cumulativeNumberIds = setOf("pas", "hydratation", "apports_kcal", "deverrouillages")
  private val fillIfEmptyPassiveIds =
    setOf(
      "ensoleillement",
      "temperature_ext",
      "duree_sommeil",
      "heure_coucher",
      "heure_lever",
      "fc_repos",
      "vfc_hrv",
      "variation_pression",
      "precipitations",
    )

  /**
   * Evaluates whether the user had meaningful non-journal screen usage before sleep for [entryDate].
   *
   * - Excludes any interval belonging to [journalPackageName] (filling the journal itself never
   *   counts as evening screen bias).
   * - When [bedtimeEpochMs] is known (detected at J+1 from the longest overnight screen-off gap),
   *   sums non-journal interactive screen time in `[bedtimeEpochMs - 60 min, bedtimeEpochMs]`.
   * - Also considers post-submit evening usage if [journalSubmittedAtMs] occurred on the evening of
   *   [entryDate] (from 19:00 onwards) up to [bedtimeEpochMs] (or `entryDate+1 04:00`).
   */
  fun evaluateEveningScreenUsage(
    entryDate: LocalDate,
    intervals: List<ForegroundScreenInterval>,
    journalPackageName: String,
    bedtimeEpochMs: Long?,
    journalSubmittedAtMs: Long? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    thresholdMs: Long = EVENING_SCREEN_THRESHOLD_MS,
  ): EveningScreenAssessment? {
    val eveningStartMs = entryDate.atTime(19, 0).atZone(zone).toInstant().toEpochMilli()
    val naturalEndMs = entryDate.plusDays(1).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()

    val validPreBedWindow =
      bedtimeEpochMs?.let { bed -> (bed - 60L * 60_000L) to bed }

    val validPostSubmitWindow =
      journalSubmittedAtMs
        ?.takeIf { it in eveningStartMs..naturalEndMs }
        ?.let { submitMs ->
          val endMs = bedtimeEpochMs?.coerceIn(submitMs, naturalEndMs) ?: naturalEndMs
          if (endMs > submitMs) submitMs to endMs else null
        }

    if (validPreBedWindow == null && validPostSubmitWindow == null) {
      return null
    }

    var preBedMs = 0L
    var postSubmitMs = 0L

    for (iv in intervals) {
      if (iv.endMs <= iv.startMs) continue
      if (iv.packageName == journalPackageName) continue

      if (validPreBedWindow != null) {
        val overlapStart = maxOf(iv.startMs, validPreBedWindow.first)
        val overlapEnd = minOf(iv.endMs, validPreBedWindow.second)
        if (overlapEnd > overlapStart) {
          preBedMs += (overlapEnd - overlapStart)
        }
      }

      if (validPostSubmitWindow != null) {
        val overlapStart = maxOf(iv.startMs, validPostSubmitWindow.first)
        val overlapEnd = minOf(iv.endMs, validPostSubmitWindow.second)
        if (overlapEnd > overlapStart) {
          postSubmitMs += (overlapEnd - overlapStart)
        }
      }
    }

    val detected = preBedMs >= thresholdMs || postSubmitMs >= thresholdMs
    return EveningScreenAssessment(
      preBedNonJournalMs = preBedMs,
      postSubmitNonJournalMs = postSubmitMs,
      detectedEveningScreen = detected,
    )
  }

  /**
   * Determines whether [entryDate]'s saved entry is eligible for J+1 passive reconciliation at
   * [nowEpochMs]. Only runs once the natural night after [entryDate] is over (`entryDate+1 04:00`).
   */
  fun isEligibleForNextDayReconciliation(
    entryDate: LocalDate,
    nowEpochMs: Long,
    alreadyReconciledDates: Set<String>,
    zone: ZoneId = ZoneId.systemDefault(),
  ): Boolean {
    if (entryDate.toString() in alreadyReconciledDates) return false
    val naturalNightEndMs = entryDate.plusDays(1).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
    return nowEpochMs >= naturalNightEndMs
  }

  /**
   * Computes non-destructive J+1 updates for tracked passive criteria on [existingEntry].
   * Never alters subjective SCALE_5/TEXT fields or user notes.
   */
  fun planNextDayReconciliation(
    existingEntry: DailyEntry,
    criteria: List<Criterion>,
    freshPassiveValues: Map<String, String>,
  ): PassiveReconciliationResult {
    if (freshPassiveValues.isEmpty()) {
      return PassiveReconciliationResult(existingEntry, emptyList())
    }
    val criteriaById = criteria.associateBy { it.id }
    val updatedValues = existingEntry.values.toMutableMap()
    val changedIds = mutableListOf<String>()

    for ((id, rawFresh) in freshPassiveValues) {
      val crit = criteriaById[id] ?: continue
      // Only update tracked objective criteria; never touch SCALE_5 or TEXT
      if (crit.trackingMode == TrackingMode.NONE) continue
      if (crit.valueType == CriterionValueType.SCALE_5 || crit.valueType == CriterionValueType.TEXT) {
        continue
      }

      val normFresh = ValueFormatters.normalizeRawValue(crit.valueType, rawFresh) ?: continue
      val existingRaw = existingEntry.values[id]?.trim().orEmpty()
      val normExisting =
        if (existingRaw.isEmpty()) null
        else ValueFormatters.normalizeRawValue(crit.valueType, existingRaw)

      val shouldUpdate =
        when {
          id == "ecrans_soir" -> {
            // Fill if missing, or upgrade "0" -> "1" when post-submit evening screen use happened
            normExisting == null || (normExisting == "0" && normFresh == "1")
          }
          id in cumulativeDurationIds -> {
            val freshMins = ValueFormatters.hhMmToMinutes(normFresh)
            val existMins = normExisting?.let { ValueFormatters.hhMmToMinutes(it) }
            freshMins != null &&
              (existMins == null || freshMins >= existMins + MIN_DURATION_DELTA_MINUTES)
          }
          id in cumulativeNumberIds -> {
            val freshNum = normFresh.replace(',', '.').toDoubleOrNull()
            val existNum = normExisting?.replace(',', '.')?.toDoubleOrNull()
            freshNum != null && (existNum == null || freshNum > existNum + 1e-6)
          }
          id in fillIfEmptyPassiveIds -> normExisting == null
          else -> false
        }

      if (shouldUpdate && normFresh != normExisting) {
        updatedValues[id] = normFresh
        changedIds.add(id)
      }
    }

    if (changedIds.isEmpty()) {
      return PassiveReconciliationResult(existingEntry, emptyList())
    }
    return PassiveReconciliationResult(
      updatedEntry = existingEntry.copy(values = updatedValues),
      changedCriterionIds = changedIds,
    )
  }

  /**
   * Computes total social/video foreground duration (minutes) from UsageStats intervals using a
   * package classifier (e.g. `ApplicationInfo.category in {CATEGORY_SOCIAL, CATEGORY_VIDEO}`).
   */
  fun computeCategorizedScreenMinutes(
    intervals: List<ForegroundScreenInterval>,
    isTargetCategory: (String) -> Boolean,
  ): Int {
    var totalMs = 0L
    val cache = HashMap<String, Boolean>()
    for (iv in intervals) {
      if (iv.endMs <= iv.startMs) continue
      val match = cache.getOrPut(iv.packageName) { isTargetCategory(iv.packageName) }
      if (match) {
        totalMs += (iv.endMs - iv.startMs)
      }
    }
    return (totalMs / 60_000L).toInt().coerceIn(0, 1440)
  }

  /**
   * Computes 24-hour atmospheric pressure change (`mean(targetDate) - mean(targetDate - 1)` in hPa)
   * from Open-Meteo hourly timestamp/value pairs. Returns null if either day has fewer than 6 valid
   * hourly readings.
   */
  fun computePressureDeltaHpa(
    targetDateIso: String,
    previousDateIso: String,
    hourlyTimestamps: List<String>,
    hourlyPressures: List<Double?>,
  ): Double? {
    val size = minOf(hourlyTimestamps.size, hourlyPressures.size)
    if (size == 0) return null
    var sumToday = 0.0
    var countToday = 0
    var sumPrev = 0.0
    var countPrev = 0
    for (i in 0 until size) {
      val pressure = hourlyPressures[i] ?: continue
      if (!pressure.isFinite()) continue
      val ts = hourlyTimestamps[i]
      when {
        ts.startsWith(targetDateIso) -> {
          sumToday += pressure
          countToday++
        }
        ts.startsWith(previousDateIso) -> {
          sumPrev += pressure
          countPrev++
        }
      }
    }
    if (countToday < 6 || countPrev < 6) return null
    val delta = (sumToday / countToday) - (sumPrev / countPrev)
    return kotlin.math.round(delta * 10.0) / 10.0
  }
}
