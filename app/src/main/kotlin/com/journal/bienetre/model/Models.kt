package com.journal.bienetre.model

import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class TrackingMode(val labelFr: String) {
  NONE("Non suivi"),
  OPTIONAL("Facultatif"),
  REQUIRED("Nécessaire"),
}

enum class CriterionValueType(
  val labelFr: String,
  val shortBadgeFr: String,
  val isQuantitative: Boolean,
) {
  SCALE_5("Note sur 5", "Note /5", true),
  BOOLEAN("Oui / Non", "Oui/Non", true),
  TIME_OF_DAY("Heure (HH:mm)", "Heure", true),
  DURATION("Durée (h / min)", "Durée", true),
  NUMBER("Nombre", "Nombre", true),
  TEXT("Texte", "Texte", false),
}

enum class CausalRole(
  val labelFr: String,
  val shortBadgeFr: String,
  val descriptionFr: String,
) {
  LEVER(
    "Levier (Cause actionnable)",
    "Levier",
    "Habitude, comportement, horaire ou contexte modifiable",
  ),
  MEDIATOR(
    "État interne (Médiateur)",
    "Médiateur",
    "Ressenti intermédiaire produit par vos habitudes (humeur, énergie, sérénité...)",
  ),
  OUTCOME(
    "Qualité de vie (Cible)",
    "Cible",
    "Bilan global que l'on cherche à expliquer ou optimiser",
  );

  companion object {
    private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val mediatorIds =
      setOf(
        "humeur",
        "energie",
        "serenite",
        "confiance",
        "sommeil",
        "confort_physique",
        "productivite",
        "satisfaction_travail",
        "charge_mentale",
      )

    fun inferDefault(
      id: String,
      label: String,
      category: String,
      valueType: CriterionValueType,
    ): CausalRole {
      val normId = normalizeAscii(id)
      val normLabel = normalizeAscii(label)
      if (
        normId == "satisfaction" ||
          normLabel.contains("satisfaction globale") ||
          normLabel.contains("qualite de vie") ||
          normLabel.contains("bien-etre global") ||
          normLabel.contains("bonheur") ||
          normLabel.contains("epanouissement")
      ) {
        return OUTCOME
      }
      if (normId in mediatorIds) return MEDIATOR
      if (
        valueType == CriterionValueType.SCALE_5 &&
          (normLabel.contains("humeur") ||
            normLabel.contains("joie") ||
            normLabel.contains("energie") ||
            normLabel.contains("fatigue") ||
            normLabel.contains("serenite") ||
            normLabel.contains("stress") ||
            normLabel.contains("anxiete") ||
            normLabel.contains("confiance") ||
            normLabel.contains("estime") ||
            normLabel.contains("concentration") ||
            normLabel.contains("productivite") ||
            normLabel.contains("charge mentale") ||
            normLabel.contains("confort") ||
            normLabel.contains("douleur") ||
            normLabel.contains("qualite du sommeil") ||
            normLabel.contains("moral") ||
            normLabel.contains("motivation"))
      ) {
        return MEDIATOR
      }
      return LEVER
    }

    private fun normalizeAscii(raw: String): String {
      val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
      return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
    }
  }
}

enum class CsvDelimiter(val char: Char, val label: String, val shortLabel: String) {
  COMMA(',', "Virgule (,) — Standard / Python", "Virgule (,)"),
  SEMICOLON(';', "Point-virgule (;) — Excel FR", "Point-virgule (;)"),
}

data class Criterion(
  val id: String,
  val label: String,
  val category: String,
  val lowLabel: String,
  val highLabel: String,
  val trackingMode: TrackingMode,
  val sortOrder: Int,
  val isCustom: Boolean = false,
  val valueType: CriterionValueType = CriterionValueType.SCALE_5,
  val unit: String = "",
  val causalRole: CausalRole = CausalRole.LEVER,
  val questionPrompt: String = "",
)

enum class EntryMode(val wireValue: String, val labelFr: String) {
  FULL("full", "Complet"),
  EXPRESS("express", "Express"),
  WIDGET("widget", "Widget");

  companion object {
    fun fromWire(raw: String?): EntryMode =
      entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) } ?: FULL
  }
}

data class EntryMetadata(
  val submittedAtEpochMs: Long = 0L,
  val activeDurationMs: Long = 0L,
  val interactionCount: Int = 0,
  val editCount: Int = 0,
  val retrospectiveDelayHours: Double = 0.0,
  val submitMinutesOfDay: Int = -1,
  val orderCounterbalanced: Boolean = false,
  val passiveSensorCount: Int = 0,
  val entryMode: EntryMode = EntryMode.FULL,
  val isAtypical: Boolean = false,
)

enum class ExperimentStatus(val labelFr: String) {
  ACTIVE("En cours"),
  COMPLETED("Terminé"),
  ARCHIVED("Archivé"),
}

data class NOf1Experiment(
  val id: String,
  val title: String,
  val leverCriterionId: String,
  val targetCriterionId: String,
  val controlLabelA: String,
  val interventionLabelB: String,
  val interventionRawValueB: String,
  val controlRawValueA: String = "",
  val outcomeLagDays: Int = 0,
  val startDate: String,
  val durationDays: Int = 14,
  val scheduleAB: String,
  val manualAdherenceByDate: Map<String, Boolean> = emptyMap(),
  val status: ExperimentStatus = ExperimentStatus.ACTIVE,
  val createdAt: Long = System.currentTimeMillis(),
) {
  fun dayIndexForDate(date: LocalDate): Int? {
    val start = runCatching { LocalDate.parse(startDate) }.getOrNull() ?: return null
    val diff = ChronoUnit.DAYS.between(start, date).toInt()
    if (diff < 0 || diff >= durationDays) return null
    return diff + 1
  }

  fun assignmentForDate(date: LocalDate): Char? {
    val dayIndex = dayIndexForDate(date) ?: return null
    val idx = dayIndex - 1
    return scheduleAB.getOrNull(idx)?.takeIf { it == 'A' || it == 'B' }
  }
}

data class DailyEntry(
  val date: String,
  val values: Map<String, String>,
  val comment: String = "",
  val updatedAt: Long = System.currentTimeMillis(),
  val metadata: EntryMetadata = EntryMetadata(),
)

data class LifeMilestone(
  val date: String,
  val title: String,
  val createdAt: Long = System.currentTimeMillis(),
)

data class CorrelationResult(
  val criterionA: Criterion,
  val criterionB: Criterion,
  val coefficient: Double,
  val sharedDays: Int,
)

object DefaultCriteriaCatalog {
  val categories: List<String> =
    listOf(
      "Bien-être & Mental",
      "Corps & Santé",
      "Relations & Vie sociale",
      "Activité & Sens",
      "Loisirs & Environnement",
      "Équilibre & Habitudes",
    )

  val all: List<Criterion> =
    listOf(
      // --- 1. Bien-être & Mental (1 cible évaluative + axes affectifs orthogonaux) ---
      Criterion(
        id = "satisfaction",
        label = "Bilan global de la journée",
        category = "Bien-être & Mental",
        lowLabel = "Très mauvaise",
        highLabel = "Excellente",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 1,
        causalRole = CausalRole.OUTCOME,
        questionPrompt = "Dans l'ensemble, comment évaluez-vous votre journée ?",
      ),
      Criterion(
        id = "energie",
        label = "Niveau d'énergie",
        category = "Bien-être & Mental",
        lowLabel = "Épuisé(e)",
        highLabel = "Plein d'énergie",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 2,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Quel a été votre niveau d'énergie aujourd'hui ?",
      ),
      Criterion(
        id = "serenite",
        label = "Calme & Sérénité",
        category = "Bien-être & Mental",
        lowLabel = "Très tendu(e)",
        highLabel = "Très apaisé(e)",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 3,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "À quel point vous êtes-vous senti(e) calme aujourd'hui ?",
      ),
      // --- 2. Corps & Santé (Leviers factuels en priorité + qualité subjective au réveil) ---
      Criterion(
        id = "duree_sommeil",
        label = "Temps de sommeil",
        category = "Corps & Santé",
        lowLabel = "Court",
        highLabel = "Long",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 4,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps avez-vous dormi la nuit dernière ?",
      ),
      Criterion(
        id = "duree_sport",
        label = "Activité physique",
        category = "Corps & Santé",
        lowLabel = "0 min",
        highLabel = "Séance longue",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 5,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps d'activité physique aujourd'hui ?",
      ),
      Criterion(
        id = "sommeil",
        label = "Qualité du sommeil",
        category = "Corps & Santé",
        lowLabel = "Pas réparateur",
        highLabel = "Très réparateur",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 6,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Au réveil, votre sommeil vous a-t-il paru réparateur ?",
      ),
      Criterion(
        id = "nourriture",
        label = "Qualité des repas",
        category = "Corps & Santé",
        lowLabel = "Très déséquilibrés",
        highLabel = "Frais et équilibrés",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 7,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Comment décririez-vous la qualité de vos repas aujourd'hui ?",
      ),
      // --- 3. Relations & Vie sociale ---
      Criterion(
        id = "relations",
        label = "Échanges sociaux",
        category = "Relations & Vie sociale",
        lowLabel = "Isolé(e) ou tendus",
        highLabel = "Très nourrissants",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 8,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Comment avez-vous vécu vos échanges humains aujourd'hui ?",
      ),
      // --- 4. Équilibre & Habitudes ---
      Criterion(
        id = "temps_ecran",
        label = "Temps d'écran",
        category = "Équilibre & Habitudes",
        lowLabel = "Faible",
        highLabel = "Élevé",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 9,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps passé sur écran aujourd'hui ?",
      ),
      Criterion(
        id = "ecrans_soir",
        label = "Écrans avant de dormir",
        category = "Équilibre & Habitudes",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 10,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous utilisé un écran dans l'heure avant de dormir ?",
      ),
      Criterion(
        id = "cafeine_tardive",
        label = "Caféine après 15h",
        category = "Équilibre & Habitudes",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 11,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous pris de la caféine après 15h ?",
      ),
      Criterion(
        id = "heure_coucher",
        label = "Heure de coucher",
        category = "Corps & Santé",
        lowLabel = "Tôt",
        highLabel = "Tard",
        trackingMode = TrackingMode.NONE,
        sortOrder = 12,
        valueType = CriterionValueType.TIME_OF_DAY,
        causalRole = CausalRole.LEVER,
        questionPrompt = "À quelle heure vous êtes-vous couché(e) hier soir ?",
      ),
      Criterion(
        id = "heure_lever",
        label = "Heure de lever",
        category = "Corps & Santé",
        lowLabel = "Matinal",
        highLabel = "Tardif",
        trackingMode = TrackingMode.NONE,
        sortOrder = 13,
        valueType = CriterionValueType.TIME_OF_DAY,
        causalRole = CausalRole.LEVER,
        questionPrompt = "À quelle heure vous êtes-vous levé(e) ce matin ?",
      ),
      Criterion(
        id = "meditation_gratitude",
        label = "Pause calme / méditation",
        category = "Équilibre & Habitudes",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 14,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous pris un temps calme (respiration, méditation, pause) ?",
      ),
      // --- 5. Loisirs & Environnement (Formats factuels) ---
      Criterion(
        id = "plein_air",
        label = "Temps dehors / nature",
        category = "Loisirs & Environnement",
        lowLabel = "0 min",
        highLabel = "Grand air",
        trackingMode = TrackingMode.NONE,
        sortOrder = 15,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps avez-vous passé dehors à la lumière du jour ?",
      ),
      Criterion(
        id = "loisirs",
        label = "Temps personnel / loisirs",
        category = "Loisirs & Environnement",
        lowLabel = "0 min",
        highLabel = "Long moment",
        trackingMode = TrackingMode.NONE,
        sortOrder = 16,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps libre choisi avez-vous pris pour vous ?",
      ),
      // --- 6. Activité & Sens ---
      Criterion(
        id = "productivite",
        label = "Concentration / Focus",
        category = "Activité & Sens",
        lowLabel = "Très dispersé(e)",
        highLabel = "Très focalisé(e)",
        trackingMode = TrackingMode.NONE,
        sortOrder = 17,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Avez-vous réussi à rester concentré(e) sur vos tâches ?",
      ),
      Criterion(
        id = "satisfaction_travail",
        label = "Ressenti travail / études",
        category = "Activité & Sens",
        lowLabel = "Très pénible",
        highLabel = "Très stimulante",
        trackingMode = TrackingMode.NONE,
        sortOrder = 18,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Comment avez-vous vécu votre journée de travail ou d'études ?",
      ),
      Criterion(
        id = "contexte_journee",
        label = "Contexte principal",
        category = "Activité & Sens",
        lowLabel = "Libre",
        highLabel = "Catégorie",
        trackingMode = TrackingMode.NONE,
        sortOrder = 19,
        valueType = CriterionValueType.TEXT,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quel a été le contexte principal de votre journée ?",
      ),
      Criterion(
        id = "apprentissage",
        label = "Apprentissage / lecture",
        category = "Activité & Sens",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 20,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous pris du temps pour lire ou apprendre quelque chose ?",
      ),
      Criterion(
        id = "creativite",
        label = "Activité créative",
        category = "Loisirs & Environnement",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 21,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous pratiqué une activité créative aujourd'hui ?",
      ),
      Criterion(
        id = "ordre_environnement",
        label = "Cadre de vie",
        category = "Loisirs & Environnement",
        lowLabel = "Très en désordre",
        highLabel = "Très agréable",
        trackingMode = TrackingMode.NONE,
        sortOrder = 22,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Votre cadre de vie vous a-t-il paru agréable et rangé ?",
      ),
      // --- 7. Critères complémentaires (Santé, Mental, Social) ---
      Criterion(
        id = "humeur",
        label = "Humeur générale",
        category = "Bien-être & Mental",
        lowLabel = "Très basse",
        highLabel = "Très joyeuse",
        trackingMode = TrackingMode.NONE,
        sortOrder = 23,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Quelle a été votre tonalité émotionnelle dominante aujourd'hui ?",
      ),
      Criterion(
        id = "confiance",
        label = "Confiance en soi",
        category = "Bien-être & Mental",
        lowLabel = "Très peu",
        highLabel = "Très solide",
        trackingMode = TrackingMode.NONE,
        sortOrder = 24,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "À quel point vous êtes-vous senti(e) confiant(e) aujourd'hui ?",
      ),
      Criterion(
        id = "hydratation",
        label = "Eau bue",
        category = "Corps & Santé",
        lowLabel = "Bas",
        highLabel = "Élevé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 25,
        valueType = CriterionValueType.NUMBER,
        unit = "L",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle quantité d'eau avez-vous bue aujourd'hui ?",
      ),
      Criterion(
        id = "confort_physique",
        label = "Confort physique",
        category = "Corps & Santé",
        lowLabel = "Douleurs fortes",
        highLabel = "Pleine forme",
        trackingMode = TrackingMode.NONE,
        sortOrder = 26,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "Comment s'est senti votre corps aujourd'hui (douleurs, tensions) ?",
      ),
      Criterion(
        id = "famille",
        label = "Vie familiale / couple",
        category = "Relations & Vie sociale",
        lowLabel = "Tendus",
        highLabel = "Très harmonieux",
        trackingMode = TrackingMode.NONE,
        sortOrder = 27,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Comment se sont passés vos moments en famille ou en couple ?",
      ),
      Criterion(
        id = "amities",
        label = "Échanges amicaux",
        category = "Relations & Vie sociale",
        lowLabel = "Aucun échange",
        highLabel = "Très riches",
        trackingMode = TrackingMode.NONE,
        sortOrder = 28,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Comment avez-vous vécu vos échanges avec vos amis aujourd'hui ?",
      ),
      Criterion(
        id = "entraide",
        label = "Acte d'entraide",
        category = "Relations & Vie sociale",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 29,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous aidé quelqu'un ou partagé un geste bienveillant ?",
      ),
      // --- 8. Critères objectifs pour collecte passive (Health Connect, Météo) ---
      Criterion(
        id = "pas",
        label = "Nombre de pas",
        category = "Corps & Santé",
        lowLabel = "Sédentaire",
        highLabel = "Actif",
        trackingMode = TrackingMode.NONE,
        sortOrder = 30,
        valueType = CriterionValueType.NUMBER,
        unit = "pas",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de pas avez-vous effectués aujourd'hui ?",
      ),
      Criterion(
        id = "fc_repos",
        label = "Fréquence cardiaque au repos",
        category = "Corps & Santé",
        lowLabel = "Basse",
        highLabel = "Élevée",
        trackingMode = TrackingMode.NONE,
        sortOrder = 31,
        valueType = CriterionValueType.NUMBER,
        unit = "bpm",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle était votre fréquence cardiaque au repos ?",
      ),
      Criterion(
        id = "ensoleillement",
        label = "Ensoleillement local",
        category = "Loisirs & Environnement",
        lowLabel = "Couvert",
        highLabel = "Ensoleillé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 32,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle a été la durée d'ensoleillement local ?",
      ),
      Criterion(
        id = "temperature_ext",
        label = "Température max extérieure",
        category = "Loisirs & Environnement",
        lowLabel = "Froid",
        highLabel = "Chaud",
        trackingMode = TrackingMode.NONE,
        sortOrder = 33,
        valueType = CriterionValueType.NUMBER,
        unit = "°C",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle était la température maximale extérieure ?",
      ),
      // --- 9. Variantes subjectives historiques (conservées pour rétrocompatibilité CSV/DB) ---
      Criterion(
        id = "sport",
        label = "Ressenti d'activité physique (/5)",
        category = "Corps & Santé",
        lowLabel = "Sédentaire",
        highLabel = "Très intense",
        trackingMode = TrackingMode.NONE,
        sortOrder = 34,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Comment évalueriez-vous votre niveau d'activité physique ressenti ?",
      ),
      Criterion(
        id = "sobriete_ecrans",
        label = "Maîtrise perçue des écrans (/5)",
        category = "Équilibre & Habitudes",
        lowLabel = "Très excessif",
        highLabel = "Bien maîtrisé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 35,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Avez-vous eu l'impression de maîtriser votre temps d'écran ?",
      ),
      Criterion(
        id = "charge_mentale",
        label = "Espace mental disponible",
        category = "Activité & Sens",
        lowLabel = "Submergé(e)",
        highLabel = "Esprit libre",
        trackingMode = TrackingMode.NONE,
        sortOrder = 36,
        causalRole = CausalRole.MEDIATOR,
        questionPrompt = "À quel point votre esprit s'est-il senti libre aujourd'hui ?",
      ),
      Criterion(
        id = "apports_kcal",
        label = "Apports caloriques",
        category = "Corps & Santé",
        lowLabel = "Bas",
        highLabel = "Élevé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 37,
        valueType = CriterionValueType.NUMBER,
        unit = "kcal",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de kilocalories avez-vous consommées aujourd'hui ?",
      ),
      // --- 10. Capteurs passifs fins (Lot 3 #7 — NONE par défaut, proposés si capteur actif) ---
      Criterion(
        id = "ecran_social",
        label = "Écran réseaux & vidéo",
        category = "Équilibre & Habitudes",
        lowLabel = "0 min",
        highLabel = "Élevé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 38,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de temps passé sur les réseaux sociaux et vidéos aujourd'hui ?",
      ),
      Criterion(
        id = "deverrouillages",
        label = "Déverrouillages téléphone",
        category = "Équilibre & Habitudes",
        lowLabel = "Faible",
        highLabel = "Très fréquent",
        trackingMode = TrackingMode.NONE,
        sortOrder = 39,
        valueType = CriterionValueType.NUMBER,
        unit = "fois",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Combien de fois avez-vous déverrouillé votre téléphone aujourd'hui ?",
      ),
      Criterion(
        id = "vfc_hrv",
        label = "Variabilité cardiaque (VFC)",
        category = "Corps & Santé",
        lowLabel = "Basse",
        highLabel = "Élevée",
        trackingMode = TrackingMode.NONE,
        sortOrder = 40,
        valueType = CriterionValueType.NUMBER,
        unit = "ms",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle était votre variabilité cardiaque (RMSSD) aujourd'hui ?",
      ),
      Criterion(
        id = "variation_pression",
        label = "Variation de pression",
        category = "Loisirs & Environnement",
        lowLabel = "Chute",
        highLabel = "Hausse",
        trackingMode = TrackingMode.NONE,
        sortOrder = 41,
        valueType = CriterionValueType.NUMBER,
        unit = "hPa",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quelle a été la variation de pression atmosphérique sur 24h ?",
      ),
      Criterion(
        id = "precipitations",
        label = "Précipitations locales",
        category = "Loisirs & Environnement",
        lowLabel = "Sec",
        highLabel = "Pluvieux",
        trackingMode = TrackingMode.NONE,
        sortOrder = 42,
        valueType = CriterionValueType.NUMBER,
        unit = "mm",
        causalRole = CausalRole.LEVER,
        questionPrompt = "Quel a été le cumul de précipitations locales aujourd'hui ?",
      ),
    )
}
