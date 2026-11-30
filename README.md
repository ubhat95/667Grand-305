# Home apps

A small server that runs on your home computer and hosts your home apps, each at its own
address. Right now there is one:

- **Stash** (`/stash/`): remember what you have and where you put it. Both of you add
  things from your iPhones, with photos, and search "where is my passport".

More apps can be added later at their own paths (for example `/recipes/`) on the same
server and port.

## First-time setup (Windows)

You need **Java 21 or newer** (JDK, from https://adoptium.net) and **Git**
(https://git-scm.com/download/win). Maven is not needed: the first start downloads it
automatically (that first start takes a minute or two and needs internet).

1. Open **Command Prompt** and get the code (skip this if you already cloned it):

       cd %USERPROFILE%\git
       git clone https://github.com/ubhat95/667Grand-305.git

   This makes a folder called `667Grand-305`. Make sure you have the latest version:

       cd %USERPROFILE%\git\667Grand-305
       git checkout main
       git pull

2. Look inside `667Grand-305`. You should see the folders `apps` and `host` and the
   files `start.bat`, `stop.bat`, `update.bat`, `README.md` and others. Windows often hides
   the `.bat` ending, so they may show up as just **start**, **stop** and **update**.
3. **Moving from the old Stash folder** (`%USERPROFILE%\Stash`): stop the old app (Ctrl+C
   in its window), then copy its `data` folder to `667Grand-305\apps\stash\data`. On first
   start your items and photos are moved into the new database automatically. You can do
   it from Command Prompt:

       xcopy /E /I %USERPROFILE%\Stash\data %USERPROFILE%\git\667Grand-305\apps\stash\data

   (If you already ran a newer version, don't copy anything: your saved items are moved
   to the right place on their own.)

4. Double-click **start** (`start.bat`). The first time it downloads Maven and the
   libraries, so it takes a minute or two and needs internet. It prints something like:

       Home server is running in the minimized "Home server" window. Stop it with stop.bat.
         On this computer:  http://localhost:8080/
         On your iPhone:    http://192.168.1.23:8080/   (same Wi-Fi)

If Windows asks, allow Java through the firewall on private networks.

## Start, stop, update

| Double-click  | What it does                                                              |
|---------------|---------------------------------------------------------------------------|
| `start.bat`   | builds everything fresh and starts the server in a minimized window      |
| `stop.bat`    | stops the server cleanly, so everything is saved                          |
| `update.bat`  | stops the server, gets the latest version from GitHub, and starts again   |

Every start is a clean build, so there is nothing to delete by hand. Closing the minimized
"Home server" window also stops the server safely.

## Put it on both iPhones (one icon for all apps)

1. On the iPhone (same Wi-Fi), open Safari and go to the address it printed, **without**
   `/stash/` at the end, for example `http://192.168.1.23:8080`.
2. Tap Share, then **Add to Home Screen**. You get one icon called **Home**.
3. Opening it shows your apps. Tap **Stash** to open it, and **‹ Apps** to go back.
   New apps show up in this list on their own, so you only add the icon once.
4. Do the same on the second iPhone. You both see and change the same list.

If you added an older Stash icon before, delete it and use the Home icon instead.

## Your data

Each app keeps its saved data inside its own folder, in `apps\<app>\data`. For Stash:

- `apps\stash\data\db\stash.db`: all your items (a single SQLite database file)
- `apps\stash\data\photos\`: the item photos

To back up, stop the server and copy each app's `data` folder somewhere safe (a USB stick,
OneDrive). Data folders are never uploaded to GitHub, and `git pull` never touches them.

## Using it away from home

Every time Stash loads, it saves a copy of the names, places, amounts and notes on the
phone (not photos). When your computer can't be reached, the app shows a yellow note and
searches that saved copy. Adding and editing come back once you reach the computer again.

## Options

- Different port: `start.bat --port 9090`
- Start automatically: press Win+R, type `shell:startup`, and put a shortcut to `start.bat` there.
- Mac or Linux: use `./start.sh`, `./stop.sh` and `./update.sh`.

## For developers

The code is a Maven project: open the folder in IntelliJ as a Maven project. Folder layout
and the rules every app follows are in [STRUCTURE.md](STRUCTURE.md). Run the tests with
`mvnw test`.
