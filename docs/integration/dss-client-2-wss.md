# Consignes pour l’agent Esup-DSS-Client 2 — parcours WSS

## Périmètre

Adapter uniquement le protocole WSS de DSS-Client 2. Aucune compatibilité avec une ancienne version de DSS-Client 2 n’est requise. Le parcours NexU HTTP via localhost reste inchangé dans esup-signature.

## Ordre et documents

1. À réception de `certificate_request`, afficher d’abord le contrôle des documents.
2. Après validation explicite du contrôle, afficher le choix du certificat.
3. Envoyer ensuite `certificate_response` avec les champs habituels (`certificate`, `certificateChain`, `encryptionAlgorithm`), en conservant `sessionId` et `correlationId` de la demande.
4. À réception de `sign_request`, vérifier la cohérence avec les documents contrôlés, puis procéder à la signature. Ne pas demander une seconde confirmation documentaire lorsque les informations concordent.

`certificate_request` contient désormais `documents`, avec exactement la même structure que dans `sign_request` : une liste de groupes, un groupe par signature demandée, et un ou plusieurs fichiers par groupe. Exemple :

```json
{
  "type": "certificate_request",
  "sessionId": "session-uuid",
  "correlationId": "certificate-request-uuid",
  "documentName": "contrat.pdf, annexe.pdf",
  "documents": [
    [{"name": "contrat.pdf", "sha256": "64 caractères hexadécimaux"}],
    [{"name": "annexe.pdf", "sha256": "64 caractères hexadécimaux"}]
  ],
  "serverTimeEpochMs": 1800000000000,
  "deadlineEpochMs": 1800000300000
}
```

Les champs d’identification et de titre existants restent présents. Les noms sont des textes à échapper à l’affichage.

Le serveur prépare les fichiers et leurs empreintes **avant** cette demande, et conserve les mêmes copies en mémoire pour calculer les données DSS après réception du certificat. Certains fichiers peuvent avoir été préparés (tampons, métadonnées, conversion PDF/A) : l’empreinte porte sur les octets préparés, pas nécessairement sur le fichier original téléchargé.

Conserver le tableau `documents` de cette session et comparer strictement, à réception de `sign_request`, le nombre de groupes, leur ordre, le nombre et l’ordre des fichiers, leurs noms et leurs SHA-256. Refuser toute divergence, tout document absent ou invalide, ou toute session inattendue ; ne jamais continuer silencieusement. Conserver également les validations cryptographiques et de format déjà présentes dans le client. Les SHA-256 documentaires ne doivent pas être comparés directement à `dataToSign` : ce dernier contient les données cryptographiques produites par DSS.

## Synchronisation des étapes

Le serveur affiche les étapes réelles suivantes :

- `documents_review` : dès l’envoi de `certificate_request` ;
- `certificate_selection` : uniquement après notification du client ;
- `preparing` : après réception du certificat, pendant le calcul DSS, sauf si l’étape 3 a déjà été annoncée par `secret_requested` ;
- `signing` : dès `secret_requested` pour la progression visible, sinon dès l’envoi de `sign_request` ;
- `finalizing` : après réception de `sign_response`, pendant l’enregistrement serveur.

Au passage effectif du contrôle au choix du certificat, envoyer :

```json
{
  "type": "workflow_progress",
  "sessionId": "session-uuid",
  "correlationId": "certificate-request-uuid",
  "phase": "certificate_selection"
}
```

Il s’agit d’une notification, pas d’une réponse à `certificate_request`. Ne pas envoyer `certificate_response` avant que le certificat ait été choisi. Le serveur ne débloque pas son attente sur `workflow_progress`. Les notifications d’une autre session ou d’une autre demande, les retours en arrière et les transitions après échéance sont ignorés.

### Demande du secret PKCS12

Lors de l’ouverture de la saisie du mot de passe PKCS12, avant de répondre à `certificate_request`, le client peut envoyer :

```json
{
  "type": "workflow_progress",
  "sessionId": "session-uuid",
  "correlationId": "certificate-request-uuid",
  "phase": "secret_requested"
}
```

Cette notification fait afficher l’étape 3 avec la phase visible `signing` et les mêmes textes que le parcours PKCS11. Elle est acceptée pendant l’attente de `certificate_response`, depuis `documents_review` ou `certificate_selection` ; le passage préalable par `certificate_selection` est facultatif. Le périphérique authentifié, `sessionId` et `correlationId` doivent correspondre à la requête active, encore en attente et non expirée. L’échéance de `certificate_request` reste inchangée.

La progression visible est distincte de l’état technique du protocole : `secret_requested` ne termine pas l’attente et ne remplace pas `certificate_response`. Après lecture du certificat, le client envoie normalement `certificate_response` avec les identifiants de `certificate_request`. Le serveur prépare alors les données DSS et envoie `sign_request` avec son propre `correlationId` et sa nouvelle échéance. L’étape visible reste à 3 pendant cette préparation ; aucun retour au choix du certificat n’est effectué. La finalisation serveur continue d’utiliser `finalizing`.

Les doublons, les notifications `certificate_selection` après `secret_requested`, les identifiants manquants ou étrangers, et les notifications après réponse, annulation, expiration, déconnexion ou fin de session sont ignorés. Une notification portant sur `sign_request` est également ignorée : cette demande affiche déjà l’étape 3. Le serveur ne demande ni ne transporte le mot de passe dans ces notifications. Le client conserve la connexion PKCS12 ouverte jusqu’à la signature pour éviter une seconde saisie.

Les anciens clients restent compatibles : sans `secret_requested`, le serveur conserve son comportement antérieur et affiche `signing` à l’envoi de `sign_request`. L’interface récupère la progression par le polling HTMX existant, sans nouveau canal ni nouvelle phase à gérer dans le navigateur.

Conserver les messages `sign_progress` existants (`correlationId` de `sign_request`, `completed`, `total`) pour les signatures de lots. `total` correspond au nombre de signatures, pas au nombre de fichiers. Le navigateur affiche les valeurs reçues sans animation simulant des signatures supplémentaires.

Le navigateur actualise uniquement le fragment Thymeleaf des étapes et du compte à rebours par HTMX toutes les secondes. Les documents et le panneau d’accompagnement restent en place. La synchronisation visuelle est donc approximative à cette cadence, sans garantie de simultanéité stricte. La liste documentaire est préservée dans le DOM pour permettre sa sélection et sa copie pendant les actualisations.

## Compte à rebours

Chaque demande serveur (`certificate_request`, puis `sign_request`) contient :

- `serverTimeEpochMs` : heure serveur lors de l’envoi, en millisecondes Unix ;
- `deadlineEpochMs` : échéance absolue de la demande, dans la même unité.

Le serveur applique actuellement un délai de **300 secondes par demande**. Le contrôle des documents et le choix du certificat partagent donc un seul délai de 300 secondes. Les notifications `certificate_selection` et `secret_requested` **ne le réinitialisent pas**.

À réception de `sign_request`, utiliser sa nouvelle échéance pour le délai de signature. Pendant la préparation DSS et l’enregistrement serveur, ne pas afficher de compte à rebours d’attente utilisateur.

Calculer la durée initiale à partir de la différence entre les deux valeurs serveur, puis la décrémenter avec une horloge monotone locale. Ne pas soustraire directement l’heure murale du poste à l’échéance serveur : les horloges peuvent être décalées. La latence réseau peut produire un léger écart avec le navigateur ; l’échéance appliquée par le serveur fait autorité. Afficher des secondes arrondies au supérieur, bornées à zéro. Ne jamais prolonger la demande à partir d’une interaction locale.

À expiration, désactiver la validation et envoyer `session_expired` avec `sessionId` et `correlationId` de la demande en cours. Conserver les traitements existants de `cancel_session`, `user_cancel`, des erreurs et de la déconnexion ; libérer la session et ses documents pour permettre une nouvelle tentative propre.

## Présentation et vérifications côté client

Afficher les groupes et fichiers dans l’ordre reçu, avec numérotation des signatures, nom complet et SHA-256 intégral en minuscules, police monospace, sélectionnable et copiable sans ajout de caractères. Le navigateur regroupe à gauche les documents, le temps restant et trois étapes horizontales (Contrôle, Certificat, Signature). La préparation DSS et l’enregistrement font partie de la troisième étape ; leur détail reste affiché à gauche. Le panneau de droite contient une icône verte, un spinner et un texte d’accompagnement ; la modale devient plein écran sous le breakpoint Bootstrap `lg`. Éviter les retours à la ligne imposés différents entre les deux applications.

Tester au minimum : un document, plusieurs signatures, plusieurs fichiers dans une signature, validation du contrôle avant ouverture du choix de certificat, divergence entre les deux demandes, événements d’une autre session, compte à rebours sans remise à zéro lors du choix du certificat, nouvelle échéance pour la signature, expiration, annulation et nouvelle tentative.

Une validation de bout en bout avec le vrai client adapté reste nécessaire : les tests d’esup-signature utilisent des messages WSS simulés.


## Annulation initiée par le navigateur

La fermeture de la modale et les départs de page (dont le retour historique) notifient le serveur par `POST /nexu-sign/dss-client-cancel`, avec `deviceId`, `preparationId` et le jeton CSRF. Le serveur vérifie le propriétaire de l’appareil et identifie la tentative concernée. Il envoie `cancel_session` et débloque immédiatement l’attente WSS. Une notification arrivée avant le démarrage du POST de signature empêche également cette tentative de démarrer. Les notifications anciennes ne doivent pas annuler une tentative plus récente.

Le traitement d’erreur existant envoie également `cancel_session` lors d’un timeout serveur. L’enregistrement des signatures déjà commencé n’est pas annulable. Les départs de navigateur sont notifiés au mieux, sans garantie face à une fermeture brutale ; les échéances serveur et client restent nécessaires.

Les consignes visuelles validées et le comportement d’annulation attendu côté client sont détaillés dans [dss-client-2-ui.md](dss-client-2-ui.md).
