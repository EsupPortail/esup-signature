# Exporteur SEDA

Ce projet Maven est autonome et n'est pas référencé comme module par le `pom.xml` principal.
Son processus Java contient seul SEDALIB, DROID, Xerces et JAXB 2.

## Construction

```shell
mvn package
```

## Exécution

```shell
SEDA_EXPORTER_API_KEY=cle-privee-exporteur \
java -jar target/seda-exporter.jar
```

L'application principale doit utiliser la même valeur que `SEDA_EXPORTER_API_KEY` dans
`global.seda-export-api-key` et viser ce service avec `global.seda-export-url`.

L'application principale envoie le DTO et le document à l'exporteur en une requête
`POST /seda` multipart, puis reçoit directement le SIP. L'exporteur ne rappelle pas
l'application principale.

Au premier export, l'application copie les signatures DROID embarquées dans `./config`.
Ce répertoire de travail est imposé par SEDALIB 2.9.1 et reste local au processus de
l'exporteur.

Le retrait futur de cette fonctionnalité ne nécessite pas de modifier le build principal :
le répertoire `seda-exporter` peut être supprimé indépendamment.
