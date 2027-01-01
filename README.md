# Journal Bien-Être (Android 11+)

Une application Android native (Kotlin + Jetpack Compose / Material 3) conçue comme une interface quotidienne fluide et apaisante pour suivre votre bien-être, alimenter un **fichier CSV propre**, et découvrir automatiquement les **facteurs les plus influents** et vos **archétypes de journée idéale**.

---

## Installer facilement l'application sur Android (Android 11 et supérieur)

1. Téléchargez directement l'APK signé prêt à installer :
   👉 **[releases/journal-bien-etre-android11+.apk](releases/journal-bien-etre-android11+.apk)**
2. Ouvrez le fichier `.apk` sur votre téléphone (**Android 11 / API 30 minimum**).
3. Si Android le demande, autorisez l'installation depuis cette source (*« Autoriser depuis cette source »*) puis appuyez sur **Installer**.

---

## Fonctionnalités principales

### 1. Saisie quotidienne unique, multi-formats & collecte passive (`Journal`)
- **Une unique entrée par date** (`YYYY-MM-DD`, garantie en base SQLite v4) avec navigation `<` / `>` ou sélection par calendrier, et possibilité de modifier ou supprimer l'entrée.
- Chaque critère est configuré en **Nécessaire**, **Facultatif** ou **Non suivi**, et classé par **couche causale éditable** (**Levier**, **Médiateur** ou **Cible**).
- **6 formats de critères pris en charge** (35 critères pré-configurés et création de critères personnalisés avec inférence automatique du rôle causal) :
  - **Note sur 5**, **Oui / Non**, **Heure (`HH:mm`)**, **Durée (`h / min`)**, **Nombre** avec unité, et **Texte** avec suggestions automatiques.
- **Collecte passive 100 % locale (zéro friction)** : `UsageStatsManager` (temps d'écran réel & proxy nocturne), **Health Connect** sur Android 14+ (sommeil, pas, sport, fréquence cardiaque au repos) et météo/ensoleillement local optionnel (Open-Meteo).

### 2. Modélisation causale, asymétrique, multi-jours & Labo N-of-1 (`Analyse`)
L'application embarque un moteur statistique déterministe rapide (100 % local, hors-ligne) pensé pour des historiques allant de **quelques dizaines à plusieurs centaines d'entrées** :
- **Séparation Causes (Leviers) / États internes (Médiateurs)** : isole les leviers actionnables pour éviter le biais de sur-contrôle et décompose la part d'effet passant par chaque ressenti (*analyse de médiation*).
- **Matrice 2×2 asymétrique Garde-fous vs Catalyseurs** : régressions logistiques L2 parallèles sur le plancher ($P(\text{mauvais jour})$) et le plafond ($P(\text{jour d'exception})$).
- **Seuils à charnière & Synergies conditionnelles** : splines linéaires par morceaux (effets falaise / plateau), courbes en cloche (*sweet spots*) et criblage des interactions $z_A \times z_B$ sur les résidus.
- **Dynamiques multi-jours & Arbitrages** : dette cumulée sur 3 jours, irrégularité circadienne (*social jetlag*) et détection de coûts cachés le jour même ou à $J+1$.
- **Journées Surprises & Notes libres** : analyse lexicale locale pondérée par les résidus pour découvrir les activités manquantes dans `commentaire` et créer un critère suivi en 1 tap.
- **Simulateur contrefactuel « Sauver ma journée » & Expériences N-of-1** : recommandations du jour prenant en compte le contexte figé d'hier/nuit, et défis randomisés de 14 jours évalués par **test de permutation exact**.

### 3. Mesure implicite & correction des biais (`Audit des Biais`)
Pour approcher une méthode scientifique rigoureuse sans alourdir l'usage quotidien, l'application collecte passivement des **paradata de soumission** et exécute 8 diagnostics :
- **Biais de rappel & rétro-saisie groupée** : mesure du délai après fin de nuit (`J+1 04h00`) avec pondération de fraîcheur mnésique, et exclusion des paires consécutives rétro-saisies à `< 15 min` d'intervalle des effets décalés `J-1 → J`.
- **Satisficing (*speeding* & *straightlining*)** : temps actif par critère et variance intra-journée ; pondération réduite des entrées mécaniques uniformes.
- **Biais circadien d'heure de saisie** : contrôle statistique de l'heure de remplissage (dépliage circulaire) si l'humeur varie selon l'heure du submit.
- **Effet de halo global (Harman)** & **Protocole anti-biais d'ordre** activable en 1 tap (critères objectifs en premier + ordre rotatif quotidien des échelles `/5`).
- **Omission MNAR & sélection informative** : repérage des écarts autour des jours manquants et ajout d'indicateurs binaires de non-réponse (Rosenbaum & Rubin) lorsque le fait de remplir un critère facultatif dépend du niveau de bien-être.
- **Facteurs de confusion & causalité inverse** : comparaison `r brut → β corrigé` et test d'asymétrie croisée `J-1`.

### 4. Export & Import CSV (`CSV`)
- Génération automatique d'un fichier CSV tabulaire trié par date croissante, avec choix du séparateur **Virgule (`,`)** ou **Point-virgule (`;`)** pour Excel FR.
- **Enregistrer** (via le sélecteur Android), **Partager** (`FileProvider`), **Copier**, **Importer un CSV** et un générateur intégré de **90 journées de démonstration**.

---

## Compiler le projet localement

Prérequis : **JDK 17+** et **Android SDK (API 36 / Build-Tools 36)**.

```bash
# Exécuter tous les tests unitaires JVM
./gradlew testDebugUnitTest

# Compiler l'APK Release (minSdk 30 / Android 11+, R8 activé)
./gradlew assembleRelease
```

L'APK généré se trouve dans `app/build/outputs/apk/release/app-release.apk`.  
Pour signer avec votre propre clé de production, créez un fichier `keystore.properties` (ignoré par Git) à la racine :

```properties
storeFile=keystore/release.p12
storePassword=...
keyAlias=journal-release
keyPassword=...
```

---

## Licence

Distribué sous licence [MIT](LICENSE).
