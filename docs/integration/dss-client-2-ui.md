# Parcours local-signing-v1

Le navigateur pilote le choix du poste et du mode disponible. La découverte et l’ajout P12 utilisent des fragments HTMX/Thymeleaf. Aucun fichier P12 ni secret ne transite par le serveur.

Le client ouvre une fenêtre unique, compacte et redimensionnable, sans bandeau de navigation par étapes. Elle conserve initialement les informations et protections existantes : provenance issue de l’association, groupes documentaires, empreintes complètes sélectionnables et copiables, certificat, consentement, PIN ou mot de passe, erreurs et tentatives restantes lorsqu’elles sont connues. Les documents restent consultables pendant les interactions suivantes.

La modale web garde les mêmes dimensions depuis le choix du mode jusqu’au résultat. Elle ne présente pas de bandeau numéroté « Contrôle / Certificat / Signature » : seuls l’état courant, les délais et la progression réelle sont actualisés. Le choix du mode reste intégré au panneau, sans sélection de poste visible lorsqu’un seul client est connecté. Chaque ouverture réinitialise la position avant affichage, sans translation d’entrée. Sur ordinateur, la modale compacte reste centrée pendant le choix du dispositif, puis glisse à gauche au lancement du parcours local. Le premier état de finalisation reçu par HTMX recentre la modale sans attendre le résultat serveur : il suit la réponse cryptographique après laquelle le client ferme sa fenêtre. La réussite, l’annulation, l’erreur et le retour au choix la recentrent également. La transition est désactivée si la réduction des animations est demandée. Les consignes et la progression occupent le bloc supérieur ; les empreintes sont regroupées dessous dans une liste à hauteur limitée avec défilement, sans répéter la consigne.

La fenêtre native ne doit pas conserver une navigation « Suivant / Retour » entre des pages de contrôle, de certificat et de secret. Le consentement explicite au lot reste obligatoire ; il est recueilli dans la vue unique où sont aussi présentés le certificat et la saisie locale du secret, selon les contraintes du support. Une validation documentaire qui ouvre ensuite l’ancien assistant ne satisfait pas ce parcours. Ce comportement relève de l’interface d’esup-dss-client et ne peut pas être obtenu en modifiant seulement les messages WSS ou le web.

Le contenu évolue selon le support : contrôle du lot, déverrouillage, sélection du certificat, préparation DSS côté serveur, signature puis finalisation serveur. Les étapes techniques ne doivent pas être supprimées. Les phases réelles sont transmises au web selon [le contrat WSS](dss-client-2-wss.md).

Après calcul de tout le lot, les connexions au support et les secrets sont libérés avant l’envoi de `sign_response`. Après l’envoi réussi de `sign_response`, la fenêtre native se ferme sans annoncer de succès. Le web affiche seul la finalisation et son résultat. Le client valide et acquitte `session_result` en arrière-plan, sans réouverture native.

Après déconnexion ou dépassement du délai de résultat, présenter un résultat inconnu à vérifier dans le web, sans relancer la signature. Le nettoyage libère le verrou même si cette information reste visible. Un résultat tardif valide ne rouvre pas une fenêtre et ne remplace jamais l’interface d’une autre session.

Conserver le compte à rebours uniquement pour la demande interactive active, sans remise à zéro lors du changement de phase. Ne pas afficher le compte à rebours d’une ancienne demande pendant les attentes serveur. Respecter les préférences de réduction des animations et préserver le focus ainsi que la sélection des empreintes lors des mises à jour.

Vérifier sur chaque système la fermeture des sélecteurs natifs lors d’une annulation, expiration ou déconnexion. Les appels matériels engagés peuvent ne pas être interruptibles ; ils ne doivent pas poursuivre un lot abandonné.

## Correction à réaliser côté esup-dss-client : supprimer réellement l’assistant

### Constat vérifié dans les sources du client

Les messages `local-signing-v1` sont en place, mais la présentation WSS réutilise encore un parcours séquentiel :

- Dans `DssClientWebSocketService`, le traitement de `certificate_request` appelle `confirmSignature(...)`, attend sa réponse, passe à `DssClientSigningStep.CERTIFICATE`, puis appelle `api.getCertificate(request)`.
- `StandaloneUIDisplay.confirmDssClientSignature(...)` construit un écran documentaire avec un bouton issu de `DssClientSigningStep.CONFIRMATION.getButtonLabel()`.
- Les valeurs `CONFIRMATION` et `CERTIFICATE` de cet enum utilisent toujours `button.next`.
- `useLocalSigningPresentation(...)` masque le bandeau numéroté, mais `showPanel(...)` continue de remplacer le contenu central par les panneaux des opérations. Après la confirmation documentaire, les documents sont déplacés à gauche.

Cela explique le bouton « Suivant » de la capture. Masquer un bandeau, conserver un seul `Stage` ou renommer ce bouton ne suffit pas à supprimer l’assistant.

### Comportement demandé pour le mode WSS

Réutiliser les mécanismes techniques existants, mais présenter une seule vue de session persistante. Le parcours local hors WSS garde son fonctionnement actuel.

1. À `certificate_request`, ouvrir cette vue avec la provenance de l’association, tous les documents et leurs empreintes. Présenter directement la zone du mode imposé par le web. Aucun premier écran de contrôle avec « Suivant ».
2. Si le certificat ne peut être lu sans secret, présenter dans cette même vue la saisie et une action « Déverrouiller ». Cette action ne vaut pas autorisation de signer. Si le certificat est accessible sans secret, l’afficher directement.
3. Afficher la sélection du certificat lorsqu’elle est nécessaire, puis ses informations. Envoyer `certificate_response` après sa sélection effective. Garder la vue et les documents en place pendant la préparation serveur.
4. À `sign_request`, vérifier le lot, la session et le certificat selon le contrat existant. Présenter une action explicite « Signer ce lot » dans cette même vue. Elle n’est disponible que lorsque les données et le certificat sont prêts. Cette action recueille le consentement au lot et au certificat affichés ; ne lancer aucune signature avant ce consentement.
5. Demander le PIN ou le mot de passe dans la zone locale si le support l’impose encore. Si le support a déjà été déverrouillé, réutiliser sa connexion lorsque le pilote le permet. Les erreurs et tentatives restantes restent dans cette vue, sans ouverture d’une nouvelle page.
6. Après l’action de signature, afficher la progression réelle et bloquer toute nouvelle validation. Fermer le support et libérer les secrets avant `sign_response`, fermer la fenêtre native une fois l’envoi réussi, puis attendre et acquitter `session_result` en arrière-plan.

Les actions « Déverrouiller », « Sélectionner le certificat » ou « Signer ce lot » correspondent à des besoins techniques ou au consentement. Elles ne doivent pas naviguer entre des pages. Aucun bouton « Suivant » ou « Retour » de l’assistant dans ce parcours WSS.

Conserver intégralement les garanties existantes : autorisation limitée au lot présenté et au certificat choisi, comparaison stricte du lot, échéances non renouvelées par une interaction, annulations idempotentes, exclusion entre associations, aucune reprise automatique, résultats inconnus/tardifs et absence de transmission de signatures cryptographiques partielles. Aucun changement de message WSS n’est nécessaire pour cette correction d’interface.

### Critères d’acceptation à transmettre avec le correctif

- Tester la vraie vue JavaFX du parcours WSS, pas seulement la présence des ressources et le masquage du bandeau.
- Vérifier l’absence de « Suivant / Retour » et de navigation entre panneaux de contrôle, de certificat et de secret.
- Vérifier que le conteneur de session et la liste documentaire restent les mêmes pendant tout le parcours ; seules les zones utiles changent d’état. La sélection et la copie des empreintes restent possibles.
- Couvrir un P12 nécessitant un mot de passe avant le certificat, un certificat accessible sans déverrouillage préalable, plusieurs certificats et un lot de plusieurs signatures.
- Vérifier qu’aucune signature n’est exécutée avant le consentement explicite et qu’un double clic n’exécute pas deux signatures.
- Couvrir PIN incorrect, tentatives connues, support retiré, expiration, annulation pendant le déverrouillage, déconnexion et résultat serveur tardif.
- Vérifier l’absence de régression du parcours local hors WSS.
- Fournir des captures de la vue initiale, du déverrouillage, du certificat prêt et de la finalisation. Vérifier également l’exécutable réellement lancé et ses ressources compilées.
