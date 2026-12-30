![ESUP-SIGNATURE](https://github.com/EsupPortail/esup-signature/raw/master/src/main/resources/static/images/logo-alt.png)


Esup-signature permet gérer les circuits de visa et de signer des documents aux formats CAdES, XAdES, PAdES ou par simple apposition d’une image dans un PDF : https://www.esup-portail.org/wiki/display/SIGN/


Son objectif est de proposer un module de signature type micro-service permettant à un établissement d’intégrer la signature numérique dans ses services institutionnels.

L’usage commun au niveau des établissements de l’Enseignement Supérieur et de la Recherche des briques que sont shibboleth (fédération d’identités Renater), ldap (supann), TCS (Trusted Certificate Service) de Renater via digicert font d’esup-signature un outil qui peut potentiellement s’adapter aux différents établissements de l’ESR.

La signature électronique s’appuie sur la solution DSS de la Commission Européenne :
https://ec.europa.eu/digital-building-blocks/sites/spaces/DIGITAL/pages/467109107/Digital+Signature+Service+-+DSS

La signature à l’aide d’une clé matérielle nécessite l’installation, sur le poste client, de l’application Esup-DSS-CLient : https://www.esup-portail.org/wiki/display/SIGN/Esup-DSS-Client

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

# Compilation et tests

Depuis la racine du projet :

```bash
mvn clean package
```

Node.js et les dépendances frontend sont installés automatiquement par Maven.
Le packaging ne nécessite pas de connexion PostgreSQL.

Au démarrage, PostgreSQL doit être accessible et la base doit déjà exister.
Flyway initialise le schéma lors d’une première installation. Pour une base existante,
un contrôle de compatibilité est exécuté avant les migrations.

Pour vérifier une base existante avant une migration, il est conseillé d'activer le profil `migration-precheck` lors du packaging :

```bash
mvn clean package -Pmigration-precheck \
  -Dspring.config.location=file:/etc/esup-signature/application.yml
```

Le diagnostic est en lecture seule et bloque le packaging en cas
d’incompatibilité, sans démarrer l’application ni appliquer les migrations.
Adaptez le chemin au fichier de configuration de la base à vérifier, qui doit être
accessible.

Les tests Java `*Test.java` sont exécutés pendant `package`. Les tests d’intégration,
dont Playwright, sont exécutés pendant `verify` via Failsafe.

Pour compiler sans exécuter les tests :

```bash
mvn clean package -DskipTests
```

Tests JavaScript :

```bash
target/frontend/node/node --test src/test/js/*.test.mjs
```

Tests Playwright (Docker Compose requis ; Chromium est téléchargé automatiquement) :

```bash
mvn verify -Djava.io.tmpdir=/opt/esup-signature-test-work/tmp -DskipSurefire=true -DskipDockerCompose=false
```

Les rapports sont disponibles dans `target/failsafe-reports/` et les captures,
traces et vidéos d’échec dans `target/playwright-artifacts/`.

# Démarrage

```
mvn spring-boot:run -DskipTests
```

# Esup-DSS-Client

Pour signer à l’aide de certificats sur support cryptographique USB (eIDas) il est necessaire d’installer une application sur le poste client.
Esup-DSS-Client est disponible ici :

https://github.com/EsupPortail/esup-dss-client

# Démonstration

Site de démonstration, s’appuyant sur l’authentification shibboleth via la fédération Renater :

https://esup-signature-demo.univ-rouen.fr

# Licenses

Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except in compliance with the License. You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0.
