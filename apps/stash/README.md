# Stash

Remember what you have and where you put it. Lives at `http://your-computer:8080/stash/`.

```
stash/
  app.properties        tells the server to start stash.StashApp
  src/stash/            server code: storage (SQLite), search, API
  web/                  the phone app: index.html, icon.png
  data/                 your items and photos (not in git)
    stash.db
    photos/
```

## API (under /stash/)

| Request                        | What it does                                         |
|--------------------------------|------------------------------------------------------|
| `GET api/items?q=...`          | list items, or search them                           |
| `POST api/items`               | add (form: name, location, quantity, notes, photo)   |
| `POST api/items/{id}`          | edit                                                 |
| `POST api/items/{id}/delete`   | delete                                               |
| `GET photos/{id}.jpg`          | an item's photo                                      |

## Notes

- Search is simple word matching, done on the server (`StashApp.search`) and on the phone
  (so it works offline). A smarter search can plug into `StashApp.search` later.
- The phone keeps a copy of names, places, amounts and notes (no photos) for offline search.
- Older data is moved in automatically on first start: a `data/items.tsv` from the first
  version (here or in the top-level `data` folder), or `data/stash/` from the top-level folder.
