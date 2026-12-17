# Contrat WSS — local-signing-v1

L’extension `local-signing-v1` est obligatoire. Une connexion authentifiée sans négociation réussie n’est pas utilisable pour signer. Aucun repli WSS historique n’est effectué. Le parcours NexU HTTP localhost reste indépendant.

## Connexion et découverte

Après `hello` et `authenticated`, le serveur envoie immédiatement :

```json
{"type":"protocol_capabilities_request","correlationId":"uuid","supportedExtensions":["local-signing-v1"]}
```

Le client répond `protocol_capabilities_response`, avec la même corrélation et `extensions`. Sans réponse valide dans les cinq secondes, ou sans l’extension demandée, le web affiche une incompatibilité. La négociation est renouvelée à chaque connexion. Une réponse tardive est ignorée.

Le poste sélectionné est interrogé par `local_modes_request` / `local_modes_response`, sans `sessionId`, avec un délai serveur de dix secondes. La découverte n’ouvre aucune fenêtre et ne demande aucun secret.

```json
{
  "type":"local_modes_response",
  "correlationId":"uuid",
  "inventoryId":"opaque-inventory-id",
  "canAddPkcs12":true,
  "modes":[{"modeId":"opaque-mode-id","kind":"PKCS12","displayName":"Magasin local","availability":"AVAILABLE"}]
}
```

`kind` est extensible ; `PKCS12`, `JKS`, `OPENSC` et `WINDOWSKEYSTORE` sont notamment possibles. `availability` vaut `AVAILABLE`, `REQUIRES_INTERACTION` ou `UNAVAILABLE`. Les références sont propres à l’association. Aucun chemin, fichier ou secret n’est transmis au serveur. Les libellés sont échappés à l’affichage.

## Ajout P12 local

Une action explicite du web déclenche `local_pkcs12_add_request`, avec `correlationId`, `serverTimeEpochMs` et `deadlineEpochMs`, sans `sessionId`. La durée maximale est de 300 secondes. Le client présente le serveur demandeur, ouvre son sélecteur et enregistre localement la référence au fichier. Le mot de passe est demandé lors de l’utilisation du magasin.

La réponse `local_pkcs12_add_response` contient la corrélation et `modeId`. Le serveur relance ensuite la découverte. L’ajout et la signature partagent le verrou du processus client entre toutes les associations.

```json
{"type":"local_pkcs12_add_cancel","correlationId":"cancel-uuid","targetCorrelationId":"add-uuid"}
```

Le client retourne `local_pkcs12_add_cancel_ack` avec les deux corrélations, puis séparément `user_cancel` pour l’opération initiale. À expiration, il envoie `session_expired` sans `sessionId`. Le web notifie aussi l’annulation au mieux lors du départ de page ou de la fermeture de la modale. Les échéances locales restent nécessaires. Une configuration déjà enregistrée n’est pas supprimée par une annulation tardive.

## Gestion des certificats logiciels

Le bouton « Gérer mes certificats logiciels » utilise le poste associé authentifié ayant négocié `local-signing-v1`. La commande contient uniquement :

```json
{"type":"local_keystores_manage_request","correlationId":"uuid"}
```

La réponse `local_keystores_manage_response` reprend le `correlationId` et confirme uniquement l’ouverture de la fenêtre. Le serveur attend cet accusé au maximum dix secondes, sans transmettre de `sessionId`, de chemin, de secret ni de champs temporels. Une réponse d’un autre poste, d’une autre corrélation ou d’un autre type ne termine pas cette attente.

Les réponses `error` utilisent les codes `client.busy`, `mode.unavailable`, `protocol.unsupported` et `client.not_authenticated`. Le bouton est désactivé pendant une signature, un ajout ou une ouverture en attente. Un clic crée une nouvelle corrélation ; une retransmission technique conserve celle de la demande initiale, pour permettre au client de retourner son accusé mémorisé sans rouvrir la fenêtre.

La fermeture de la fenêtre n’est pas signalée. L’action explicite « Actualiser les certificats » relance `local_modes_request` pour récupérer les modifications locales.

## Signature du lot

1. Le web exige le choix du poste et du mode ; aucun démarrage automatique.
2. Le serveur vérifie les droits et fige les fichiers préparés, leurs noms et SHA-256.
3. Il envoie `certificate_request`, avec `sessionId`, `correlationId`, `documents`, les titres existants, `origin`, les champs temporels et `selectedMode: {inventoryId, modeId}`.
4. Le client revalide le mode choisi. Un inventaire ancien est accepté si le mode reste utilisable ; aucun autre mode ne lui est substitué.
5. La fenêtre unique présente le lot et le consentement, puis le déverrouillage et le choix du certificat selon les contraintes du support. Les documents restent consultables.
6. `certificate_response` retourne `certificate`, `certificateChain`, `encryptionAlgorithm` et les identifiants de la demande.
7. Le serveur calcule les données DSS avec ce certificat, en vérifiant que les sources n’ont pas changé.
8. `sign_request` conserve les formats existants de `dataToSign`, `digestAlgo` et `documents`, avec une nouvelle corrélation et une nouvelle échéance.
9. Le client compare strictement les groupes, fichiers, noms, ordres et SHA-256 des deux demandes et conserve le certificat sélectionné.
10. Il calcule toutes les signatures, ferme les connexions au support et libère les secrets, puis envoie `sign_response`.
11. Après l’envoi réussi de `sign_response`, la fenêtre native se ferme ; cette fermeture ne confirme aucun enregistrement. Le serveur finalise les documents pendant que le web affiche la progression, puis transmet `session_result`.

En cas d’échec cryptographique au milieu du lot, aucune valeur partielle n’est transmise. `error` indique `failedIndex` lorsqu’il est connu. `sign_progress` ne permet aucune finalisation anticipée.

Les empreintes portent sur les fichiers préparés, qui peuvent différer des originaux (tampons, conversion, métadonnées). Leur comparaison assure la cohérence des métadonnées entre demandes ; elle ne prouve pas la correspondance avec `dataToSign`. La préparation DSS reste sous la responsabilité du serveur.

## Délais de transport côté serveur

Après réception de `hello`, le traitement d’authentification dispose de 10 secondes, attente dans sa file comprise. Le budget total de réponse est de 15 secondes : en cas de lenteur, saturation ou erreur, le serveur tente `authentication_failed` dans le temps restant. Si le transport empêche cet envoi, la connexion est abandonnée ; aucune livraison ne peut être garantie sur un transport bloqué. Une authentification terminée après expiration ne peut ni enregistrer le poste connecté, ni lancer la négociation. L’attente initiale du `hello` reste limitée à 15 secondes après ouverture WSS.

Les envois sont sérialisés par connexion et bornés à 30 secondes, attente dans la file et attente de sérialisation comprises. Une commande disposant d’un délai plus court utilise son budget restant. L’attente globale de réponse utilise une horloge monotone. Après expiration ou erreur d’envoi, la connexion concernée est rendue inutilisable pour les nouveaux envois et sa fermeture est demandée sans bloquer l’appelant. Aucun rejeu automatique n’est effectué. Les pools d’authentification, d’envoi et de fermeture ont des tailles et des files bornées : un transport ou un appel de stockage non interruptible peut encore immobiliser un worker, mais ne crée pas de threads sans limite. Les résultats serveur restent conservés pour une reconnexion.

## Phases et délais

`workflow_progress` contient `sessionId`, la corrélation de la demande active et une phase parmi `documents_review`, `certificate_selection`, `unlocking`, `ready_to_sign`, `signing`. L’ordre dépend du support. Les notifications ne terminent pas la demande et ne renouvellent pas son délai. Les notifications étrangères, expirées ou reçues après réponse sont ignorées.

Le web utilise le polling HTMX/Thymeleaf existant. Il distingue le déverrouillage de la signature et affiche `preparing` pendant la préparation DSS, puis `finalizing` pendant l’enregistrement. `sign_progress` compte les signatures cryptographiques, pas les fichiers enregistrés.

Les demandes de certificat et de signature ont chacune une durée maximale de 300 secondes. Le décompte client est monotone, à partir de `deadlineEpochMs - serverTimeEpochMs`. La préparation DSS avant `sign_request` doit également tenir dans 300 secondes après réception du certificat ; le client expire indépendamment son attente. Aucun ancien compte à rebours utilisateur n’est affiché pendant cette préparation.

L’attente de `session_result` est de 300 secondes après la signature. Son expiration signifie **résultat serveur inconnu, à vérifier dans le web**, jamais échec certain. Elle ne relance ni signature ni annulation de la finalisation.

## Résultat et reconnexion

```json
{"type":"session_result","sessionId":"session-uuid","correlationId":"result-uuid","status":"SUCCEEDED","finalizedIndexes":[0,1]}
```

Le client répond `session_result_ack` avec les mêmes identifiants. Pour N signatures, les index sont entiers, strictement croissants et compris entre 0 et N−1 :

- `SUCCEEDED` : tous les index ;
- `PARTIALLY_SUCCEEDED` : sous-ensemble non vide et incomplet ;
- `FAILED` ou `CANCELLED` : liste vide.

Les index désignent les finalisations complètes, y compris les mises à jour métier. Un échec après écriture d’un fichier peut laisser une signature enregistrée malgré une finalisation incomplète ; le web doit vérifier l’état réel avant toute nouvelle tentative. La fenêtre native est déjà fermée après l’envoi réussi de `sign_response`. Les résultats, même répétés, sont validés et acquittés en arrière-plan sans la rouvrir ; seul le web présente le résultat métier. Un résultat invalide laisse un état non confirmé.

Le serveur conserve les résultats non acquittés **quinze minutes en mémoire après leur production**, indépendamment de la connexion. Il les renvoie au même appareil après authentification et négociation réussies, avec la même corrélation et le même contenu. Seul un accusé correspondant au poste, à la session et à la corrélation supprime le résultat. Une impossibilité d’envoi ne transforme pas la finalisation en échec.

Le client accepte les résultats tardifs pour les sessions encore retenues, les acquitte sans rouvrir une fenêtre ni remplacer une autre session active. Il ne rejoue jamais spontanément une commande cryptographique. Le web vérifie l’état des documents avant une nouvelle tentative explicite. Ces mécanismes ne survivent pas au redémarrage des processus ; aucune reprise durable n’est promise.

Une rupture WSS pendant la finalisation ne l’interrompt pas. Le départ du navigateur est notifié au mieux ; les délais des deux applications restent indispensables.

## Annulations, erreurs et limites

`cancel_session` porte le `sessionId`. Il est idempotent et ne concerne que cette session. Il empêche les actes cryptographiques suivants, mais ne peut pas retirer une signature exécutée ni interrompre la finalisation engagée. Les réponses tardives ne poursuivent pas un lot abandonné.

`user_cancel` et `session_expired` reprennent la corrélation active. Les erreurs locales récupérables restent traitées localement ; un message `error` est terminal, sauf `command.replay_conflict`, que le serveur ignore sans terminer l’attente légitime.

Les nouveaux codes incluent `protocol.invalid`, `protocol.unsupported`, `session.invalid`, `documents.mismatch`, `mode.unknown`, `mode.unavailable`, `client.busy`, `command.replay_conflict`. Les codes métier existants sont conservés lorsqu’ils conviennent. Aucun secret ni texte technique libre n’est requis.

Les corrélations sont uniques par association, tous types confondus. Même commande en cours : aucune nouvelle exécution. Même commande terminée : réponse mémorisée. Même corrélation avec un contenu différent : conflit sans perturbation de l’opération initiale. L’égalité JSON ignore l’ordre des propriétés, mais conserve les valeurs et l’ordre des tableaux. Les propriétés dupliquées sont interdites.

Le client conserve ses marqueurs et réponses quinze minutes après terminaison, avec un journal borné à 1024 commandes et refus `client.busy` en cas de saturation. Les envois serveur sont sérialisés par connexion. La limite est de 2 Mio de JSON UTF-8 par message complet, Base64 compris, sans découpage applicatif implicite.

## Validation conjointe

Couvrir au minimum : négociation absente/tardive, découverte non interactive, inventaire obsolète, ajout P12 annulé/expiré, PIN avant certificat, support retiré, commandes répétées, échec cryptographique intermédiaire, finalisation partielle, perte de connexion après signature et résultat tardif après reconnexion. Les tests serveur simulent le client ; les supports réels nécessitent une validation commune.
