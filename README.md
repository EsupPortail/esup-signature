![ESUP-SIGNATURE](https://github.com/EsupPortail/esup-signature/raw/master/src/main/resources/static/images/logo-alt.png)

https://www.esup-portail.org/wiki/display/SIGN/

Esup-signature permet gérer les circuits de visa et de signer des documents aux formats CAdES, XAdES, PAdES ou par simple apposition d'une image dans un PDF.

Son objectif est de proposer un module de signature type micro-service permettant à un établissement d’intégrer la signature numérique dans ses services institutionnels.

L’usage commun au niveau des établissements de l’Enseignement Supérieur et de la Recherche des briques que sont shibboleth (fédération d'identités Renater), ldap (supann), TCS (Trusted Certificate Service) de Renater via digicert font d’esup-signature un outil qui peut potentiellement s’adapter aux différents établissements de l’ESR.

La signature électronique s’appuie sur la solution DSS de la Commission Européenne, voir :
https://ec.europa.eu/cefdigital/wiki/display/CEFDIGITAL/DSS+releases

La signature à l’aide d’une clé matérielle est possible à l’aide de l’application Esup-DSS-CLient en lien avec DSS. 
Pour plus d’informations, voir :https://www.esup-portail.org/wiki/display/SIGN/Esup-DSS-Client

# Changelog

Important, sur la page changelog, vous trouverez aussi des détails sur les montées de version : 

https://www.esup-portail.org/wiki/display/SIGN/Change+log

# Prérequis

 * OpenJDK 17
 * Maven 3.5
 * GhostScript
 * PostgreSQL
 
# Installation

https://www.esup-portail.org/wiki/display/SIGN/Installation

# Configuration

La configuration de l’application est réalisée dans le fichier `application.yml` :
https://github.com/EsupPortail/esup-signature/blob/master/src/main/resources/application.yml

Voir : https://www.esup-portail.org/wiki/spaces/SIGN/pages/801570835/Configuration+-+Section+global


Pour choisir la langue des courriels, renseignez `global.default-language` dans `application.yml`.
Les langues disponibles sont `fr` (par défaut), `en` et `es`. La langue du navigateur ne pilote pas les envois.

Les objets et les textes des courriels dans `src/main/resources/i18n/messages*.properties`
acceptent les variables de nommage. Par exemple, pour personnaliser l’objet en français :

```properties
email.alert.subject=Nouvelle demande de signature : [title]
```

Variables disponibles : `[originalFileName]`, `[signedFileName]`, `[fileNameOnly]`,
`[fileExtension]`, `[title]`, `[id]`, `[workflowName]` (ou `[worflowName]`),
`[user.name]`, `[user.eppn]`, `[user.initials]`, `[UUID]`, `[order]`, `[timestamp]`,
`[date-fr]` et `[date-en]`.

Pour les courriels liés à un dossier, les variables utilisateur désignent son créateur.
Les variables de document utilisent la demande concernée ou la première du dossier.
Une valeur absente, par exemple le nom du fichier signé avant signature, est remplacée par une chaîne vide.

# Compilation

```
mvn clean package
```
Maven télécharge et utilise automatiquement la version de Node.js définie par
`node.version` dans `pom.xml`, ainsi que le npm fourni avec cette version. Il installe
les dépendances frontend et prépare les ressources du WAR. Aucune installation de
Node/npm sur le système ni commande supplémentaire n’est nécessaire, y compris
pour compiler dans Docker sur Debian. Node est utilisé uniquement pendant le build.

Pour obtenir uniquement le Node/npm du POM, depuis la racine du projet :

```bash
mvn frontend:install-node-and-npm@install-node-and-npm
target/frontend/node/node --version
```

Le binaire Node se trouve dans `target/frontend/node/node` et le paquet npm dans
`target/frontend/node/node_modules/npm` (chemins utilisables dans IntelliJ).
Après `mvn clean`, cette installation locale est supprimée ; relancer la commande
ci-dessus ou la compilation habituelle pour la recréer.

Le build doit pouvoir accéder à `nodejs.org` et `registry.npmjs.org`, en plus des
dépôts Maven. Les environnements filtrés doivent prévoir les accès, proxies ou
miroirs correspondants. Les commandes de compilation et de déploiement restent
identiques.

Les tests exécutés par défaut pendant `package` sont ceux pilotés par Surefire, `*Test.java`.

Pour les éviter :

```
mvn clean package -DskipTests
```

Pour régénérer la Javadoc depuis la racine du projet avec le JDK 25 :

```bash
mvn -DskipTests -Ddoclint=none javadoc:javadoc
python3 src/main/javadoc/prepare.py target/reports/apidocs
```

La seconde étape installe la recherche native et retire les ressources jQuery/jQuery UI du doclet. Elle est obligatoire avant publication. Pour appliquer cette étape à la documentation versionnée : `python3 src/main/javadoc/prepare.py docs`. Les sources de la recherche sont dans `src/main/javadoc` ; les index, le classement et les liens du doclet sont conservés.

# Tests UI Playwright

Les tests unitaires JavaScript peuvent utiliser le Node installé par Maven après une compilation :

```bash
target/frontend/node/node --test src/test/js/*.test.mjs
```

Ils utilisent les modules sources et des fixtures DOM natives, sans jQuery. La frontière HTMX est isolée dans ces tests Node et refuse tout appel inattendu ; son intégration réelle est vérifiée par Playwright.

Prérequis supplémentaires :

 * docker-compose

Le navigateur Chromium utilisé par Playwright est téléchargé automatiquement au premier lancement.

```
mvn verify -Djava.io.tmpdir=/opt/esup-signature-test-work/tmp -DskipSurefire=true -DskipDockerCompose=false
```

Artefacts utiles après exécution :

 * rapports JUnit/Failsafe : `target/failsafe-reports/`
 * captures, traces et vidéos Playwright en cas d'échec : `target/playwright-artifacts/`
 * index HTML local pour parcourir les échecs téléchargés depuis GitHub : `target/playwright-artifacts/index.html`

Convention Maven retenue :

 * tests unitaires / intégration légers : `*Test.java` via Surefire
 * tests navigateur Playwright : `*BrowserIT.java` via Failsafe
 * autres tests d’intégration : `*IT.java` via Failsafe

Audit d’accessibilité RGAA sur les cinq pages principales (Playwright + axe-core, rapports JSON et Markdown) :

```
mvn verify -Djava.io.tmpdir=/opt/esup-signature-test-work/tmp -DskipSurefire=true -DskipDockerCompose=false -Dit.test=PlaywrightBrowserIT#accessibilityAudit+accessibilityReport -Drgaa.audit=true
```

## Comparaison Chrome Debian / Firefox

Le test couvre trois pages authentifiées à 1440 × 900 et 390 × 900, l’accueil (`/user/`), la liste des dossiers (`/user/signbooks`) et la signature (`/user/signrequests/{id}`). Il réutilise un PDF de test par navigateur pour la liste et la signature, puis supprime le dossier. Le placement du visuel est vérifié à 390 px.

Le test démarre l’application sur le port 7070 et utilise Ghostscript ainsi que les services PostgreSQL, LDAP et CAS du projet. Installer Google Chrome sous Debian. Playwright fournit sa version de Firefox. Attendre que `http://localhost:7080/cas/login` réponde avant de lancer Maven.

```bash
docker compose -p esup-browser-comparison -f src/test/resources/docker-compose.yml up -d
mvn test-compile failsafe:integration-test failsafe:verify -Dit.test=CrossBrowserComparisonIT -Dbrowser.comparison.url=http://localhost:7070
docker compose -p esup-browser-comparison -f src/test/resources/docker-compose.yml down -v
```

Les captures, les mesures et `comparison.tsv` sont dans `target/playwright-artifacts/browser-comparison/authenticated/`. Le seuil de placement est de 16 pixels CSS par coordonnée ou dimension et se règle avec `-Dbrowser.comparison.tolerance`. L’écart autorisé sur les largeurs principales, dont la largeur utile de la zone PDF, est plafonné à 1 px CSS. Le rapport inclut les courses de défilement, la partie rognée du bouton de rotation et les mesures d’un échantillon Lexend.

Pour comparer Firefox sous Windows, régénérer la référence Chrome avec `-Dbrowser.comparison.referenceOnly=true` et copier `chrome-debian.properties`. Sous Windows, démarrer les mêmes services Docker et renseigner `PDF_PATHTOGS` (chemin vers `gswin64c.exe`) et `PDF_PATHTOFONTS` (répertoire des polices).

```powershell
mvn test-compile failsafe:integration-test failsafe:verify "-Dit.test=CrossBrowserComparisonIT" "-Dbrowser.comparison.url=http://localhost:7070" "-Dbrowser.comparison.reference=C:/audit/chrome-debian.properties"
```

Sans affichage graphique, utiliser `-Dbrowser.comparison.headless=true` pour les deux exécutions. Conserver le mode graphique pour examiner les scrollbars.

### Résultats de l’audit Chrome et Firefox sur Debian

- **Signature à 390 px.** Dans Chrome et Firefox sur Debian, le visuel tient dans le PDF, son insertion ne crée aucun défilement horizontal et le bouton de rotation est entièrement visible et accessible au clavier.
- **Largeurs.** Firefox utilise ici des scrollbars superposées. La réserve de 6 px s’active lorsque la scrollbar native ne prend aucune place. L’écart sur les largeurs principales est passé d’environ 5,6 px à 0,4 px sur les trois pages.
- **Polices.** Le même échantillon Lexend Regular à 16 px occupe environ 154,53 px en HTML dans les deux navigateurs. Le canvas mesure 154,53 px dans Chrome et 153,90 px dans Firefox. Les captures de texte HTML montrent aussi une différence de rasterisation. Sur Debian, les variantes `text-rendering` essayées produisent les mêmes pixels dans chaque navigateur. La comparaison conserve les deux mesures de largeur.

# Démarrage

```
mvn spring-boot:run -DskipTests
```

# Esup-DSS-Client

Pour signer à l'aide de certificats sur support cryptographique USB (eIDas) il est necessaire d'installer une application sur le poste client.
Esup-DSS-Client est disponible ici :

https://github.com/EsupPortail/esup-dss-client

# Démonstration

Site de démonstration, s’appuyant sur l’authentification shibboleth via la fédération Renater :

https://esup-signature-demo.univ-rouen.fr

# Licenses

Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0.

### Contrôle des connexions du Tomcat embarqué

Le Tomcat embarqué accepte par défaut uniquement les connexions provenant de la boucle locale
IPv4/IPv6. Une Valve contrôle l’adresse du pair réseau (`getPeerAddr()`, y compris avec AJP)
avant `RemoteIpValve`. Elle ne considère pas les en-têtes HTTP comme une preuve du passage par
un proxy. Les réseaux privés ne sont plus implicitement des proxies de confiance.
Un navigateur local peut toujours joindre `localhost:8080` ; utiliser l’adresse LAN de la
machine ne constitue pas un accès par la boucle locale.

Pour un proxy externe, déclarer l’adresse source effectivement vue par Tomcat (tenir compte du
réseau Docker/Kubernetes et du NAT). Exemple avec un proxy à l’adresse de documentation
`192.0.2.20`, à remplacer par celle du déploiement :

```yaml
server:
  forward-headers-strategy: native
  tomcat:
    remoteip:
      internal-proxies: ''
      trusted-proxies: '192\.0\.2\.20'
```

Les deux listes utilisent les expressions régulières Java de Tomcat. Elles servent à la fois
à admettre les connexions de proxies et à déterminer la confiance dans les en-têtes transférés.
Déclarer uniquement les proxies ; ne pas utiliser de règle universelle ou une plage de clients.
Le proxy doit reconstruire correctement les en-têtes transférés.

Les connexions directes non locales nécessitent une autorisation explicite :

```yaml
security:
  web:
    allow-direct-connections: true
```

Cette option ouvre l’admission réseau, sans supprimer les authentifications ni les restrictions
IP des endpoints. Elle ne rend pas les clients directs fiables pour les en-têtes transférés.
Protéger le port par les règles réseau appropriées. Les stratégies de transfert autres que
`native` sont refusées au démarrage pour éviter une seconde interprétation des en-têtes.

Un refus produit un HTTP 403 et un log ERROR en français si la langue JVM est française, en
anglais sinon. Les messages sont limités globalement à un par minute ; le suivant indique le
nombre de refus regroupés. Le mode direct produit un avertissement au démarrage.

Ces dispositions concernent le serveur embarqué (`java -jar`). Pour un WAR déployé dans un
Tomcat externe, l’administrateur du conteneur doit assurer les restrictions de connexion et la
configuration des Valves ; la factory Spring Boot du serveur embarqué ne le configure pas.
Voir la [documentation de RemoteIpValve](https://tomcat.apache.org/tomcat-11.0-doc/api/org/apache/catalina/valves/RemoteIpValve.html).

### Migration vers V2

Pour migrer vers V2, il est obligatoire de passer préalablement par la version **1.37.35 ou une version 1.37 ultérieure**.
