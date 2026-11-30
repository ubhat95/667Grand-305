# Project structure and rules

This repo is a Maven multi-module project. The **host** module is the shared server and the
Home page. Every **app** is its own module under `apps/`. Follow these rules for every change
and every new app.

## Layout

```
667Grand-305/
├─ README.md               install, run, update (for people using the apps)
├─ STRUCTURE.md            this file (for people changing the code)
├─ pom.xml                 parent build: Java version, library versions, module list
├─ mvnw, mvnw.cmd, .mvn/   Maven wrapper: builds without installing Maven
├─ start / stop / update  .bat (Windows) and .sh (Mac/Linux): run the server
├─ scripts/               helpers used by those scripts
│
├─ host/                   shared server + Home page
│  ├─ pom.xml
│  └─ src/main/
│     ├─ java/home/                  HomeServer, App, Http
│     └─ resources/home/static/      served at /
│        ├─ index.html, manifest.json, sw.js
│        ├─ css/home.css
│        ├─ js/home.js
│        └─ images/                  icon.png, backgrounds
│
└─ apps/
   └─ <id>/                one app (example: stash)
      ├─ pom.xml
      ├─ README.md
      ├─ src/main/java/<id>/                     Java code
      ├─ src/main/resources/
      │  ├─ META-INF/services/home.App           registers the app
      │  └─ <id>/static/                         served at /<id>/
      │     ├─ index.html
      │     ├─ css/<id>.css
      │     ├─ js/<id>.js
      │     └─ images/icon.png                   used on the Home page
      ├─ src/test/java/<id>/                     tests
      └─ data/                                   saved data (never in git)
         ├─ db/<id>.db
         └─ photos/  or  files/
```

## Rules

1. **One app, one module.** Every app lives in `apps/<id>/` and is listed in the parent
   `pom.xml` `<modules>`. The `<id>` is lowercase (`a-z`, digits, `-`) and is used for the
   folder, the Maven artifactId, the Java package, the URL (`/<id>/`) and the resource folder.
2. **Java code** goes only in `src/main/java/<id>/`. One class per responsibility (for
   example: the `App` class that wires things up, a store per kind of data, the HTTP API,
   search). Tests go in `src/test/java/<id>/` and run with `mvnw test`.
3. **Web files** go only in `src/main/resources/<id>/static/`. HTML at the top level, styles
   in `css/`, scripts in `js/`, pictures in `images/`. No inline `<style>`, `style="..."` or
   inline `<script>` code in HTML. Use relative links (`css/stash.css`, `api/items`) so the
   app works at its address. Every app has `images/icon.png` (512×512) for the Home page.
4. **Saved data** goes only in `apps/<id>/data/`, which the server passes to the app as
   `dataDir`. Databases in `data/db/`, uploads in `data/photos/` or `data/files/`. Nothing in
   `data/` is committed. If you change where data is kept, move old data automatically on
   start-up (see `stash.DataMigration`).
5. **Libraries** are declared in `pom.xml` (versions in the parent's
   `<dependencyManagement>`). No jar files in git.
6. **Shared code and assets** go in `host/`. Apps depend on `host` (scope `provided`) and
   never on each other.
7. **The repo root** holds only build files, the start/stop/update scripts, docs and git
   settings. Helpers for those scripts go in `scripts/`.
8. **Every app has a README** that says what it does, lists its API and describes its data.
9. **Offline:** the single service worker is `host/.../static/sw.js` (scope `/`). Apps do not
   register their own. API calls must use a path containing `/api/` so they are never cached.

## Adding an app

1. Copy the shape of `apps/stash/`: `pom.xml` (change artifactId, name, description),
   `README.md`, `src/main/java/<id>/`, `src/main/resources/<id>/static/`.
2. Write a class implementing `home.App` and put its full name in
   `src/main/resources/META-INF/services/home.App`.
3. Add `<module>apps/<id></module>` to the parent `pom.xml`.
4. Run `start.bat`. The app gets a button on the Home page.
