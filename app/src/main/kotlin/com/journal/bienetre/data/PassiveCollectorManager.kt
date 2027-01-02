package com.journal.bienetre.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.health.connect.HealthConnectException
import android.health.connect.HealthConnectManager
import android.health.connect.HealthPermissions
import android.health.connect.ReadRecordsRequestUsingFilters
import android.health.connect.ReadRecordsResponse
import android.health.connect.TimeInstantRangeFilter
import android.health.connect.datatypes.ExerciseSessionRecord
import android.health.connect.datatypes.HeartRateVariabilityRmssdRecord
import android.health.connect.datatypes.HydrationRecord
import android.health.connect.datatypes.NutritionRecord
import android.health.connect.datatypes.Record
import android.health.connect.datatypes.RestingHeartRateRecord
import android.health.connect.datatypes.SleepSessionRecord
import android.health.connect.datatypes.StepsRecord
import android.os.Build
import android.os.OutcomeReceiver
import android.os.Process
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.journal.bienetre.model.ForegroundScreenInterval
import com.journal.bienetre.model.PassiveEveningReconciliationLogic
import com.journal.bienetre.model.ValueFormatters
import java.net.HttpURLConnection
import java.net.URL
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class WeatherCityPreset(
  val id: String,
  val name: String,
  val latitude: Double,
  val longitude: Double,
)

data class PassiveCapabilitiesStatus(
  val usageAccessGranted: Boolean,
  val healthConnectSupported: Boolean,
  val healthConnectGrantedCount: Int,
  val healthConnectTotalPermissions: Int,
  val weatherCity: WeatherCityPreset?,
)

data class PassiveCollectedResult(
  val suggestedValues: Map<String, String>,
  val sourcesByCriterionId: Map<String, String>,
  val sensorCountUsed: Int,
  val diagnosticsMessage: String,
)

/**
 * Passive zero-friction collector reading UsageStats (screen time & night unlock proxy on API 30+),
 * Android Health Connect (sleep, steps, exercise, resting HR on API 34+), and optional local
 * sunshine/temperature via Open-Meteo. All Health Connect framework classes are isolated inside
 * [HealthConnectApi34] so R8 and API 30-33 devices never load missing platform classes.
 */
object PassiveCollectorManager {
  private const val PREF_WEATHER_CITY_ID = "weather_city_preset_id"

  val weatherCities: List<WeatherCityPreset> =
    listOf(
      WeatherCityPreset("paris", "Paris", 48.8566, 2.3522),
      WeatherCityPreset("lyon", "Lyon", 45.7640, 4.8357),
      WeatherCityPreset("marseille", "Marseille", 43.2965, 5.3698),
      WeatherCityPreset("toulouse", "Toulouse", 43.6047, 1.4442),
      WeatherCityPreset("bordeaux", "Bordeaux", 44.8378, -0.5792),
      WeatherCityPreset("nantes", "Nantes", 47.2184, -1.5536),
      WeatherCityPreset("lille", "Lille", 50.6292, 3.0573),
      WeatherCityPreset("strasbourg", "Strasbourg", 48.5734, 7.7521),
      WeatherCityPreset("rennes", "Rennes", 48.1173, -1.6778),
      WeatherCityPreset("nice", "Nice", 43.7102, 7.2620),
      WeatherCityPreset("bruxelles", "Bruxelles", 50.8503, 4.3517),
      WeatherCityPreset("geneve", "Genève", 46.2044, 6.1432),
    )

  fun getSelectedWeatherCity(context: Context): WeatherCityPreset? {
    val prefs = context.getSharedPreferences("journal_prefs", Context.MODE_PRIVATE)
    val id = prefs.getString(PREF_WEATHER_CITY_ID, null) ?: return null
    return weatherCities.firstOrNull { it.id == id }
  }

  fun setSelectedWeatherCity(context: Context, cityId: String?) {
    val prefs = context.getSharedPreferences("journal_prefs", Context.MODE_PRIVATE)
    if (cityId == null) prefs.edit().remove(PREF_WEATHER_CITY_ID).apply()
    else prefs.edit().putString(PREF_WEATHER_CITY_ID, cityId).apply()
  }

  @Suppress("DEPRECATION")
  fun isUsageAccessGranted(context: Context): Boolean {
    return runCatching {
      val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
      val mode =
        appOps.unsafeCheckOpNoThrow(
          AppOpsManager.OPSTR_GET_USAGE_STATS,
          Process.myUid(),
          context.packageName,
        )
      mode == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
  }

  fun buildUsageAccessSettingsIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)

  fun healthConnectPermissionStrings(): Array<String> {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      HealthConnectApi34.permissions()
    } else {
      emptyArray()
    }
  }

  fun getCapabilitiesStatus(context: Context): PassiveCapabilitiesStatus {
    val usageOk = isUsageAccessGranted(context)
    val hcSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE
    val hcPerms = healthConnectPermissionStrings()
    val hcGranted =
      hcPerms.count { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
      }
    return PassiveCapabilitiesStatus(
      usageAccessGranted = usageOk,
      healthConnectSupported = hcSupported,
      healthConnectGrantedCount = hcGranted,
      healthConnectTotalPermissions = hcPerms.size,
      weatherCity = getSelectedWeatherCity(context),
    )
  }

  suspend fun collectForDate(
    context: Context,
    date: LocalDate,
    journalSubmittedAtMs: Long? = null,
  ): PassiveCollectedResult =
    withContext(Dispatchers.IO) {
      val values = mutableMapOf<String, String>()
      val sources = mutableMapOf<String, String>()
      var activeSensors = 0
      val notes = mutableListOf<String>()

      // 1. Health Connect (Android 14+) — highest accuracy for sleep/exercise/steps/HR/hydration/nutrition
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val grantedPerms =
          healthConnectPermissionStrings().filter { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
          }
        if (grantedPerms.isNotEmpty()) {
          val hcData = HealthConnectApi34.collectForDate(context, date, grantedPerms)
          if (hcData.isNotEmpty()) {
            activeSensors++
            hcData.forEach { (k, v) ->
              values[k] = v
              sources[k] = "Health Connect"
            }
            notes.add("Health Connect (${hcData.size})")
          } else {
            notes.add("Health Connect (aucune donnée pour ce jour)")
          }
        }
      }

      // 2. UsageStatsManager (Android 11+) — screen time + evening screen (excluding journal) + sleep proxy
      if (isUsageAccessGranted(context)) {
        val usageData = collectUsageStatsForDate(context, date, journalSubmittedAtMs)
        if (usageData.isNotEmpty()) {
          activeSensors++
          var added = 0
          usageData.forEach { (k, v) ->
            if (!values.containsKey(k)) {
              values[k] = v
              sources[k] = "Temps d'écran"
              added++
            }
          }
          if (added > 0) notes.add("UsageStats ($added)")
        }
      }

      // 3. Optional local weather & sunshine via Open-Meteo
      val city = getSelectedWeatherCity(context)
      if (city != null) {
        val weatherData = fetchOpenMeteoForDate(city, date)
        if (weatherData.isNotEmpty()) {
          activeSensors++
          weatherData.forEach { (k, v) ->
            values[k] = v
            sources[k] = "Météo ${city.name}"
          }
          notes.add("Météo ${city.name}")
        } else {
          notes.add("Météo indisponible (hors-ligne)")
        }
      }

      val summary =
        if (values.isEmpty()) {
          if (notes.isEmpty()) {
            "Aucune source passive active. Activez UsageStats, Health Connect ou une ville météo."
          } else {
            "Synchronisation terminée : ${notes.joinToString(" · ")}."
          }
        } else {
          "${values.size} critère(s) pré-rempli(s) via ${notes.joinToString(" · ")}."
        }

      PassiveCollectedResult(
        suggestedValues = values,
        sourcesByCriterionId = sources,
        sensorCountUsed = activeSensors,
        diagnosticsMessage = summary,
      )
    }

  private fun collectUsageStatsForDate(
    context: Context,
    date: LocalDate,
    journalSubmittedAtMs: Long? = null,
  ): Map<String, String> {
    val result = mutableMapOf<String, String>()
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return result
    val zone = ZoneId.systemDefault()
    val nowMs = System.currentTimeMillis()
    val dayStartMs = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEndMs = minOf(nowMs, date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())

    if (dayEndMs > dayStartMs) {
      val events = usm.queryEvents(dayStartMs, dayEndMs)
      val event = UsageEvents.Event()
      var screenOnStartMs: Long? = null
      var interactiveMs = 0L
      var unlockCount = 0

      while (events.hasNextEvent()) {
        events.getNextEvent(event)
        when (event.eventType) {
          UsageEvents.Event.SCREEN_INTERACTIVE -> {
            unlockCount++
            if (screenOnStartMs == null) screenOnStartMs = event.timeStamp
          }
          UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
            val start = screenOnStartMs
            if (start != null && event.timeStamp > start) {
              interactiveMs += (event.timeStamp - start)
            }
            screenOnStartMs = null
          }
        }
      }
      if (screenOnStartMs != null && dayEndMs > screenOnStartMs) {
        interactiveMs += (dayEndMs - screenOnStartMs)
      }

      if (interactiveMs <= 0L) {
        val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, dayStartMs, dayEndMs)
        interactiveMs = stats.sumOf { it.totalTimeInForeground }
      }

      val screenMins = (interactiveMs / 60_000L).toInt().coerceIn(0, 1440)
      if (screenMins > 0) {
        result["temps_ecran"] = ValueFormatters.minutesToHhMm(screenMins)
      }
      if (unlockCount > 0) {
        result["deverrouillages"] = unlockCount.toString()
      }

      // Social & Video screen time via ApplicationInfo.category (API 26+, zero extra permission)
      val pm = context.packageManager
      val dayIntervals = extractForegroundIntervals(usm, dayStartMs, dayEndMs)
      val socialMins =
        if (dayIntervals.isNotEmpty()) {
          PassiveEveningReconciliationLogic.computeCategorizedScreenMinutes(dayIntervals) { pkg ->
            isSocialOrVideoPackage(pm, pkg)
          }
        } else {
          val stats = usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, dayStartMs, dayEndMs)
          val socialMs =
            stats.sumOf { stat ->
              if (stat.totalTimeInForeground > 0L && isSocialOrVideoPackage(pm, stat.packageName)) {
                stat.totalTimeInForeground
              } else {
                0L
              }
            }
          (socialMs / 60_000L).toInt().coerceIn(0, 1440)
        }
      if (socialMins > 0 || screenMins > 0) {
        result["ecran_social"] = ValueFormatters.minutesToHhMm(socialMins)
      }
    }

    // 2. Detect longest night screen-off gap (date-1 20:30 -> date 12:00) for bedtime/wake proxy
    val prevNightStartMs = date.minusDays(1).atTime(20, 30).atZone(zone).toInstant().toEpochMilli()
    val morningEndMs = minOf(nowMs, date.atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
    if (morningEndMs - prevNightStartMs >= 3L * 3_600_000L) {
      val gap = findLongestScreenOffGap(usm, prevNightStartMs, morningEndMs)
      if (gap != null) {
        val bedZoned = Instant.ofEpochMilli(gap.first).atZone(zone)
        val wakeZoned = Instant.ofEpochMilli(gap.second).atZone(zone)
        result["heure_coucher"] = ValueFormatters.minutesToHhMm(bedZoned.hour * 60 + bedZoned.minute)
        result["heure_lever"] = ValueFormatters.minutesToHhMm(wakeZoned.hour * 60 + wakeZoned.minute)
      }
    }

    // 3. Detect evening screen usage (`ecrans_soir`) for the evening of `date` (date 19:00 -> date+1 12:00)
    // Only finalized once the night after `date` has elapsed (`date+1 04:00`) so we don't emit a
    // premature "Non" at 21:00 before the person actually goes to bed.
    val eveningStartMs = date.atTime(19, 0).atZone(zone).toInstant().toEpochMilli()
    val nextDay4AmMs = date.plusDays(1).atTime(4, 0).atZone(zone).toInstant().toEpochMilli()
    if (nowMs >= nextDay4AmMs) {
      val nextMorningEndMs = minOf(nowMs, date.plusDays(1).atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
      val eveningGap = findLongestScreenOffGap(usm, eveningStartMs, nextMorningEndMs)
      val bedtimeMs = eveningGap?.first
      val intervalsEndMs = bedtimeMs ?: nextDay4AmMs
      val fgIntervals = extractForegroundIntervals(usm, eveningStartMs, intervalsEndMs)
      val assessment =
        PassiveEveningReconciliationLogic.evaluateEveningScreenUsage(
          entryDate = date,
          intervals = fgIntervals,
          journalPackageName = context.packageName,
          bedtimeEpochMs = bedtimeMs,
          journalSubmittedAtMs = journalSubmittedAtMs,
          zone = zone,
        )
      if (assessment != null) {
        result["ecrans_soir"] = if (assessment.detectedEveningScreen) "1" else "0"
      }
    }

    return result
  }

  private fun findLongestScreenOffGap(
    usm: UsageStatsManager,
    windowStartMs: Long,
    windowEndMs: Long,
  ): Pair<Long, Long>? {
    if (windowEndMs - windowStartMs < 3L * 3_600_000L) return null
    val events = usm.queryEvents(windowStartMs, windowEndMs)
    val event = UsageEvents.Event()
    var lastOffMs: Long? = null
    var bestGapMs = 0L
    var bestStart = 0L
    var bestEnd = 0L
    while (events.hasNextEvent()) {
      events.getNextEvent(event)
      if (event.eventType == UsageEvents.Event.SCREEN_NON_INTERACTIVE) {
        lastOffMs = event.timeStamp
      } else if (event.eventType == UsageEvents.Event.SCREEN_INTERACTIVE && lastOffMs != null) {
        val gap = event.timeStamp - lastOffMs
        if (gap > bestGapMs) {
          bestGapMs = gap
          bestStart = lastOffMs
          bestEnd = event.timeStamp
        }
        lastOffMs = null
      }
    }
    return if (bestGapMs >= 3L * 3_600_000L) bestStart to bestEnd else null
  }

  private fun extractForegroundIntervals(
    usm: UsageStatsManager,
    windowStartMs: Long,
    windowEndMs: Long,
  ): List<ForegroundScreenInterval> {
    if (windowEndMs <= windowStartMs) return emptyList()
    val events = usm.queryEvents(windowStartMs, windowEndMs)
    val event = UsageEvents.Event()
    val intervals = mutableListOf<ForegroundScreenInterval>()
    var activePkg: String? = null
    var activeStartMs: Long? = null
    var screenInteractive = true

    while (events.hasNextEvent()) {
      events.getNextEvent(event)
      val ts = event.timeStamp.coerceIn(windowStartMs, windowEndMs)
      when (event.eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> {
          val prevPkg = activePkg
          val prevStart = activeStartMs
          if (screenInteractive && prevPkg != null && prevStart != null && ts > prevStart) {
            intervals.add(ForegroundScreenInterval(prevStart, ts, prevPkg))
          }
          activePkg = event.packageName
          activeStartMs = if (screenInteractive) ts else null
        }
        UsageEvents.Event.ACTIVITY_PAUSED -> {
          val prevPkg = activePkg
          val prevStart = activeStartMs
          if (screenInteractive && prevPkg != null && prevStart != null && ts > prevStart) {
            intervals.add(ForegroundScreenInterval(prevStart, ts, prevPkg))
          }
          if (event.packageName == activePkg) {
            activePkg = null
            activeStartMs = null
          }
        }
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> {
          val prevPkg = activePkg
          val prevStart = activeStartMs
          if (screenInteractive && prevPkg != null && prevStart != null && ts > prevStart) {
            intervals.add(ForegroundScreenInterval(prevStart, ts, prevPkg))
          }
          screenInteractive = false
          activeStartMs = null
        }
        UsageEvents.Event.SCREEN_INTERACTIVE -> {
          screenInteractive = true
          if (activePkg != null) {
            activeStartMs = ts
          }
        }
      }
    }

    val lastPkg = activePkg
    val lastStart = activeStartMs
    if (screenInteractive && lastPkg != null && lastStart != null && windowEndMs > lastStart) {
      intervals.add(ForegroundScreenInterval(lastStart, windowEndMs, lastPkg))
    }
    return intervals
  }

  private fun isSocialOrVideoPackage(pm: PackageManager, packageName: String): Boolean {
    return runCatching {
      val info = pm.getApplicationInfo(packageName, 0)
      info.category == ApplicationInfo.CATEGORY_SOCIAL ||
        info.category == ApplicationInfo.CATEGORY_VIDEO
    }.getOrDefault(false)
  }

  private fun fetchOpenMeteoForDate(city: WeatherCityPreset, date: LocalDate): Map<String, String> {
    val result = mutableMapOf<String, String>()
    if (date.isAfter(LocalDate.now())) return result

    val prevDate = date.minusDays(1)
    val daysAgo = ChronoUnit.DAYS.between(prevDate, LocalDate.now())
    val baseUrl =
      if (daysAgo > 85L) "https://archive-api.open-meteo.com/v1/archive"
      else "https://api.open-meteo.com/v1/forecast"
    val urlStr =
      String.format(
        Locale.ROOT,
        "%s?latitude=%.4f&longitude=%.4f&daily=sunshine_duration,temperature_2m_max,precipitation_sum&hourly=surface_pressure&timezone=auto&start_date=%s&end_date=%s",
        baseUrl,
        city.latitude,
        city.longitude,
        prevDate.toString(),
        date.toString(),
      )

    return runCatching {
      val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
        connectTimeout = 4000
        readTimeout = 4000
        requestMethod = "GET"
      }
      try {
        if (conn.responseCode !in 200..299) return@runCatching result
        val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val json = JSONObject(body)
        val dateIso = date.toString()
        val prevDateIso = prevDate.toString()

        val daily = json.optJSONObject("daily")
        if (daily != null) {
          val dailyTimes = daily.optJSONArray("time")
          var targetIdx = -1
          if (dailyTimes != null) {
            for (i in 0 until dailyTimes.length()) {
              if (dailyTimes.optString(i) == dateIso) {
                targetIdx = i
                break
              }
            }
          }
          if (targetIdx < 0 && dailyTimes != null && dailyTimes.length() > 0) {
            targetIdx = dailyTimes.length() - 1
          }
          if (targetIdx >= 0) {
            val sunshineArr = daily.optJSONArray("sunshine_duration")
            if (sunshineArr != null && targetIdx < sunshineArr.length() && !sunshineArr.isNull(targetIdx)) {
              val secs = sunshineArr.optDouble(targetIdx, Double.NaN)
              if (secs.isFinite() && secs >= 0.0) {
                val mins = (secs / 60.0).roundToInt().coerceIn(0, 1440)
                result["ensoleillement"] = ValueFormatters.minutesToHhMm(mins)
              }
            }
            val tempArr = daily.optJSONArray("temperature_2m_max")
            if (tempArr != null && targetIdx < tempArr.length() && !tempArr.isNull(targetIdx)) {
              val temp = tempArr.optDouble(targetIdx, Double.NaN)
              if (temp.isFinite()) {
                val rounded = (temp * 10.0).roundToInt() / 10.0
                result["temperature_ext"] =
                  if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
                  else rounded.toString()
              }
            }
            val precipArr = daily.optJSONArray("precipitation_sum")
            if (precipArr != null && targetIdx < precipArr.length() && !precipArr.isNull(targetIdx)) {
              val mm = precipArr.optDouble(targetIdx, Double.NaN)
              if (mm.isFinite() && mm >= 0.0) {
                val rounded = (mm * 10.0).roundToInt() / 10.0
                result["precipitations"] =
                  if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
                  else rounded.toString()
              }
            }
          }
        }

        val hourly = json.optJSONObject("hourly")
        if (hourly != null) {
          val hTimes = hourly.optJSONArray("time")
          val hPress = hourly.optJSONArray("surface_pressure")
          if (hTimes != null && hPress != null) {
            val len = minOf(hTimes.length(), hPress.length())
            val timestamps = ArrayList<String>(len)
            val pressures = ArrayList<Double?>(len)
            for (i in 0 until len) {
              timestamps.add(hTimes.optString(i, ""))
              pressures.add(if (hPress.isNull(i)) null else hPress.optDouble(i, Double.NaN))
            }
            val deltaHpa =
              PassiveEveningReconciliationLogic.computePressureDeltaHpa(
                targetDateIso = dateIso,
                previousDateIso = prevDateIso,
                hourlyTimestamps = timestamps,
                hourlyPressures = pressures,
              )
            if (deltaHpa != null && deltaHpa.isFinite()) {
              result["variation_pression"] =
                if (deltaHpa == deltaHpa.toLong().toDouble()) deltaHpa.toLong().toString()
                else deltaHpa.toString()
            }
          }
        }
        result
      } finally {
        conn.disconnect()
      }
    }.getOrDefault(emptyMap())
  }
}

@RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
private object HealthConnectApi34 {
  fun permissions(): Array<String> =
    arrayOf(
      HealthPermissions.READ_SLEEP,
      HealthPermissions.READ_STEPS,
      HealthPermissions.READ_EXERCISE,
      HealthPermissions.READ_RESTING_HEART_RATE,
      HealthPermissions.READ_HEART_RATE_VARIABILITY,
      HealthPermissions.READ_HYDRATION,
      HealthPermissions.READ_NUTRITION,
    )

  suspend fun collectForDate(
    context: Context,
    date: LocalDate,
    grantedPermissions: List<String>,
  ): Map<String, String> {
    val manager = context.getSystemService(HealthConnectManager::class.java) ?: return emptyMap()
    val zone = ZoneId.systemDefault()
    val result = mutableMapOf<String, String>()

    // 1. Sleep ending on `date`
    if (HealthPermissions.READ_SLEEP in grantedPermissions) {
      val sleepStart = date.minusDays(1).atTime(18, 0).atZone(zone).toInstant()
      val sleepEnd = date.atTime(14, 0).atZone(zone).toInstant()
      val sleepRecords =
        readRecordsSafe(manager, SleepSessionRecord::class.java, sleepStart, sleepEnd)
          .filter {
            val endLocal = it.endTime.atZone(zone).toLocalDate()
            endLocal == date
          }
      if (sleepRecords.isNotEmpty()) {
        val longest = sleepRecords.maxByOrNull { Duration.between(it.startTime, it.endTime).toMinutes() }
        val totalMins =
          sleepRecords
            .sumOf { Duration.between(it.startTime, it.endTime).toMinutes().coerceAtLeast(0L) }
            .toInt()
            .coerceIn(0, 1440)
        if (totalMins > 0) {
          result["duree_sommeil"] = ValueFormatters.minutesToHhMm(totalMins)
        }
        if (longest != null) {
          val bed = longest.startTime.atZone(zone)
          val wake = longest.endTime.atZone(zone)
          result["heure_coucher"] = ValueFormatters.minutesToHhMm(bed.hour * 60 + bed.minute)
          result["heure_lever"] = ValueFormatters.minutesToHhMm(wake.hour * 60 + wake.minute)
        }
      }
    }

    val dayStart = date.atStartOfDay(zone).toInstant()
    val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant()

    // 2. Steps (take max total per dataOrigin to avoid phone + watch double-counting)
    if (HealthPermissions.READ_STEPS in grantedPermissions) {
      val stepRecords = readRecordsSafe(manager, StepsRecord::class.java, dayStart, dayEnd)
      if (stepRecords.isNotEmpty()) {
        val byOrigin =
          stepRecords.groupBy { it.metadata.dataOrigin.packageName }.mapValues { (_, list) ->
            list.sumOf { it.count }
          }
        val bestSteps = byOrigin.values.maxOrNull() ?: 0L
        if (bestSteps > 0L) {
          result["pas"] = bestSteps.toString()
        }
      }
    }

    // 3. Exercise duration
    if (HealthPermissions.READ_EXERCISE in grantedPermissions) {
      val exercises = readRecordsSafe(manager, ExerciseSessionRecord::class.java, dayStart, dayEnd)
      val totalMins =
        exercises
          .sumOf { Duration.between(it.startTime, it.endTime).toMinutes().coerceAtLeast(0L) }
          .toInt()
          .coerceIn(0, 1440)
      if (totalMins > 0) {
        result["duree_sport"] = ValueFormatters.minutesToHhMm(totalMins)
      }
    }

    // 4. Resting heart rate
    if (HealthPermissions.READ_RESTING_HEART_RATE in grantedPermissions) {
      val hrRecords = readRecordsSafe(manager, RestingHeartRateRecord::class.java, dayStart, dayEnd)
      if (hrRecords.isNotEmpty()) {
        val avgBpm = hrRecords.map { it.beatsPerMinute }.average().roundToInt()
        if (avgBpm in 30..160) {
          result["fc_repos"] = avgBpm.toString()
        }
      }
    }

    // 5. Hydration (liters) from connected hydration/nutrition apps
    if (HealthPermissions.READ_HYDRATION in grantedPermissions) {
      val hydrationRecords = readRecordsSafe(manager, HydrationRecord::class.java, dayStart, dayEnd)
      if (hydrationRecords.isNotEmpty()) {
        val totalLiters = hydrationRecords.sumOf { it.volume.inLiters }
        if (totalLiters in 0.05..15.0) {
          val rounded = (totalLiters * 10.0).roundToInt() / 10.0
          result["hydratation"] =
            if (rounded == rounded.toLong().toDouble()) rounded.toLong().toString()
            else rounded.toString()
        }
      }
    }

    // 6. Nutrition energy (kcal) from connected nutrition apps
    if (HealthPermissions.READ_NUTRITION in grantedPermissions) {
      val nutritionRecords = readRecordsSafe(manager, NutritionRecord::class.java, dayStart, dayEnd)
      if (nutritionRecords.isNotEmpty()) {
        val totalKcal =
          nutritionRecords.sumOf { record ->
            (record.energy?.inCalories ?: 0.0) / 1000.0
          }
        val roundedKcal = totalKcal.roundToInt()
        if (roundedKcal in 100..10_000) {
          result["apports_kcal"] = roundedKcal.toString()
        }
      }
    }

    // 7. Heart Rate Variability (RMSSD, ms) — passive recovery & nervous system biomarker
    if (HealthPermissions.READ_HEART_RATE_VARIABILITY in grantedPermissions) {
      val hrvRecords =
        readRecordsSafe(manager, HeartRateVariabilityRmssdRecord::class.java, dayStart, dayEnd)
      if (hrvRecords.isNotEmpty()) {
        val validMs =
          hrvRecords
            .map { it.heartRateVariabilityMillis }
            .filter { it.isFinite() && it in 5.0..300.0 }
        if (validMs.isNotEmpty()) {
          val avgMs = (validMs.average() * 10.0).roundToInt() / 10.0
          result["vfc_hrv"] =
            if (avgMs == avgMs.toLong().toDouble()) avgMs.toLong().toString()
            else avgMs.toString()
        }
      }
    }

    return result
  }

  private suspend fun <T : Record> readRecordsSafe(
    manager: HealthConnectManager,
    recordClass: Class<T>,
    start: Instant,
    end: Instant,
  ): List<T> =
    runCatching {
      suspendCancellableCoroutine { cont ->
        val filter =
          TimeInstantRangeFilter.Builder()
            .setStartTime(start)
            .setEndTime(end)
            .build()
        val request =
          ReadRecordsRequestUsingFilters.Builder(recordClass)
            .setTimeRangeFilter(filter)
            .setPageSize(1000)
            .build()
        val executor = java.util.concurrent.Executor { runnable -> runnable.run() }
        manager.readRecords(
          request,
          executor,
          object : OutcomeReceiver<ReadRecordsResponse<T>, HealthConnectException> {
            override fun onResult(response: ReadRecordsResponse<T>) {
              if (cont.isActive) cont.resume(response.records)
            }

            override fun onError(error: HealthConnectException) {
              if (cont.isActive) cont.resume(emptyList())
            }
          },
        )
      }
    }.getOrDefault(emptyList())
}
