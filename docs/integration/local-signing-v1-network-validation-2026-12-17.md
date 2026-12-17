# Vérification réseau local-signing-v1 — 17 décembre 2026

Aucun changement du client, du protocole ou de la configuration Apache. Après relance de l’application par l’utilisateur, vérification sur le serveur et le proxy réellement en fonctionnement.

## Ping/Pong observés sur le réseau

Le virtual host Apache `dsi-7.univ-rouen.fr:80` route `/dss-client/ws` vers `ws://127.0.0.1:8080/dss-client/ws`, avant la règle HTTP générale. Le `Timeout` Apache global est de 300 secondes.

Le 17 décembre 2026 à 14:19:18 UTC, une sonde WebSocket a obtenu HTTP 101 en direct puis à travers Apache. Elle a envoyé trois trames Ping masquées avec des charges binaires de 0, 16 et 125 octets ; les six réponses étaient des Pong non masqués, au contenu strictement identique.

| Chemin | 0 octet | 16 octets | 125 octets |
| --- | ---: | ---: | ---: |
| Direct, 127.0.0.1:8080 | 9,41 ms | 0,15 ms | 0,30 ms |
| Proxy, dsi-7.univ-rouen.fr:80 | 0,29 ms | 0,23 ms | 0,20 ms |

Ces sondes n’ont envoyé aucun `hello` et n’ont donc pas ouvert de session authentifiée. Elles valident le passage réel des trames de contrôle, pas le maintien d’une association pendant plusieurs intervalles de heartbeat. Le port 443 refuse la connexion : aucune validation WSS/TLS n’est revendiquée.

## association_pending : code et tests

Le serveur envoie `association_pending`, puis demande une fermeture de politique 1008. Le test serveur existant `validPendingHelloReceivesPendingStatusAndCloses` est réussi dans le dernier rapport ciblé ; il n’a pas été réexécuté pour cette vérification réseau.

Le code client annule le délai d’authentification, conserve `pendingApproval`, affiche `WAITING_APPROVAL`, puis conserve cet état à la fermeture. Il planifie une reconnexion avec une base de 10 secondes et une gigue de 0,5 à 1,5, soit 5 à 15 secondes. Il ne supprime pas l’association sur ce chemin.

Cinq tests ont été exécutés sous Xvfb avec les classes actuelles du client et des transports simulés :

- Réception d’`association_pending`, fermeture 1008, conservation de `WAITING_APPROVAL` et planification de reconnexion, sans appel de signature.
- Annulation du délai d’authentification après `authenticated` ou `association_pending`, et neutralisation d’un ancien timer.
- Passage de l’attente d’approbation à `CONNECTED` après `authenticated`.
- Déconnexion sans Pong et annulation du délai après un Pong identique.
- Ignorance d’un ancien Pong ou timer appartenant à une autre connexion.

Résultat : cinq tests réussis, aucun échec. Le premier scénario a été ajouté uniquement à une copie de test dans un répertoire temporaire, sans modification de `/opt/src/esup-dss-client` ; les quatre autres sont des méthodes du test client existant. Les fichiers temporaires ont été supprimés après vérification. Il ne s’agit pas d’une association réelle approuvée par un humain.

## Validation manuelle restante

- Sur l’entrée HTTPS de déploiement, vérifier l’upgrade WSS, le certificat TLS et les mêmes Ping/Pong.
- Maintenir une association authentifiée pendant plusieurs cycles de 30 secondes, notamment pendant une saisie locale longue, pour contrôler les délais du proxy et la réception des Pong en moins de 15 secondes.
- Créer une association réellement en attente, attendre au-delà de 15 secondes, l’approuver dans le web et constater la reconnexion, la négociation et l’état connecté, sans fenêtre intempestive.
- Couper effectivement le réseau après `sign_response` pendant une finalisation lente : vérifier la progression web, les documents enregistrés, le résultat renvoyé après reconnexion et son ACK, sans nouvelle signature ni réouverture native.
- Confirmer sur le poste réel le lot de trois signatures, le P12 à certificat unique, la fermeture native avant la fin de finalisation et les résultats affichés dans les deux interfaces web.
