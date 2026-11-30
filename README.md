# Home apps

A small server that runs on your home computer and hosts your home apps, each at its own
address. Right now there is one:

- **Stash** (`/stash/`): remember what you have and where you put it. Both of you add
  things from your iPhones, with photos, and search "where is my passport".

More apps can be added later at their own paths (for example `/recipes/`) on the same
server and port.

## First-time setup (Windows)

1. Install **Java 21 or newer** (the JDK) from https://adoptium.net if you don't have it.
2. Install **Git** from https://git-scm.com/download/win if you don't have it.
3. Open **Command Prompt** and download the app into your user folder:

       cd %USERPROFILE%
       git clone https://github.com/ubhat95/667Grand-305.git HomeApps

4. **Moving from the old Stash folder?** Stop the old app (Ctrl+C in its window), then copy
   its whole `data` folder into the new `HomeApps` folder. On first start your items and
   photos are moved into the new database automatically.
5. Double-click **`run.bat`** in the `HomeApps` folder. It prints something like:

       Stash  (42 items saved)
         On this computer:  http://localhost:8080/stash/
         On your iPhone:    http://192.168.1.23:8080/stash/   (same Wi-Fi)

Leave that window open while you use the app. Ctrl+C (or closing the window) stops it.
If Windows asks, allow Java through the firewall on private networks.

## Put Stash on both iPhones

1. On the iPhone (same Wi-Fi), open Safari and go to the `/stash/` address it printed.
2. Tap Share, then **Add to Home Screen**. It opens like an app called Stash.
3. Do the same on the second iPhone. You both see and change the same list.

If you had the old Stash icon (the address without `/stash/`), delete it and add the new one.
The old icon still opens, but shows a list of apps first.

## Getting updates

When there is a new version, stop the app (Ctrl+C), then in Command Prompt:

    cd %USERPROFILE%\HomeApps
    git pull

and double-click `run.bat` again. Your data is never touched by updates.

## Your data

Everything is in the `data` folder inside `HomeApps`:

- `data\stash\stash.db`: all your items (a single SQLite database file)
- `data\stash\photos\`: the item photos

To back up, stop the app and copy the `data` folder somewhere safe (a USB stick, OneDrive).
The `data` folder is never uploaded to GitHub.

## Using it away from home

Every time Stash loads, it saves a copy of the names, places, amounts and notes on the
phone (not photos). When your computer can't be reached, the app shows a yellow note and
searches that saved copy. Adding and editing come back once you reach the computer again.

## Options

- Different port: `run.bat --port 9090`
- Data somewhere else: `run.bat --data D:\Backup\data`
- Start automatically: press Win+R, type `shell:startup`, and put a shortcut to `run.bat` there.
- Mac or Linux: run `./run.sh` instead of `run.bat`.

## For developers

- `src/HomeServer.java`: the server, the start page, and shared helpers. Apps are listed in `main()`.
- `src/StashApp.java`: Stash's storage (SQLite via `lib/sqlite-jdbc-*.jar`), search and API.
- `web/stash/`: Stash's phone app (page, offline service worker, icon).

To add an app: write a class implementing `HomeServer.App`, put its web files in
`web/<path>/`, and add it to the list in `HomeServer.main()`. Use relative links in the
web files so the app works under its path.

Search is simple word matching, done both on the server (`StashApp.search`) and on the
phone (so it works offline). A smarter search can plug into `StashApp.search` later and
fall back to the simple one.
