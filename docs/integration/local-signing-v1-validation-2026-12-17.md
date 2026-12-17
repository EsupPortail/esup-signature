# Validation local-signing-v1 — 17 décembre 2026

## Périmètre et conclusion

Le code des deux interfaces web utilise le même fragment, `NexuProcessUi` et l’endpoint `/nexu-sign/dss-client-sign`. Le résultat serveur est produit après les finalisations métier, indépendamment de la fermeture native et de son ACK. Le client examiné ferme désormais sa fenêtre après l’envoi réussi de `sign_response`, libère le support avant cet envoi et traite les résultats en arrière-plan.

La validation automatisée est positive avec les réserves indiquées ci-dessous. **La validation complète sur le poste réel, avec les deux interfaces et un lot de trois signatures, n’a pas été réalisée pendant cette intervention.** Aucun horodatage de test n’est présenté comme une trace de production. Les traces du 16 décembre concernent l’ancien comportement et ne valident pas ce nouveau contrat.

## Vérifications réellement exécutées

- 95 tests ciblés esup-signature réussis, aucun ignoré : service de signature, registre WSS, négociation et conservation des résultats, handler WSS, contrôleur, découverte/sélection et affichage navigateur, documents et progression HTMX.
- 29 tests JavaScript ciblés réussis : navigation, fin du parcours, distinction FAILED/PARTIALLY_SUCCEEDED/CANCELLED et résultat inconnu, préservation des messages utilisateur.
- 78 tests côté client exécutés en lecture seule sous Xvfb : 77 réussites et un échec de `expirationUsesCurrentCorrelationAndAllowsRetry`. Ce test réussit ensuite isolément. L’exécution groupée reste donc signalée comme instable, sans correction du client.
- Un scénario supplémentaire temporaire, dérivé de `LocalSigningViewTest`, réussit avec **trois signatures, un vrai P12 éphémère à certificat unique, une saisie et un clic explicite**, transport WSS simulé et attente serveur simulée de 1,5 seconde. Aucune source du client n’a été modifiée. Les fichiers temporaires ont été supprimés après extraction des résultats.

Les tests serveur et navigateur ont été exécutés via un lanceur JUnit ciblé après compilation des sources concernées ; il ne s’agit pas d’une validation Maven complète.

Les tests web couvrent la page autonome et la modale pour la restauration du dispositif et les états terminaux. Le test de soumission maintient la réponse HTTP en attente avec trois signatures et vérifie que le web reste actif sans annoncer de succès, puis termine seulement après la réponse serveur. Les tests HTMX vérifient les compteurs métier et une progression inférieure à 100 % pendant la finalisation. Le test serveur bloque la première finalisation d’un lot de trois et vérifie qu’aucun résultat de succès n’est publié avant sa libération.

## Chronologie du scénario natif automatisé

Horaires UTC du 17 décembre 2026. Identifiants de test : `sessionId=session`, corrélation de signature `sign`, corrélation de résultat `result`. Ils ne désignent pas une session réelle du poste.

| Événement | Horodatage UTC |
| --- | --- |
| `sign_response` observé par le transport simulé | 07:58:00.504142657 |
| Fenêtre native observée cachée par `Stage.isShowing() == false` | 07:58:00.533857250 |
| Fin de l’attente de finalisation simulée | 07:58:02.035416493 |
| Injection de `session_result`, SUCCEEDED, `[0,1,2]` | 07:58:02.035815423 |
| `session_result_ack` observé par le transport simulé | 07:58:02.044244780 |

Le test ne déduit pas la fermeture de la réception de `sign_response` : il vérifie la visibilité JavaFX après achèvement de l’envoi. La fenêtre reste cachée pendant l’attente serveur. Le même résultat est envoyé une seconde fois : deux ACK sont observés au total, un seul `sign_response`, aucune nouvelle signature ni réouverture.

## Résultats, déconnexion et absence d’ACK

- SUCCEEDED : tous les index sont finalisés ; le succès web intervient après la réponse HTTP de finalisation.
- PARTIALLY_SUCCEEDED : seul le sous-ensemble complètement finalisé est retourné. Le web annonce le succès partiel et demande de vérifier les documents ; la relance directe est masquée.
- FAILED : aucun index complètement finalisé ; le web prévient de l’échec et invite à vérifier l’état réel. Une écriture suivie d’une erreur métier peut exister même sans index finalisé.
- CANCELLED : annulation explicite, sans affirmation générale selon laquelle aucun fichier n’aurait été enregistré. Une annulation reçue après signature cryptographique ne retire pas les signatures déjà calculées et ne doit pas annuler rétroactivement les finalisations.
- Réponse HTTP perdue : résultat inconnu, consultation de la demande/du rapport et absence de relance automatique ou de relance directe proposée.
- Perte WSS après `sign_response` : les tests client couvrent l’attente en arrière-plan, les résultats tardifs et leur acquittement ; les tests serveur couvrent la conservation après déconnexion et le rejeu après négociation.
- Absence d’ACK : aucune attente d’ACK dans la finalisation métier. Les résultats restent retenus quinze minutes en mémoire et peuvent être rejoués après reconnexion ; aucun rollback ni nouvelle signature n’en découle. Cette conservation ne survit pas à un redémarrage du serveur.

Ces points sont vérifiés par des tests de composants complémentaires, pas par un unique essai réseau de bout en bout avec matériel réel.

## Corrections appliquées côté web/serveur

1. La réponse HTTP d’erreur existante expose `signatureStatus` et `finalizedIndexes` issus du même résultat que le WSS, sans nouveau message WSS. Ces champs d’exception transitoires n’affectent aucun schéma, format de configuration ni modèle persisté ; aucune migration nécessaire.
2. Le web distingue échec, succès partiel, annulation et résultat inconnu ; il conserve les messages métier utiles et invite à consulter l’état réel avant de réessayer.
3. Le parcours WSS n’appelle plus `Nexu.error`, qui pouvait signaler tout le lot comme échoué via l’ancien endpoint `/nexu-sign/error`, notamment après un succès partiel ou une réponse réseau perdue. Seul le traitement serveur de finalisation met à jour le rapport métier.
4. Les tests, fixtures et traductions FR/EN/ES sont adaptés. La fixture de la page autonome déclare UTF-8 et charge les styles Bootstrap nécessaires pour vérifier réellement les actions masquées. Les tests de progression utilisent désormais `data-finalization-percent`, source de la progression, et ne supposent plus une valeur ARIA immobile pendant l’animation.
5. La documentation du contrat distingue la fermeture native après envoi et le résultat métier ultérieur.

## Vérifications manuelles encore nécessaires

Sur /nexu-sign/start **et** dans la modale, signer trois demandes avec un P12 à certificat unique et observer séparément la fenêtre native et la progression web. Relever les identifiants de session/corrélation et les cinq horodatages du tableau avec une finalisation réellement assez lente. Vérifier visuellement une saisie/un clic, aucune annonce prématurée et aucune réouverture après un résultat répété.

Compléter avec une interruption réseau réelle après `sign_response`, une finalisation partielle/échouée contrôlée et un ACK perdu, puis vérifier les documents et le rapport. Ces essais ne doivent pas relancer une signature sur les documents déjà enregistrés. Aucun secret ne doit figurer dans les traces.

Les sondes temporaires du débogueur ont été retirées. Aucun changement de source n’a été effectué dans esup-dss-client. Les changements préexistants sur l’internationalisation dans esup-signature ont été conservés.
