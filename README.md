# Home apps

A small server that runs on your home computer and hosts your home apps, each at its own
address. Right now there is one:

- **Stash** (`/stash/`): remember what you have and where you put it. Both of you add
  things from your iPhones, with photos, and search "where is my passport".

More apps can be added later at their own paths (for example `/recipes/`) on the same
server and port.

## First-time setup (Windows)

You need **Java 21 or newer** (JDK, from https://adoptium.net) and **Git**
(https://git-scm.com/download/win).

1. Open **Command Prompt** and get the code (skip this if you already cloned it):

       cd %USERPROFILE%\git
       git clone https://github.com/ubhat95/667Grand-305.git

   This makes a folder called `667Grand-305`. Make sure you have the latest version:

       cd %USERPROFILE%\git\667Grand-305
       git checkout main
       git pull

2. Look inside `667Grand-305`. You should see the folders `lib`, `src`, `web` and the
   files `README.md`, `run.bat` and `run.sh`. Windows often hides the `.bat` ending, so
   `run.bat` may show up as just **run** (type "Windows Batch File").
3. **Moving from the old Stash folder** (`%USERPROFILE%\Stash`): stop the old app (Ctrl+C
   in its window), then copy its `data` folder to `667Grand-305\apps\stash\data`. On first
   start your items and photos are moved into the new database automatically. You can do
   it from Command Prompt:

       xcopy /E /I %USERPROFILE%\Stash\data %USERPROFILE%\git\667Grand-305\apps\stash\data

   (If you already ran the newer version and have a `667Grand-305\data\stash` folder,
   don't copy anything: it is moved into `apps\stash\data` on its own.)

4. Start it: double-click **run** (`run.bat`), or in Command Prompt inside the folder type
   `run.bat`. It prints something like (use the address without `/stash/` on your phone):

       Stash  (42 items saved)
         On this computer:  http://localhost:8080/stash/
         On your iPhone:    http://192.168.1.23:8080/stash/   (same Wi-Fi)

Leave that window open while you use the app. Ctrl+C (or closing the window) stops it.
If Windows asks, allow Java through the firewall on private networks.

## Put it on both iPhones (one icon for all apps)

1. On the iPhone (same Wi-Fi), open Safari and go to the address it printed, **without**
   `/stash/` at the end, for example `http://192.168.1.23:8080`.
2. Tap Share, then **Add to Home Screen**. You get one icon called **Home**.
3. Opening it shows your apps. Tap **Stash** to open it, and **‹ Apps** to go back.
   New apps show up in this list on their own, so you only add the icon once.
4. Do the same on the second iPhone. You both see and change the same list.

If you added an older Stash icon before, delete it and use the Home icon instead.

## Getting updates

When there is a new version, stop the app (Ctrl+C), then in Command Prompt:

    cd %USERPROFILE%\git\667Grand-305
    git checkout main
    git pull

and double-click `run.bat` again. Your data is never touched by updates.

## Your data

Each app keeps its saved data inside its own folder, in `apps\<app>\data`. For Stash:

- `apps\stash\data\stash.db`: all your items (a single SQLite database file)
- `apps\stash\data\photos\`: the item photos

To back up, stop the server and copy each app's `data` folder somewhere safe (a USB stick,
OneDrive). Data folders are never uploaded to GitHub, and `git pull` never touches them.

## Using it away from home

Every time Stash loads, it saves a copy of the names, places, amounts and notes on the
phone (not photos). When your computer can't be reached, the app shows a yellow note and
searches that saved copy. Adding and editing come back once you reach the computer again.

## Options

- Different port: `run.bat --port 9090`
- Start automatically: press Win+R, type `shell:startup`, and put a shortcut to `run.bat` there.
- Mac or Linux: run `./run.sh` instead of `run.bat`.

## How the folders are organized

```
667Grand-305/
  run.bat, run.sh       start everything
  lib/                  shared libraries (SQLite driver)
  host/                 the shared server and the Home page
    src/home/           server code (HomeServer.java)
    web/                Home page (index.html), icon, manifest, backgrounds
  apps/
    stash/              Stash: a project of its own
      README.md
      app.properties    which class starts the app
      src/stash/        Java code
      web/              page, icon (add js/, css/, images/ as it grows)
      data/             saved data and photos (not in git)
```

### Adding an app

1. Make a folder `apps/<name>` (lowercase, it becomes the address `/<name>/`).
2. Put Java code in `apps/<name>/src/<name>/` with a class that implements
   `home.HomeServer.App` (see `apps/stash/src/stash/StashApp.java`).
3. Put its pages in `apps/<name>/web/` with an `icon.png`. Use relative links
   (`api/...`, not `/api/...`) so it works under its address.
4. Add `apps/<name>/app.properties` with `class=<name>.<YourClass>`.
5. Run `run.bat`. It builds every app and adds a button for it on the Home page. The one
   offline service worker at `/sw.js` covers it automatically.

Keep the app's saved data in `apps/<name>/data/` (the `appDir` passed to `start`).
