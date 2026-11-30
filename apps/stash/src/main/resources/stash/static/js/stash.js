const $ = id => document.getElementById(id);
const BOX = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linejoin="round"><path d="M3 7.5 12 3l9 4.5v9L12 21l-9-4.5z"/><path d="m3 7.5 9 4.5 9-4.5M12 12v9"/></svg>';
let all = [];          // every item (for room chips and the room/location dropdowns)
let shown = [];        // current results
let place = null;      // selected room chip
let editing = null;    // item being edited, or null for new
let photoData = null;  // data URL of a newly picked photo, or "remove"
let deleteArmed = false;

const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));

async function api(path, opts) {
  const r = await fetch(path, { signal: AbortSignal.timeout ? AbortSignal.timeout(6000) : undefined, ...opts });
  const data = await r.json().catch(() => ({}));
  if (!r.ok) throw new Error(data.error || 'Could not reach the app on your computer. Is it still running?');
  return data;
}

// ---------- Offline cache: names, places, amounts and notes only (no photos) ----------
const CACHE_KEY = 'stash-items-v1';
let offline = false, cachedAt = 0;
function saveCache(items) {
  try { localStorage.setItem(CACHE_KEY, JSON.stringify({ at: Date.now(), items: items.map(({ photo, ...rest }) => rest) })); } catch {}
}
function loadCache() {
  try { const c = JSON.parse(localStorage.getItem(CACHE_KEY)); if (c && Array.isArray(c.items)) { cachedAt = c.at; return c.items; } } catch {}
  return null;
}
function setOffline(v) {
  offline = v;
  const b = $('offline');
  b.hidden = !v;
  if (v) b.textContent = 'Away from home: searching your saved list' + (cachedAt ? ' from ' + new Date(cachedAt).toLocaleString([], { month: 'short', day: 'numeric', hour: 'numeric', minute: '2-digit' }) : '') + '. Adding and editing come back when you can reach your computer.';
  $('add').hidden = v;
}

// ---------- Search (runs on the phone, so it also works offline) ----------
const STOP = new Set('where is are my the a an did i put keep kept do have we our any find of to what about how many much some'.split(' '));
function stem(w) {
  if (w.length > 4 && w.endsWith('ies')) return w.slice(0, -3) + 'y';
  if (w.length > 3 && /(ches|shes|xes|sses)$/.test(w)) return w.slice(0, -2);
  if (w.length > 3 && w.endsWith('s') && !w.endsWith('ss')) return w.slice(0, -1);
  return w;
}
const words = s => String(s || '').toLowerCase().split(/[^\p{L}\p{N}]+/u).filter(Boolean).map(stem);
function score(it, terms) {
  const name = words(it.name), loc = words((it.room || '') + ' ' + it.location), notes = words(it.notes);
  let total = 0;
  for (const t of terms) {
    let s = 0;
    if (name.includes(t)) s = 10;
    else if (name.some(w => w.startsWith(t) || (t.length > 3 && w.includes(t)))) s = 6;
    else if (notes.some(w => w.startsWith(t))) s = 3;
    else if (loc.some(w => w.startsWith(t))) s = 2;
    if (!s) return 0;
    total += s;
  }
  return total;
}
function search(q) {
  const ws = words(q); let terms = ws.filter(w => !STOP.has(w)); if (!terms.length) terms = ws;
  return all.map(i => [i, score(i, terms)]).filter(x => x[1] > 0)
    .sort((a, b) => b[1] - a[1] || b[0].updated - a[0].updated).map(x => x[0]);
}

async function refreshAll() {
  try { all = await api('api/items'); saveCache(all); setOffline(false); }
  catch (e) {
    const c = loadCache();
    if (c) { all = c; setOffline(true); } else { all = []; showToast(e.message); }
  }
  $('count').textContent = all.length === 1 ? '1 thing' : all.length + ' things';
  renderPlaces();
  await runSearch();
}

const roomOf = i => i.room || 'Unsorted';
/** "Bedroom, top drawer" */
const whereText = i => i.room ? `${i.room}, ${i.location}` : i.location;

function renderPlaces() {
  const counts = {};
  all.forEach(i => { const p = roomOf(i); counts[p] = (counts[p] || 0) + 1; });
  const ps = Object.keys(counts).sort((a, b) => counts[b] - counts[a] || a.localeCompare(b));
  $('places').hidden = ps.length < 2;
  $('places').innerHTML = ps.map(p => `<button class="chip${p === place ? ' on' : ''}" data-p="${esc(p)}">${esc(p)} <span class="chip-count">${counts[p]}</span></button>`).join('');
}

$('places').addEventListener('click', e => {
  const b = e.target.closest('.chip'); if (!b) return;
  place = place === b.dataset.p ? null : b.dataset.p;
  renderPlaces(); runSearch();
});

function runSearch() {
  const q = $('q').value.trim();
  $('clear').hidden = !q;
  let res = q ? search(q) : all;
  if (place) res = res.filter(i => roomOf(i) === place);
  shown = res;
  render(q);
}

function render(q) {
  const ans = $('answer');
  if (q) {
    if (shown.length) {
      const t = shown[0];
      const qty = t.quantity ? ` (${esc(t.quantity)})` : '';
      ans.innerHTML = `<div class="answer"><div><div class="q">${esc(q)}</div>
        <div class="a">${esc(t.name)}${qty} is in <span class="where">${esc(roomOf(t))}</span>, ${esc(t.location)}</div>
        ${t.notes ? `<div class="q note">${esc(t.notes)}</div>` : ''}</div>
        ${t.photo && !offline ? `<img class="zoomable" src="${esc(t.photo)}" alt="Photo of ${esc(t.name)}" data-id="${esc(t.id)}">` : ''}</div>`;
    } else {
      ans.innerHTML = `<div class="answer none"><div><div class="q">${esc(q)}</div>
        <div class="a">Nothing saved for that yet. If you find it, tap Add item so next time you'll know.</div></div></div>`;
    }
  } else ans.innerHTML = '';

  const rest = q ? shown.slice(1) : shown;
  $('listLabel').textContent = q ? (rest.length ? 'Also matches' : '') : (place ? 'In ' + place : (all.length ? 'Recently added' : ''));

  if (!all.length) {
    $('list').innerHTML = `<div class="empty"><b>Nothing saved yet</b>Tap <em>Add item</em> and write what it is and where you put it.<br>Then just search "where is my…" when you need it.</div>`;
    return;
  }
  $('list').innerHTML = rest.map(i => `
    <button class="item" data-id="${esc(i.id)}">
      ${i.photo && !offline ? `<img class="thumb zoomable" src="${esc(i.photo)}" alt="Photo of ${esc(i.name)}" data-id="${esc(i.id)}" loading="lazy">` : `<span class="thumb">${BOX}</span>`}
      <div><div class="name">${esc(i.name)}</div><div class="loc">${esc(whereText(i))}</div></div>
      <span class="qty">${i.quantity ? '×' + esc(i.quantity) : ''}</span>
    </button>`).join('');
}

let t;
$('q').addEventListener('input', () => { clearTimeout(t); t = setTimeout(runSearch, 150); });
$('q').addEventListener('keydown', e => { if (e.key === 'Enter') { $('q').blur(); runSearch(); } });
$('clear').addEventListener('click', () => { $('q').value = ''; runSearch(); $('q').focus(); });

$('list').addEventListener('click', e => {
  if (openPhotoFrom(e)) return;
  const b = e.target.closest('.item'); if (!b || offline) return;
  openSheet(shown.find(i => i.id === b.dataset.id) || all.find(i => i.id === b.dataset.id));
});
$('answer').addEventListener('click', e => {
  if (openPhotoFrom(e)) return;
  if (!offline && shown[0] && $('q').value.trim()) openSheet(shown[0]); });

// ---------- Photo viewer: tap a photo to see it big; tap, swipe down or Esc to close ----------
function openPhoto(src, caption) {
  $('viewerImg').src = src;
  $('viewerCaption').textContent = caption || '';
  $('viewerCaption').hidden = !caption;
  $('viewer').hidden = false;
  document.body.classList.add('no-scroll');
}
function closePhoto() {
  $('viewer').hidden = true;
  $('viewerImg').removeAttribute('src');
  $('viewerImg').style.transform = '';
  document.body.classList.remove('no-scroll');
}
/** Opens the viewer if a click landed on an item photo. Returns true when it did. */
function openPhotoFrom(e) {
  const img = e.target.closest('img.zoomable'); if (!img) return false;
  e.stopPropagation();
  const it = all.find(i => i.id === img.dataset.id);
  openPhoto(img.src, it ? `${it.name} · ${whereText(it)}` : '');
  return true;
}
$('viewer').addEventListener('click', closePhoto);
let swipeY = null;
$('viewer').addEventListener('touchstart', e => { swipeY = e.touches[0].clientY; }, { passive: true });
$('viewer').addEventListener('touchmove', e => {
  if (swipeY === null) return;
  const dy = Math.max(0, e.touches[0].clientY - swipeY);
  $('viewerImg').style.transform = `translateY(${dy}px)`;
}, { passive: true });
$('viewer').addEventListener('touchend', e => {
  if (swipeY === null) return;
  const dy = e.changedTouches[0].clientY - swipeY; swipeY = null;
  if (dy > 80) closePhoto(); else $('viewerImg').style.transform = '';
});
$('f-preview').addEventListener('click', () => { if ($('f-preview').src) openPhoto($('f-preview').src, $('f-name').value.trim()); });

// ---------- Sheet ----------
function openSheet(item) {
  editing = item || null; photoData = null; deleteArmed = false;
  $('sheetTitle').textContent = item ? 'Edit item' : 'Add item';
  $('f-name').value = item?.name || '';
  fillRooms(item?.room || '');
  fillSpots(item?.room || '', item?.location || '');
  $('f-qty').value = item?.quantity || '';
  $('f-notes').value = item?.notes || '';
  $('f-err').textContent = '';
  setPreview(item?.photo || null);
  $('f-delete').hidden = !item;
  $('f-delete').textContent = 'Delete item'; $('f-delete').classList.remove('confirm');
  $('f-save').textContent = item ? 'Save changes' : 'Save';
  $('sheetRoot').hidden = false;
  if (!item) {
    // If they searched for something that wasn't found, start the name with it.
    const q = $('q').value.trim();
    if (q && !shown.length) $('f-name').value = q.replace(/^(where('?s| is| are| did i put)?\s+)?(my|the|our)\s+/i, '').replace(/\?$/, '');
    setTimeout(() => $('f-name').focus(), 50);
  }
}
// ---------- Room and location dropdowns ----------
// Rooms offered even before anything is saved there. Keep in sync with Rooms.java.
const COMMON_ROOMS = ['Kitchen', 'Living room', 'Dining room', 'Bedroom', 'Guest room', 'Bathroom', 'Office',
  'Hall', 'Closet', 'Laundry room', 'Garage', 'Basement', 'Attic', 'Balcony', 'Storage'];
const NEW = '__new';
const byName = (a, b) => a.localeCompare(b, undefined, { sensitivity: 'base' });

function fillRooms(selected) {
  const rooms = [...new Set([...all.map(i => i.room).filter(Boolean), ...COMMON_ROOMS, selected].filter(Boolean))].sort(byName);
  $('f-room').innerHTML = '<option value="">Choose a room…</option>'
    + rooms.map(r => `<option${r === selected ? ' selected' : ''}>${esc(r)}</option>`).join('')
    + `<option value="${NEW}">+ New room…</option>`;
  showNew('room', false);
}

function fillSpots(room, selected) {
  const spots = room && room !== NEW
    ? [...new Set([...all.filter(i => i.room === room).map(i => i.location), selected].filter(Boolean))].sort(byName) : [];
  const sel = $('f-location');
  sel.disabled = !room;
  sel.innerHTML = `<option value="">${room ? 'Choose a spot…' : 'Pick a room first'}</option>`
    + spots.map(s => `<option${s === selected ? ' selected' : ''}>${esc(s)}</option>`).join('')
    + (room ? `<option value="${NEW}">+ New spot…</option>` : '');
  if (room && !spots.length) sel.value = NEW;           // nothing saved in this room yet: type a new spot
  showNew('location', sel.value === NEW);
}

function showNew(kind, on) {
  const input = $(`f-${kind}-new`);
  input.hidden = !on;
  if (!on) input.value = '';
}

$('f-room').addEventListener('change', () => {
  const v = $('f-room').value;
  showNew('room', v === NEW);
  fillSpots(v);
  if (v === NEW) $('f-room-new').focus(); else if ($('f-location').value === NEW) $('f-location-new').focus();
});
$('f-location').addEventListener('change', () => {
  const on = $('f-location').value === NEW;
  showNew('location', on);
  if (on) $('f-location-new').focus();
});
const picked = kind => $(`f-${kind}`).value === NEW ? $(`f-${kind}-new`).value.trim() : $(`f-${kind}`).value;

function closeSheet() { $('sheetRoot').hidden = true; $('f-photo').value = ''; }
$('add').addEventListener('click', () => openSheet(null));
$('cancel').addEventListener('click', closeSheet);
$('scrim').addEventListener('click', closeSheet);
document.addEventListener('keydown', e => {
  if (e.key !== 'Escape') return;
  if (!$('viewer').hidden) closePhoto();
  else if (!$('sheetRoot').hidden) closeSheet();
});

function setPreview(src) {
  $('f-preview').hidden = !src; if (src) $('f-preview').src = src;
  $('f-remove-photo').hidden = !src;
  $('photoBtn').textContent = src ? 'Change photo' : 'Add photo';
}

// Shrink photos on the phone before sending, so they upload fast and take little space.
function shrink(file, max = 1280) {
  return new Promise((resolve, reject) => {
    const url = URL.createObjectURL(file);
    const img = new Image();
    img.onload = () => {
      const s = Math.min(1, max / Math.max(img.width, img.height));
      const c = document.createElement('canvas');
      c.width = Math.round(img.width * s); c.height = Math.round(img.height * s);
      c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
      URL.revokeObjectURL(url);
      resolve(c.toDataURL('image/jpeg', 0.82));
    };
    img.onerror = () => { URL.revokeObjectURL(url); reject(new Error('That photo could not be read. Try another one.')); };
    img.src = url;
  });
}

$('f-photo').addEventListener('change', async e => {
  const f = e.target.files[0]; if (!f) return;
  try { photoData = await shrink(f); setPreview(photoData); }
  catch (err) { $('f-err').textContent = err.message; }
});
$('f-remove-photo').addEventListener('click', () => { photoData = editing?.photo ? 'remove' : null; setPreview(null); $('f-photo').value = ''; });

$('form').addEventListener('submit', async e => {
  e.preventDefault();
  const name = $('f-name').value.trim(), room = picked('room'), location = picked('location');
  if (!name) { $('f-err').textContent = 'Write what the item is.'; return; }
  if (!room) { $('f-err').textContent = 'Pick the room it is in.'; return; }
  if (!location) { $('f-err').textContent = 'Pick or type where in the room, like "Top shelf".'; return; }
  const body = new URLSearchParams({ name, room, location, quantity: $('f-qty').value.trim(), notes: $('f-notes').value.trim() });
  if (photoData) body.set('photo', photoData);
  $('f-save').disabled = true;
  try {
    await api(editing ? `api/items/${editing.id}` : 'api/items', { method: 'POST', body });
    closeSheet();
    showToast(editing ? 'Saved changes' : `Saved ${name}`);
    await refreshAll();
  } catch (err) { $('f-err').textContent = err.message; }
  finally { $('f-save').disabled = false; }
});

$('f-delete').addEventListener('click', async () => {
  if (!deleteArmed) { deleteArmed = true; $('f-delete').textContent = 'Tap again to delete'; $('f-delete').classList.add('confirm'); return; }
  try { await api(`api/items/${editing.id}/delete`, { method: 'POST' }); closeSheet(); showToast('Deleted'); await refreshAll(); }
  catch (err) { $('f-err').textContent = err.message; }
});

let toastT;
function showToast(msg) { const el = $('toast'); el.textContent = msg; el.hidden = false; clearTimeout(toastT); toastT = setTimeout(() => el.hidden = true, 2200); }

// Show cached items instantly, then load the latest from your computer.
{ const c = loadCache(); if (c) { all = c; renderPlaces(); runSearch(); } }
refreshAll();
// Pick up things the other person added when you come back to the app.
document.addEventListener('visibilitychange', () => { if (!document.hidden) refreshAll(); });
window.addEventListener('online', refreshAll);
if ('serviceWorker' in navigator) navigator.serviceWorker.register('/sw.js', { updateViaCache: 'none' }).catch(() => {});
