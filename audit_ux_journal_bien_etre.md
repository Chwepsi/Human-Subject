# Audit UX / ergonomie — Journal Bien-Être (Android, v1.3.0)

> [!NOTE]
> J'ai fait un audit **statique** du code (Compose / ViewModel / thème / manifeste), sans modifier le projet et sans lancer l'app sur un appareil. Les mesures (hauteurs, nombre de gestes, secondes) sont des estimations pour un téléphone de 6,1" (~640 dp utiles entre la barre du haut et la barre de navigation). Je les signale comme « probables » quand il faut les confirmer sur un appareil.

## Légende

| Priorité | Sens |
|---|---|
| 🔴 **P0 Critique** | Risque de perte de données ou bug qui casse la confiance. À corriger tout de suite. |
| 🟠 **P1 Haute** | Gêne quotidienne nette (≥ 3 s par jour) ou gros frein à la régularité. |
| 🟡 **P2 Moyenne** | Gêne ponctuelle, lisibilité, cohérence. |
| 🟢 **P3 Basse** | Finition, confort. |

Effort : **S** < ½ jour · **M** 1 à 3 jours · **L** > 3 jours.

---

## 1. Synthèse : les 12 chantiers les plus rentables

| # | Point | Priorité | Effort |
|---|---|---|---|
| A1/A2 | Le brouillon se perd quand on change de date ou quand Android tue l'app | 🔴 P0 | M |
| A3 | Supprimer un critère perso efface tout son historique, **sans confirmation** | 🔴 P0 | S |
| A4 | Les « 90 jours de démo » **remplacent** les vraies données (bouton mis en avant pour les nouveaux) | 🔴 P0 | M |
| A6 | « Auto-remplir » écrase les valeurs saisies et active des critères en silence | 🔴 P0 | S |
| B1/B2 | Seulement 1 ou 2 critères visibles au départ, environ 3,5 écrans à faire défiler | 🟠 P1 | M |
| B3/B4 | Bouton Enregistrer tout en bas, critères manquants non signalés | 🟠 P1 | S |
| C1/C2 | Mauvaises valeurs par défaut pour les heures et durées (lever par défaut à 23:00, etc.) | 🟠 P1 | S |
| C6 | Le clavier cache probablement la note libre et le bouton Enregistrer | 🟠 P1 | S |
| M1 | Aucun rappel quotidien | 🟠 P1 | M |
| M2 | Pas de « mode express » pour remplir en moins de 10 s | 🟠 P1 | M |
| M4/M5 | Aucune récompense : pas de série, pas de calendrier, pas de moment de clôture | 🟠 P1 | S–M |
| F1 | Contraste insuffisant sur les notes 2, 3 et 4 une fois sélectionnées | 🟠 P1 | S |

---

## 2. Le parcours quotidien aujourd'hui (configuration par défaut)

Par défaut : **5 critères nécessaires** (Satisfaction, Humeur, Énergie, Sommeil, Alimentation) et **4 facultatifs** (Sérénité, Sport, Relations, Concentration), tous notés sur 5.

| Élément (de haut en bas) | Hauteur estimée |
|---|---|
| Barre « Journal Bien-Être » (sans action) | 64 dp |
| Carte date | ~72 dp |
| Carte « Collecte passive & Assistant » | 80 à 190 dp |
| Carte progression + puce anti-biais | ~150 dp |
| 2 en-têtes de section | ~100 dp |
| 9 cartes de critère × ~155 dp + espacements | ~1 500 dp |
| Note libre + message + bouton | ~200 dp |
| **Total à parcourir** | **~2 100 dp, soit environ 3,5 écrans** |

**Coût actuel :** ouvrir l'app, faire défiler 3 cartes avant la 1ʳᵉ question, 9 taps, 4 ou 5 défilements, puis Enregistrer. Au total **~15 gestes, soit 25 à 40 s**.
**Objectif réaliste :** **5 taps et ≤ 10 s** pour les critères nécessaires (mode express, voir M2), et 20 s avec les facultatifs.

```mermaid
flowchart LR
  N["Rappel 21:30 (heure habituelle)"] --> E["Mode express : 1 question par écran"]
  E -->|"tap = passage auto"| E
  E --> S["Enregistrement automatique"]
  S --> C["Clôture : série, temps de saisie, insight du jour"]
  C --> O["Facultatifs / note vocale (optionnel)"]
```

---

## 3. Fiabilité des données et confiance

### A1 · Le brouillon se perd en changeant de date — 🔴 P0 · M
- **Constat :** [`selectDate()`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L297-L310) remplace `draftValues` par l'entrée enregistrée, ou par une entrée vide. Cela arrive avec les flèches `<` `>`, le calendrier, « Ouvrir » depuis l'historique ou l'analyse, **même en plein mode édition**. Aucun avertissement.
- **Impact :** une saisie à moitié faite disparaît après un tap malheureux sur `<`. Il faut tout refaire (20 à 40 s), et l'utilisateur perd confiance.
- **Amélioration :** sauvegarder automatiquement un **brouillon par date** (petite table `drafts(date, json, updated_at)`) à chaque modification, avec un délai d'environ 300 ms, puis le restaurer au retour sur la date. Ajouter un badge « Brouillon » dans la carte date. À défaut, un dialogue « Enregistrer / Abandonner / Rester ».

### A2 · Le brouillon se perd si Android tue l'app — 🔴 P0 · M
- **Constat :** le brouillon n'existe qu'en mémoire dans le ViewModel (pas de `SavedStateHandle`, pas de stockage). Or l'app envoie elle-même l'utilisateur dans les **Paramètres système** (accès UsageStats), et c'est typiquement là qu'Android tue les processus.
- **Amélioration :** même mécanisme que A1 (brouillon stocké). Le brouillon est rechargé dans `init`.

### A3 · Supprimer un critère perso efface son historique sans confirmation — 🔴 P0 · S
- **Constat :** l'icône poubelle ([CriteriaScreen.kt#L297](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/CriteriaScreen.kt#L297-L304)) appelle directement [`deleteCustomCriterion`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/data/JournalDatabaseHelper.kt#L310-L320), qui fait `DELETE FROM daily_values WHERE criterion_id = ?`.
- **Amélioration :** afficher un dialogue « 42 valeurs enregistrées seront définitivement supprimées ». Proposer par défaut **« Arrêter le suivi »** (mode Non suivi, données gardées). Ajouter un snackbar « Annuler » de 5 s.

### A4 · Les données de démo écrasent les vraies — 🔴 P0 · M
- **Constat :** « Tester avec 90 journées de démonstration » est mis en avant dans la carte « données insuffisantes » de l'Analyse ([L853](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/AnalysisScreen.kt#L853)), c'est-à-dire exactement là où arrive un nouvel utilisateur curieux qui a 5 à 10 vraies journées. Le bouton est aussi dans l'onglet CSV ([L406](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/CsvExportScreen.kt#L406)). `replaceAllEntries` efface tout.
- **Amélioration :** un **« Mode démo »** qui utilise une base séparée, avec un bandeau « Vous explorez des données fictives — Quitter ». À défaut : une sauvegarde automatique avant remplacement et un « Annuler », ou désactiver le bouton au-delà de 3 vraies entrées.

### A5 · Pas d'annulation après une suppression — 🟠 P1 · S
- Supprimer une entrée ou « Vider » est immédiat et définitif. **Amélioration :** suppression différée avec un snackbar « Entrée supprimée — ANNULER » (5 s).

### A6 · « Auto-remplir » écrase et ajoute des critères en silence — 🔴 P0 · S
- **Constat :** [`nextDraft[id] = v`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L645-L665) remplace même une valeur corrigée à la main. Les critères « Non suivi » passent en « Facultatif » sans rien demander (L650), donc le formulaire s'allonge tout seul.
- **Amélioration :** ne remplir **que les champs vides**. Quand une valeur existe déjà, afficher une suggestion « Health Connect : 7 h 12 — Remplacer ? ». Pour les nouveaux critères, demander une fois : « Suivre aussi : Pas, Temps d'écran ? [Oui] [Non] ».

---

## 4. Vitesse de saisie quotidienne

### B1 · La première question arrive trop bas — 🟠 P1 · M
- **Constat :** 3 cartes (date, assistant, progression) passent avant le 1ᵉʳ critère ([DailyEntryScreen.kt#L154-L210](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L154-L210)). Le premier critère commence à environ 350 dp.
- **Amélioration :** un **en-tête compact unique** : `‹  Aujourd'hui · jeu. 1 janv.  ›` avec un anneau de progression « 3/5 » intégré. L'assistant devient une ligne de puces qui n'apparaît que si elle sert à quelque chose (défi du jour, données capteurs disponibles). Supprimer la barre « Journal Bien-Être ». **Gain :** 1 à 2 défilements en moins, et 3 ou 4 questions visibles dès l'ouverture.

### B2 · Cartes de critère trop hautes et chargées — 🟠 P1 · S
- **Constat :** chaque carte ([L516-L740](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L516-L740)) répète le badge « Nécessaire » ou « Facultatif » (déjà dans l'en-tête de section), affiche « Catégorie · Note /5 » (évident), et met les libellés 1 et 5 sur une ligne de plus. Environ 155 dp par critère.
- **Amélioration :** une carte d'environ 100 dp : titre + point « • » pour « nécessaire », rangée de 5 boutons, libellés d'extrémité en petit **sous** les boutons 1 et 5. Garder la catégorie seulement dans l'écran Critères. **Gain :** 9 critères tiennent sur environ 1,5 écran au lieu de 3,5.

### B3 · Bouton Enregistrer hors de vue — 🟠 P1 · S
- **Constat :** [`SaveEntryActions`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L1023-L1070) est le dernier élément de la liste, donc il faut tout faire défiler.
- **Amélioration :** une barre d'action fixe en bas, ou un bouton flottant étendu : **« Enregistrer · 3/5 »**. Quand il manque quelque chose, un tap **fait défiler jusqu'au premier critère manquant** au lieu d'être grisé.

### B4 · Les critères manquants ne se voient pas — 🟠 P1 · S
- **Constat :** un critère nécessaire vide a la même bordure grise qu'un facultatif. Le seul indice est un texte rouge en bas ([L1037](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L1037)).
- **Amélioration :** après une tentative d'enregistrement, contour `error` et mention « À remplir » sur les cartes concernées, avec une vibration. Le compteur « 3/5 » est tappable et fait défiler jusqu'au manquant suivant.

### B5 · Pas de passage automatique à la question suivante — 🟠 P1 · S
- **Amélioration :** après un tap sur une note ou Oui/Non, `animateScrollToItem()` vers le **prochain critère vide** (désactivable). C'est la base du mode express (M2).

### B6 · Retaper la même note l'efface — 🟡 P2 · S
- **Constat :** [`toggleDiscreteValue`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L324-L335) retire la valeur quand on retape le même bouton. Un double tap involontaire vide donc un critère nécessaire, sans aucun retour.
- **Amélioration :** un tap sur la valeur déjà choisie ne fait rien. On efface par un appui long ou une petite croix.

### B7 · Le protocole anti-biais casse les habitudes et se déclenche par erreur — 🟠 P1 · S
- **Constat :** la puce est **dans la carte de progression** ([L482-L492](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L482-L492)). Un tap réordonne **immédiatement** la liste sous le doigt ([VM L84-L90](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L84-L90)). Une fois activé, l'ordre change chaque jour : l'utilisateur doit relire chaque titre au lieu de compter sur ses automatismes (environ +5 à 10 s).
- **Amélioration :** déplacer l'option dans **Réglages > Rigueur scientifique**, avec une explication du compromis (« plus rigoureux, un peu plus lent »). Figer l'ordre dès que la saisie du jour a commencé. Afficher juste un petit badge « ordre du jour aléatoire ».

### B8 · Pas de « comme hier » pour les critères objectifs — 🟡 P2 · S
- **Amélioration :** sous chaque champ heure, durée, nombre ou texte, une puce **« Comme hier : 23:30 »** ou **« Habituel : 7 h 15 »** (médiane des 14 derniers jours). Un seul tap. *Ne pas* pré-remplir les notes subjectives, pour éviter l'effet d'ancrage, ce qui va dans le sens scientifique de l'app.

### B9 · Changer de jour est lent — 🟡 P2 · S
- **Constat :** on ne peut pas balayer pour changer de jour. Depuis une date ancienne, il n'y a aucun raccourci « Aujourd'hui » : il faut passer par le calendrier.
- **Amélioration :** balayage horizontal sur l'en-tête (ou `HorizontalPager` par jour), et une puce « ↺ Aujourd'hui » dès que la date affichée n'est pas aujourd'hui.

### B10 · Modifier une entrée enregistrée coûte un tap et un défilement — 🟡 P2 · S
- **Amélioration :** dans [`SavedEntrySummaryCard`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L1073), un tap sur une ligne ouvre l'édition directement positionnée sur ce critère.

---

## 5. Champs spécifiques

### C1 · Heure : 23:00 par défaut pour tous les critères — 🟠 P1 · S
- **Constat :** [`defaultMinutes = 23 * 60`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L750), y compris pour « Heure de lever ». Il faut tourner le cadran de 23 h à 7 h (3 à 5 s).
- **Amélioration :** prendre par défaut la **dernière valeur** du critère, sinon la médiane, sinon une valeur selon l'identifiant (`heure_lever` → 07:00). Ajouter les puces « Comme hier » et « ±15 min » avant même d'ouvrir le sélecteur.

### C2 · Durée : dialogue mal calibré — 🟠 P1 · S
- **Constat :** ([L814-L870](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L814-L870))
  - 15 puces d'heures dans une rangée horizontale : au-delà de 5 ou 6 h, il faut faire défiler dans un dialogue de 280 dp.
  - Minutes limitées à 0, 15, 30 et 45.
  - 7 h 30 par défaut pour **toutes** les durées (sport, temps d'écran, ensoleillement).
  - **Bug :** `coerceIn(0, 16)` alors que les puces vont de 0 à 14. Une valeur de 15 ou 16 h (temps d'écran possible) ne peut pas être sélectionnée.
- **Amélioration :** heures en **grille 5×5 (0 à 24 h) sans défilement**, ou curseur au pas de 5 min. Valeur par défaut propre à chaque critère (dernière valeur ou médiane). Corriger la plage.

### C3 · Nombre : pas de ±1 inadapté — 🟡 P2 · S
- **Constat :** « Nombre de pas » avec des boutons −1 / +1 ([L962](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L962)), donc inutiles.
- **Amélioration :** pas adapté à l'unité (pas ±500, bpm ±1, °C ±1, sinon environ 10 % arrondi), et `ImeAction.Done`.

### C4 · Texte / contexte — 🟡 P2 · S
- **Amélioration :** `ImeAction.Next` pour passer au champ suivant, suggestions récentes **et** fréquentes, et choix multiple sous forme de puces (ex. « Travail + Sport ») au lieu d'une seule chaîne.

### C5 · Note libre : ni majuscule automatique, ni dictée — 🟡 P2 · S
- **Constat :** pas de `KeyboardOptions` ([L283-L292](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L283-L292)), donc pas de majuscule en début de phrase.
- **Amélioration :** `KeyboardCapitalization.Sentences` et un **bouton micro** (`RecognizerIntent`, hors-ligne possible). Dicter est environ 3 fois plus rapide que taper. Voir aussi M10 (tags rapides).

### C6 · Le clavier cache probablement le champ et le bouton — 🟠 P1 · S (à vérifier sur appareil)
- **Constat :** `enableEdgeToEdge()` sans aucun `imePadding()`. `android:windowSoftInputMode` est déclaré sur `<application>` ([AndroidManifest.xml#L21](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/AndroidManifest.xml#L21)), alors que c'est un attribut d'**activité** : il est ignoré.
- **Amélioration :** ajouter `Modifier.imePadding()` sur la `LazyColumn` (ou `contentWindowInsets = WindowInsets.safeDrawing`) et déplacer l'attribut sur `<activity>`.

---

## 6. Navigation et organisation

### D1 · Onglets mal hiérarchisés — 🟠 P1 · M
- **Constat :** [`AppTab`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/MainActivity.kt#L84-L89) donne 2 des 4 places principales à **Critères** et **CSV**, deux écrans rarement utilisés après la configuration. L'**historique** est caché dans CSV > Historique, sous la carte d'export : 3 taps et un défilement pour retrouver un jour.
- **Amélioration :** `Aujourd'hui · Historique · Analyse · Réglages`, avec dans Réglages : Critères, Capteurs & météo, Rappels, Export/Import, Rigueur scientifique, Démo.

### D2 · Pas de calendrier des jours remplis ou manquants — 🟠 P1 · M
- **Amélioration :** un calendrier mensuel avec une pastille de la couleur de la satisfaction du jour, les jours manquants en pointillés, et un tap pour ouvrir le jour. Il sert aussi de tableau de motivation (M4).

### D3 · Le bouton Retour quitte l'app — 🟡 P2 · S
- **Constat :** aucun `BackHandler`. Depuis Analyse, Critères ou CSV, Retour ferme l'app. En mode édition, Retour quitte sans rien demander.
- **Amélioration :** Retour ramène à l'onglet Journal. En édition, brouillon automatique (A1) ou confirmation.

### D4 · Droits capteurs non rafraîchis au retour des Paramètres — 🟡 P2 · S
- **Amélioration :** `LifecycleEventEffect(ON_RESUME) { refreshPassiveCapabilities() }`, puis synchronisation automatique. Aujourd'hui l'utilisateur croit que l'autorisation n'a pas marché.

### D5 · La position de défilement se perd en changeant d'onglet — 🟢 P3 · S
- **Amélioration :** un `LazyListState` par onglet conservé avec `rememberSaveable`. `navigation3` est déjà dans les dépendances mais pas utilisé.

### D6 · Barre du haut sans fonction — 🟢 P3 · S
- **Constat :** 64 dp de titre fixe ([L144](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/MainActivity.kt#L144)).
- **Amélioration :** la supprimer, ou y mettre des actions utiles (calendrier, réglages).

---

## 7. Lisibilité et charge mentale

### E1 · Jargon technique dans le parcours quotidien — 🟠 P1 · S

| Aujourd'hui | Proposition |
|---|---|
| « Unique entrée du jour » | « Ma journée » |
| « Protocole anti-biais (ordre) » | (déplacé dans Réglages) |
| « Collecte passive & Assistant » | « Données automatiques » |
| « Défi N-of-1 (J3/14 · Groupe B) » | « Défi du jour (3/14) : pas d'écran après 22 h » |
| « Saisie temps réel (21h03 · 34 s · 1 modif. · ordre anti-biais · 2 capteur(s)) » | « Remplie en 34 s ⚡ » |
| Snackbar « Journée enregistrée et CSV mis à jour » | « Journée enregistrée 🎉 » |

### E2 · Lignes trop serrées sur petit écran — 🟡 P2 · S
- **Constat :** l'en-tête de [`TodayAssistantCard`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/DailyEntryScreen.kt#L1247) met le titre et 2 boutons sur une seule ligne. Sur 360 dp, le titre passe sur 3 ou 4 lignes. Même problème pour le titre d'un critère quand il est suivi de « Auto · Health Connect » et « Nécessaire ».
- **Amélioration :** boutons sur une 2ᵉ ligne ou en icônes, badge « Auto » réduit à une icône.

### E3 · Analyse trop experte pour motiver au quotidien — 🟡 P2 · M
- **Constat :** 4 sous-onglets ([L89](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/AnalysisScreen.kt#L89-L94)) aux libellés tronqués dans une grille 2×2, et un vocabulaire pointu (R², Ridge, médiation, splines, permutation, Harman…).
- **Amélioration :** une vue **« Résumé »** par défaut : 3 phrases (« Vos meilleures journées ont en commun : ≥ 7 h de sommeil, du sport… »), un défi proposé, puis « Voir le détail scientifique ». Utiliser une vraie `ScrollableTabRow` M3.

### E4 · Écran Critères : détails techniques et action cachée — 🟡 P2 · S
- **Constat :** « colonne : id » en monospace ([L273](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/CriteriaScreen.kt#L273)). Le rôle causal change **au simple tap sur un badge** ([L248](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/screens/CriteriaScreen.kt#L248)), ce qui n'est pas découvrable et modifie les analyses sans que l'utilisateur s'en rende compte.
- **Amélioration :** identifiant visible seulement dans « Détails ». Changement de rôle via un menu explicite avec explication, puis un snackbar de confirmation.

### E5 · Impossible de réordonner les critères — 🟡 P2 · M
- **Amélioration :** glisser-déposer dans Critères, pour suivre sa propre routine (ex. heure de lever et sommeil en premier le matin).

---

## 8. Accessibilité et thème

### F1 · Contraste insuffisant sur les notes sélectionnées — 🟠 P1 · S
- **Constat :** texte blanc sur les couleurs de [`scoreContainerColor`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/theme/Color.kt#L56-L64) :

| Note | Couleur | Contraste avec le blanc | WCAG AA (4,5:1) |
|---|---|---|---|
| 1 | `#D9534F` | ~4,0:1 | ❌ |
| 2 | `#E07A38` | ~3,0:1 | ❌ |
| 3 | `#D9A226` | **~2,3:1** | ❌ |
| 4 | `#5FA36A` | ~3,0:1 | ❌ |
| 5 | `#2E6B56` | ~6,5:1 | ✅ |

- **Amélioration :** texte foncé (`#1A1D1B`) sur les notes 2, 3 et 4, ou teintes plus sombres (ex. `#9A6B00`, `#B3541A`, `#3E7D4A`).

### F2 · Thème système clair même en mode sombre — 🟡 P2 · S
- **Constat :** [`themes.xml`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/res/values/themes.xml) hérite de `android:Theme.Material.Light.NoActionBar`. Résultat probable : un flash blanc au lancement en mode sombre, et des `DatePickerDialog` / `TimePickerDialog` (anciennes API) clairs, aux couleurs Android par défaut plutôt que vert sauge, donc éblouissants le soir.
- **Amélioration :** thème `DayNight` et `DatePicker` / `TimePicker` de Compose Material 3 (avec saisie au clavier possible).

### F3 · Couleurs fixes en mode sombre — 🟡 P2 · S
- `scoreSoftBackgroundColor` est codé en pastels clairs, donc des puces lumineuses dans le récapitulatif la nuit. Le schéma sombre ne définit pas `outline` ni `outlineVariant`. **Amélioration :** ajouter des variantes sombres.

### F4 · Sémantique et zones de tap — 🟡 P2 · S
- Les boutons de note et Oui/Non sont des `Surface.clickable` sans `Role.RadioButton` ni `selectableGroup()`. Le lien « Critères » de la carte de progression mesure environ 28 dp (< 48 dp). **Amélioration :** `Modifier.selectable(role = Role.RadioButton)` dans un `selectableGroup()`, et `minimumInteractiveComponentSize()`.

### F5 · Aucun retour haptique — 🟢 P3 · S
- **Amélioration :** petite vibration à chaque sélection, et vibration `CONFIRM` à l'enregistrement. La saisie paraît plus rapide et plus satisfaisante.

---

## 9. Fluidité perçue

### G1 · Base SQLite et CSV écrits sur le thread d'affichage — 🟡 P2 · M
- Chaque enregistrement ou changement de suivi réécrit **tout le CSV** ([JournalRepository.kt](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/data/JournalRepository.kt#L121-L124)) et `reloadAll` relit toutes les entrées, de façon synchrone. Les micro-blocages augmentent avec l'historique. **Amélioration :** `Dispatchers.IO`, et réécriture du CSV groupée en arrière-plan.

### G2 · Deux analyses complètes relancées à chaque modification — 🟡 P2 · S
- `reloadAll` appelle `refreshRegressionAnalysis`, soit 2 appels à `analyze` quand les corrections de biais sont actives. Modifier 5 critères dans l'écran Critères = 10 calculs complets. **Amélioration :** attendre 1 à 2 s d'inactivité et ne calculer que si l'onglet Analyse est visible.

### G3 · Calculs refaits à chaque recomposition — 🟡 P2 · S
- `textSuggestionsByCriterion`, `requiredCriteria` (filtre + mélange), `correlations` (appelé 3 fois), `csvText` sont des *getters* de [`JournalUiState`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L76-L155). **Chaque lettre tapée dans la note libre** recalcule les suggestions sur tout l'historique. **Amélioration :** calculer ces valeurs dans le ViewModel quand les données changent.

### H1 · Séparateur CSV non mémorisé — 🟡 P2 · S
- [`setDelimiter`](file:///C:/Users/sigw3/Documents/journal-ai/app/src/main/kotlin/com/journal/bienetre/ui/JournalViewModel.kt#L513) ne sauvegarde rien. Les utilisateurs d'Excel FR doivent choisir « ; » à chaque lancement, et le CSV interne est réécrit avec « , » au démarrage. **Amélioration :** enregistrer ce choix (et l'option `_meta`) dans les préférences.

### H2 · Pas d'export automatique de sauvegarde — 🟡 P2 · M
- **Amélioration :** export hebdomadaire automatique vers un dossier choisi une seule fois. C'est une sauvegarde sans effort, rassurante (cf. A3/A4).

---

## 10. Rendre la saisie quotidienne plus motivante, rapide et facile

> [!IMPORTANT]
> Le levier n°1 de la régularité n'est pas l'analyse, c'est **le déclencheur (rappel) + une saisie en moins de 10 s + une récompense immédiate**. Aujourd'hui, les trois manquent.

### M1 · Rappel quotidien intelligent — 🟠 P1 · M
- Une notification envoyée **seulement si le jour n'est pas rempli**. L'heure par défaut est **la médiane de `submitMinutesOfDay`** des 14 dernières entrées, une donnée que l'app collecte déjà. L'utilisateur peut la modifier.
- Boutons d'action : **« Remplir (10 s) »** ouvre le mode express, **« Plus tard »** reporte d'1 h.
- Technique : `POST_NOTIFICATIONS` (API 33+) et `WorkManager` / `AlarmManager`.

### M2 · Mode express « une question par écran » — 🟠 P1 · M
- Plein écran, **5 grands boutons de 64 dp** (couleur + emoji), **passage automatique** à la question suivante après chaque tap, barre de progression, et « ← » pour corriger.
- À la fin des critères nécessaires, enregistrement automatique, puis « Ajouter les facultatifs ? (4) » / « Note vocale ? ».
- **Objectif : 5 taps, ≤ 10 s.** C'est l'écran d'arrivée de la notification et du widget.

### M3 · Widget, tuile et raccourci — 🟠 P1 · M–L
- **Widget Glance** : « Comment s'est passée ta journée ? » 😞 🙁 😐 🙂 😄. Un tap enregistre la satisfaction et ouvre le mode express à la question 2. Le widget affiche aussi la série en cours.
- **Raccourci d'app** (appui long sur l'icône) « Remplir aujourd'hui » et **tuile Réglages rapides**.

### M4 · Série bienveillante et calendrier « Year in pixels » — 🟠 P1 · S–M
- « 🔥 12 jours », avec **1 joker par semaine** (un oubli ne casse pas la série, pour ne pas culpabiliser, ce qui compte dans une app de bien-être).
- Calendrier coloré par satisfaction (voir D2) : gratifiant visuellement, et il montre les trous à rattraper.

### M5 · Un vrai moment de clôture après l'enregistrement — 🟠 P1 · S
- Remplacer le snackbar technique par une carte animée avec une vibration `CONFIRM` :
  > ✅ **Journée enregistrée en 14 s** ⚡ · 🔥 Série : 12 jours
  > Aujourd'hui : satisfaction **4** (votre moyenne : 3,4)
  > 💡 *Les jours où vous dormez ≥ 7 h, votre énergie est plus élevée de 0,8 point en moyenne.*
- La phrase du bas vient de `NaturalLanguageInsightEngine`, qui existe déjà : ça fait le lien entre la saisie et ce qu'elle rapporte.

### M6 · Jalons pour débloquer les analyses — 🟡 P2 · S
- Dans l'Analyse quand les données manquent, et sur l'écran du jour : « **Encore 6 journées** pour découvrir vos premiers leviers » + barre de progression, en s'appuyant sur `ReliabilityTier`. Collecter devient un objectif clair.

### M7 · Rattrapage guidé — 🟡 P2 · S
- Bandeau sur l'écran du jour : « Hier n'est pas rempli — **Remplir en 20 s** ». Au-delà de 2 jours manquants : « Version courte (nécessaires seulement) », avec une mention discrète du biais de rappel.

### M8 · Capteurs synchronisés automatiquement — 🟡 P2 · S
- À l'ouverture du jour, remplir automatiquement les champs **vides** depuis Health Connect, UsageStats et la météo (badge « Auto »), au lieu du bouton « Auto-remplir ». Chaque critère objectif rempli ainsi est une question de moins.

### M9 · Échelles plus expressives — 🟡 P2 · S
- Emoji ou visages et couleur par niveau, libellés d'extrémité visibles, boutons de 56 dp. On reconnaît plus vite qu'en lisant « 1 : Très insatisfait ».

### M10 · Tags rapides pour la note libre — 🟡 P2 · M
- Puces proposées à partir des termes fréquents déjà repérés par l'analyse lexicale (« Sport », « Amis », « Travail tard »…). Un tap les ajoute à la note. Avec la dictée (C5), la note libre passe de 30 s à 3 s.

### M11 · Bilan hebdomadaire — 🟢 P3 · M
- Notification le dimanche soir : « Votre semaine : 6/7 jours · meilleure journée : mardi · levier de la semaine : sommeil ».

### M12 · Défis N-of-1 présentés comme des quêtes — 🟢 P3 · S
- Sur l'écran du jour : « Défi 5/14 : pas de caféine après 15 h — [Fait ✓] » en un tap, avec un badge quand le défi est terminé.

> [!WARNING]
> **Compromis avec la rigueur scientifique de l'app.** Le mode express et le passage automatique peuvent augmenter les réponses trop rapides ou uniformes, que l'app détecte elle-même comme *speeding* ou *straightlining*. Pour les utiliser sans fausser les résultats :
> 1. enregistrer `entryMode = express | full | widget` dans `EntryMetadata`, pour que l'audit des biais puisse en tenir compte ;
> 2. ne **jamais** pré-remplir les notes subjectives (seulement les objectives : heures, durées, capteurs) ;
> 3. garder l'ordre anti-biais en option dans les Réglages, figé pendant la saisie.

---

## 11. Feuille de route proposée

| Étape | Contenu | Bénéfice |
|---|---|---|
| **Corrections rapides** | A3, A6, B6, C1, C2 (+ bug de plage), C5, C6, F1, H1, D3, D4, E1 | Plus de pertes silencieuses, −5 à −10 s par jour, textes clairs |
| **Sprint 1 — Fiabilité et vitesse** | A1, A2, A4, A5, B1–B5, B7 | Brouillon toujours sauvegardé, 1ʳᵉ question visible tout de suite, saisie complète ≈ 20 s |
| **Sprint 2 — Régularité** | M1, M4, M5, M6, M7, M8, D1, D2 | Rappel, série, calendrier, récompense immédiate |
| **Sprint 3 — Zéro friction** | M2, M3, M9, M10, E3, B8 | Saisie en ≤ 10 s depuis la notification ou le widget |
| **Finition** | F2–F5, G1–G3, E2, E4, E5, D5, D6, H2, M11, M12 | Confort, mode sombre propre, fluidité sur un long historique |

### Gains estimés

| Indicateur | Aujourd'hui | Après les sprints 1 à 3 |
|---|---|---|
| Gestes pour les critères nécessaires | ~10 (taps + défilements + enregistrer) | **5** |
| Temps de saisie (nécessaires) | 20 à 30 s | **≤ 10 s** |
| Temps de saisie (complète + note) | 40 à 70 s | **≈ 20 s** (dictée et tags) |
| Questions visibles sans défiler | 1 ou 2 | 4 (liste) ou 1 en plein écran (express) |
| Risques de perte de données silencieuse | 5 (A1–A4, A6) | 0 |
| Déclencheur quotidien | aucun | notification + widget |
