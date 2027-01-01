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
      // Bien-être & Mental
      Criterion(
        id = "satisfaction",
        label = "Satisfaction globale",
        category = "Bien-être & Mental",
        lowLabel = "Très insatisfait",
        highLabel = "Très épanoui",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 1,
        causalRole = CausalRole.OUTCOME,
      ),
      Criterion(
        id = "humeur",
        label = "Humeur & Joie",
        category = "Bien-être & Mental",
        lowLabel = "Morose",
        highLabel = "Joyeux",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 2,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "energie",
        label = "Niveau d'énergie",
        category = "Bien-être & Mental",
        lowLabel = "Épuisé",
        highLabel = "Très dynamique",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 3,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "serenite",
        label = "Sérénité (peu de stress)",
        category = "Bien-être & Mental",
        lowLabel = "Très stressé",
        highLabel = "Très apaisé",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 4,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "confiance",
        label = "Confiance & Estime",
        category = "Bien-être & Mental",
        lowLabel = "Faible",
        highLabel = "Solide",
        trackingMode = TrackingMode.NONE,
        sortOrder = 5,
        causalRole = CausalRole.MEDIATOR,
      ),
      // Corps & Santé
      Criterion(
        id = "sommeil",
        label = "Qualité du sommeil",
        category = "Corps & Santé",
        lowLabel = "Très mauvais",
        highLabel = "Réparateur",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 6,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "nourriture",
        label = "Alimentation",
        category = "Corps & Santé",
        lowLabel = "Déséquilibrée",
        highLabel = "Saine & équilibrée",
        trackingMode = TrackingMode.REQUIRED,
        sortOrder = 7,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "sport",
        label = "Activité physique & Sport",
        category = "Corps & Santé",
        lowLabel = "Sédentaire",
        highLabel = "Très actif",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 8,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "hydratation",
        label = "Hydratation",
        category = "Corps & Santé",
        lowLabel = "Insuffisante",
        highLabel = "Optimale",
        trackingMode = TrackingMode.NONE,
        sortOrder = 9,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "confort_physique",
        label = "Confort corporel",
        category = "Corps & Santé",
        lowLabel = "Douleurs/gênes",
        highLabel = "Pleine forme",
        trackingMode = TrackingMode.NONE,
        sortOrder = 10,
        causalRole = CausalRole.MEDIATOR,
      ),
      // Relations & Vie sociale
      Criterion(
        id = "relations",
        label = "Qualité des relations",
        category = "Relations & Vie sociale",
        lowLabel = "Isolé / tendu",
        highLabel = "Chaleureux / connecté",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 11,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "famille",
        label = "Vie familiale / Couple",
        category = "Relations & Vie sociale",
        lowLabel = "Difficile",
        highLabel = "Harmonieux",
        trackingMode = TrackingMode.NONE,
        sortOrder = 12,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "amities",
        label = "Échanges amicaux",
        category = "Relations & Vie sociale",
        lowLabel = "Absents",
        highLabel = "Très riches",
        trackingMode = TrackingMode.NONE,
        sortOrder = 13,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "entraide",
        label = "Bienveillance & Entraide",
        category = "Relations & Vie sociale",
        lowLabel = "Peu",
        highLabel = "Beaucoup",
        trackingMode = TrackingMode.NONE,
        sortOrder = 14,
        causalRole = CausalRole.LEVER,
      ),
      // Activité & Sens
      Criterion(
        id = "productivite",
        label = "Concentration & Accomplissement",
        category = "Activité & Sens",
        lowLabel = "Dispersé",
        highLabel = "Très efficace",
        trackingMode = TrackingMode.OPTIONAL,
        sortOrder = 15,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "satisfaction_travail",
        label = "Plaisir au travail / études",
        category = "Activité & Sens",
        lowLabel = "Pénible",
        highLabel = "Stimulant",
        trackingMode = TrackingMode.NONE,
        sortOrder = 16,
        causalRole = CausalRole.MEDIATOR,
      ),
      Criterion(
        id = "apprentissage",
        label = "Apprentissage & Curiosité",
        category = "Activité & Sens",
        lowLabel = "Aucun",
        highLabel = "Enrichissant",
        trackingMode = TrackingMode.NONE,
        sortOrder = 17,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "charge_mentale",
        label = "Légèreté de la charge mentale",
        category = "Activité & Sens",
        lowLabel = "Submergé",
        highLabel = "Maîtrisée",
        trackingMode = TrackingMode.NONE,
        sortOrder = 18,
        causalRole = CausalRole.MEDIATOR,
      ),
      // Loisirs & Environnement
      Criterion(
        id = "plein_air",
        label = "Temps dehors / Nature",
        category = "Loisirs & Environnement",
        lowLabel = "Enfermé",
        highLabel = "Grand air",
        trackingMode = TrackingMode.NONE,
        sortOrder = 19,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "loisirs",
        label = "Détente & Passions",
        category = "Loisirs & Environnement",
        lowLabel = "Aucun temps",
        highLabel = "Très ressourçant",
        trackingMode = TrackingMode.NONE,
        sortOrder = 20,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "creativite",
        label = "Créativité",
        category = "Loisirs & Environnement",
        lowLabel = "Aucune",
        highLabel = "Inspiré",
        trackingMode = TrackingMode.NONE,
        sortOrder = 21,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "ordre_environnement",
        label = "Ordre & Cadre de vie",
        category = "Loisirs & Environnement",
        lowLabel = "Désordonné",
        highLabel = "Agréable & rangé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 22,
        causalRole = CausalRole.LEVER,
      ),
      // Équilibre & Habitudes
      Criterion(
        id = "sobriete_ecrans",
        label = "Maîtrise du temps d'écran",
        category = "Équilibre & Habitudes",
        lowLabel = "Excessif",
        highLabel = "Maîtrisé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 23,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "meditation_gratitude",
        label = "Pleine conscience / Gratitude",
        category = "Équilibre & Habitudes",
        lowLabel = "Aucune",
        highLabel = "Pratique profonde",
        trackingMode = TrackingMode.NONE,
        sortOrder = 24,
        causalRole = CausalRole.LEVER,
      ),
      // Nouveaux critères multi-formats pré-configurés
      Criterion(
        id = "heure_coucher",
        label = "Heure de coucher",
        category = "Corps & Santé",
        lowLabel = "Tôt",
        highLabel = "Tard",
        trackingMode = TrackingMode.NONE,
        sortOrder = 25,
        valueType = CriterionValueType.TIME_OF_DAY,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "heure_lever",
        label = "Heure de lever",
        category = "Corps & Santé",
        lowLabel = "Matinal",
        highLabel = "Tardif",
        trackingMode = TrackingMode.NONE,
        sortOrder = 26,
        valueType = CriterionValueType.TIME_OF_DAY,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "duree_sommeil",
        label = "Temps de sommeil",
        category = "Corps & Santé",
        lowLabel = "Court",
        highLabel = "Long",
        trackingMode = TrackingMode.NONE,
        sortOrder = 27,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "duree_sport",
        label = "Durée de sport",
        category = "Corps & Santé",
        lowLabel = "0 min",
        highLabel = "Séance longue",
        trackingMode = TrackingMode.NONE,
        sortOrder = 28,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "cafeine_tardive",
        label = "Caféine après 15h",
        category = "Équilibre & Habitudes",
        lowLabel = "Non",
        highLabel = "Oui",
        trackingMode = TrackingMode.NONE,
        sortOrder = 29,
        valueType = CriterionValueType.BOOLEAN,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "contexte_journee",
        label = "Contexte / Activité principale",
        category = "Activité & Sens",
        lowLabel = "Libre",
        highLabel = "Catégorie",
        trackingMode = TrackingMode.NONE,
        sortOrder = 30,
        valueType = CriterionValueType.TEXT,
        causalRole = CausalRole.LEVER,
      ),
      // Critères objectifs pour collecte passive (Health Connect, UsageStats, Météo)
      Criterion(
        id = "pas",
        label = "Nombre de pas",
        category = "Corps & Santé",
        lowLabel = "Sédentaire",
        highLabel = "Actif",
        trackingMode = TrackingMode.NONE,
        sortOrder = 31,
        valueType = CriterionValueType.NUMBER,
        unit = "pas",
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "fc_repos",
        label = "Fréquence cardiaque au repos",
        category = "Corps & Santé",
        lowLabel = "Basse",
        highLabel = "Élevée",
        trackingMode = TrackingMode.NONE,
        sortOrder = 32,
        valueType = CriterionValueType.NUMBER,
        unit = "bpm",
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "temps_ecran",
        label = "Temps d'écran réel",
        category = "Équilibre & Habitudes",
        lowLabel = "Faible",
        highLabel = "Élevé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 33,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "ensoleillement",
        label = "Ensoleillement local",
        category = "Loisirs & Environnement",
        lowLabel = "Couvert",
        highLabel = "Ensoleillé",
        trackingMode = TrackingMode.NONE,
        sortOrder = 34,
        valueType = CriterionValueType.DURATION,
        causalRole = CausalRole.LEVER,
      ),
      Criterion(
        id = "temperature_ext",
        label = "Température max extérieure",
        category = "Loisirs & Environnement",
        lowLabel = "Froid",
        highLabel = "Chaud",
        trackingMode = TrackingMode.NONE,
        sortOrder = 35,
        valueType = CriterionValueType.NUMBER,
        unit = "°C",
        causalRole = CausalRole.LEVER,
      ),
    )
}
