# Consignes à transmettre à l’agent DSS-Client 2

Le design d’esup-signature est validé. Harmoniser maintenant la fenêtre DSS-Client avec cette présentation, sans modifier le parcours NexU localhost.

## Présentation

- Conserver une fenêtre compacte, redimensionnable, adaptée à un placement à côté du navigateur. Éviter la très grande zone vide sous les documents visible dans la capture actuelle : dimensionner la fenêtre selon le contenu et limiter sa hauteur à l’écran, avec défilement pour les lots.
- Présenter en haut trois étapes sur une même ligne : **1. Contrôle**, **2. Certificat**, **3. Signature**. Utiliser une pastille numérotée bleue et un libellé bleu pour l’étape active, des pastilles et des libellés gris pour les autres.
- Placer le temps restant juste sous ces étapes, aligné à gauche. Libellé : « Temps restant pour cette demande : … s ». Ne pas repousser cette information dans le pied de fenêtre.
- Utiliser des panneaux aux coins arrondis, des bordures fines gris clair, un fond gris très léger et des cartes de documents blanches. Reprendre la typographie, les espacements et la hiérarchie visuelle du navigateur avec les composants et les styles déjà disponibles dans le client, sans nouvelle dépendance.
- Afficher un titre clair selon l’étape : « Contrôle des documents », « Choix du certificat », puis « Signature en cours ». Éviter le titre générique « Confirmer la signature électronique » lors du contrôle.
- Présenter chaque signature dans une carte, avec « Signature 1 », « Signature 2 », etc., puis les fichiers dans l’ordre reçu. Afficher le nom du fichier en gras et son empreinte en dessous.
- Afficher les SHA-256 dans des **champs texte d’une ligne, en lecture seule**, police monospace, sélectionnables et copiables. Conserver intégralement les 64 caractères hexadécimaux en minuscules, sans espaces ajoutés, sans troncature par des points de suspension et sans découpage imposé. Prévoir un défilement horizontal du champ si nécessaire. Ne pas réinitialiser la sélection ou le focus lors du rafraîchissement du compte à rebours.
- Afficher les totaux de signatures et de fichiers en texte secondaire. Présenter la provenance en information discrète, sans la confondre avec une vérification indépendante des empreintes.
- Garder les boutons « Annuler » et « Suivant » dans un pied de fenêtre compact. Au contrôle, « Suivant » valide explicitement le contrôle avant d’ouvrir le choix du certificat.
- Pour les attentes, reprendre visuellement le spinner habituel d’esup-signature (`es-spinner`, défini dans `src/main/resources/static/css/overrides.css`), et non le spinner Bootstrap `spinner-border`. Adapter cette animation aux composants du client ; respecter la préférence de réduction des animations si elle est disponible. Ne pas recréer le spinner à chaque tick du compte à rebours.

La vue du client peut rester sur une seule colonne : le navigateur fournit déjà les deux panneaux égaux. Le but est de rapprocher les champs documentaires et la progression des deux applications, sans doubler une grande zone de communication dans la fenêtre du client.

## Ordre et synchronisation

Appliquer le contrat de [dss-client-2-wss.md](dss-client-2-wss.md) :

1. `certificate_request.documents` fournit les documents préparés avant le choix du certificat.
2. Après validation du contrôle, envoyer `workflow_progress` avec `phase: "certificate_selection"`, `sessionId` et le `correlationId` de `certificate_request`.
3. Envoyer `certificate_response` après le choix du certificat.
4. À réception de `sign_request`, vérifier strictement que les groupes, fichiers, noms, ordres et SHA-256 correspondent à ceux contrôlés. Refuser toute divergence.
5. Signer et conserver les notifications `sign_progress` existantes.

La préparation DSS et l’enregistrement côté serveur sont inclus dans la troisième étape visuelle, « Signature ». Le navigateur affiche leur détail dans le panneau gauche. Le panneau droit du navigateur est uniquement un accompagnement statique avec icône verte, texte explicatif et spinner.

Utiliser `serverTimeEpochMs` et `deadlineEpochMs` pour le compte à rebours. Le contrôle et le choix du certificat partagent la même échéance ; le passage au certificat ne la réinitialise pas. `sign_request` apporte une nouvelle échéance. Ne pas dépendre de l’heure murale du poste pour calculer la durée restante.

## Annulation serveur : indispensable

Esup-signature envoie ce message lorsque l’utilisateur annule depuis le navigateur ou lorsque le serveur interrompt la tentative, notamment après un timeout :

```json
{
  "type": "cancel_session",
  "sessionId": "session-uuid"
}
```

Le client doit :

- traiter ce message pendant le contrôle, le choix du certificat, l’attente du PIN et la signature ;
- fermer la vue et les dialogues de cette session, arrêter le compte à rebours et les tâches encore annulables, vider les données temporaires de session et revenir à l’état disponible ;
- empêcher le lancement de nouvelles signatures du lot annulé ; si un appel au périphérique est déjà engagé et non interruptible, ignorer sa réponse tardive pour cette session et ne pas poursuivre le lot ;
- accepter le message plusieurs fois sans erreur, y compris si sa propre échéance a déjà expiré ou si la session est déjà terminée ;
- ignorer une annulation visant une autre session, notamment une session plus ancienne ;
- ne pas attendre un nouvel échange pour fermer sa vue. Un éventuel `user_cancel` en réponse peut reprendre la corrélation de la demande en cours, mais le serveur n’attend pas cet accusé pour débloquer son traitement.

Le navigateur notifie le serveur à la fermeture de la modale, au clic de retour dans le parcours, ainsi que sur `popstate`, `pagehide` et `beforeunload`, avec un envoi `sendBeacon` et un secours `fetch keepalive`. Ces notifications de départ restent un meilleur effort : le client doit conserver son propre timeout et le serveur sa propre échéance. Elles ne constituent pas une garantie en cas d’arrêt brutal du navigateur ou de perte réseau.

Une annulation ne peut pas retirer une signature déjà exécutée ni revenir sur l’enregistrement commencé côté serveur.

## Validation attendue

Tester : contrôle puis certificat ; trois étapes et échéance commune ; comparaison et copie d’une empreinte sans perte de sélection ; un document et des lots ; petites fenêtres ; annulation depuis les deux applications ; retour navigateur ; timeout serveur et timeout client ; annulation répétée ; réponse tardive ; nouvelle tentative après annulation ; annulation d’une ancienne session pendant une nouvelle.

Renvoyer des captures du contrôle, du choix du certificat et de la signature pour valider l’harmonisation visuelle.
