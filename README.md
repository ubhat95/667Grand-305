# Stash: home inventory

Remember what you have and where you put it. One small Java program runs on your
home computer and keeps the list. Both of you open it on your iPhones, add things,
edit them, add photos, and search "where is my passport".

## 1. Start it on your home computer

1. Install Java 21 if you don't have it: https://adoptium.net (pick the installer for your system).
2. Put this `home-inventory` folder anywhere (for example your Documents folder).
3. Open Terminal (Mac) or Command Prompt (Windows) in that folder and run:

       java InventoryApp.java

4. It prints something like:

       On your iPhone:    http://192.168.1.23:8080   (same Wi-Fi)

Leave that window open while you use the app. Ctrl+C stops it.
Your data is saved in the `data` folder next to it (`items.tsv` and `photos/`).
Back that folder up now and then.

## 2. Put it on both iPhones

1. On the iPhone (on the same Wi-Fi), open Safari and go to the address it printed.
2. Tap Share, then **Add to Home Screen**. It now opens like an app called Stash.
3. Do the same on the second iPhone. You both see and change the same list.

If the iPhone can't connect, allow Java through your computer's firewall when it asks
(or in its firewall settings), and check both are on the same Wi-Fi.

## 3. Using it away from home

Every time the app loads the list, it saves a copy of the names, places, amounts and
notes on the phone (photos are not saved, to keep it small). When your computer can't
be reached, the app shows a yellow note and searches that saved copy. Adding and
editing come back once you reach the computer again.

**Recommended: Tailscale** (free) makes this work much better. It lets your phones reach
the home computer from anywhere, so you can add and edit while out too, and it gives the
app a secure https address, which iPhones need before they will open the app with no
connection at all.

1. Install Tailscale on the home computer and both iPhones, signed in to the same account
   (or share the computer with the second person from the Tailscale admin page).
2. On the computer, with Stash running, run:

       tailscale serve --bg 8080

3. It prints an address like `https://your-computer.tail1234.ts.net`. Open that on each
   iPhone in Safari and Add to Home Screen again (use this one instead of the 192.168 one).

Without Tailscale, the plain Wi-Fi address still works at home, and the saved list still
shows if you open the app while it is already loaded, but iPhone may refuse to open it
from scratch with no connection.

## Options

- Different port: `java -Dport=9090 InventoryApp.java`
- Data somewhere else: `java -DdataDir=/path/to/folder InventoryApp.java`
- Start it automatically: add the command above to your computer's login items / startup apps.
