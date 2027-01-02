Vue d'ensemble des priorités

   Priorité      │       #       │ Recommandation                                                                                   │ Axe principal              │ Impact UI
  ───────────────┼───────────────┼──────────────────────────────────────────────────────────────────────────────────────────────────┼────────────────────────────┼────────────────────────────────────────────
   P0 — Critique │       1       │ Corriger le protocole N-of-1 (permutation intra-blocs, washout, ITT vs adhérence)                │ Rigueur causale            │ Nul (logique interne + 1 libellé)
   P0 — Critique │       2       │ Corriger les faux positifs (bug stability, confusion week-end, contrôle FDR)                     │ Liens non triviaux         │ Nul (moins de bruit affiché)
   P0 — Critique │       3       │ Préserver les paradata à l'édition & persister N/A (?) vs omission MNAR                          │ Sciences du sondage        │ Minimal (bouton Passer sur /5 contextuels)
   P0 — Critique │       4       │ Régression robuste (Huber-IRLS) + tag discret « Journée atypique »                               │ Rigueur statistique        │ 1 tag dans les chips de note libre
   P1 — Haute    │       5       │ Planned Missingness (rotation douce de 2 facultatifs/jour)                                       │ Zéro-friction × Anti-biais │ Allège l'UI (formulaire plus court)
   P1 — Haute    │       6       │ Historique multi-critères + détection de ruptures (Change-Points & Jalons)                       │ Évolution des habitudes    │ 1 sélecteur de critère sur le calendrier
   P1 — Haute    │       7       │ Capteurs passifs fins (social vs utile, déverrouillages, HRV, pression) + J-2/deltas généralisés │ Liens non triviaux         │ Nul (collecte 100 % passive)
   P1 — Haute    │       8       │ Ordre anti-biais sans casser la mémoire musculaire + contrôle entryMode                          │ Anti-biais d'ordre         │ Nul (meilleur ordre par défaut)
   P1 — Haute    │       9       │ Zéro doute & zéro pression (ancres 2/4 avant tap, retrait du chrono ⚡, clôture adaptative)      │ Zéro stress / doute        │ Allège et apaise l'UI
   P2 — Ciblée   │      10       │ Micro-capture Matin/Soir optionnelle (anti-biais Peak-End sur le sommeil)                        │ Rigueur mémorielle         │ Nul (widget adaptatif ou notif inline)
   P2 — Ciblée   │      11       │ Détection du Response Shift + contrôles jour-de-semaine / saisonnalité                           │ Rigueur longitudinale      │ Nul (carte déjà existante dans Audit)
   P2 — Ciblée   │      12       │ Négations (pas de / sans) & racinisation légère dans l'analyse lexicale                          │ Liens non triviaux         │ Nul (moteur lexical pur Kotlin)
  ──────
  P0 — Critique (Failles méthodologiques & bugs silencieux à corriger en priorité)

  1. Fiabiliser le protocole statistique du Labo N-of-1 (Permutation intra-blocs, washout et biais d'adhérence)

  • Constat dans le code :
      • Violation du principe de Fisher (« Analyze as you randomize ») : generateCounterbalancedSchedule tire des blocs appariés AB/BA (2⁷ = 128 plans possibles sur 14 jours), mais
      exactOrMonteCarloPermutationPValue énumère toutes les combinaisons libres


    ⎛ 14 ⎞
    ⎝ 7  ⎠ = 3 432

  (incluant AAAAAAA BBBBBBB). Ce test ne neutralise pas les dérives lentes ni l'autocorrélation temporelle.

  • Effet de report (carryover) : une alternance chaque jour (AB/BA) mélange les effets dès qu'il y a un décalage (outcomeLagDays = 1 : la mesure de B à J+1 tombe pendant le jour A) ou une inertie
  physiologique (sommeil, caféine, courbatures).
  • Biais d'adhérence et d'auto-validation : dans evaluateExperiment, autoAdhered ?: true suppose 100 % d'adhérence par défaut ; et dans applyExperimentAssignmentToDraft, cliquer « Fait ✓ » pré-remplit
  automatiquement le brouillon avec la cible théorique (00:45 pour le sport), créant un biais de conformité si la réalité diffère.
  • Guide d'implémentation concret (zéro alourdissement UI) :
      1. Dans app/src/main/kotlin/com/journal/bienetre/analytics/SurpriseAndNOf1Engine.kt, remplacer le test de permutation libre par un test de permutation stratifié par blocs : pour chaque paire (A_b,
      B_b) complète, calculer d_b = Y_{B,b} - Y_{A,b} et énumérer les 2ᴷ inversions de signes (exact jusqu'à K ≤ 12). Cela annule mécaniquement toute dérive hebdomadaire.
      2. Pour les leviers à inertie (duree_sommeil, heure_coucher, cafeine_tardive, duree_sport, ou outcomeLagDays > 0), générer par défaut des blocs de 2 jours (AABB / BBAA) et exclure automatiquement le
      1er jour de transition (washout implicite) dans le calcul principal si suffisamment de jours sont observés.
      3. Dans evaluateExperiment, ne jamais convertir une adhérence inconnue en true (compter verifiedAdhered / verifiedDays) et afficher l'estimation Intention-to-Treat (ITT) comme verdict principal (avec
      mention discrète si adhérence < 70 %).
      4. Dans JournalViewModel.applyExperimentAssignmentToDraft, n'auto-remplir le brouillon que pour les critères BOOLEAN (où « Fait » = 1 sans ambiguïté) ; pour les durées/heures, cocher seulement
      l'adhérence et laisser l'utilisateur ou Health Connect saisir la vraie durée.


  2. Corriger les faux positifs dans les Synergies, les Coûts cachés et les Corrélations

  • Constat dans le code :
      • Bug mathématique dans les synergies : dans detectSynergyInteractions, le filtre if (stability < 0.5) continue est quasiment toujours inopérant : si le coefficient global a un signe donné, au moins
      une des deux moitiés temporelles a mathématiquement presque toujours le même signe (stability >= 0.5). En outre, jusqu'à 28 paires sont criblées sans contrôle du taux de fausses découvertes (FDR).
      • Confusion semaine/week-end dans les coûts cachés : detectCrossTargetTradeOffs ne contrôle que le temps linéaire zT, mais ni ctrl_weekend ni ctrl_ar1. Un levier de semaine (ex. travail/focus) peut
      donc apparaître faussement délétère sur le sommeil ou la sérénité.
      • Corrélations précoces trop bruitées : computeCorrelations utilise minSharedDays = 3 (où |r| > 0, 85 arrive fréquemment par pur hasard).
  • Guide d'implémentation concret (allège le bruit dans l'UI) :
      1. Dans AsymmetricAndNonLinearEngine.detectSynergyInteractions, exiger stability >= 1.0 (même signe dans les deux moitiés temporelles) + appliquer un filtrage Benjamini-Hochberg (FDR q ≤ 0, 15) sur
      les p-values approximées des termes d'interaction (via t = β̂/SE).
      2. Dans detectCrossTargetTradeOffs, inclure isWeekend et Y(J-1) dans la matrice design (2 colonnes de plus dans le système 5 × 5, coût CPU négligeable) + FDR sur la famille de tests.
      3. Relever minSharedDays à 7 (ou appliquer un rétrécissement bayésien r_{adj} = r · n/(n + 6)) dans CsvExporter.computeCorrelations pour ne plus afficher de faux liens dans la carte de clôture des
      premiers jours.


  3. Préserver les paradata lors des éditions & distinguer N/A (« Je ne sais pas ») de l'omission MNAR

  • Constat dans le code :
      • Corruption silencieuse des paradata : dans saveCurrentEntry, modifier une entrée le lendemain matin (ex. ajouter une note) écrase submitMinutesOfDay par l'heure d'édition et réinitialise
      activeDurationMs à 500 ms — déclenchant de fausses alertes diurnal_submit et speeding dans ScientificBiasEngine.
      • Perte de la sémantique « Non applicable / Je ne sais pas » : à la sauvegarde (app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt:912), UNKNOWN_VALUE_MARKER ("?") est supprimé. Une
      absence explicite et non biaisée (MCAR) devient indiscernable d'un oubli ou d'une omission sélective (MNAR).
      • Biais de tendance centrale forcé sur les /5 contextuels : dans app/src/main/kotlin/com/journal/bienetre/model/SurveyScienceCatalog.kt, aucun critère SCALE_5 n'autorise allowUnknownSkip = true. Un
      utilisateur qui suit satisfaction_travail, famille ou amities est contraint de mettre un faux 3/5 un dimanche ou un jour sans interaction.
  • Guide d'implémentation concret (quasi 0 ajout UI) :
      1. Dans JournalViewModel.saveCurrentEntry, si isUpdatingExisting && prevMeta != null && prevMeta.submittedAtEpochMs > 0L, conserver prevMeta.submitMinutesOfDay, prevMeta.activeDurationMs (ou maxOf(...
      )) et prevMeta.entryMode.
      2. Persister "?" tel quel dans daily_values : toScalarOrMinutes renvoie déjà null pour "?", donc toutes les régressions l'ignoreront proprement. Dans CsvExporter, convertir "?" en cellule vide (ou NA
      si paradata activés). Dans ScientificBiasEngine (Détecteur 6 informative_missingness), exclure les jours marqués "?" du groupe missingY.
      3. Passer allowUnknownSkip = true sur les échelles contextuelles (satisfaction_travail, famille, amities, relations) : le lien discret Passer existe déjà dans CriterionInputCard.


  4. Protéger les modèles contre les journées atypiques (Huber-IRLS + marqueur « Journée hors-norme »)

  • Constat dans le code : fitBestRidgeGcv optimise une perte quadratique L₂. Trois jours de grippe (duree_sommeil = 11h, satisfaction = 1) suffisent à inverser la pente du sommeil ou à fabriquer une fausse
  courbe en cloche, et aucun champ ne distingue une journée normale d'un régime exceptionnel (maladie, voyage, deuil, vacances).
  • Guide d'implémentation concret (très léger visuellement) :
      1. Invisible : ajouter 3 itérations de repondération Huber-IRLS dans fitBestRidgeGcv (wᵢ^{(t+1)} = wᵢ · min(1, δ/|rᵢ|) avec δ = 2, 0σ̂_{MAD}). Coût : < 2 ms sur 300 jours, zéro impact UI.
      2. Discret dans l'UI : ajouter un champ booléen léger is_atypical (ou un chip dédié Journée atypique (maladie / voyage) dans la barre de tags rapides déjà présente sous la note libre de
      app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt:790-800). Par défaut, la régression des habitudes pondère ces jours à ×0,25 (ou les contrôle par une covariable binaire), tout
      en les gardant visibles dans l'historique.

  ──────
  P1 — Forte valeur (Liens non triviaux, Évolution des habitudes & Zéro-friction)

  5. Introduire le Planned Missingness (Rotation douce des critères facultatifs)

  • Fondement en sciences du sondage : C'est le meilleur outil issu de la littérature longitudinale (Planned Missing Data Design — Graham et al., 2006 ; Little & Rhemtulla, 2013) pour résoudre la tension
  entre richesse des liens non triviaux et simplicité quotidienne. Si vous activez 10 habitudes exploratoires, les demander toutes chaque soir crée fatigue et satisficing ; les laisser facultatives crée un
  biais MNAR (on ne les remplit que les jours extrêmes). En tirant au sort 2 critères facultatifs par jour, la saisie reste sous 20 secondes et les données manquantes sont strictement MCAR par construction
  (non biaisées pour la régression Ridge !).
  • Guide d'implémentation concret (allège activement le formulaire) :
      1. Ajouter un simple switch dans Critères : « Rotation douce des facultatifs (2 / jour) » (activable dès ≥ 4 critères facultatifs).
      2. Dans DerivedUiStateCalculator.computeOrderedLists, si actif, sélectionner 2 critères facultatifs de façon déterministe par date (date.toEpochDay() via un parcours cyclique mélangé pour garantir
      exactement la même couverture sur 14 jours, + ceux déjà pré-remplis par capteurs passifs).
      3. Afficher un seul lien discret Afficher les X autres en bas de la section facultative si l'utilisateur souhaite noter une habitude hors rotation.


  6. Transformer l'onglet Historique en vrai « Journal d'évolution des habitudes » + Détection automatique de ruptures (Change-Points)

  • Constat dans le code : Aujourd'hui, app/src/main/kotlin/com/journal/bienetre/ui/screens/HistoryScreen.kt:170-215 et buildMonthCalendarCells ne colorient le calendrier et « Année en pixels » que selon
  satisfaction. Aucune vue ne permet de visualiser l'évolution d'une habitude (ex. sommeil, sport, caféine) ni de repérer quand un changement de routine s'est opéré.
  • Guide d'implémentation concret (UI quasi inchangée) :
      1. Sélecteur de critère sur le calendrier : ajouter une seule ligne compacte de FilterChip (ou un pill cliquable Bilan global ▾) juste au-dessus du calendrier dans HistoryScreen, en passant
      selectedCriterionId à buildMonthCalendarCells (qui accepte déjà le paramètre outcomeCriterionId !). Adapter la couleur de cellule : vert/gris pour BOOLEAN, échelle quintile personnelle pour
      DURATION/NUMBER/TIME_OF_DAY.
      2. Moteur HabitEvolutionEngine (pur Kotlin) : pour chaque levier suivi sur ≥ 21 jours, calculer :
          • Moyenne/fréquence des 30 derniers jours vs période précédente + régularité (écart-type ou % de jours tenus).
          • Détection de rupture de régime (CUSUM / test de rupture de moyenne avec fenêtre minimale de 10 j) pour repérer automatiquement des expériences naturelles (« Changement détecté vers le 12 nov. :
          Caféine tardive 65 % → 12 %, associé à Sommeil +0,6 pt »). Afficher les 1–2 ruptures majeures dans l'onglet Dynamiques & Surprises (et 1 ligne dans le Résumé si récente).
      3. Jalons de vie optionnels : une action discrète Marquer comme jalon sur le résumé d'une date enregistrée (table milestones(date, title)), rendue comme un simple repère vertical sur le graphique
      temporel existant (TemporalTrendChartCard) avec calcul automatique Avant/Après (Interrupted Time Series).


  7. Enrichir la capture de liens non triviaux à zéro effort (capteurs passifs fins + dynamiques multi-jours généralisées)

  • Constat dans le code :
      • app/src/main/kotlin/com/journal/bienetre/data/PassiveCollectorManager.kt:228-320 agrège tout temps_ecran en un seul total — alors que 1 h de GPS/lecture et 1 h de réseaux sociaux ont des effets
      opposés. Or UsageStatsManager + PackageManager.getApplicationInfo().category (API 26+) donnent déjà le temps Réseaux sociaux & Vidéo et le nombre de déverrouillages (fragmentation attentionnelle =
      nombre d'événements SCREEN_INTERACTIVE) sans aucune nouvelle permission.
      • HealthConnectApi34 ne lit pas encore la variabilité cardiaque (HeartRateVariabilityRmssdRecord) (meilleur biomarqueur passif de récupération nerveuse/stress).
      • fetchOpenMeteoForDate peut récupérer dans la même requête HTTP la variation de pression atmosphérique et les précipitations (facteurs non triviaux fréquents pour fatigue/migraines/confort physique).
      • prepareMultiDayFeatures ne calcule les effets cumulés sur 3 jours que pour 3 critères codés en dur (duree_sommeil, duree_sport, relations) et ignore les critères personnalisés, le décalage J-2
      (rebond/fatigue retardée) et les écarts à sa baseline personnelle (Δ_J = X_J - X̄₇ⱼ, qui capturent l'effet de rupture plutôt que le niveau absolu).
  • Guide d'implémentation concret (zéro friction utilisateur) :
      1. Ajouter dans DefaultCriteriaCatalog (en mode NONE par défaut, proposés automatiquement uniquement si le capteur renvoie une valeur) : ecran_social, deverrouillages, vfc_hrv, variation_pression.
      2. Dans AsymmetricAndNonLinearEngine.prepareMultiDayFeatures, généraliser les agrégats glissants 3 j / 7 j (fréquence pour BOOLEAN, cumul/déficit pour DURATION/NUMBER) à tout levier suivi (y compris
      personnalisé) + cribler sélectivement lag2_ et delta7_ (avec pénalité Ridge renforcée 1.8 et filtre FDR pour éviter le sur-apprentissage).


  8. Protocole d'ordre anti-biais sans casser la mémoire musculaire + contrôle du mode d'entrée

  • Constat dans le code :
      • Par défaut (antiBiasOrderEnabled = false, app/src/main/kotlin/com/journal/bienetre/model/Models.kt:204-280), satisfaction (Bilan global) est posée en première question (et systématiquement en
      premier dans app/src/main/kotlin/com/journal/bienetre/widget/JournalMoodWidgetProvider.kt:50-135). En sciences du sondage (Schwarz & Strack, 1991), évaluer le bilan global en premier induit un biais
      d'assimilation/halo sur les questions suivantes.
      • À l'inverse, activer le mélange aléatoire quotidien (computeOrderedCriteria) mélange toutes les échelles /5 dans la liste complète, ce qui ralentit la saisie en brisant la mémoire spatiale.
      • Enfin, entryMode (WIDGET, EXPRESS, FULL) est enregistré en paradata mais jamais contrôlé dans app/src/main/kotlin/com/journal/bienetre/analytics/TabularAnalyticsEngine.kt:490-565.
  • Guide d'implémentation concret (zéro surcharge UI) :
      1. Adopter un ordre psychométrique par défaut plus propre : Faits objectifs en premier (souvent déjà pré-remplis par capteurs → ancrage factuel neutre de type Day Reconstruction Method), puis les
      états subjectifs.
      2. Remplacer le mélange complet en mode Liste par une alternance douce par bloc (jours pairs : Cible → Médiateurs, jours impairs : Médiateurs → Cible), tout en gardant la rotation complète des
      échelles activée par défaut en Mode Express (où la saisie question-par-question n'utilise pas la mémoire spatiale d'une liste).
      3. Ajouter une covariable binaire ctrl_entry_mode_widget dans la section 3b de TabularAnalyticsEngine lorsque ≥ 15 % des entrées viennent du widget ou du mode express.


  9. Supprimer les derniers micro-doutes et la pression psychologique de saisie

  • Constat dans le code :
      • Les ancres 2 et 4 (pourtant soigneusement définies dans SurveyScienceCatalog) sont invisibles avant le tap (app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt:1463-1495,
      app/src/main/kotlin/com/journal/bienetre/ui/screens/ExpressEntryScreen.kt:485-512) — et avec autoAdvanceEnabled = true (90–140 ms), l'utilisateur n'a même pas le temps de lire l'ancre choisie avant
      que la carte ne disparaisse.
      • questionPrompt (pourtant migré en base v7) n'est affiché nulle part en saisie.
      • EntryClosureCelebrationCard affiche en X s ⚡ (ce qui récompense implicitement la vitesse et incite au speeding), compare toujours le score du jour à la moyenne (pénible sur une mauvaise journée),
      et pousse l'insight #1 chaque soir (risque d'effet Hawthorne / réactivité pendant un défi N-of-1).
  • Guide d'implémentation concret (UI plus sereine) :
      1. En Mode Express (écran épuré avec beaucoup d'espace), afficher spec.questionPrompt en intitulé naturel principal et afficher un micro-label (1–2 mots) sous chaque note 1..5 pour supprimer toute
      hésitation entre 3 vs 4 ou 4 vs 5.
      2. En Mode Liste, garder la carte ultra-compacte mais rendre le titre cliquable (ou appui long) pour ouvrir un micro-popover affichant questionPrompt + l'échelle complète 1..5 uniquement quand
      l'utilisateur hésite.
      3. Dans EntryClosureCelebrationCard : supprimer le compteur en X s ⚡ ; si le score du jour est bas (≤ 2/5) ou si une expérience N-of-1 est active, afficher une clôture sobre et neutre (« Journée
      enregistrée ✓ ») sans comparaison à la moyenne ni suggestion analytique susceptible de biaiser les jours suivants.

  ──────
  P2 — Enrichissement ciblé (Rigueur long terme & finesse analytique)

  10. Micro-capture séparée Matin / Soir (éliminer le biais Peak-End sur le sommeil)

  • Problème : Répondre à 21h30 à « Au réveil, votre sommeil vous a-t-il paru réparateur ? » contamine la note de sommeil par l'humeur de la soirée (biais de mémoire congruente à l'humeur, Shiffman et al.,
  2008), gonflant artificiellement la corrélation sommeil → satisfaction.
  • Guide d'implémentation concret (0 nouvel écran) : exploiter la table drafts déjà en place. Rendre le widget adaptatif selon l'heure (avant 11h00 : propose en 1 tap sommeil si suivi et vide, qui
  s'enregistre dans le brouillon du jour ; après 17h00 : propose satisfaction). En option dans Réglages > Rappels, proposer un micro-rappel matinal avec actions inline de notification (1 à 5) qui écrit
  directement dans le brouillon sans même ouvrir l'app.

  11. Implémenter la détection du Response Shift + contrôles fins (Lundi/Vendredi & Saisonnalité)

  • Constat dans le code : app/src/main/kotlin/com/journal/bienetre/analytics/ScientificBiasEngine.kt:22 cite le response shift dans sa KDoc mais ne l'implémente pas encore ;
  app/src/main/kotlin/com/journal/bienetre/analytics/TabularAnalyticsEngine.kt:440-470 ne contrôle que le binaire ctrl_weekend.
  • Guide d'implémentation concret (0 ajout UI) :
      1. Ajouter un Détecteur 8 (response_shift) dans ScientificBiasEngine dès N ≥ 45 : pour les couples ancre objective / échelle subjective disponibles (duree_sommeil ↔ sommeil, pas/duree_sport ↔ energie),
      régresser Subjectif ~ Objectif + Temps. Une dérive significative du coefficient de Temps (à mesure objective constante) signale un recalibrage silencieux de votre échelle personnelle (Schwartz &
      Sprangers, 1999).
      2. Dans TabularAnalyticsEngine, ajouter ctrl_monday et ctrl_friday (avec pénalité Ridge 1.8) dès N ≥ 35, et une paire harmonique saisonnière (sin, cos) du jour de l'année lorsque l'historique couvre ≥
      90 jours.


  12. Fiabiliser la découverte lexicale en français (négations + racinisation légère)

  • Constat dans le code : dans app/src/main/kotlin/com/journal/bienetre/analytics/SurpriseAndNOf1Engine.kt:112-185, écrire « pas de sport » ou « sans café » compte positivement pour "sport" / "cafe", et
  les formes plurielles/verbales ("migraine" vs "migraines", "marcher" vs "marche") se fragmentent sous le seuil occ.size >= 3.
  • Guide d'implémentation concret (0 ajout UI) : dans tokenizeFrenchWords, avant de filtrer les stopwords, détecter une fenêtre de négation sur 1–2 mots (pas, sans, aucun, zero, evite) pour préfixer le
  token suivant (sans_<mot>) et appliquer une racinisation pure Kotlin légère (~35 lignes : retrait pluriels -s/-x, regroupement -er/-ee/-ees/-es sur racines ≥ 5 lettres).
  ──────
  Ordre d'exécution recommandé (3 lots courts)

  1. Lot 1 — Solidité scientifique (P0 : #1, #2, #3, #4) : zéro changement d'architecture, 100 % testable par tests unitaires JVM existants (ScientificBiasEngineTest, CausalAndAdvancedAnalyticsTest).
  Élimine d'un coup les faux positifs et biais résiduels du protocole.
  2. Lot 2 — Simplicité & Journal d'évolution (P1 : #5, #6, #8, #9) : rend la saisie encore plus courte et sereine (Planned Missingness, ordre factuel, zéro chrono, ancres visibles) tout en donnant enfin à
  l'onglet Historique sa dimension de suivi longitudinal d'habitudes et de ruptures.
  3. Lot 3 — Liens non triviaux à zéro effort (P1 #7 + P2 #10, #11, #12) : exploite les capteurs déjà autorisés (catégories d'écran, déverrouillages, HRV, pression), sépare optionnellement le matin du soir
  et affine l'analyse longitudinale/lexicale.