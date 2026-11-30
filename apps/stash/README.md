# Stash

Remember what you have and where you put it. Served at `/stash/`.

## Folders

```
apps/stash/
├─ pom.xml
├─ src/main/java/stash/
│  ├─ StashApp.java        wires everything up (implements home.App)
│  ├─ StashApi.java        HTTP API (below)
│  ├─ ItemStore.java       items in SQLite
│  ├─ PhotoStore.java      photo files
│  ├─ Search.java          "where is my ..." word matching
│  ├─ Rooms.java           common rooms; splits old free-text places into room + spot
│  ├─ DataMigration.java   moves data saved by older versions
│  └─ Item.java            one item
├─ src/main/resources/
│  ├─ META-INF/services/home.App
│  └─ stash/static/        index.html, css/stash.css, js/stash.js,
│                           images/icon.png, images/bg-stargazer.webp (background)
├─ src/test/java/stash/    SearchTest, StorageTest, RoomsTest
└─ data/                   saved data, not in git
   ├─ db/stash.db
   └─ photos/<item id>.jpg
```

## API (under /stash/)

| Request                        | What it does                                         |
|--------------------------------|------------------------------------------------------|
| `GET api/items?q=...`          | list items, or search them                           |
| `POST api/items`               | add (form: name, room, location, quantity, notes, photo) |
| `POST api/items/{id}`          | edit (only the fields sent)                          |
| `POST api/items/{id}/delete`   | delete                                               |
| `GET photos/{id}.jpg`          | an item's photo                                      |

`photo` is a `data:image/...;base64,...` URL to set a photo, or `remove` to delete it.

## Data

- `items` table in `data/db/stash.db`: id, name, room, location (the spot in the room),
  quantity, notes, has_photo, updated.
- The add/edit form offers a Room dropdown (rooms in use plus common ones, or a new one)
  and a Location dropdown with the spots already used in that room (or a new one).
- Items saved before rooms existed are sorted on start-up: a room named in the place is
  used ("Kitchen drawer" becomes Kitchen / Drawer), otherwise the room is "Unsorted".
- Photos are JPEG files in `data/photos/`, named by item id.
- The phone keeps a copy of names, places, amounts and notes (no photos) so search works
  offline. `js/stash.js` runs the same search as `Search.java`.
- On start-up `DataMigration` moves data from older layouts (an `items.tsv` from the first
  version, `data/stash.db`, or a top-level `data/stash/` folder) into the layout above.

## Next

A smarter search can sit in front of `Search.run` and fall back to it when unavailable.
