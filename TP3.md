# TP-3

## Mode battle

Dans ce troisième TP, on va réaliser un mode battle.

Il s'agit d'un quiz où des questions identiques sont posées à deux joueurs, chacun de part et d'autre du
téléphone.

Le gagnant est celui qui répond correctement le plus de fois.

Chaque participant a une interface de quiz (la même que celle de la partie quiz), mais chaque interface
est orientée dans le sens du participant. C'est-à-dire la partie basse de l'écran est orientée vers le bas de
l'écran. La partie haute de l'écran est orientée vers le haut de l'écran.

On pourra utiliser `Modifier.rotate(180f)` pour faire pivoter l'interface d'en haut de 180°.

Les résultats de ces battles ne sont pas stockés dans la base de données.

## Mode Battle en remote

J'ai préparé un serveur websocket à l'adresse suivante :

https://websockets-481512577946.europe-west9.run.app/

Pour y accéder, il vous faut un compte :

- clientID : ce sera l'identifiant de votre application
- clientSecret : ce sera votre mot de passe

Envoyez-moi par mail votre clientId, je vous créerai un compte, et vous pourrez vous connecter.

Le service permet de créer une room, lister les rooms et rejoindre une room.

Les rooms qui contiennent déjà 2 participants ne sont pas listées dans la liste des rooms.

### Interopérabilité et Normalisation

Le mode battle en remote doit être interopérable avec les autres projets. Il convient donc
de vous mettre d'accord sur un mode de communication.

Je propose de monter un comité de standardisation durant la séance avec :

- un président chargé de mener les débats et de s'assurer que tout le monde arrive à un consensus
- un rapporteur chargé de partager le flow et le format des messages en fin de session
- un time-keeper chargé de vérifier que tous les points à discuter seront discutés dans le temps imparti
  et que chacun aura pu s'exprimer sur les points à discuter
