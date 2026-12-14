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

La carte de monitoring de la partition PostgreSQL est facultative. Pour l’activer,
renseignez `monitoring.postgresql-data-path` avec le chemin absolu du répertoire de données,
accessible depuis la JVM. La mesure utilise uniquement les API Java du système de fichiers.
Elle concerne la partition de ce chemin, pas les éventuels tablespaces ou journaux WAL déplacés.
La base doit être déclarée dans `spring.datasource.url` avec `localhost`, une adresse de
boucle locale ou une adresse IP d’une interface locale. Les hôtes distants, les noms DNS
non reconnus et les URL à plusieurs hôtes sont ignorés sans connexion ni résolution DNS.
Sans chemin configuré ou en cas d’échec de mesure, la carte est masquée et la page reste accessible.

Le contrôle de disponibilité SOAP de Sympa utilise `authenticateRemoteAppAndRun` avec
`checkCookie`, sans consulter de liste. L’application de confiance doit autoriser ce
service et fournir `USER_EMAIL` (comme pour `review`). Les résultats du contrôle Sympa,
succès comme échecs, sont conservés pendant 30 secondes à compter du début de la sonde.

# Compilation

Depuis le répertoire contenant `pom.xml`, indiquez explicitement le fichier
`application.yml` qui contient les paramètres de connexion à votre base PostgreSQL :

```bash
mvn clean package \
  -Dspring.config.location=file:/etc/esup-signature/application.yml
```

Remplacez ce chemin par celui de votre configuration. Si vous utilisez le fichier
`src/main/resources/application.yml` du dépôt, lancez :

```bash
mvn clean package \
  -Dspring.config.location=file:./src/main/resources/application.yml
```

**Le packaging nécessite une base PostgreSQL accessible.** Un contrôle de compatibilité
en lecture seule est effectué avant de produire le WAR. Le fichier `application.yml`
doit être désigné explicitement, même si vous utilisez celui du dépôt.

Ce fichier doit contenir les paramètres requis par l’application, notamment
`spring.datasource.url`, `spring.datasource.username` et `spring.datasource.password`
(éventuellement fournis par des variables d’environnement). Les profils nécessaires
peuvent être sélectionnés avec `-Dspring.profiles.active`. Ne placez pas les mots de
passe dans les commandes.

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

Pour omettre ces tests lorsque cela est approprié :

```bash
mvn clean package -DskipTests \
  -Dspring.config.location=file:/etc/esup-signature/application.yml
```

`-DskipTests` désactive les tests, mais le contrôle de compatibilité de la base
reste exécuté et nécessite toujours le fichier de configuration explicite.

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

Les tests Playwright sont exécutés séquentiellement par défaut, dans un seul processus JVM, pour limiter la charge et privilégier la stabilité.

Artefacts utiles après exécution :

 * rapports JUnit/Failsafe : `target/failsafe-reports/`
 * captures, traces et vidéos Playwright en cas d'échec : `target/playwright-artifacts/`
 * index HTML local pour parcourir les échecs téléchargés depuis GitHub : `target/playwright-artifacts/fork-1/index.html`

Convention Maven retenue :

 * tests unitaires / intégration légers : `*Test.java` via Surefire
 * tests navigateur Playwright : `*BrowserIT.java` via Failsafe
 * autres tests d’intégration : `*IT.java` via Failsafe

Audit d’accessibilité RGAA sur les cinq pages principales (Playwright + axe-core, rapports JSON et Markdown) :

```
mvn verify -Djava.io.tmpdir=/opt/esup-signature-test-work/tmp -DskipSurefire=true -DskipDockerCompose=false -Dit.test=PlaywrightBrowserIT#accessibilityAudit+accessibilityReport -Drgaa.audit=true
```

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
