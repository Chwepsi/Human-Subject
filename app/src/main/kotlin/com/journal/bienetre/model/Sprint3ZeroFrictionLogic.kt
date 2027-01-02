package com.journal.bienetre.model

import com.journal.bienetre.analytics.EffectShape
import com.journal.bienetre.analytics.ExperimentCandidateSuggestion
import com.journal.bienetre.analytics.OptimizationGoal
import com.journal.bienetre.analytics.ResidualSurpriseReport
import com.journal.bienetre.analytics.TabularRegressionReport
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class ObjectiveQuickFillChip(
  val label: String,
  val rawValue: String,
  val isYesterday: Boolean,
)

data class ObjectiveQuickFillHints(
  val yesterday: ObjectiveQuickFillChip? = null,
  val habitual: ObjectiveQuickFillChip? = null,
)

data class AnalysisPlainSummary(
  val sentences: List<String>,
  val suggestedChallenge: ExperimentCandidateSuggestion?,
  val recentChangePointLine: String? = null,
)

/**
 * Pure Kotlin domain logic for Sprint 3 — Zéro friction (M2, M9, M10, E3, B8).
 */
object Sprint3ZeroFrictionLogic {
  private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
  private val wordSplitRegex = Regex("[^a-z]+")

  private val frenchStopwords =
    setOf(
      "avec", "sans", "dans", "pour", "plus", "moins", "tres", "trop", "tout", "tous", "toute",
      "toutes", "mais", "donc", "alors", "apres", "avant", "entre", "chez", "sous", "vers",
      "cette", "ceci", "cela", "etre", "avoir", "faire", "fait", "meme", "aussi", "comme",
      "quand", "elle", "nous", "vous", "leur", "leurs", "notre", "votre", "sont", "etait",
      "jour", "jours", "journee", "soiree", "matin", "midi", "soir", "aujourd", "hui", "hier",
      "super", "bonne", "bon", "bons", "belle", "beau", "belles", "bien", "mieux", "genial",
      "geniale", "parfait", "parfaite", "excellent", "excellente", "mauvais", "mauvaise",
      "difficile", "complique", "compliquee", "moyen", "moyenne", "agreable", "cool",
    )

  private val starterQuickTags =
    listOf(
      "Sport",
      "Amis",
      "Famille",
      "Travail tard",
      "Balade",
      "Lecture",
      "Fatigue",
      "Bonne nuit",
    )

  // --- M9 : Échelles plus expressives ---
  fun scaleEmoji(score: Int): String =
    when (score) {
      1 -> "😞"
      2 -> "🙁"
      3 -> "😐"
      4 -> "🙂"
      5 -> "😄"
      else -> "•"
    }

  fun scaleShortLabel(score: Int): String =
    when (score) {
      1 -> "Très bas"
      2 -> "Plutôt bas"
      3 -> "Moyen"
      4 -> "Bon"
      5 -> "Excellent"
      else -> ""
    }

  // --- B8 : "Comme hier" & "Habituel" pour les critères objectifs uniquement ---
  fun computeObjectiveQuickFill(
    criterion: Criterion,
    selectedDate: LocalDate,
    entriesByDate: Map<String, DailyEntry>,
  ): ObjectiveQuickFillHints {
    // Scientific safeguard (M8 / B8): never pre-fill subjective 1..5 or Yes/No evaluations
    if (
      criterion.valueType == CriterionValueType.SCALE_5 ||
        criterion.valueType == CriterionValueType.BOOLEAN
    ) {
      return ObjectiveQuickFillHints()
    }

    val selectedIso = selectedDate.toString()
    val yesterdayIso = selectedDate.minusDays(1).toString()

    val yesterdayChip =
      entriesByDate[yesterdayIso]
        ?.values
        ?.get(criterion.id)
        ?.let { ValueFormatters.normalizeRawValue(criterion.valueType, it) }
        ?.let { norm ->
          val display = ValueFormatters.formatForDisplay(criterion, norm)
          ObjectiveQuickFillChip(
            label = "Comme hier : $display",
            rawValue = norm,
            isYesterday = true,
          )
        }

    val recentRawValues =
      entriesByDate.entries
        .asSequence()
        .filter { it.key != selectedIso }
        .sortedByDescending { it.key }
        .mapNotNull { (_, entry) ->
          entry.values[criterion.id]?.let { ValueFormatters.normalizeRawValue(criterion.valueType, it) }
        }
        .take(14)
        .toList()

    val habitualChip: ObjectiveQuickFillChip? =
      if (recentRawValues.isEmpty()) {
        null
      } else {
        when (criterion.valueType) {
          CriterionValueType.TIME_OF_DAY -> {
            val minsList = recentRawValues.mapNotNull { ValueFormatters.hhMmToMinutes(it)?.toDouble() }
            if (minsList.isEmpty()) null
            else {
              val (_, mapper) = ValueFormatters.unwrapCircularTimeHours(minsList)
              val sortedHours = minsList.map { mapper(it) }.sorted()
              val medianHours = medianOfSorted(sortedHours)
              val medianMins = ((medianHours * 60.0).roundToInt() % 1440 + 1440) % 1440
              val norm = ValueFormatters.minutesToHhMm(medianMins)
              val display = ValueFormatters.formatForDisplay(criterion, norm)
              ObjectiveQuickFillChip(
                label = "Habituel : $display",
                rawValue = norm,
                isYesterday = false,
              )
            }
          }
          CriterionValueType.DURATION -> {
            val minsList =
              recentRawValues.mapNotNull { ValueFormatters.hhMmToMinutes(it)?.toDouble() }.sorted()
            if (minsList.isEmpty()) null
            else {
              val medianMins = medianOfSorted(minsList).roundToInt().coerceIn(0, 1440)
              val norm = ValueFormatters.minutesToHhMm(medianMins)
              val display = ValueFormatters.formatForDisplay(criterion, norm)
              ObjectiveQuickFillChip(
                label = "Habituel : $display",
                rawValue = norm,
                isYesterday = false,
              )
            }
          }
          CriterionValueType.NUMBER -> {
            val nums = recentRawValues.mapNotNull { it.replace(',', '.').toDoubleOrNull() }.sorted()
            if (nums.isEmpty()) null
            else {
              val median = medianOfSorted(nums)
              val allIntegers = nums.all { it == it.toLong().toDouble() }
              val rawStr =
                if (allIntegers || median >= 100.0) {
                  median.roundToInt().toString()
                } else {
                  val oneDec = (median * 10.0).roundToInt() / 10.0
                  if (oneDec == oneDec.toLong().toDouble()) oneDec.toLong().toString()
                  else oneDec.toString()
                }
              val norm = ValueFormatters.normalizeRawValue(criterion.valueType, rawStr) ?: rawStr
              val display = ValueFormatters.formatForDisplay(criterion, norm)
              ObjectiveQuickFillChip(
                label = "Habituel : $display",
                rawValue = norm,
                isYesterday = false,
              )
            }
          }
          CriterionValueType.TEXT -> {
            val counts = recentRawValues.groupingBy { it }.eachCount()
            val modeValue =
              recentRawValues.maxByOrNull { counts[it] ?: 0 }
            modeValue?.let { mode ->
              ObjectiveQuickFillChip(
                label = "Habituel : $mode",
                rawValue = mode,
                isYesterday = false,
              )
            }
          }
          CriterionValueType.SCALE_5, CriterionValueType.BOOLEAN -> null
        }
      }

    val deduplicatedHabitual =
      if (
        yesterdayChip != null &&
          habitualChip != null &&
          yesterdayChip.rawValue.equals(habitualChip.rawValue, ignoreCase = true)
      ) {
        null
      } else {
        habitualChip
      }

    return ObjectiveQuickFillHints(
      yesterday = yesterdayChip,
      habitual = deduplicatedHabitual,
    )
  }

  // --- M10 : Tags rapides pour la note libre ---
  fun extractQuickNoteTags(
    entries: Collection<DailyEntry>,
    surpriseReport: ResidualSurpriseReport?,
    criteria: List<Criterion>,
    maxTags: Int = 10,
  ): List<String> {
    val result = ArrayList<String>(maxTags)
    val seenNorm = HashSet<String>()

    fun addIfNew(rawTag: String) {
      if (result.size >= maxTags) return
      val clean = rawTag.trim()
      if (clean.length < 3) return
      val norm = normalizeAscii(clean)
      if (norm.isNotEmpty() && seenNorm.add(norm)) {
        result.add(clean)
      }
    }

    // 1. Lexical signals already identified by surprise analysis
    if (surpriseReport != null) {
      val signals =
        (surpriseReport.positiveSignals + surpriseReport.negativeSignals)
          .sortedByDescending { abs(it.logOddsResidualScore) }
      for (sig in signals) {
        addIfNew(sig.suggestedCriterionLabel)
      }
    }

    // 2. Frequent meaningful terms from free notes
    val excludedLabelWords =
      criteria
        .flatMap { normalizeAscii(it.label).split(wordSplitRegex) }
        .filter { it.length >= 4 }
        .toSet()

    val termCounts = HashMap<String, Int>()
    for (entry in entries) {
      val comment = entry.comment.trim()
      if (comment.isEmpty()) continue
      val tokens = tokenizeFrenchWords(comment, excludedLabelWords)
      val uniqueTerms = LinkedHashSet<String>()
      for (t in tokens) {
        if (t.length >= 4) uniqueTerms.add(t)
      }
      for (i in 0 until (tokens.size - 1)) {
        val w1 = tokens[i]
        val w2 = tokens[i + 1]
        if (w1.length >= 4 && w2.length >= 4 && w1 != w2) {
          uniqueTerms.add("$w1 $w2")
        }
      }
      for (term in uniqueTerms) {
        termCounts[term] = (termCounts[term] ?: 0) + 1
      }
    }

    termCounts.entries
      .asSequence()
      .filter { it.value >= 2 }
      .sortedByDescending { it.value }
      .forEach { (term, _) ->
        val pretty =
          term.replaceFirstChar {
            if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
          }
        addIfNew(pretty)
      }

    // 3. Starter tags when note history is still sparse
    for (starter in starterQuickTags) {
      addIfNew(starter)
    }

    return result
  }

  fun isQuickTagPresent(currentComment: String, tag: String): Boolean {
    val normTag = normalizeAscii(tag)
    if (normTag.isEmpty()) return false
    val normComment = normalizeAscii(currentComment)
    if (normComment.isEmpty()) return false
    val boundaryRegex = Regex("(^|[^a-z0-9])${Regex.escape(normTag)}($|[^a-z0-9])")
    return boundaryRegex.containsMatchIn(normComment)
  }

  fun appendQuickTagToNote(currentComment: String, tag: String): String {
    val cleanTag = tag.trim()
    if (cleanTag.isEmpty() || isQuickTagPresent(currentComment, cleanTag)) {
      return currentComment
    }
    val trimmed = currentComment.trimEnd()
    if (trimmed.isEmpty()) return cleanTag
    val base = trimmed.trimEnd(',', ';', '·', ' ')
    return if (base.endsWith(".") || base.endsWith("!") || base.endsWith("?")) {
      "$base $cleanTag"
    } else {
      "$base, $cleanTag"
    }
  }

  // --- E3 : Résumé quotidien en langage simple (3 phrases sans jargon) ---
  fun buildPlainAnalysisSummary(report: TabularRegressionReport): AnalysisPlainSummary {
    val targetLabel = report.targetCriterion.label
    val optimalTraits =
      report.archetypes.firstOrNull { it.isModelOptimal }?.traits?.take(3).orEmpty()
    val sameDayInfluences = report.influences.filter { !it.isLagged }

    // Sentence 1: What best days have in common
    val sentence1 =
      when {
        optimalTraits.isNotEmpty() -> {
          val traitsList =
            optimalTraits.joinToString(", ") { trait ->
              "${trait.criterionLabel.lowercase(Locale.FRENCH)} (${trait.targetValueDisplay})"
            }
          "Vos meilleures journées ont en commun : $traitsList."
        }
        sameDayInfluences.isNotEmpty() -> {
          val items =
            sameDayInfluences.take(3).joinToString(", ") { inf ->
              "${inf.criterion.label.lowercase(Locale.FRENCH)} (${inf.recommendedDisplayValue})"
            }
          "Vos meilleures journées s'appuient surtout sur : $items."
        }
        else ->
          "Vos journées montrent déjà des habitudes régulières autour de « $targetLabel »."
      }

    // Sentence 2: #1 actionable lever
    val topThreshold = report.thresholdInsights.firstOrNull()
    val topInfluence = sameDayInfluences.firstOrNull() ?: report.influences.firstOrNull()
    val sentence2 =
      when {
        topThreshold != null ->
          "Votre levier principal pour « $targetLabel » est « ${topThreshold.criterion.label} », avec un vrai cap autour de ${topThreshold.knotDisplay}."
        topInfluence != null -> {
          val verb =
            if (report.goal == OptimizationGoal.MAXIMIZE) "soutenir" else "alléger"
          when (topInfluence.shape) {
            EffectShape.SWEET_SPOT ->
              "Pour $verb « $targetLabel », la zone la plus favorable pour « ${topInfluence.criterion.label} » se situe vers ${topInfluence.recommendedDisplayValue}."
            EffectShape.POSITIVE_LINEAR, EffectShape.THRESHOLD_CLIFF ->
              "Votre levier n°1 pour $verb « $targetLabel » est « ${topInfluence.criterion.label} » (repère : ${topInfluence.recommendedDisplayValue})."
            EffectShape.NEGATIVE_LINEAR ->
              "Votre levier n°1 pour $verb « $targetLabel » est de garder « ${topInfluence.criterion.label} » proche de ${topInfluence.recommendedDisplayValue}."
          }
        }
        else ->
          "Continuez à noter vos habitudes clés pour faire ressortir votre levier prioritaire."
      }

    // Sentence 3: Recent momentum / practical takeaway
    val summary = report.temporalSummary
    val recentDisp =
      ValueFormatters.formatNumericPrediction(report.targetCriterion, summary.recentMean)
    val overallDisp =
      ValueFormatters.formatNumericPrediction(report.targetCriterion, summary.overallMean)
    val deltaRecent = summary.recentMean - summary.priorMean
    val dEffect = if (summary.stdDev > 1e-6) deltaRecent / summary.stdDev else 0.0
    val sentence3 =
      when {
        dEffect >= 0.25 ->
          "Bonne dynamique : sur les ${summary.recentWindowDays} derniers jours, « $targetLabel » progresse ($recentDisp contre $overallDisp d'habitude)."
        dEffect <= -0.25 ->
          "Sur les ${summary.recentWindowDays} derniers jours, « $targetLabel » est un peu en baisse ($recentDisp contre $overallDisp d'habitude) : c'est le bon moment pour tester une petite action."
        summary.weekdayMean != null &&
          summary.weekendMean != null &&
          summary.stdDev > 1e-6 &&
          abs(summary.weekendMean - summary.weekdayMean) >= 0.30 * summary.stdDev -> {
          val better = if (summary.weekendMean > summary.weekdayMean) "le week-end" else "en semaine"
          "Votre niveau reste stable autour de $overallDisp, avec des journées souvent meilleures $better."
        }
        else ->
          "Sur les ${summary.recentWindowDays} derniers jours, votre niveau reste stable autour de $recentDisp."
      }

    val recentChangePoint =
      report.habitEvolutionReport?.changePoints?.firstOrNull { it.isRecent }?.summaryFr

    return AnalysisPlainSummary(
      sentences = listOf(sentence1, sentence2, sentence3),
      suggestedChallenge = report.experimentSuggestions.firstOrNull(),
      recentChangePointLine = recentChangePoint,
    )
  }

  // --- M2 : Mode express index resolution ---
  fun resolveExpressStartIndex(
    requiredCriteria: List<Criterion>,
    draftValues: Map<String, String>,
    skipCriterionId: String? = null,
  ): Int {
    if (requiredCriteria.isEmpty()) return 0
    val firstUnfilled =
      requiredCriteria.indexOfFirst { crit ->
        crit.id != skipCriterionId &&
          !ValueFormatters.isSatisfiedForDraft(
            type = crit.valueType,
            raw = draftValues[crit.id],
            allowUnknownSkip = SurveyScienceCatalog.specFor(crit).allowUnknownSkip,
          )
      }
    if (firstUnfilled >= 0) return firstUnfilled
    if (skipCriterionId != null && requiredCriteria.first().id == skipCriterionId && requiredCriteria.size > 1) {
      return 1
    }
    return 0
  }

  private fun tokenizeFrenchWords(raw: String, excludedLabelWords: Set<String>): List<String> {
    val ascii =
      normalizeAscii(raw)
        .replace("l'", " ")
        .replace("d'", " ")
        .replace("qu'", " ")
        .replace("j'", " ")
        .replace("n'", " ")
        .replace("s'", " ")
        .replace("c'", " ")
        .replace("m'", " ")
        .replace("t'", " ")
    return ascii
      .split(wordSplitRegex)
      .filter { w ->
        w.length >= 4 &&
          w !in frenchStopwords &&
          w !in excludedLabelWords
      }
  }

  private fun medianOfSorted(sorted: List<Double>): Double {
    if (sorted.isEmpty()) return 0.0
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
  }

  private fun normalizeAscii(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
  }
}
