package com.journal.bienetre.model

import java.time.LocalDate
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
  ): Boolean {
    if (existingEntry == null) {
      return draftValues.any { it.value.isNotBlank() } || draftComment.isNotBlank()
    }
    if (!isEditingExisting) return false
    return draftValues != existingEntry.values ||
      draftComment.trim() != existingEntry.comment.trim()
  }

  fun computeOrderedCriteria(
    list: List<Criterion>,
    date: LocalDate,
    antiBiasEnabled: Boolean,
    frozenOrderIds: List<String>,
  ): List<Criterion> {
    if (frozenOrderIds.isNotEmpty()) {
      val rank = HashMap<String, Int>(frozenOrderIds.size)
      frozenOrderIds.forEachIndexed { index, id -> rank.putIfAbsent(id, index) }
      val (frozen, added) = list.partition { it.id in rank }
      return frozen.sortedBy { rank.getValue(it.id) } + added
    }
    if (!antiBiasEnabled || list.size <= 1) return list
    val objective = list.filter { it.valueType != CriterionValueType.SCALE_5 }
    val subjective = list.filter { it.valueType == CriterionValueType.SCALE_5 }
    val shuffledSubjective =
      if (subjective.size <= 1) subjective
      else subjective.shuffled(Random(date.toEpochDay()))
    return objective + shuffledSubjective
  }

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
