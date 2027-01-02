package com.journal.bienetre.model

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

/**
 * One-tap contextual value preset for factual criteria (Duration, Time, Number, Text),
 * making objective measurements just as fast to fill as 1..5 subjective scales.
 */
data class QuickValuePreset(
  val label: String,
  val rawValue: String,
)

enum class CatalogTier(val labelFr: String) {
  /** Core non-redundant, methodologically clean criteria recommended for daily tracking. */
  ESSENTIAL("Essentiel"),
  /** Useful secondary or specialized criteria without major overlap. */
  COMPLEMENTARY("Complémentaire"),
  /** Legacy subjective /5 variants superseded by a factual duration or clearer construct. */
  LEGACY_SUBJECTIVE("Variante subjective"),
}

/**
 * Psychometric specification for a criterion, grounded in survey science:
 * - Neutral, unidimensional, time-anchored [questionPrompt] (Tourangeau 4-stage model)
 * - Full 5-point behaviorally anchored labels [scaleAnchors] (BARS; Krosnick 1999)
 * - Affective emoji guard [useAffectiveEmojis] so behavioral/factual scales never trigger
 *   normative guilt / social desirability bias
 * - Contextual 1-tap [quickPresets] so factual formats match 1..5 scales in speed
 */
data class CriterionPsychometricSpec(
  val id: String,
  val questionPrompt: String,
  val shortCue: String = "",
  val scaleAnchors: List<String> = emptyList(),
  val useAffectiveEmojis: Boolean = false,
  val quickPresets: List<QuickValuePreset> = emptyList(),
  val booleanLabels: Pair<String, String> = "Non" to "Oui",
  val tier: CatalogTier = CatalogTier.COMPLEMENTARY,
  val shortRationale: String = "",
  val estimatedSeconds: Int = 4,
  val supersededById: String? = null,
  val supportsPassiveCollection: Boolean = false,
  val allowUnknownSkip: Boolean = false,
)

data class SurveyRedundancyWarning(
  val id: String,
  val title: String,
  val explanation: String,
  val criterionIds: List<String>,
  val recommendedActionLabel: String,
  val criterionIdToAdjust: String,
  val recommendedMode: TrackingMode,
)

enum class SurveyLoadStatus(val badgeFr: String) {
  TOO_SPARSE("Incomplet"),
  OPTIMAL("Optimal"),
  SUBJECTIVE_HEAVY("Trop subjectif"),
  OVERLOADED("Risque de fatigue"),
}

data class SurveyLoadAssessment(
  val trackedCount: Int,
  val requiredCount: Int,
  val optionalCount: Int,
  val factualTrackedCount: Int,
  val estimatedSeconds: Int,
  val status: SurveyLoadStatus,
  val headlineFr: String,
  val guidanceFr: String,
)

data class SurveyStarterProfile(
  val id: String,
  val name: String,
  val emoji: String,
  val subtitle: String,
  val estimatedSeconds: Int,
  val requiredIds: List<String>,
  val optionalIds: List<String>,
)

data class FormatRecommendation(
  val valueType: CriterionValueType,
  val suggestedUnit: String = "",
  val reasonFr: String,
)

object SurveyScienceCatalog {
  private val combiningMarks = Regex("\\p{InCombiningDiacriticalMarks}+")

  val starterProfiles: List<SurveyStarterProfile> =
    listOf(
      SurveyStarterProfile(
        id = "essentiel",
        name = "Essentiel",
        emoji = "⚡",
        subtitle = "Équilibré, zéro doublon · ~25 s",
        estimatedSeconds = 25,
        requiredIds = listOf("satisfaction", "energie", "serenite", "duree_sommeil", "duree_sport"),
        optionalIds = listOf("nourriture", "relations", "temps_ecran"),
      ),
      SurveyStarterProfile(
        id = "sommeil_energie",
        name = "Sommeil & Énergie",
        emoji = "😴",
        subtitle = "Comprendre sa fatigue et son rythme · ~30 s",
        estimatedSeconds = 30,
        requiredIds = listOf("satisfaction", "energie", "sommeil", "duree_sommeil", "heure_coucher"),
        optionalIds = listOf("cafeine_tardive", "ecrans_soir", "duree_sport"),
      ),
      SurveyStarterProfile(
        id = "calme_focus",
        name = "Calme & Focus",
        emoji = "🧘",
        subtitle = "Réduire stress et dispersion · ~30 s",
        estimatedSeconds = 30,
        requiredIds = listOf("satisfaction", "serenite", "productivite", "temps_ecran", "duree_sommeil"),
        optionalIds = listOf("meditation_gratitude", "plein_air", "contexte_journee"),
      ),
      SurveyStarterProfile(
        id = "forme_habitudes",
        name = "Forme & Habitudes",
        emoji = "🏃",
        subtitle = "Impact concret de l'hygiène de vie · ~30 s",
        estimatedSeconds = 30,
        requiredIds = listOf("satisfaction", "energie", "duree_sport", "duree_sommeil", "nourriture"),
        optionalIds = listOf("hydratation", "pas", "plein_air"),
      ),
    )

  private val specsById: Map<String, CriterionPsychometricSpec> =
    listOf(
      // --- 1. Cible principale (Bien-être évaluatif) ---
      CriterionPsychometricSpec(
        id = "satisfaction",
        questionPrompt = "Dans l'ensemble, comment évaluez-vous votre journée ?",
        scaleAnchors = listOf("Très mauvaise", "Plutôt difficile", "Mitigée / neutre", "Bonne", "Excellente"),
        useAffectiveEmojis = true,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Bilan évaluatif global (cible principale des analyses).",
        estimatedSeconds = 4,
      ),
      // --- 2. États internes orthogonaux (Modèle circomplexe : Vitalité × Calme + Qualité sommeil) ---
      CriterionPsychometricSpec(
        id = "energie",
        questionPrompt = "Quel a été votre niveau d'énergie aujourd'hui ?",
        scaleAnchors = listOf("Épuisé(e)", "Fatigué(e)", "Correct", "En forme", "Plein d'énergie"),
        useAffectiveEmojis = true,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Axe vitalité / activation, distinct du stress et du bilan global.",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "serenite",
        questionPrompt = "À quel point vous êtes-vous senti(e) calme aujourd'hui ?",
        scaleAnchors = listOf("Très tendu(e)", "Stressé(e)", "Neutre", "Plutôt calme", "Très apaisé(e)"),
        useAffectiveEmojis = true,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Axe calme / tension (formulation positive sans double négation).",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "sommeil",
        questionPrompt = "Au réveil, votre sommeil vous a-t-il paru réparateur ?",
        shortCue = "au réveil",
        scaleAnchors = listOf("Pas du tout", "Peu réparateur", "Moyen", "Réparateur", "Très réparateur"),
        useAffectiveEmojis = true,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Ressenti subjectif au réveil, complémentaire à la durée de sommeil.",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "humeur",
        questionPrompt = "Quelle a été votre tonalité émotionnelle dominante aujourd'hui ?",
        scaleAnchors = listOf("Très basse", "Plutôt basse", "Neutre", "Positive", "Très joyeuse"),
        useAffectiveEmojis = true,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Ressenti affectif pur ; facultatif si « Bilan global » vous suffit.",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "confiance",
        questionPrompt = "À quel point vous êtes-vous senti(e) confiant(e) aujourd'hui ?",
        scaleAnchors = listOf("Très peu", "Plutôt hésitant(e)", "Neutre", "Plutôt confiant(e)", "Très solide"),
        useAffectiveEmojis = false,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Sentiment de compétence et de confiance du jour.",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "confort_physique",
        questionPrompt = "Comment s'est senti votre corps aujourd'hui (douleurs, tensions) ?",
        shortCue = "douleurs, tensions",
        scaleAnchors = listOf("Douleurs fortes", "Gênes notables", "Correct", "À l'aise", "Pleine forme"),
        useAffectiveEmojis = true,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Utile si des douleurs, maux de tête ou tensions varient au quotidien.",
        estimatedSeconds = 4,
      ),
      // --- 3. Leviers factuels (Durées, Heures, Oui/Non, Nombres) ---
      CriterionPsychometricSpec(
        id = "duree_sommeil",
        questionPrompt = "Combien de temps avez-vous dormi la nuit dernière ?",
        shortCue = "nuit dernière",
        quickPresets =
          listOf(
            QuickValuePreset("5h30", "05:30"),
            QuickValuePreset("6h", "06:00"),
            QuickValuePreset("6h30", "06:30"),
            QuickValuePreset("7h", "07:00"),
            QuickValuePreset("7h30", "07:30"),
            QuickValuePreset("8h", "08:00"),
            QuickValuePreset("8h30", "08:30"),
            QuickValuePreset("9h", "09:00"),
          ),
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Mesure factuelle clé pour repérer votre seuil personnel de sommeil.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "duree_sport",
        questionPrompt = "Combien de temps d'activité physique aujourd'hui ?",
        quickPresets =
          listOf(
            QuickValuePreset("0 min", "00:00"),
            QuickValuePreset("15 min", "00:15"),
            QuickValuePreset("30 min", "00:30"),
            QuickValuePreset("45 min", "00:45"),
            QuickValuePreset("1h", "01:00"),
            QuickValuePreset("1h30", "01:30"),
          ),
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Durée factuelle en 1 tap : beaucoup plus fiable qu'une note sur 5.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "temps_ecran",
        questionPrompt = "Combien de temps passé sur écran aujourd'hui ?",
        shortCue = "auto + ajusté à J+1",
        quickPresets =
          listOf(
            QuickValuePreset("1h", "01:00"),
            QuickValuePreset("2h", "02:00"),
            QuickValuePreset("3h", "03:00"),
            QuickValuePreset("4h", "04:00"),
            QuickValuePreset("5h", "05:00"),
            QuickValuePreset("6h", "06:00"),
          ),
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Collecte auto via Temps d'écran et correction le lendemain si usage tardif.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "ecrans_soir",
        questionPrompt = "Avez-vous utilisé un écran (≥ 10 min hors journal) avant de dormir ?",
        shortCue = "≥ 10 min hors journal · auto J+1",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Détectable automatiquement à J+1 (hors saisie du journal) via Temps d'écran.",
        estimatedSeconds = 3,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "cafeine_tardive",
        questionPrompt = "Avez-vous pris de la caféine après 15h ?",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Levier binaire net (café, thé, cola, maté après 15h).",
        estimatedSeconds = 3,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "heure_coucher",
        questionPrompt = "À quelle heure vous êtes-vous couché(e) hier soir ?",
        shortCue = "hier soir",
        quickPresets =
          listOf(
            QuickValuePreset("22h", "22:00"),
            QuickValuePreset("22h30", "22:30"),
            QuickValuePreset("23h", "23:00"),
            QuickValuePreset("23h30", "23:30"),
            QuickValuePreset("00h", "00:00"),
            QuickValuePreset("00h30", "00:30"),
            QuickValuePreset("01h", "01:00"),
          ),
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Permet de détecter la régularité circadienne (social jetlag).",
        estimatedSeconds = 5,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "heure_lever",
        questionPrompt = "À quelle heure vous êtes-vous levé(e) ce matin ?",
        shortCue = "ce matin",
        quickPresets =
          listOf(
            QuickValuePreset("6h", "06:00"),
            QuickValuePreset("6h30", "06:30"),
            QuickValuePreset("7h", "07:00"),
            QuickValuePreset("7h30", "07:30"),
            QuickValuePreset("8h", "08:00"),
            QuickValuePreset("8h30", "08:30"),
            QuickValuePreset("9h", "09:00"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Horaire de réveil (souvent redondant si vous suivez déjà coucher + durée).",
        estimatedSeconds = 5,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "nourriture",
        questionPrompt = "Comment décririez-vous la qualité de vos repas aujourd'hui ?",
        scaleAnchors =
          listOf("Très déséquilibrés", "Plutôt riches / rapides", "Mixtes", "Plutôt équilibrés", "Frais et équilibrés"),
        useAffectiveEmojis = false,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Échelle comportementale ancrée (sans visage culpabilisant).",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "relations",
        questionPrompt = "Comment avez-vous vécu vos échanges humains aujourd'hui ?",
        scaleAnchors =
          listOf("Isolé(e) ou tendus", "Peu d'échanges", "Neutres", "Agréables", "Très nourrissants"),
        useAffectiveEmojis = false,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Qualité globale du lien social (évite de multiplier 3 sous-critères).",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "productivite",
        questionPrompt = "Avez-vous réussi à rester concentré(e) sur vos tâches ?",
        scaleAnchors = listOf("Très dispersé(e)", "Plutôt distrait(e)", "Correct", "Concentré(e)", "Très focalisé(e)"),
        useAffectiveEmojis = false,
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Mesure ciblée sur le focus (séparée de la satisfaction globale).",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "plein_air",
        questionPrompt = "Combien de temps avez-vous passé dehors à la lumière du jour ?",
        shortCue = "lumière du jour",
        quickPresets =
          listOf(
            QuickValuePreset("0 min", "00:00"),
            QuickValuePreset("15 min", "00:15"),
            QuickValuePreset("30 min", "00:30"),
            QuickValuePreset("1h", "01:00"),
            QuickValuePreset("2h", "02:00"),
          ),
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Durée factuelle d'exposition extérieure (lumière naturelle & nature).",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "hydratation",
        questionPrompt = "Quelle quantité d'eau avez-vous bue aujourd'hui ?",
        shortCue = "≈ 1 verre = 0,25 L · passer si incertain",
        quickPresets =
          listOf(
            QuickValuePreset("~0,5 L", "0.5"),
            QuickValuePreset("~1 L", "1"),
            QuickValuePreset("~1,5 L", "1.5"),
            QuickValuePreset("~2 L", "2"),
            QuickValuePreset("~2,5 L", "2.5"),
            QuickValuePreset("~3 L", "3"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Importable via Health Connect ; sinon passez le jour où vous ne savez pas.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "apports_kcal",
        questionPrompt = "Combien de kilocalories avez-vous consommées aujourd'hui ?",
        shortCue = "si suivi appli / Health Connect",
        quickPresets =
          listOf(
            QuickValuePreset("1 500", "1500"),
            QuickValuePreset("1 800", "1800"),
            QuickValuePreset("2 000", "2000"),
            QuickValuePreset("2 200", "2200"),
            QuickValuePreset("2 500", "2500"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Utile si suivi via appli nutrition (Health Connect) ; évitez d'estimer au hasard.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "meditation_gratitude",
        questionPrompt = "Avez-vous pris un temps calme (respiration, méditation, pause) ?",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.ESSENTIAL,
        shortRationale = "Choix binaire sans doute (évite d'évaluer la « profondeur » sur 5).",
        estimatedSeconds = 3,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "loisirs",
        questionPrompt = "Combien de temps libre choisi avez-vous pris pour vous ?",
        shortCue = "temps libre choisi",
        quickPresets =
          listOf(
            QuickValuePreset("0 min", "00:00"),
            QuickValuePreset("30 min", "00:30"),
            QuickValuePreset("1h", "01:00"),
            QuickValuePreset("2h", "02:00"),
            QuickValuePreset("3h", "03:00"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Durée réelle consacrée à la détente ou à vos passions.",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "apprentissage",
        questionPrompt = "Avez-vous pris du temps pour lire ou apprendre quelque chose ?",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Fait binaire simple (lecture, cours, découverte).",
        estimatedSeconds = 3,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "creativite",
        questionPrompt = "Avez-vous pratiqué une activité créative aujourd'hui ?",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Fait binaire simple (écriture, musique, dessin, cuisine, bricolage).",
        estimatedSeconds = 3,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "ordre_environnement",
        questionPrompt = "Votre cadre de vie vous a-t-il paru agréable et rangé ?",
        scaleAnchors = listOf("Très en désordre", "Plutôt encombré", "Correct", "Plutôt rangé", "Très agréable"),
        useAffectiveEmojis = false,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Perception de votre environnement immédiat.",
        estimatedSeconds = 4,
      ),
      CriterionPsychometricSpec(
        id = "famille",
        questionPrompt = "Comment se sont passés vos moments en famille ou en couple ?",
        scaleAnchors = listOf("Tendus", "Difficiles", "Neutres", "Agréables", "Très harmonieux"),
        useAffectiveEmojis = false,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Sous-dimension spécifique si vous voulez la distinguer d'« Échanges sociaux ».",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "amities",
        questionPrompt = "Comment avez-vous vécu vos échanges avec vos amis aujourd'hui ?",
        scaleAnchors = listOf("Aucun échange", "Brefs", "Neutres", "Chaleureux", "Très riches"),
        useAffectiveEmojis = false,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Sous-dimension amicale (à éviter en doublon avec « Échanges sociaux »).",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "entraide",
        questionPrompt = "Avez-vous aidé quelqu'un ou partagé un geste bienveillant ?",
        booleanLabels = "Non" to "Oui",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Fait binaire clair (plus rigoureux que « Peu / Beaucoup »).",
        estimatedSeconds = 3,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "satisfaction_travail",
        questionPrompt = "Comment avez-vous vécu votre journée de travail ou d'études ?",
        scaleAnchors = listOf("Très pénible", "Difficile", "Neutre", "Satisfaisante", "Très stimulante"),
        useAffectiveEmojis = false,
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Évaluation ciblée sur la sphère pro/études.",
        estimatedSeconds = 4,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "contexte_journee",
        questionPrompt = "Quel a été le contexte principal de votre journée ?",
        quickPresets =
          listOf(
            QuickValuePreset("Bureau", "Bureau"),
            QuickValuePreset("Télétravail", "Télétravail"),
            QuickValuePreset("Repos", "Repos"),
            QuickValuePreset("Sortie / amis", "Sortie & amis"),
            QuickValuePreset("Famille", "Famille"),
            QuickValuePreset("Déplacement", "Déplacement"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Catégorie rapide pour comparer vos types de journées.",
        estimatedSeconds = 5,
        allowUnknownSkip = true,
      ),
      // --- 4. Capteurs passifs objectifs ---
      CriterionPsychometricSpec(
        id = "pas",
        questionPrompt = "Combien de pas avez-vous effectués aujourd'hui ?",
        shortCue = "auto + ajusté à J+1",
        quickPresets =
          listOf(
            QuickValuePreset("2 500", "2500"),
            QuickValuePreset("5 000", "5000"),
            QuickValuePreset("7 500", "7500"),
            QuickValuePreset("10 000", "10000"),
            QuickValuePreset("12 500", "12500"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Idéal en collecte automatique (Health Connect) sans saisie manuelle.",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "fc_repos",
        questionPrompt = "Quelle était votre fréquence cardiaque au repos ?",
        shortCue = "si montre / Health Connect",
        quickPresets =
          listOf(
            QuickValuePreset("55 bpm", "55"),
            QuickValuePreset("60 bpm", "60"),
            QuickValuePreset("65 bpm", "65"),
            QuickValuePreset("70 bpm", "70"),
            QuickValuePreset("75 bpm", "75"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Indicateur physiologique de récupération (collecte passive).",
        estimatedSeconds = 4,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "ensoleillement",
        questionPrompt = "Quelle a été la durée d'ensoleillement local ?",
        shortCue = "météo locale",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Collecté automatiquement via la météo locale.",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "temperature_ext",
        questionPrompt = "Quelle était la température maximale extérieure ?",
        shortCue = "météo locale",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Collecté automatiquement via la météo locale.",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "ecran_social",
        questionPrompt = "Combien de temps passé sur les réseaux sociaux et vidéos aujourd'hui ?",
        shortCue = "réseaux & vidéo · auto UsageStats",
        quickPresets =
          listOf(
            QuickValuePreset("0 min", "00:00"),
            QuickValuePreset("30 min", "00:30"),
            QuickValuePreset("1h", "01:00"),
            QuickValuePreset("2h", "02:00"),
            QuickValuePreset("3h", "03:00"),
          ),
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Distingue l'usage réseaux/vidéo du temps d'écran utile (100 % passif).",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "deverrouillages",
        questionPrompt = "Combien de fois avez-vous déverrouillé votre téléphone aujourd'hui ?",
        shortCue = "fragmentation attentionnelle · auto",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Mesure passive de la fragmentation attentionnelle via UsageStats.",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "vfc_hrv",
        questionPrompt = "Quelle était votre variabilité cardiaque (RMSSD) aujourd'hui ?",
        shortCue = "si montre / Health Connect",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Biomarqueur passif de récupération nerveuse et de stress (Health Connect).",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "variation_pression",
        questionPrompt = "Quelle a été la variation de pression atmosphérique sur 24h ?",
        shortCue = "météo locale (Δ 24h hPa)",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Variation barométrique sur 24h collectée automatiquement (météo locale).",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      CriterionPsychometricSpec(
        id = "precipitations",
        questionPrompt = "Quel a été le cumul de précipitations locales aujourd'hui ?",
        shortCue = "météo locale (mm)",
        tier = CatalogTier.COMPLEMENTARY,
        shortRationale = "Cumul de pluie collecté automatiquement via la météo locale.",
        estimatedSeconds = 2,
        supportsPassiveCollection = true,
        allowUnknownSkip = true,
      ),
      // --- 5. Variantes subjectives historiques (conservées pour rétrocompatibilité) ---
      CriterionPsychometricSpec(
        id = "sport",
        questionPrompt = "Comment évalueriez-vous votre niveau d'activité physique ressenti ?",
        scaleAnchors = listOf("Sédentaire", "Léger", "Modéré", "Actif", "Très intense"),
        useAffectiveEmojis = false,
        tier = CatalogTier.LEGACY_SUBJECTIVE,
        shortRationale = "Préférez « Activité physique (Durée) » : moins de biais et aussi rapide.",
        estimatedSeconds = 4,
        supersededById = "duree_sport",
      ),
      CriterionPsychometricSpec(
        id = "sobriete_ecrans",
        questionPrompt = "Avez-vous eu l'impression de maîtriser votre temps d'écran ?",
        scaleAnchors = listOf("Très excessif", "Un peu trop", "Moyen", "Plutôt maîtrisé", "Bien maîtrisé"),
        useAffectiveEmojis = false,
        tier = CatalogTier.LEGACY_SUBJECTIVE,
        shortRationale = "Préférez « Temps d'écran (Durée) » ou « Écrans avant de dormir ».",
        estimatedSeconds = 4,
        supersededById = "temps_ecran",
      ),
      CriterionPsychometricSpec(
        id = "charge_mentale",
        questionPrompt = "À quel point votre esprit s'est-il senti libre aujourd'hui ?",
        scaleAnchors = listOf("Submergé(e)", "Très chargé(e)", "Moyen", "Plutôt léger", "Esprit libre"),
        useAffectiveEmojis = false,
        tier = CatalogTier.LEGACY_SUBJECTIVE,
        shortRationale = "Recoupe fortement « Calme & Sérénité » (garder un seul des deux).",
        estimatedSeconds = 4,
        supersededById = "serenite",
      ),
    ).associateBy { it.id }

  fun specFor(criterion: Criterion): CriterionPsychometricSpec {
    val catalogSpec = specsById[criterion.id]
    if (catalogSpec != null) {
      val resolvedPrompt = criterion.questionPrompt.trim().ifEmpty { catalogSpec.questionPrompt }
      // If a user's legacy DB still stores a migrated criterion as SCALE_5, provide clean anchors
      val resolvedAnchors =
        if (criterion.valueType == CriterionValueType.SCALE_5 && catalogSpec.scaleAnchors.size != 5) {
          buildFallbackScaleAnchors(criterion)
        } else {
          catalogSpec.scaleAnchors
        }
      val resolvedPresets =
        if (criterion.valueType == CriterionValueType.SCALE_5) emptyList() else catalogSpec.quickPresets
      return catalogSpec.copy(
        questionPrompt = resolvedPrompt,
        scaleAnchors = resolvedAnchors,
        quickPresets = resolvedPresets,
      )
    }

    val prompt =
      criterion.questionPrompt.trim().ifEmpty {
        when (criterion.valueType) {
          CriterionValueType.SCALE_5 -> "Comment évaluez-vous « ${criterion.label} » aujourd'hui ?"
          CriterionValueType.BOOLEAN -> "${criterion.label} aujourd'hui ?"
          CriterionValueType.TIME_OF_DAY -> "À quelle heure : ${criterion.label.lowercase(Locale.FRENCH)} ?"
          CriterionValueType.DURATION -> "Quelle durée pour « ${criterion.label} » aujourd'hui ?"
          CriterionValueType.NUMBER ->
            if (criterion.unit.isNotBlank()) "Combien (${criterion.unit}) pour « ${criterion.label} » ?"
            else "Quelle valeur pour « ${criterion.label} » ?"
          CriterionValueType.TEXT -> "${criterion.label} du jour"
        }
      }
    val useEmoji =
      criterion.valueType == CriterionValueType.SCALE_5 &&
        (criterion.causalRole == CausalRole.OUTCOME || criterion.causalRole == CausalRole.MEDIATOR)
    return CriterionPsychometricSpec(
      id = criterion.id,
      questionPrompt = prompt,
      shortCue = criterion.questionPrompt.trim(),
      scaleAnchors =
        if (criterion.valueType == CriterionValueType.SCALE_5) buildFallbackScaleAnchors(criterion)
        else emptyList(),
      useAffectiveEmojis = useEmoji,
      quickPresets = fallbackPresetsForCustom(criterion),
      tier = CatalogTier.COMPLEMENTARY,
      shortRationale = "",
      estimatedSeconds =
        when (criterion.valueType) {
          CriterionValueType.BOOLEAN -> 3
          CriterionValueType.SCALE_5, CriterionValueType.DURATION -> 4
          CriterionValueType.TIME_OF_DAY, CriterionValueType.NUMBER -> 5
          CriterionValueType.TEXT -> 7
        },
      allowUnknownSkip = criterion.valueType != CriterionValueType.SCALE_5,
    )
  }

  fun scaleAnchorFor(criterion: Criterion, score: Int): String {
    if (score !in 1..5) return ""
    val anchors = specFor(criterion).scaleAnchors
    if (anchors.size == 5) return anchors[score - 1]
    return when (score) {
      1 -> criterion.lowLabel
      2 -> "Plutôt bas"
      3 -> "Moyen / neutre"
      4 -> "Plutôt élevé"
      5 -> criterion.highLabel
      else -> ""
    }
  }

  /**
   * Lot 2 #9: Concise 1-2 word micro-label for Express Mode buttons 1..5 so every anchor
   * (including 2 and 4) is legible before tapping without visual clutter.
   */
  fun shortScaleAnchorFor(criterion: Criterion, score: Int): String {
    val full = scaleAnchorFor(criterion, score).trim()
    if (full.isEmpty()) return ""
    val beforeSlash = full.substringBefore("/").trim()
    val simplified =
      beforeSlash
        .replace("(e)", "")
        .replace("Plutôt ", "", ignoreCase = true)
        .replace(" ou tendus", "", ignoreCase = true)
        .replace(" et équilibrés", "", ignoreCase = true)
        .replace("Plein d'", "Plein ", ignoreCase = true)
        .trim()
    val words = simplified.split(Regex("\\s+")).filter { it.isNotBlank() }
    val compact =
      when {
        words.isEmpty() -> full
        words.size <= 2 -> words.joinToString(" ")
        else -> words.take(2).joinToString(" ")
      }
    return compact.replaceFirstChar {
      if (it.isLowerCase()) it.titlecase(Locale.FRENCH) else it.toString()
    }
  }

  /**
   * Detects active psychometric redundancies among currently tracked criteria so users keep a
   * crisp, non-overlapping survey with minimal halo/multicollinearity.
   */
  fun detectRedundancies(criteria: List<Criterion>): List<SurveyRedundancyWarning> {
    val byId = criteria.associateBy { it.id }
    fun isTracked(id: String): Boolean =
      byId[id]?.trackingMode != null && byId[id]?.trackingMode != TrackingMode.NONE
    fun isRequired(id: String): Boolean = byId[id]?.trackingMode == TrackingMode.REQUIRED

    val warnings = mutableListOf<SurveyRedundancyWarning>()

    if (isTracked("sport") && isTracked("duree_sport")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "dup_sport",
          title = "Doublon sport (Note /5 + Durée)",
          explanation =
            "La durée d'activité physique est plus objective et aussi rapide en 1 tap que la note subjective /5.",
          criterionIds = listOf("sport", "duree_sport"),
          recommendedActionLabel = "Garder uniquement la Durée",
          criterionIdToAdjust = "sport",
          recommendedMode = TrackingMode.NONE,
        )
      )
    } else if (isTracked("sport") && !isTracked("duree_sport")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "subjective_sport",
          title = "Sport noté sur 5 (format subjectif)",
          explanation =
            "Noter son sport de 1 à 5 crée souvent un doute d'échelle. « Activité physique (Durée) » est plus fiable.",
          criterionIds = listOf("sport"),
          recommendedActionLabel = "Passer en Durée (1 tap)",
          criterionIdToAdjust = "duree_sport",
          recommendedMode = byId["sport"]?.trackingMode ?: TrackingMode.OPTIONAL,
        )
      )
    }

    if (isTracked("sobriete_ecrans") && isTracked("temps_ecran")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "dup_ecrans",
          title = "Doublon écrans (Note /5 + Durée)",
          explanation =
            "Le temps d'écran en durée évite l'auto-jugement subjectif tout en mesurant la même habitude.",
          criterionIds = listOf("sobriete_ecrans", "temps_ecran"),
          recommendedActionLabel = "Garder uniquement la Durée",
          criterionIdToAdjust = "sobriete_ecrans",
          recommendedMode = TrackingMode.NONE,
        )
      )
    }

    if (isRequired("satisfaction") && isRequired("humeur")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "overlap_sat_mood",
          title = "Bilan global + Humeur tous deux nécessaires",
          explanation =
            "Ces deux notes se chevauchent souvent sur une même journée (effet de halo). Gardez « Humeur » en facultatif ou non suivi pour plus de clarté.",
          criterionIds = listOf("satisfaction", "humeur"),
          recommendedActionLabel = "Passer Humeur en facultatif",
          criterionIdToAdjust = "humeur",
          recommendedMode = TrackingMode.OPTIONAL,
        )
      )
    }

    if (isTracked("serenite") && isTracked("charge_mentale")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "overlap_stress",
          title = "Redondance stress / charge mentale",
          explanation =
            "« Calme & Sérénité » et « Espace mental » mesurent une tension très proche. En garder un seul réduit la fatigue de saisie.",
          criterionIds = listOf("serenite", "charge_mentale"),
          recommendedActionLabel = "Garder Calme & Sérénité",
          criterionIdToAdjust = "charge_mentale",
          recommendedMode = TrackingMode.NONE,
        )
      )
    }

    val activeSocialSub = listOf("famille", "amities").filter { isTracked(it) }
    if (isTracked("relations") && activeSocialSub.isNotEmpty()) {
      val subId = activeSocialSub.first()
      val subLabel = byId[subId]?.label ?: subId
      warnings.add(
        SurveyRedundancyWarning(
          id = "overlap_social",
          title = "Chevauchement vie sociale",
          explanation =
            "« Échanges sociaux » recoupe « $subLabel ». Un seul critère relationnel suffit généralement au quotidien.",
          criterionIds = listOf("relations", subId),
          recommendedActionLabel = "Garder Échanges sociaux",
          criterionIdToAdjust = subId,
          recommendedMode = TrackingMode.NONE,
        )
      )
    }

    if (isTracked("duree_sommeil") && isTracked("heure_coucher") && isTracked("heure_lever")) {
      warnings.add(
        SurveyRedundancyWarning(
          id = "overlap_sleep_math",
          title = "3 horaires de sommeil suivis",
          explanation =
            "Durée ≈ Lever − Coucher. Si vous saisissez manuellement, garder « Durée de sommeil » + « Heure de coucher » suffit.",
          criterionIds = listOf("duree_sommeil", "heure_coucher", "heure_lever"),
          recommendedActionLabel = "Masquer Heure de lever",
          criterionIdToAdjust = "heure_lever",
          recommendedMode = TrackingMode.NONE,
        )
      )
    }

    return warnings
  }

  /**
   * Evaluates daily cognitive load and factual/subjective balance based on EMA research
   * (optimal daily survey: 5–8 items, < 45 s, mixing factual anchors with subjective states).
   */
  fun assessSurveyLoad(criteria: List<Criterion>): SurveyLoadAssessment {
    val required = criteria.filter { it.trackingMode == TrackingMode.REQUIRED }
    val optional = criteria.filter { it.trackingMode == TrackingMode.OPTIONAL }
    val tracked = required + optional
    val factualTracked =
      tracked.count {
        it.valueType != CriterionValueType.SCALE_5 && it.valueType != CriterionValueType.TEXT
      }

    // Required items weigh full time, optional items weigh ~60% on average
    val rawSecs =
      required.sumOf { specFor(it).estimatedSeconds } +
        (optional.sumOf { specFor(it).estimatedSeconds } * 0.6).roundToInt()
    val estimatedSeconds = if (tracked.isEmpty()) 0 else ((rawSecs + 4) / 5 * 5).coerceAtLeast(5)

    val (status, headline, guidance) =
      when {
        tracked.size < 3 ->
          Triple(
            SurveyLoadStatus.TOO_SPARSE,
            "${tracked.size} critère(s) · ~${estimatedSeconds} s/jour",
            "Activez au moins 1 cible et 2 habitudes factuelles (ou choisissez un profil ci-dessous).",
          )
        tracked.size > 11 || required.size > 7 ->
          Triple(
            SurveyLoadStatus.OVERLOADED,
            "${tracked.size} critères · ~${estimatedSeconds} s/jour",
            "Au-delà de 8 critères suivis, la fatigue augmente le risque de réponses mécaniques. Passez le surplus en non suivi.",
          )
        factualTracked == 0 && tracked.size >= 4 ->
          Triple(
            SurveyLoadStatus.SUBJECTIVE_HEAVY,
            "${tracked.size} critères · 100 % subjectif",
            "Ajoutez 1 ou 2 faits (Durée de sommeil, Activité physique, Caféine) pour limiter l'effet de halo.",
          )
        else ->
          Triple(
            SurveyLoadStatus.OPTIMAL,
            "${tracked.size} critères · ~${estimatedSeconds} s/jour",
            "Format rapide et équilibré ($factualTracked fait(s) objectif(s)) pour limiter les biais et durer dans le temps.",
          )
      }

    return SurveyLoadAssessment(
      trackedCount = tracked.size,
      requiredCount = required.size,
      optionalCount = optional.size,
      factualTrackedCount = factualTracked,
      estimatedSeconds = estimatedSeconds,
      status = status,
      headlineFr = headline,
      guidanceFr = guidance,
    )
  }

  /**
   * Computes tracking modes map for applying a starter profile cleanly without deleting any
   * user data or custom criteria.
   */
  fun buildTrackingModesForProfile(
    profile: SurveyStarterProfile,
    allCriteria: List<Criterion>,
  ): Map<String, TrackingMode> {
    val reqSet = profile.requiredIds.toSet()
    val optSet = profile.optionalIds.toSet()
    return allCriteria.associate { crit ->
      val mode =
        when {
          crit.id in reqSet -> TrackingMode.REQUIRED
          crit.id in optSet -> TrackingMode.OPTIONAL
          else -> TrackingMode.NONE
        }
      crit.id to mode
    }
  }

  /**
   * Smart format recommender when creating a custom criterion so users pick factual formats
   * (Duration, Time, Boolean, Number) instead of defaulting to a vague 1..5 rating.
   */
  fun inferRecommendedFormat(rawLabel: String): FormatRecommendation {
    val norm = normalizeAscii(rawLabel)
    if (norm.isBlank()) {
      return FormatRecommendation(
        valueType = CriterionValueType.SCALE_5,
        reasonFr = "Utilisez Note /5 pour un ressenti ; Durée, Heure, Nombre ou Oui/Non pour un fait.",
      )
    }

    if (
      norm.contains("heure") ||
        norm.contains("coucher") ||
        norm.contains("lever") ||
        norm.contains("reveil") ||
        norm.contains("diner") ||
        norm.contains("dejeuner")
    ) {
      return FormatRecommendation(
        valueType = CriterionValueType.TIME_OF_DAY,
        reasonFr = "Format Heure recommandé : mesure exacte sans interprétation.",
      )
    }

    if (
      norm.contains("duree") ||
        norm.contains("temps") ||
        norm.contains("sport") ||
        norm.contains("marche") ||
        norm.contains("course") ||
        norm.contains("velo") ||
        norm.contains("nage") ||
        norm.contains("yoga") ||
        norm.contains("lecture") ||
        norm.contains("sieste") ||
        norm.contains("ecran") ||
        norm.contains("dehors") ||
        norm.contains("trajet")
    ) {
      return FormatRecommendation(
        valueType = CriterionValueType.DURATION,
        reasonFr = "Format Durée recommandé : plus fiable et précis qu'une note sur 5.",
      )
    }

    if (
      norm.contains("verre") ||
        norm.contains("litre") ||
        norm.contains("eau") ||
        norm.contains("cafe") ||
        norm.contains("page") ||
        norm.contains("km") ||
        norm.contains("pas") ||
        norm.contains("poids") ||
        norm.contains("kg") ||
        norm.contains("kcal") ||
        norm.contains("calori") ||
        norm.contains("cigarette") ||
        norm.contains("nombre")
    ) {
      val unit =
        when {
          norm.contains("verre") -> "verres"
          norm.contains("litre") || norm.contains("eau") -> "L"
          norm.contains("kcal") || norm.contains("calori") -> "kcal"
          norm.contains("cafe") -> "cafés"
          norm.contains("page") -> "pages"
          norm.contains("km") -> "km"
          norm.contains("poids") || norm.contains("kg") -> "kg"
          norm.contains("pas") -> "pas"
          else -> ""
        }
      return FormatRecommendation(
        valueType = CriterionValueType.NUMBER,
        suggestedUnit = unit,
        reasonFr = "Format Nombre recommandé : comptage concret sans flou d'échelle.",
      )
    }

    if (
      norm.startsWith("sans ") ||
        norm.startsWith("pas de ") ||
        norm.contains("alcool") ||
        norm.contains("meditation") ||
        norm.contains("etirement") ||
        norm.contains("douche froide") ||
        norm.contains("medicament") ||
        norm.contains("vitamine") ||
        norm.contains("sucre") ||
        norm.contains("grignotage") ||
        norm.contains("teletravail")
    ) {
      return FormatRecommendation(
        valueType = CriterionValueType.BOOLEAN,
        reasonFr = "Format Oui / Non recommandé : rapide en 1 tap et sans ambiguïté.",
      )
    }

    return FormatRecommendation(
      valueType = CriterionValueType.SCALE_5,
      reasonFr = "Note sur 5 adaptée aux ressentis internes (précisez bien les repères 1 et 5).",
    )
  }

  private fun buildFallbackScaleAnchors(criterion: Criterion): List<String> =
    listOf(
      criterion.lowLabel.ifBlank { "Très bas" },
      "Plutôt bas",
      "Moyen / neutre",
      "Plutôt élevé",
      criterion.highLabel.ifBlank { "Excellent" },
    )

  private fun fallbackPresetsForCustom(criterion: Criterion): List<QuickValuePreset> =
    when (criterion.valueType) {
      CriterionValueType.DURATION ->
        listOf(
          QuickValuePreset("0 min", "00:00"),
          QuickValuePreset("15 min", "00:15"),
          QuickValuePreset("30 min", "00:30"),
          QuickValuePreset("45 min", "00:45"),
          QuickValuePreset("1h", "01:00"),
          QuickValuePreset("2h", "02:00"),
        )
      CriterionValueType.TIME_OF_DAY ->
        listOf(
          QuickValuePreset("07h30", "07:30"),
          QuickValuePreset("12h30", "12:30"),
          QuickValuePreset("19h30", "19:30"),
          QuickValuePreset("22h30", "22:30"),
          QuickValuePreset("23h30", "23:30"),
        )
      else -> emptyList()
    }

  private fun normalizeAscii(raw: String): String {
    val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
    return combiningMarks.replace(decomposed, "").lowercase(Locale.ROOT)
  }
}
