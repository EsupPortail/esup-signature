# Navigation avec Chrome et Orca

Ce test Linux utilise Google Chrome avec une fenêtre, le vrai moteur Orca et des
touches natives X11. Un scénario vérifie le lien d'évitement, invisible même au focus.
Un autre démarre avec le focus initial de l'application sur le bouton d'insertion :
Maj + Tab atteint « Lire le document » et Entrée ouvre le texte de la page 1.
Les tabulations parcourent les pages et leurs liens, puis « Passer à la signature »
rejoint le bouton d'insertion. Les tests vérifient les messages de parole des
deux pages, l'insertion après lecture, les radios et l'accès à la validation.
Ce parcours est répété depuis une URL sans fragment, puis avec les anciennes
ancres `#es-id-page-text_1` et `#es-id-add-sign-button`, sans nettoyage dans le test.
Les liens internes déplacent le focus sans modifier l'URL. Les anciennes ancres
propres à ce parcours sont retirées au démarrage ; les paramètres de l'URL et
les autres ancres sont conservés. Dans l'application, le focus initial revient
au bouton d'insertion après affichage de la barre d'outils si aucun élément n'a
reçu le focus.
Ce comportement est aussi vérifié séparément avec la méthode réelle du contrôleur.

Depuis le texte d'une page, Échap rejoint directement « Passer à la signature »,
y compris avec Orca actif. Cette aide n'est décrite que sur la première page.
Le lien de retour à la signature et l'aide des radios restent masqués visuellement,
y compris au focus. Le lien « Lire le document » reste également masqué.
Maj + Tab depuis le bouton d'insertion, puis Entrée, redonne le focus au texte
de la première page du PDF. Ce retour est aussi vérifié avec Orca actif.

Les radios restent natifs : les flèches sont vérifiées sans lecteur d'écran.
La fixture rend le vrai groupe Thymeleaf, avec ses cartes, libellés et badges.
Le nom et le niveau sont rattachés au radio ; le libellé visuel n'ajoute aucun
texte à parcourir séparément. L'action de rafraîchissement USB se trouve après
le groupe dans le panneau réel ; Tab quitte les radios pour cette action.
Avec Orca en mode lecture, le test utilise `Inser + A` (touche Orca + A) pour
passer en mode formulaire, puis vérifie qu'une seule flèche change le choix,
y compris en présence d'un choix désactivé. Les flèches haut et bas ne doivent
faire défiler ni la fenêtre ni le PDF. Les radios gardent leur comportement HTML
natif ; aucun rôle `application` n'est ajouté au groupe.
Les touches natives ont une durée de pression de 80 ms afin de laisser
le système traiter le focus avant le relâchement des modificateurs.
Le test attend également la fin des événements d'Orca entre les actions : une
sélection visible dans le navigateur peut précéder sa prise en compte par le
lecteur. Aucune temporisation supplémentaire n'est ajoutée dans l'application.

Un scénario supplémentaire de `SignaturePanelBrowserIT` utilise le panneau complet,
le lien d'évitement du layout et le vrai contrôleur responsive. Il enregistre
les annonces depuis le chargement et vérifie le premier Tab avant
la libération du workspace. Le HTML initial utilise `inert` sur le workspace ;
le panneau et ses préférences ne sont accessibles qu'une fois le chargement fini.
Le contrôle vérifie que le lien reste masqué au focus et que ses annonces
ne contiennent pas « Mémoriser mes choix ».
Aucune capture globale du premier Tab ne remplace l'ordre natif du navigateur.
Le panneau fixe est une région ; seul
le panneau ouvert en fenêtre modale porte le rôle de boîte de dialogue.

Un autre scénario vérifie le placement manuel : le rôle `application` se limite
à la signature sélectionnée, les flèches la déplacent et Échap termine le
placement. Le rôle est alors retiré. Le choix du type et le retour à la lecture
sont également vérifiés. Le passage en mode formulaire utilise la commande
standard d'Orca lorsque nécessaire.

Les modules PDF.js et de navigation sont ceux de l'application ;
le PDF de deux pages est généré par la fixture Playwright.

Prérequis : Chrome, Orca, Python système avec PyGObject/AT-SPI, D-Bus, Xvfb,
xfwm4, xprop, libXtst, fusermount3 et Speech Dispatcher avec eSpeak NG et ALSA.

```sh
python3 src/test/orca/run-session.py mvn '-Dtest=SignKeyboardNavigationBrowserIT#chromeWithOrca*' test
```

Le lanceur accepte aussi une autre commande exécutant ce test JUnit. Il prépare
une session X11/D-Bus, des préférences Orca et un service Speech Dispatcher privés.
Il ne remplace pas l'Orca de la session utilisateur. La synthèse réelle est envoyée
vers le périphérique ALSA `null` ; les messages prononcés sont contrôlés dans
`target/playwright-artifacts/orca/orca.log`. Cela ne remplace pas l'écoute manuelle
pour évaluer la qualité et le rythme des annonces.

Sans ce lanceur (`ES_ORCA_TEST` absent), le test Orca est ignoré et les tests
Playwright classiques restent exécutables sans environnement graphique.

Le lien d'évitement est conservé conformément au critère 12.7 du
[RGAA](https://accessibilite.numerique.gouv.fr/methode/criteres-et-tests/).
Le rôle [`application`](https://www.w3.org/TR/wai-aria-1.2/#application) sert
uniquement à l'interaction avec la signature déplaçable. Le document et les
contrôles de formulaire utilisent la navigation native ; aucun mécanisme de
détection d'Orca n'est ajouté.
