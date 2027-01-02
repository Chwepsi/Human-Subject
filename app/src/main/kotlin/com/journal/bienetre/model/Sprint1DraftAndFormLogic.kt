package com.journal.bienetre.model

import java.time.LocalDate
import java.time.ZonedDateTime
import kotlin.random.Random

data class EntryDraft(
  val date: String,
  val values: Map<String, String>,
  val comment: String = "",
  val isEditingExisting: Boolean = false,
  val frozenOrderIds: List<String> = emptyList(),
  val orderCounterbalanced: Boolean = false,
  val activeDurationMs: Long = 0L,
  val interactionCount: Int = 0,
  val updatedAt: Long = System.currentTimeMillis(),
  val isAtypical: Boolean = false,
)

/**
 * Pure Kotlin JSON codec for [EntryDraft] so unit tests on the JVM work without Android framework
 * `org.json` stubs.
 */
object DraftJsonCodec {
  fun encode(draft: EntryDraft): String = buildString {
    append('{')
    append("\"values\":{")
    draft.values.entries.forEachIndexed { idx, (k, v) ->
      if (idx > 0) append(',')
      appendJsonString(k)
      append(':')
      appendJsonString(v)
    }
    append("},\"comment\":")
    appendJsonString(draft.comment)
    append(",\"isEditingExisting\":")
    append(draft.isEditingExisting)
    append(",\"frozenOrderIds\":[")
    draft.frozenOrderIds.forEachIndexed { idx, id ->
      if (idx > 0) append(',')
      appendJsonString(id)
    }
    append("],\"orderCounterbalanced\":")
    append(draft.orderCounterbalanced)
    append(",\"activeDurationMs\":")
    append(draft.activeDurationMs)
    append(",\"interactionCount\":")
    append(draft.interactionCount)
    append(",\"isAtypical\":")
    append(draft.isAtypical)
    append('}')
  }

  fun decode(date: String, json: String, updatedAt: Long): EntryDraft? =
    runCatching {
      val root = JsonParser(json).parseRootObject() ?: return null
      val valuesObj = root["values"] as? Map<*, *>
      val values =
        valuesObj
          ?.entries
          ?.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val value = v?.toString() ?: return@mapNotNull null
            key to value
          }
          ?.toMap() ?: emptyMap()
      val comment = root["comment"] as? String ?: ""
      val isEditingExisting = root["isEditingExisting"] as? Boolean ?: false
      val frozenOrderIds =
        (root["frozenOrderIds"] as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
      val orderCounterbalanced = root["orderCounterbalanced"] as? Boolean ?: false
      val activeDurationMs = (root["activeDurationMs"] as? Number)?.toLong() ?: 0L
      val interactionCount = (root["interactionCount"] as? Number)?.toInt() ?: 0
      val isAtypical = root["isAtypical"] as? Boolean ?: false

      EntryDraft(
        date = date,
        values = values,
        comment = comment,
        isEditingExisting = isEditingExisting,
        frozenOrderIds = frozenOrderIds,
        orderCounterbalanced = orderCounterbalanced,
        activeDurationMs = activeDurationMs,
        interactionCount = interactionCount,
        updatedAt = updatedAt,
        isAtypical = isAtypical,
      )
    }.getOrNull()

  private fun StringBuilder.appendJsonString(raw: String) {
    append('"')
    for (ch in raw) {
      when (ch) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\b' -> append("\\b")
        '\u000C' -> append("\\f")
        '\n' -> append("\\n")
        '\r' -> append("\\r")
        '\t' -> append("\\t")
        else -> {
          if (ch.code < 0x20) {
            append("\\u")
            append(ch.code.toString(16).padStart(4, '0'))
          } else {
            append(ch)
          }
        }
      }
    }
    append('"')
  }

  private class JsonParser(private val src: String) {
    private var pos = 0

    fun parseRootObject(): Map<String, Any?>? {
      skipWhitespace()
      if (pos >= src.length || src[pos] != '{') return null
      val result = parseObject()
      skipWhitespace()
      return result
    }

    private fun parseValue(): Any? {
      skipWhitespace()
      if (pos >= src.length) error("Unexpected end of JSON")
      return when (val c = src[pos]) {
        '{' -> parseObject()
        '[' -> parseArray()
        '"' -> parseString()
        't' -> parseLiteral("true", true)
        'f' -> parseLiteral("false", false)
        'n' -> parseLiteral("null", null)
        '-', in '0'..'9' -> parseNumber()
        else -> error("Unexpected char '$c' at $pos")
      }
    }

    private fun parseObject(): Map<String, Any?> {
      expect('{')
      val map = LinkedHashMap<String, Any?>()
      skipWhitespace()
      if (peek() == '}') {
        pos++
        return map
      }
      while (true) {
        skipWhitespace()
        val key = parseString()
        skipWhitespace()
        expect(':')
        val value = parseValue()
        map[key] = value
        skipWhitespace()
        when (peek()) {
          ',' -> pos++
          '}' -> {
            pos++
            return map
          }
          else -> error("Expected ',' or '}' at $pos")
        }
      }
    }

    private fun parseArray(): List<Any?> {
      expect('[')
      val list = ArrayList<Any?>()
      skipWhitespace()
      if (peek() == ']') {
        pos++
        return list
      }
      while (true) {
        list.add(parseValue())
        skipWhitespace()
        when (peek()) {
          ',' -> pos++
          ']' -> {
            pos++
            return list
          }
          else -> error("Expected ',' or ']' at $pos")
        }
      }
    }

    private fun parseString(): String {
      expect('"')
      val sb = StringBuilder()
      while (pos < src.length) {
        val c = src[pos++]
        when (c) {
          '"' -> return sb.toString()
          '\\' -> {
            if (pos >= src.length) error("Unterminated escape")
            when (val esc = src[pos++]) {
              '"', '\\', '/' -> sb.append(esc)
              'b' -> sb.append('\b')
              'f' -> sb.append('\u000C')
              'n' -> sb.append('\n')
              'r' -> sb.append('\r')
              't' -> sb.append('\t')
              'u' -> {
                if (pos + 4 > src.length) error("Invalid unicode escape")
                val hex = src.substring(pos, pos + 4)
                sb.append(hex.toInt(16).toChar())
                pos += 4
              }
              else -> error("Unknown escape '\\$esc'")
            }
          }
          else -> sb.append(c)
        }
      }
      error("Unterminated string")
    }

    private fun parseNumber(): Number {
      val start = pos
      if (src[pos] == '-') pos++
      while (pos < src.length && src[pos] in '0'..'9') pos++
      var isFloat = false
      if (pos < src.length && src[pos] == '.') {
        isFloat = true
        pos++
        while (pos < src.length && src[pos] in '0'..'9') pos++
      }
      if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
        isFloat = true
        pos++
        if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
        while (pos < src.length && src[pos] in '0'..'9') pos++
      }
      val token = src.substring(start, pos)
      return if (isFloat) token.toDouble() else token.toLong()
    }

    private fun <T> parseLiteral(literal: String, value: T): T {
      if (!src.startsWith(literal, pos)) error("Expected '$literal' at $pos")
      pos += literal.length
      return value
    }

    private fun expect(ch: Char) {
      if (pos >= src.length || src[pos] != ch) error("Expected '$ch' at $pos")
      pos++
    }

    private fun peek(): Char? = if (pos < src.length) src[pos] else null

    private fun skipWhitespace() {
      while (pos < src.length && src[pos].isWhitespace()) pos++
    }
  }
}

/** Pure functions for Sprint 1 form flow (A1, B3, B4, B5, B7). */
object DailyFormFlowLogic {
  fun shouldPersistDraft(
    existingEntry: DailyEntry?,
    draftValues: Map<String, String>,
    draftComment: String,
    isEditingExisting: Boolean,
    draftIsAtypical: Boolean = false,
  ): Boolean {
    if (existingEntry == null) {
      return draftValues.any { it.value.isNotBlank() } ||
        draftComment.isNotBlank() ||
        draftIsAtypical
    }
    if (!isEditingExisting) return false
    return draftValues != existingEntry.values ||
      draftComment.trim() != existingEntry.comment.trim() ||
      draftIsAtypical != existingEntry.metadata.isAtypical
  }

  fun computeOrderedCriteria(
    list: List<Criterion>,
    date: LocalDate,
    antiBiasEnabled: Boolean,
    frozenOrderIds: List<String>,
    isExpressMode: Boolean = false,
  ): List<Criterion> {
    if (frozenOrderIds.isNotEmpty()) {
      val rank = HashMap<String, Int>(frozenOrderIds.size)
      frozenOrderIds.forEachIndexed { index, id -> rank.putIfAbsent(id, index) }
      val (frozen, added) = list.partition { it.id in rank }
      return frozen.sortedBy { rank.getValue(it.id) } + added
    }
    if (list.size <= 1) return list

    // Lot 2 #8: Factual / objective criteria always come first (Day Reconstruction anchoring),
    // followed by subjective 1..5 scales.
    val factual = list.filter { it.valueType != CriterionValueType.SCALE_5 }
    val subjective = list.filter { it.valueType == CriterionValueType.SCALE_5 }
    if (subjective.size <= 1) return factual + subjective

    if (isExpressMode) {
      // Express mode presents one question at a time (no spatial muscle memory to protect):
      // full deterministic daily shuffle of subjective scales is active by default.
      val shuffledSubjective = subjective.shuffled(Random(date.toEpochDay()))
      return factual + shuffledSubjective
    }

    val outcomes = subjective.filter { it.causalRole == CausalRole.OUTCOME }
    val nonOutcomeSubjective = subjective.filter { it.causalRole != CausalRole.OUTCOME }

    if (!antiBiasEnabled) {
      // Default clean psychometric order: factual -> internal states/mediators -> global outcome
      // (avoids Schwarz & Strack global-first halo while keeping 100% stable muscle memory).
      return factual + nonOutcomeSubjective + outcomes
    }

    // Gentle block alternation in List mode (preserves within-block spatial memory):
    // even days: Outcome -> Mediators; odd days: Mediators -> Outcome.
    val isEvenDay = Math.floorMod(date.toEpochDay(), 2L) == 0L
    val orderedSubjective =
      if (outcomes.isNotEmpty() && nonOutcomeSubjective.isNotEmpty()) {
        if (isEvenDay) outcomes + nonOutcomeSubjective else nonOutcomeSubjective + outcomes
      } else {
        val mediators = subjective.filter { it.causalRole == CausalRole.MEDIATOR }
        val nonMediators = subjective.filter { it.causalRole != CausalRole.MEDIATOR }
        if (mediators.isNotEmpty() && nonMediators.isNotEmpty()) {
          if (isEvenDay) mediators + nonMediators else nonMediators + mediators
        } else {
          val mid = subjective.size / 2
          if (isEvenDay) subjective else subjective.drop(mid) + subjective.take(mid)
        }
      }
    return factual + orderedSubjective
  }

  fun computeExpressOrderedCriteria(
    list: List<Criterion>,
    date: LocalDate,
    frozenOrderIds: List<String> = emptyList(),
  ): List<Criterion> =
    computeOrderedCriteria(
      list = list,
      date = date,
      antiBiasEnabled = true,
      frozenOrderIds = frozenOrderIds,
      isExpressMode = true,
    )

  fun findNextEmptyCriterionId(
    requiredCriteria: List<Criterion>,
    optionalCriteria: List<Criterion>,
    currentCriterionId: String,
    updatedDraftValues: Map<String, String>,
  ): String? {
    fun isEmpty(criterion: Criterion): Boolean =
      !ValueFormatters.isSatisfiedForDraft(
        type = criterion.valueType,
        raw = updatedDraftValues[criterion.id],
        allowUnknownSkip = SurveyScienceCatalog.specFor(criterion).allowUnknownSkip,
      )

    val reqIdx = requiredCriteria.indexOfFirst { it.id == currentCriterionId }
    if (reqIdx >= 0) {
      for (i in (reqIdx + 1) until requiredCriteria.size) {
        if (isEmpty(requiredCriteria[i])) return requiredCriteria[i].id
      }
      for (i in 0 until reqIdx) {
        if (isEmpty(requiredCriteria[i])) return requiredCriteria[i].id
      }
      return optionalCriteria.firstOrNull(::isEmpty)?.id
    }

    val optIdx = optionalCriteria.indexOfFirst { it.id == currentCriterionId }
    if (optIdx >= 0) {
      for (i in (optIdx + 1) until optionalCriteria.size) {
        if (isEmpty(optionalCriteria[i])) return optionalCriteria[i].id
      }
      return requiredCriteria.firstOrNull(::isEmpty)?.id
    }

    return requiredCriteria.firstOrNull(::isEmpty)?.id ?: optionalCriteria.firstOrNull(::isEmpty)?.id
  }

  fun findNextMissingRequiredCriterionId(
    requiredCriteria: List<Criterion>,
    draftValues: Map<String, String>,
    afterCriterionId: String? = null,
  ): String? {
    val missingIds =
      requiredCriteria
        .filter { crit ->
          !ValueFormatters.isSatisfiedForDraft(
            type = crit.valueType,
            raw = draftValues[crit.id],
            allowUnknownSkip = SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
          )
        }
        .map { it.id }
    if (missingIds.isEmpty()) return null
    if (afterCriterionId == null) return missingIds.first()
    val currentIdx = missingIds.indexOf(afterCriterionId)
    return if (currentIdx < 0 || currentIdx + 1 >= missingIds.size) {
      missingIds.first()
    } else {
      missingIds[currentIdx + 1]
    }
  }
}

/**
 * Pure paradata preservation helper: editing an already-submitted entry (e.g. adding a note the
 * next morning) must never overwrite initial submit time, active completion duration, retrospective
 * delay, or entry mode, which would trigger false diurnal_submit / speeding alerts.
 */
object EntryMetadataLogic {
  fun buildMetadataForSave(
    selectedDate: LocalDate,
    nowZoned: ZonedDateTime,
    existingEntry: DailyEntry?,
    sessionActiveDurationMs: Long,
    sessionInteractionCount: Int,
    normalizedValuesCount: Int,
    isEffectiveOrderRandomized: Boolean,
    sessionPassiveSensorCount: Int,
    resolvedMode: EntryMode,
    isAtypical: Boolean,
  ): EntryMetadata {
    val nowMs = nowZoned.toInstant().toEpochMilli()
    val prevMeta = existingEntry?.metadata
    val isUpdatingExisting = existingEntry != null
    val preservedMeta =
      if (isUpdatingExisting && prevMeta != null && prevMeta.submittedAtEpochMs > 0L) prevMeta
      else null

    val delayHours =
      preservedMeta?.retrospectiveDelayHours
        ?: ValueFormatters.computeRetrospectiveDelayHours(selectedDate, nowZoned)

    val preservedSubmitMinutes =
      if (preservedMeta != null && preservedMeta.submitMinutesOfDay in 0..1439) {
        preservedMeta.submitMinutesOfDay
      } else {
        nowZoned.hour * 60 + nowZoned.minute
      }

    val activeDuration =
      if (preservedMeta != null) {
        maxOf(preservedMeta.activeDurationMs, sessionActiveDurationMs.coerceAtLeast(500L))
      } else {
        sessionActiveDurationMs.coerceAtLeast(500L)
      }

    val interactions =
      if (preservedMeta != null) {
        maxOf(preservedMeta.interactionCount, sessionInteractionCount)
      } else {
        sessionInteractionCount.coerceAtLeast(normalizedValuesCount)
      }

    return EntryMetadata(
      submittedAtEpochMs = preservedMeta?.submittedAtEpochMs ?: nowMs,
      activeDurationMs = activeDuration,
      interactionCount = interactions,
      editCount = if (isUpdatingExisting) (prevMeta?.editCount ?: 0) + 1 else 0,
      retrospectiveDelayHours = delayHours,
      submitMinutesOfDay = preservedSubmitMinutes,
      orderCounterbalanced = preservedMeta?.orderCounterbalanced ?: isEffectiveOrderRandomized,
      passiveSensorCount = maxOf(sessionPassiveSensorCount, prevMeta?.passiveSensorCount ?: 0),
      entryMode = preservedMeta?.entryMode ?: resolvedMode,
      isAtypical = isAtypical,
    )
  }
}
