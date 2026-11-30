# Protocole WebSocket — Kanji Battle

**Version de la spécification :** 1 (projet à valider)

## 1. Objectif

Le protocole permet à deux applications Android développées par des groupes différents de participer à une même battle de kanji à distance. Les deux joueurs reçoivent les mêmes questions (kanji vers mot ou mot vers kanji). Le gagnant est celui qui répond correctement au plus grand nombre de questions. Les résultats ne sont pas conservés en base de données, conformément au TP3.

Le serveur fourni dans le TP est accessible à l'adresse :

`https://websockets-481512577946.europe-west9.run.app/`

Le serveur fournit la création, la liste et la jonction des rooms. Une room contenant déjà deux joueurs n'apparaît plus dans la liste. Chaque application dispose d'un `clientID` et d'un `clientSecret` fournis par l'enseignant.

Cette spécification concerne les messages applicatifs échangés entre les joueurs, et non les commandes de gestion des rooms ou d'authentification du serveur, dont le format n'est pas fourni dans le TP.

> Les structures sont reprises du tableau. Les conventions absentes du tableau sont proposées pour permettre de lire les exemples, mais doivent être validées collectivement avant l'implémentation.

## 2. Rôles

- **Host** : joueur ayant créé la room.
- **Client** : joueur ayant rejoint la room.

Dans le déroulement proposé, le host coordonne la partie, génère les questions, valide les réponses et transmet les scores. Le serveur assure le transport des messages. Les deux joueurs participent au quiz.

## 3. Format commun des messages

Chaque message applicatif est un objet JSON. Exemple :

```json
{
  "version": 1,
  "kind": "ready",
  "payload": {},
  "timestamp": "2026-11-30T10:30:00Z",
  "user": "player2"
}
```

| Champ | Type | Description |
| --- | --- | --- |
| `version` | `int` | Version du protocole applicatif. |
| `kind` | `string` | Type du message. |
| `payload` | `object` | Données propres au type du message. |
| `timestamp` | `time` | Date et heure d'émission du message. |
| `user` | `string` | Identifiant du joueur émetteur. |

Conventions proposées : encodage JSON UTF-8, `version` égale à `1`, dates au format ISO 8601 en UTC (chaînes JSON), noms des champs sensibles à la casse. Les exemples emploient `player1` pour le host et `player2` pour le client. Le type abstrait `time` du tableau doit être normalisé entre les groupes.

## 4. Types de messages (`kind`)

| `kind` | Émetteur proposé | Destinataire | Fonction |
| --- | --- | --- | --- |
| `join` | Client | Host | Annonce l'arrivée du joueur. |
| `joinACK` | Host | Client | Confirme la prise en compte de l'arrivée. |
| `ready` | Client (et éventuellement host) | Autre joueur | Indique que le joueur est prêt. |
| `start_game` | Host | Client | Lance la partie et fixe ses paramètres. |
| `send_question` | Host | Client | Envoie la question à jouer. |
| `submit_answer` | Client | Host | Transmet la réponse du client. |
| `end_question` | Host | Client | Communique la bonne réponse et les scores. |
| `end_game` | Host | Client | Communique le résultat final. |
| `leave` | Host ou client | Autre joueur | Signale le départ du joueur. |

Les types sont issus du tableau. Le sens des échanges est une proposition de déroulement host/client.

## 5. Structure `Question`

| Champ | Type | Description |
| --- | --- | --- |
| `kind` | `enum [word, kanji]` | Nature de la question. |
| `answers` | `list[string]` | Liste des réponses proposées. |
| `enonce` | `string` | Énoncé affiché au joueur. |

Convention proposée : `kanji` signifie que l'énoncé est un kanji et les réponses sont des mots ; `word` signifie que l'énoncé est un mot et les réponses sont des kanji. Le tableau ne précise pas si `kind` désigne l'énoncé ou la réponse attendue.

**Kanji vers mot :**

```json
{
  "kind": "kanji",
  "answers": ["Eau", "Feu", "Arbre", "Montagne"],
  "enonce": "水"
}
```

**Mot vers kanji :**

```json
{
  "kind": "word",
  "answers": ["水", "火", "木", "山"],
  "enonce": "Feu"
}
```

La bonne réponse n'est pas transmise dans `send_question` ; dans le déroulement proposé, le host la conserve jusqu'à `end_question`.

## 6. Détail des messages

Les exemples ci-dessous représentent des messages complets et non uniquement leurs payloads. Ils illustrent une partie de deux questions, avec un niveau `grade` de 1 pris comme exemple.

### 6.1. `join`

Le client annonce son arrivée après avoir rejoint la room via le serveur.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `user` | `string (proposé)` | Identifiant du joueur qui rejoint. |
| `grade` | `int` | Niveau du joueur. |

```json
{
  "version": 1,
  "kind": "join",
  "payload": {
    "user": "player2",
    "grade": 1
  },
  "timestamp": "2026-11-30T10:30:00Z",
  "user": "player2"
}
```

### 6.2. `joinACK`

Le host confirme l'arrivée du client et communique ses informations (interprétation proposée).

| Champ du payload | Type | Description |
| --- | --- | --- |
| `user` | `string (proposé)` | Identifiant du host dans cet exemple. |
| `grade` | `int` | Niveau du host. |

```json
{
  "version": 1,
  "kind": "joinACK",
  "payload": {
    "user": "player1",
    "grade": 1
  },
  "timestamp": "2026-11-30T10:30:01Z",
  "user": "player1"
}
```

### 6.3. `ready`

Le joueur informe l'autre qu'il est prêt à commencer.

Payload non défini sur le tableau : objet vide `{}` proposé.

```json
{
  "version": 1,
  "kind": "ready",
  "payload": {},
  "timestamp": "2026-11-30T10:30:02Z",
  "user": "player2"
}
```

### 6.4. `start_game`

Le host annonce le nombre de questions et le niveau retenu pour la partie.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `amount` | `int` | Nombre total de questions. |
| `grade` | `int` | Niveau de la partie. |

```json
{
  "version": 1,
  "kind": "start_game",
  "payload": {
    "amount": 2,
    "grade": 1
  },
  "timestamp": "2026-11-30T10:30:03Z",
  "user": "player1"
}
```

### 6.5. `send_question`

Le host transmet la question et son numéro. La question peut être affichée dès sa réception : aucun instant de début ni critère de rapidité n’est nécessaire.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `question` | `Question` | Objet défini en section 5. |
| `question_number` | `int` | Numéro de la question, à partir de 0 (de `0` à `amount - 1`). |

```json
{
  "version": 1,
  "kind": "send_question",
  "payload": {
    "question": {
      "kind": "kanji",
      "answers": [
        "Eau",
        "Feu",
        "Arbre",
        "Montagne"
      ],
      "enonce": "水"
    },
    "question_number": 0
  },
  "timestamp": "2026-11-30T10:30:04Z",
  "user": "player1"
}
```

### 6.6. `submit_answer`

Le client envoie la réponse sélectionnée pour la question identifiée par `question_number`. Dans le déroulement proposé, la réponse du host est traitée localement. En principe, le client envoie une seule réponse par question. Si plusieurs réponses sont reçues du même joueur pour la même question, seule la première est prise en compte, même si elle est incorrecte. Toute réponse concernant une question déjà clôturée est ignorée.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `question_number` | `int` | Numéro de la question concernée, identique à celui de `send_question`. |
| `answer` | `string` | Réponse sélectionnée dans question.answers. |

```json
{
  "version": 1,
  "kind": "submit_answer",
  "payload": {
    "question_number": 0,
    "answer": "Eau"
  },
  "timestamp": "2026-11-30T10:30:09Z",
  "user": "player2"
}
```

### 6.7. `end_question`

Le host clôt la question et communique la correction ainsi que les scores cumulés.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `question_number` | `int` | Numéro de la question clôturée, identique à celui de `send_question`. |
| `answer` | `string` | Bonne réponse à la question. |
| `score_host` | `int` | Score cumulé du host. |
| `score_client` | `int` | Score cumulé du client. |

```json
{
  "version": 1,
  "kind": "end_question",
  "payload": {
    "question_number": 0,
    "answer": "Eau",
    "score_host": 0,
    "score_client": 1
  },
  "timestamp": "2026-11-30T10:30:12Z",
  "user": "player1"
}
```

### 6.8. `end_game`

Le host clôt la battle après la dernière question et communique le résultat final.

| Champ du payload | Type | Description |
| --- | --- | --- |
| `winner` | `string` | Gagnant ; identifiant du joueur dans cet exemple. |
| `score_host` | `int` | Score final du host. |
| `score_client` | `int` | Score final du client. |

```json
{
  "version": 1,
  "kind": "end_game",
  "payload": {
    "winner": "player2",
    "score_host": 1,
    "score_client": 2
  },
  "timestamp": "2026-11-30T10:30:30Z",
  "user": "player1"
}
```

### 6.9. `leave`

Un joueur indique qu'il quitte la partie ou la room.

Payload non défini sur le tableau : objet vide `{}` proposé.

```json
{
  "version": 1,
  "kind": "leave",
  "payload": {},
  "timestamp": "2026-11-30T10:30:32Z",
  "user": "player2"
}
```

## 7. Déroulement d'une battle

Ce diagramme représente le flow proposé entre les applications. Le relais des messages par le serveur WebSocket est implicite. Les opérations de gestion des rooms ne sont pas des valeurs de `kind` définies au tableau.

```mermaid
sequenceDiagram
    participant H as Host
    participant S as Serveur WebSocket
    participant C as Client

    H->>S: Création de la room (API serveur)
    C->>S: Jonction de la room (API serveur)
    C->>H: join
    H->>C: joinACK
    C->>H: ready
    H->>C: start_game

    loop question_number de 0 à amount - 1
        H->>C: send_question (question_number)
        Note over H,C: Affichage de la même question
        C->>H: submit_answer (question_number)
        Note over H: Réponse du host traitée localement
        Note over H: Seule la première réponse de chaque joueur compte
        Note over H: 1 bonne réponse = 1 point, sans bonus de rapidité
        H->>C: end_question (question_number)
    end

    H->>C: end_game
    opt Départ du client
        C->>H: leave
    end
```

### Règles de jeu

Le gagnant est celui qui répond correctement au plus grand nombre de questions.

> **Barème : une question vaut un point par joueur.** Une bonne réponse rapporte 1 point, une mauvaise réponse 0 point. Les scores commencent à zéro. La rapidité n'intervient pas dans le calcul du score : les deux joueurs peuvent gagner un point pour la même question.

Chaque joueur répond une seule fois par question. Si plusieurs réponses sont envoyées, seule la première est prise en compte (même si elle est incorrecte). Les questions sont numérotées de `0` à `amount - 1`. Le numéro `question_number` permet de rattacher chaque réponse à sa question et d'ignorer les réponses reçues après sa clôture.

La question se termine lorsque les deux joueurs ont répondu. Une nouvelle question ne commence qu'après `end_question`. `end_game` intervient après le dernier `end_question`. Aucun chronométrage de la rapidité n'est utilisé.

`leave` peut intervenir à tout moment ; le comportement consécutif à un abandon ou à une déconnexion reste à définir.

## 8. Points à valider avant la normalisation

Les éléments suivants ne sont pas fixés explicitement sur le tableau. Les choix illustrés ici ne doivent pas être considérés comme déjà adoptés.

| Sujet | Proposition / question ouverte |
| --- | --- |
| Nommage | Confirmer `amount` (orthographe normalisée dans ce document), `enonce`, `question_number` et la casse exacte de `joinACK`. |
| Temps | ISO 8601 UTC ou timestamp Unix pour le champ commun `timestamp` ? |
| `join` et `joinACK` | `user` est-il un identifiant string, un pseudo ou un objet ? Dans `joinACK`, désigne-t-il le host ou le client ? |
| `grade` | Définir les niveaux autorisés et la méthode de choix du niveau commun. |
| `ready` | Le client seul ou les deux joueurs doivent-ils l'envoyer ? Payload vide ? |
| `leave` | Payload vide ? Distinguer départ volontaire, abandon et déconnexion ? |
| `Question.kind` | `word` / `kanji` désignent-ils l'énoncé ou le type de réponse ? |
| `answers` | Nombre de choix, langue commune des mots, doublons autorisés ou non. |
| Fin de question | Comportement si un joueur ne répond jamais. |
| Égalité | Valeur de `winner` en cas d'égalité (par exemple `"draw"`) ; identifiant ou rôle pour le gagnant ? |
| Erreurs et version | Comportement en cas de JSON invalide, version incompatible ou message inattendu. |

## 9. Sources

- Tableau de standardisation photographié le 30 novembre 2026.
- `TP3.md`, sections « Mode battle », « Mode Battle en remote » et « Interopérabilité et Normalisation ».
