# KanaQuiz - かなクイズ
#Faramata Sakho & Doha AMAL 

Application Android d'apprentissage des caractères japonais, développée en binôme dans le cadre du module Android de l'ENSSAT (IAI3, 2026–2027).

KanaQuiz associe consultation des caractères, entraînement par quiz, suivi de progression et duels entre deux joueurs, sur un même téléphone ou à distance.

## Fonctionnalités

### Consultation des caractères

- Trois catégories : hiragana, katakana et kanji.
- Affichage du caractère, de sa transcription en romaji pour les kana, et de ses significations, lectures On/Kun et grade pour les kanji lorsque ces informations sont disponibles.
- Navigation entre les caractères avec indicateur de position.
- Prononciation japonaise via la synthèse vocale Android.

### Quiz individuel

Chaque quiz comporte dix questions à quatre choix, avec une seule réponse correcte proposée.

Pour les hiragana et katakana, le quiz propose de trouver le romaji à partir du caractère, ou l'inverse. Pour les kanji, il propose de trouver la signification ou la lecture à partir du caractère, ou l'inverse.

Le joueur peut sélectionner un grade minimal pour les kanji et activer les indices ou la synthèse vocale. Après chaque réponse, l'application affiche la correction. En fin de quiz, elle présente le score, le pourcentage de réussite et le détail des réponses.

Un quiz peut être abandonné à tout moment après confirmation, sans enregistrer de résultat incomplet.

### Progression

Les résultats des quiz terminés sont conservés localement dans une base Room. L'écran de progression présente l'historique, le taux moyen de réussite, le grade actuel et son évolution.

Le grade de progression varie de 1 à 9. Il est calculé à partir d'une fenêtre glissante de dix quiz au maximum, en donnant davantage de poids aux résultats récents et en tenant compte de la difficulté. Le grade initial est 1 et ne peut évoluer que d'un niveau par quiz, à la hausse comme à la baisse.

### Battle locale

Deux joueurs s'affrontent sur le même téléphone. L'écran est partagé en deux interfaces, dont l'une est tournée de 180° pour permettre aux joueurs de se placer face à face.

Les deux participants répondent aux mêmes questions de kanji : cinq questions caractère vers signification et cinq dans le sens inverse, mélangées aléatoirement.

Deux modes sont disponibles :

1. En mode classique, il n'y a pas de chronomètre et chaque bonne réponse rapporte 1 point. En mode chronométré, le joueur dispose de 10, 15 ou 30 secondes par question, et chaque bonne réponse rapporte entre 100 et 200 points selon la rapidité.

2. En mode chronométré, une barre décroissante indique le temps restant. Le score d'une bonne réponse est calculé par :

```text
points = 100 + floor(100 × temps_restant / durée_totale)
```

Une réponse incorrecte ou une absence de réponse à l'expiration du délai rapporte zéro point. La correction est affichée avant le passage à la question suivante. Le joueur ayant le plus de points gagne ; une égalité est possible.

### Battle distante

Le mode distant permet à deux joueurs de s'affronter via le serveur fourni dans le cadre du projet.

1. S'authentifier avec le Client ID et le secret client fournis par l'enseignant.
2. Créer une salle (room) ou rejoindre une salle disponible.
3. Attendre la connexion de l'adversaire et démarrer le duel.
4. Répondre aux questions synchronisées et consulter le résultat final.

Le joueur hôte génère les questions, valide les réponses et synchronise les scores. Le grade commun est le minimum des grades des deux joueurs et du grade maximal disponible. Les échanges utilisent Socket.IO et des messages applicatifs JSON conformes au protocole implémenté dans `BattleProtocol.kt`.

Le mode chronométré avec bonus de rapidité est réservé à la Battle locale. Les résultats des battles ne sont pas enregistrés dans l'historique des quiz individuels.

## Technologies

- **Kotlin** : langage de développement
- **Jetpack Compose / Material 3** : interface déclarative, thèmes clair et sombre
- **Room 2.8.4 / KSP** : persistance locale et génération du code d'accès aux données
- **Kotlin Coroutines / Flow** : chargement asynchrone, observation des résultats et échanges réseau
- **Kotlinx Serialization JSON** : sérialisation des messages Battle
- **Socket.IO Client 2.1.2 / OkHttp** : communication distante et authentification HTTP
- **Android TextToSpeech** : prononciation japonaise
- **JUnit / Compose UI Test** : tests unitaires et instrumentés
- **Gradle Wrapper 9.6.0** : compilation et gestion des dépendances

## Architecture du projet

Le projet est organisé en un module Android `app`, avec une séparation entre les écrans Compose, la logique métier, la persistance et la communication réseau.

```text
app/src/
  main/
    java/fr/enssat/kanaquiz/fsakho_damal/
      MainActivity.kt          # navigation et écran principal
      Models.kt, Repository.kt # modèles et lecture des données JSON
      QuizModels.kt            # configuration, questions et sessions
      QuizGenerator.kt         # génération des questions
      QuizConfigScreen.kt      # configuration du quiz
      QuizScreen.kt            # quiz et résultats
      QuizDatabase.kt          # base Room et migration
      QuizResult.kt            # entité persistée
      QuizResultDao.kt         # accès aux résultats
      GradeCalculator.kt       # calcul du grade
      QuizStatistics.kt        # agrégation des statistiques
      ProgressScreen.kt        # suivi de progression
      BattleScreen.kt          # sélection et configuration du duel
      BattleEngine.kt          # état, réponses et scores du duel
      LocalBattleScreen.kt     # interface locale à deux joueurs
      RemoteBattleScreen.kt    # connexion, salles et duel distant
      RemoteBattle.kt          # synchronisation hôte/client
      BattleProtocol.kt        # messages et validation du protocole
      BattleRooms.kt           # abstraction du service de salles
      SocketIoBattleRooms.kt   # implémentation réseau
      TtsHelper.kt             # synthèse vocale
      ui/theme/                # couleurs et typographie
    res/raw/                   # données kana et kanji embarquées
  test/                        # tests unitaires JVM
  androidTest/                 # tests instrumentés Android
```

```mermaid
flowchart TD
    UI[Écrans Jetpack Compose] --> Q[QuizGenerator]
    UI --> R[Repository]
    R --> JSON[Ressources JSON]
    UI --> DAO[QuizResultDao]
    DAO --> DB[(Room / SQLite)]
    DAO --> S[QuizStatistics]
    S --> G[GradeCalculator]
    S --> UI
    UI --> TTS[Android TextToSpeech]
    UI --> B[BattleEngine]
    UI --> RB[RemoteBattle]
    RB --> B
    RB --> P[BattleProtocol]
    UI --> BR[BattleRooms]
    BR --> IO[SocketIoBattleRooms]
    IO <--> SERVER[Serveur distant]
```

Le générateur sélectionne aléatoirement les caractères et les distracteurs, élimine les doublons de réponses et écarte les questions inversées ambiguës. Il exige dix questions valides avant de démarrer un quiz.

La base Room est en version 2 et prévoit une migration depuis la version 1. Un identifiant de session unique limite les enregistrements en double. Les résultats fictifs sont exclus des statistiques.

## Installation et lancement

### Prérequis

- Android Studio compatible avec Android Gradle Plugin 9.5.0.
- Android SDK 37 pour la compilation (compileSdk et targetSdk : 37).
- JDK 25 pour le daemon Gradle, conformément à `gradle/gradle-daemon-jvm.properties` ; compatibilité du code Java configurée à 11.
- Émulateur ou téléphone Android API 24 minimum (Android 7.0).
- Connexion Internet pour télécharger les dépendances et utiliser la Battle distante.
- Voix japonaise installée dans le moteur de synthèse vocale Android pour la prononciation.

### Récupération du projet

```bash
git clone https://github.com/fsakho/KanaQuiz.git
cd KanaQuiz
```

Ouvrir le dossier dans Android Studio, attendre la synchronisation Gradle, sélectionner un appareil puis cliquer sur **Run**.

Pour compiler et installer depuis un terminal Linux/macOS :

```bash
./gradlew assembleDebug
./gradlew installDebug
```

L'APK de débogage est généré dans `app/build/outputs/apk/debug/app-debug.apk`. Sous Windows, utiliser `gradlew.bat` à la place de `./gradlew`.

### Configuration réseau

Le serveur du projet est configuré dans `SocketIoBattleRooms.kt` :

`https://websockets-481512577946.europe-west9.run.app/`

Les identifiants sont saisis dans l'application. La consultation, les quiz et la Battle locale ne nécessitent pas de connexion à ce serveur.

## Tests

```bash
# Tests unitaires JVM
./gradlew testDebugUnitTest

# Tests instrumentés (appareil ou émulateur connecté)
./gradlew connectedDebugAndroidTest
```

- `RepositoryTest` : lecture des kana et kanji, validité des caractères et des lectures
- `QuizGeneratorTest` : dix questions non ambiguës pour les modes et types de questions
- `GradeCalculatorTest` : progression, pondération temporelle et exclusion des résultats fictifs
- `BattleTest` : réponses indépendantes, codec JSON, synchronisation simulée et gestion des abandons
- `QuizProgressTest` : parcours de quiz et persistance/progression sur Android
- `LocalBattleTest` : interaction des deux joueurs dans la Battle locale
Les tests de synchronisation simulée ne remplacent pas un essai distant sur deux appareils avec le serveur réel. Le mode chronométré et la sortie anticipée du quiz doivent également être vérifiés lors des essais fonctionnels.

## Documentation complémentaire

- [TP3 - consignes du mode Battle](TP3.md)
- [Spécification du protocole WebSocket](WEBSOCKET_PROTOCOL_v3.md) - document de travail décrivant le protocole applicatif version 1 et les conventions d'interopérabilité.

## Sources des données

Les données japonaises sont embarquées dans `app/src/main/res/raw/` : `kana_data.json` et `kanji_jouyou.json`.

Source de données créditée dans le projet : [davidluzgouveia/kanji-data](https://github.com/davidluzgouveia/kanji-data). Les conditions de licence et d'attribution des données d'origine restent applicables.

## Auteurs

Projet réalisé en binôme à l'ENSSAT, dans le cadre du module Android, IAI3, année universitaire 2026–2027.

- Farmata SAKHO
- Doha AMAL
