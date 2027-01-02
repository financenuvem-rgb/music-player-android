import { ICONS } from './icons.js';
import { readTags } from './tags.js';
import * as db from './db.js';
import * as pl from './player.js';

const $ = id => document.getElementById(id), P = pl.P;
const esc = s => String(s).replace(/[&<>"']/g, c => `&#${c.charCodeAt(0)};`);
const ic = n => `<svg viewBox="0 -960 960 960" aria-hidden="true"><path d="${ICONS[n]}"/></svg>`;
const ib = (a, icon, label, x = '') => `<button class="ic" data-a="${a}" aria-label="${esc(label)}" ${x}>${ic(icon)}</button>`;
const nMus = n => `${n} ${n === 1 ? 'música' : 'músicas'}`;
const clock = s => `${Math.floor(s / 60)}:${String(Math.floor(s % 60)).padStart(2, '0')}`;
const size = b => b > 1e9 ? `${(b / 1e9).toFixed(1).replace('.', ',')} GB` : `${Math.round(b / 1e6)} MB`;
const fold = s => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
const byName = new Intl.Collator('pt-BR', { numeric: true }).compare;

const tracks = new Map(), covers = new Map();
let lists = [], tab = 'home', stack = [], lib = 'songs', query = '', importing = null, sheetFor = null, dragging = false;

const list = () => [...tracks.values()].sort((a, b) => byName(a.title, b.title));
const artist = t => t.artist || 'Artista desconhecido';
const sub = t => esc([artist(t), t.album].filter(Boolean).join(' · '));
const cover = (c, icon = 'music_note', cls = '') => `<div class="cov ${cls}">${covers.has(c) ? `<img src="${covers.get(c).url}" alt="" decoding="async">` : ic(icon)}</div>`;
const albumKey = t => t.album && JSON.stringify([t.album, t.albumArtist || (covers.has(t.cover) ? t.cover : t.artist)]);

function groups(key) {
  const g = new Map();
  for (const t of list()) { const k = key(t); if (k) (g.get(k) || g.set(k, []).get(k)).push(t); }
  return g;
}
const albums = () => [...groups(albumKey)].map(([k, ts]) => ({ k, ts: ts.sort((a, b) => a.no - b.no || byName(a.title, b.title)), name: ts[0].album, who: ts[0].albumArtist || (new Set(ts.map(t => t.artist)).size > 1 ? 'Vários artistas' : artist(ts[0])), cover: ts.find(t => t.cover)?.cover }));
const smart = {
  fav: ['Favoritos', () => list().filter(t => t.fav)],
  recent: ['Recentes', () => list().filter(t => t.last).sort((a, b) => b.last - a.last).slice(0, 50)],
  fresh: ['Novas', () => list().sort((a, b) => b.added - a.added).slice(0, 50)],
  most: ['Mais tocadas', () => list().filter(t => t.plays).sort((a, b) => b.plays - a.plays).slice(0, 50)],
};
const listTracks = l => l.ids.map(i => tracks.get(i)).filter(Boolean);

// Conteúdo de uma tela de detalhe: { title, sub, cover, ts, list? }
function detail([kind, k]) {
  if (kind === 'smart') return { title: smart[k][0], ts: smart[k][1]() };
  if (kind === 'album') { const a = albums().find(x => x.k === k); return a && { title: a.name, sub: a.who, cover: a.cover, ts: a.ts }; }
  if (kind === 'artist') return { title: k, ts: list().filter(t => artist(t) === k) };
  const l = lists.find(x => x.id === k);
  return l && { title: l.name, cover: listTracks(l).find(t => t.cover)?.cover, ts: listTracks(l), list: l };
}

const row = (t, i) => `<div class="row ${t.id === pl.current() ? 'on' : ''}" data-id="${t.id}"><button class="hit" data-a="play" data-i="${i}">${cover(t.cover)}<div class="t"><div class="cut">${esc(t.title)}</div><div class="cut mut">${sub(t)}</div></div></button>${ib('menu', 'more', `Opções de ${t.title}`, `data-id="${t.id}"`)}</div>`;
const line = (a, k, cov, name, info, end = '') => `<div class="row"><button class="hit" data-a="${a}" data-k="${esc(k)}">${cov}<div class="t"><div class="cut">${esc(name)}</div><div class="cut mut">${esc(info)}</div></div></button>${end}</div>`;
const addBtn = `<button class="btn" data-a="add">${ic('add')}Adicionar músicas</button>`;
const emptyLib = `<div class="empty"><h2>Nenhuma música ainda</h2><p class="mut">Escolha arquivos de música salvos no app Arquivos do iPhone. Eles ficam guardados só neste aparelho. Músicas do Apple Music e do Spotify são protegidas e não abrem aqui.</p>${addBtn}</div>`;
const newList = `<div class="row"><button class="hit" data-a="newlist">${cover('', 'add')}<div class="t"><div>Nova lista</div><div class="mut">Escolha as músicas que quer ouvir</div></div></button></div>`;
let shown = []; // faixas da tela atual, na ordem em que aparecem

const views = {
  home() {
    const n = tracks.size;
    const tile = (k, label, icon, c, a = 'smart') => `<button class="tile" data-a="${a}" data-k="${k}"><span>${c}${ic(icon)}</span>${label}</button>`;
    return `<div class="top"><h1>Início</h1>${n ? `<button class="txt" data-a="shuffleall">${ic('shuffle')}Tocar tudo</button>` : ''}</div>` + (!n ? emptyLib : `
      <div class="tiles">${tile('songs', 'Músicas', 'music_note', n, 'lib')}${tile('albums', 'Álbuns', 'album', albums().length, 'lib')}${tile('fav', 'Favoritos', 'favorite', smart.fav[1]().length)}${tile('recent', 'Recentes', 'history', smart.recent[1]().length)}${tile('fresh', 'Novas', 'library_add', smart.fresh[1]().length)}${tile('most', 'Mais tocadas', 'trending_up', smart.most[1]().length)}</div>
      <div class="sec"><h2>Minhas listas</h2>${ib('newlist', 'add', 'Nova lista')}</div>
      ${lists.length ? `<div class="shelf">${lists.map(l => `<button data-a="list" data-k="${l.id}">${cover(listTracks(l).find(t => t.cover)?.cover, 'queue')}<div class="cut">${esc(l.name)}</div><div class="mut">${nMus(listTracks(l).length)}</div></button>`).join('')}</div>` : newList}
      <div class="sec"><h2>Adicionadas recentemente</h2>${ib('add', 'add', 'Adicionar músicas')}</div>
      <div class="shelf">${(shown = smart.fresh[1]().slice(0, 12)).map((t, i) => `<button data-a="play" data-i="${i}">${cover(t.cover)}<div class="cut">${esc(t.title)}</div><div class="cut mut">${esc(artist(t))}</div></button>`).join('')}</div>`);
  },
  library() {
    const chip = (k, l) => `<button data-a="lib" data-k="${k}" aria-pressed="${lib === k}">${l}</button>`;
    let body = emptyLib;
    if (tracks.size) {
      if (lib === 'songs') { shown = list(); body = `<div class="bar"><span class="mut">${nMus(shown.length)}</span>${ib('shuffleall', 'shuffle', 'Tocar em ordem aleatória')}</div>${shown.map(row).join('')}`; }
      if (lib === 'albums') body = albums().sort((a, b) => byName(a.name, b.name)).map(a => line('album', a.k, cover(a.cover, 'album'), a.name, `${a.who} · ${nMus(a.ts.length)}`)).join('') || '<p class="mut empty">Seus arquivos não têm o nome do álbum gravado.</p>';
      if (lib === 'artists') body = [...groups(artist)].sort((a, b) => byName(a[0], b[0])).map(([k, ts]) => line('artist', k, cover(ts.find(t => t.cover)?.cover, 'person'), k, nMus(ts.length))).join('');
    }
    return `<div class="top"><h1>Biblioteca</h1>${ib('add', 'add', 'Adicionar músicas')}</div><div class="chips">${chip('songs', 'Músicas')}${chip('albums', 'Álbuns')}${chip('artists', 'Artistas')}</div>${body}`;
  },
  lists() {
    return `<div class="top"><h1>Listas</h1>${ib('newlist', 'add', 'Nova lista')}</div>${line('smart', 'fav', cover('', 'favorite_fill', 'fav'), 'Favoritos', nMus(smart.fav[1]().length))}${lists.map(l => line('list', l.id, cover(listTracks(l).find(t => t.cover)?.cover, 'queue'), l.name, nMus(listTracks(l).length), ib('playlist', 'play', `Tocar ${l.name}`, `data-k="${l.id}"`))).join('')}${newList}`;
  },
  search: () => `<div class="top"><h1>Busca</h1></div><input class="field" id="q" type="search" placeholder="Música, artista ou álbum" aria-label="Buscar" autocomplete="off" value="${esc(query)}"><div id="found">${found()}</div>`,
  settings: () => `<div class="top"><h1>Ajustes</h1></div>
    <div class="box"><h2>Músicas neste aparelho</h2><p class="mut" id="usage">${nMus(tracks.size)}</p>${addBtn}</div>
    <div class="box"><h2>Guarde os arquivos originais</h2><p class="mut">O iPhone pode apagar o que este app guardou se faltar espaço ou se você ficar muito tempo sem abrir. Remover o ícone da Tela de Início também apaga. Se isso acontecer, adicione as músicas de novo.</p></div>
    <div class="box"><h2>Privacidade</h2><p class="mut">As músicas não saem deste aparelho. Sem cadastro e sem anúncios.</p></div>
    ${tracks.size ? '<button class="opt danger" data-a="wipe">Apagar todas as músicas</button>' : ''}<p class="mut">Versão web 0.1.0, de teste</p>`,
};
function found() {
  const q = fold(query.trim());
  if (!q) return '';
  shown = list().filter(t => fold(`${t.title} ${t.artist} ${t.album}`).includes(q));
  return shown.length ? shown.map(row).join('') : '<p class="mut empty">Nada encontrado.</p>';
}
function detailView(d) {
  shown = d.ts;
  const more = d.list ? ib('listmenu', 'more', 'Opções da lista', `data-k="${d.list.id}"`) : '<span class="ic"></span>';
  return `<div class="top">${ib('back', 'arrow_back', 'Voltar')}${more}</div><div class="head">${d.cover ? cover(d.cover) : ''}<div><h1>${esc(d.title)}</h1><p class="mut">${esc([d.sub, nMus(d.ts.length)].filter(Boolean).join(' · '))}</p></div></div>
    ${d.ts.length ? `<div class="btns"><button class="btn" data-a="play" data-i="0">${ic('play')}Tocar</button><button class="btn sec2" data-a="shuffle">${ic('shuffle')}Aleatório</button></div>` : '<p class="mut empty">Nenhuma música aqui ainda.</p>'}
    ${d.list ? `<button class="opt" data-a="fill" data-k="${d.list.id}">${ic('playlist_add')}Escolher músicas</button>` : ''}${d.ts.map(row).join('')}`;
}

const TABS = [['home', 'Início', 'home'], ['library', 'Biblioteca', 'library'], ['lists', 'Listas', 'queue'], ['search', 'Busca', 'search'], ['settings', 'Ajustes', 'settings']];
function render(top = false) {
  let d;
  while (stack.length && !(d = detail(stack.at(-1)))) stack.pop();
  const y = scrollY;
  $('view').innerHTML = d ? detailView(d) : views[tab]();
  scrollTo(0, top ? 0 : y);
  $('tabs').innerHTML = TABS.map(([k, l, i]) => `<button data-a="tab" data-k="${k}" ${k === tab ? 'aria-current="page"' : ''}>${ic(k === tab && ICONS[i + '_fill'] ? i + '_fill' : i)}${l}</button>`).join('');
  bars();
  if (!d && tab === 'settings') usage();
}
async function usage() {
  const e = await navigator.storage?.estimate?.().catch(() => null), el = $('usage');
  if (el && e?.usage) el.textContent = `${nMus(tracks.size)} · ${size(e.usage)} usados`;
}
function bars() {
  const t = tracks.get(pl.current());
  $('mini').innerHTML = t ? `<div class="prog"><i></i></div><div class="m"><button class="hit" data-a="open" aria-label="Abrir player">${cover(t.cover)}<div style="min-width:0"><div class="cut">${esc(t.title)}</div><div class="cut mut">${esc(artist(t))}</div></div></button>${ib('pp', P.playing ? 'pause' : 'play', P.playing ? 'Pausar' : 'Tocar')}${ib('next', 'next', 'Próxima')}${ib('queue', 'queue', 'Fila')}</div>` : '';
  document.documentElement.style.setProperty('--dock', t ? '118px' : '56px');
  document.querySelectorAll('.row[data-id]').forEach(r => r.classList.toggle('on', r.dataset.id === t?.id));
  if (!t) $('player').hidden = true;
  if (!$('player').hidden) drawPlayer(t);
  tick();
}
function drawPlayer(t) {
  const c = covers.get(t.cover), rep = { off: 'Repetir desligado', all: 'Repetindo tudo', one: 'Repetindo esta música' }[P.repeat];
  $('player').style.setProperty('--tone', c?.tone || '#1b1b1d');
  $('player').innerHTML = `<div class="art">${c ? `<img src="${c.url}" alt="">` : ic('music_note')}</div>
    <div class="p ptop">${ib('close', 'expand_more', 'Fechar player')}<span class="cut">${esc(t.album)}</span>${ib('menu', 'more', 'Opções da música', `data-id="${t.id}"`)}</div>
    <div class="p low"><div class="who"><div><h1>${esc(t.title)}</h1><p class="soft cut">${esc(artist(t))}</p></div>${ib('fav', t.fav ? 'favorite_fill' : 'favorite', 'Favorito', `data-id="${t.id}" aria-pressed="${!!t.fav}"`)}</div>
    <input id="seek" type="range" min="0" max="1000" aria-label="Posição na música"><div class="times soft"><span id="t0"></span><span id="t1"></span></div>
    <div class="ctl">${ib('shuf', 'shuffle', 'Ordem aleatória', `aria-pressed="${P.shuffle}"`).replace('class="ic"', `class="ic ${P.shuffle ? '' : 'off'}"`)}<button class="ic big" data-a="prev" aria-label="Anterior">${ic('previous')}</button><button class="pp" data-a="pp" aria-label="${P.playing ? 'Pausar' : 'Tocar'}">${ic(P.playing ? 'pause' : 'play')}</button><button class="ic big" data-a="next" aria-label="Próxima">${ic('next')}</button>${ib('rep', P.repeat === 'one' ? 'repeat_one' : 'repeat', rep).replace('class="ic"', `class="ic ${P.repeat === 'off' ? 'off' : ''}"`)}</div>
    <div class="foot">${ib('queue', 'queue', 'Fila')}${ib('addto', 'playlist_add', 'Adicionar a uma lista', `data-id="${t.id}"`)}</div></div>`;
}
function tick() {
  const d = pl.duration(), f = d ? Math.min(1, P.time / d) : 0, bar = document.querySelector('.prog i'), s = $('seek');
  if (bar) bar.style.width = f * 100 + '%';
  if (!s || dragging) return;
  s.value = f * 1000; s.style.setProperty('--v', f * 100 + '%');
  $('t0').textContent = clock(P.time); $('t1').textContent = '−' + clock(Math.max(0, d - P.time));
}

let toastT;
function toast(m, stay) {
  $('toast').textContent = m; $('toast').hidden = false;
  clearTimeout(toastT);
  if (!stay) toastT = setTimeout(() => { $('toast').hidden = true; }, 3500);
}
function sheet(html) { $('sheet').innerHTML = `<div role="dialog" aria-modal="true">${html}</div>`; $('sheet').hidden = false; }
function closeSheet() { $('sheet').hidden = true; $('sheet').innerHTML = ''; sheetFor = null; }
const opt = (a, icon, l, x = '', c = '') => `<button class="opt ${c}" data-a="${a}" ${x}>${icon ? ic(icon) : ''}<span class="cut">${esc(l)}</span></button>`;
function ask(title, value, ok, done) {
  sheet(`<h2>${title}</h2><input class="field" id="name" maxlength="80" aria-label="Nome" autocomplete="off" value="${esc(value)}"><div class="btns"><button class="btn sec2" data-a="dismiss">Cancelar</button><button class="btn" data-a="ok">${ok}</button></div>`);
  sheetFor = () => { const v = $('name').value.trim(); if (v) { closeSheet(); done(v); } };
  $('name').focus();
}
function sure(title, info, ok, done) {
  sheet(`<h2>${esc(title)}</h2><p class="mut">${info}</p><div class="btns"><button class="btn sec2" data-a="dismiss">Cancelar</button><button class="btn" data-a="ok">${ok}</button></div>`);
  sheetFor = () => { closeSheet(); done(); };
}
function queueSheet() {
  sheet(`<h2>Fila</h2>${P.ids.map((id, i) => { const t = tracks.get(id); return t ? `<div class="row ${i === P.pos ? 'on' : ''}"><button class="hit" data-a="jump" data-i="${i}">${cover(t.cover)}<div class="t"><div class="cut">${esc(t.title)}</div><div class="cut mut">${esc(artist(t))}</div></div></button>${ib('unqueue', 'close', `Tirar ${t.title} da fila`, `data-i="${i}"`)}</div>` : ''; }).join('')}`);
  document.querySelector('#sheet .on')?.scrollIntoView({ block: 'center' });
}
function fillSheet(l) {
  sheet(`<h2>Escolher músicas</h2>${list().map(t => `<div class="row"><button class="hit" data-a="pickone" data-id="${t.id}" aria-pressed="${l.ids.includes(t.id)}">${cover(t.cover)}<div class="t"><div class="cut">${esc(t.title)}</div><div class="cut mut">${sub(t)}</div></div><span class="ck">${l.ids.includes(t.id) ? ic('check') : ''}</span></button></div>`).join('') || '<p class="mut empty">Adicione músicas ao app primeiro.</p>'}<button class="btn" style="position:sticky;bottom:0" data-a="dismiss">Pronto</button>`);
  sheetFor = l;
}

const fail = () => toast('Não foi possível salvar. Verifique o espaço livre do iPhone.');
const saveLists = () => db.setKv('lists', lists).catch(fail);
const saveTrack = t => db.write(['tracks'], s => s('tracks').put(t)).catch(fail);
function createList(ids = []) {
  ask('Nova lista', '', 'Criar', name => {
    const l = { id: crypto.randomUUID(), name, ids };
    lists.push(l); saveLists();
    if (ids.length) { toast(`Adicionada a ${name}`); render(); } else { stack.push(['list', l.id]); render(true); fillSheet(l); }
  });
}
async function removeTracks(ids) {
  try { await db.write(['tracks', 'files'], s => ids.forEach(i => { s('tracks').delete(i); s('files').delete(i); })); } catch { return fail(); }
  if (ids.length === tracks.size) pl.stop(); else ids.forEach(pl.forget);
  ids.forEach(i => tracks.delete(i));
  lists.forEach(l => { l.ids = l.ids.filter(i => tracks.has(i)); });
  saveLists();
  const used = new Set([...tracks.values()].map(t => t.cover)), dead = [...covers.keys()].filter(c => !used.has(c));
  await db.write(['covers'], s => dead.forEach(c => s('covers').delete(c))).catch(() => {});
  dead.forEach(c => { URL.revokeObjectURL(covers.get(c).url); covers.delete(c); });
  render();
}

// ---- Importação ----
async function makeCover(blob) {
  try {
    const hash = [...new Uint8Array(await crypto.subtle.digest('SHA-256', await blob.arrayBuffer()))].slice(0, 12).map(x => x.toString(16).padStart(2, '0')).join('');
    if (covers.has(hash)) return { id: hash };
    const u = URL.createObjectURL(blob), img = new Image();
    try { img.src = u; await img.decode(); } finally { URL.revokeObjectURL(u); }
    const k = Math.min(1, 800 / Math.max(img.naturalWidth, img.naturalHeight)), c = document.createElement('canvas');
    c.width = Math.max(1, img.naturalWidth * k); c.height = Math.max(1, img.naturalHeight * k);
    c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
    const jpg = await new Promise(r => c.toBlob(r, 'image/jpeg', .85));
    if (!jpg) return null;
    const s = document.createElement('canvas'); s.width = s.height = 8;
    const g = s.getContext('2d'); g.drawImage(c, 0, c.height / 2, c.width, c.height / 2, 0, 0, 8, 8);
    const px = g.getImageData(0, 0, 8, 8).data, m = [0, 0, 0];
    for (let i = 0; i < px.length; i++) if (i % 4 < 3) m[i % 4] += px[i] / 64;
    const dim = Math.min(1, 46 / (.2126 * m[0] + .7152 * m[1] + .0722 * m[2] || 1)); // escuro o bastante para texto branco
    return { id: hash, blob: jpg, tone: `rgb(${m.map(v => Math.round(v * dim)).join(',')})` };
  } catch { return null; }
}
const TYPES = { mp3: 'audio/mpeg', m4a: 'audio/mp4', aac: 'audio/aac', flac: 'audio/flac', wav: 'audio/wav', ogg: 'audio/ogg', opus: 'audio/ogg', aif: 'audio/aiff', aiff: 'audio/aiff' };
// Duração, ou null se o aparelho não sabe tocar o arquivo. Sem resposta em 4 s, aceita e descobre ao tocar.
function probe(blob) {
  return new Promise(ok => {
    const a = new Audio(), u = URL.createObjectURL(blob);
    const end = v => { clearTimeout(t); a.onerror = a.onloadedmetadata = null; a.removeAttribute('src'); a.load(); URL.revokeObjectURL(u); ok(v); };
    const t = setTimeout(() => end(0), 4000);
    a.onloadedmetadata = () => end(isFinite(a.duration) ? a.duration : 0);
    a.onerror = () => end(null);
    a.preload = 'metadata'; a.src = u; a.load();
  });
}
async function importFiles(files) {
  if (importing || !files.length) return;
  importing = true;
  const have = new Set([...tracks.values()].map(t => `${t.file}|${t.size}`));
  let ok = 0, dup = 0, bad = 0, full = false, n = 0;
  navigator.storage?.persist?.().catch(() => {});
  for (const f of files) {
    toast(`Guardando ${++n} de ${files.length}. Não feche o app.`, true);
    const key = `${f.name}|${f.size}`;
    if (have.has(key)) { dup++; continue; }
    try {
      const buf = await f.arrayBuffer(), ext = f.name.split('.').pop().toLowerCase();
      const blob = new Blob([buf], { type: TYPES[ext] || f.type || 'audio/mpeg' }), dur = await probe(blob);
      if (dur === null) { bad++; continue; }
      const { picture, ...tags } = readTags(buf, f.name), c = picture && await makeCover(picture);
      const t = { id: crypto.randomUUID(), ...tags, cover: c?.id || '', dur, file: f.name, size: f.size, added: Date.now() + n / 1000, plays: 0, last: 0, fav: false };
      await db.write(['tracks', 'files', 'covers'], s => { s('files').put(blob, t.id); s('tracks').put(t); if (c?.blob) s('covers').put(c); });
      if (c?.blob) covers.set(c.id, { url: URL.createObjectURL(c.blob), tone: c.tone });
      tracks.set(t.id, t); have.add(key); ok++;
    } catch (e) {
      if (e?.name === 'QuotaExceededError') { full = true; break; }
      bad++;
    }
  }
  importing = null;
  render();
  toast([ok || !(dup || bad || full) ? `${nMus(ok)} ${ok === 1 ? 'adicionada' : 'adicionadas'}.` : '', dup && `${dup} já ${dup === 1 ? 'estava' : 'estavam'} no app.`, bad && `${bad} não ${bad === 1 ? 'pôde ser aberta' : 'puderam ser abertas'} neste aparelho.`, full && 'Acabou o espaço para guardar músicas.'].filter(Boolean).join(' '));
}

// ---- Toques ----
const push = (...k) => { stack.push(k); render(true); };
const addTo = (l, id) => { if (!l.ids.includes(id)) l.ids.push(id); saveLists(); closeSheet(); toast(`Adicionada a ${l.name}`); render(); };
const actions = {
  tab: ({ k }) => { tab = k; stack = []; render(true); if (k === 'search' && !query) $('q').focus(); },
  lib: ({ k }) => { const same = tab === 'library'; lib = k; tab = 'library'; stack = []; render(!same || scrollY > 200); },
  smart: ({ k }) => push('smart', k), album: ({ k }) => push('album', k), artist: ({ k }) => push('artist', k), list: ({ k }) => push('list', k),
  back: () => { stack.pop(); render(true); },
  add: () => $('pick').click(),
  play: ({ i }) => pl.playList(shown.map(t => t.id), +i),
  shuffle: () => pl.playList(shown.map(t => t.id), null, true),
  shuffleall: () => pl.playList(list().map(t => t.id), null, true),
  playlist: ({ k }) => { const ts = listTracks(lists.find(l => l.id === k)); ts.length ? pl.playList(ts.map(t => t.id), 0) : toast('Esta lista está vazia.'); },
  open: () => { $('player').hidden = false; bars(); }, close: () => { $('player').hidden = true; },
  pp: pl.toggle, next: () => pl.skip(), prev: pl.back, shuf: pl.toggleShuffle, rep: pl.cycleRepeat, queue: queueSheet,
  jump: ({ i }) => { closeSheet(); pl.go(+i); },
  unqueue: ({ i }) => { pl.removeAt(+i); P.ids.length ? queueSheet() : closeSheet(); },
  fav: ({ id }) => { const t = tracks.get(id); t.fav = !t.fav; saveTrack(t); closeSheet(); render(); },
  menu: ({ id }) => {
    const t = tracks.get(id), x = `data-id="${id}"`, l = $('player').hidden && stack.at(-1)?.[0] === 'list';
    sheet(`<h2 class="cut">${esc(t.title)}</h2>${opt('fav', t.fav ? 'favorite_fill' : 'favorite', t.fav ? 'Tirar dos favoritos' : 'Favoritar', x)}${opt('qnext', 'queue', 'Tocar em seguida', x)}${opt('qend', 'add', 'Adicionar ao fim da fila', x)}${opt('addto', 'playlist_add', 'Adicionar a uma lista', x)}${l ? opt('unlist', 'close', 'Tirar desta lista', x) : ''}${opt('del', 'close', 'Apagar do app', x, 'danger')}`);
  },
  qnext: ({ id }) => { closeSheet(); pl.enqueue(id, true); toast('Toca em seguida'); },
  qend: ({ id }) => { closeSheet(); pl.enqueue(id, false); toast('Adicionada à fila'); },
  addto: ({ id }) => sheet(`<h2>Adicionar a</h2>${lists.map(l => opt('into', 'queue', l.name, `data-id="${id}" data-k="${l.id}"`)).join('')}${opt('newwith', 'add', 'Nova lista', `data-id="${id}"`)}`),
  into: ({ id, k }) => addTo(lists.find(l => l.id === k), id),
  newwith: ({ id }) => createList([id]), newlist: () => createList(),
  unlist: ({ id }) => { const l = lists.find(x => x.id === stack.at(-1)[1]); l.ids = l.ids.filter(i => i !== id); saveLists(); closeSheet(); render(); },
  del: ({ id }) => sure('Apagar do app?', 'O arquivo original no iPhone não é apagado.', 'Apagar', () => removeTracks([id])),
  wipe: () => sure('Apagar todas as músicas?', 'Elas saem deste app, das listas e dos favoritos. Os arquivos originais continuam no iPhone.', 'Apagar tudo', () => removeTracks([...tracks.keys()])),
  listmenu: ({ k }) => sheet(`<h2>Opções da lista</h2>${opt('rename', '', 'Renomear', `data-k="${k}"`)}${opt('dellist', '', 'Apagar lista', `data-k="${k}"`, 'danger')}`),
  rename: ({ k }) => { const l = lists.find(x => x.id === k); ask('Renomear lista', l.name, 'Salvar', v => { l.name = v; saveLists(); render(); }); },
  dellist: ({ k }) => sure('Apagar esta lista?', 'As músicas continuam no app.', 'Apagar', () => { lists = lists.filter(l => l.id !== k); saveLists(); render(true); }),
  fill: ({ k }) => fillSheet(lists.find(l => l.id === k)),
  pickone: ({ id }, el) => { const l = sheetFor, on = !l.ids.includes(id); l.ids = on ? [...l.ids, id] : l.ids.filter(i => i !== id); el.setAttribute('aria-pressed', on); el.querySelector('.ck').innerHTML = on ? ic('check') : ''; saveLists(); render(); },
  ok: () => sheetFor(), dismiss: closeSheet,
  anyway: () => { sessionStorage.setItem('anyway', '1'); boot(); },
};
document.addEventListener('click', e => {
  if (e.target === $('sheet')) return closeSheet();
  const el = e.target.closest('[data-a]');
  if (el) actions[el.dataset.a](el.dataset, el);
});
document.addEventListener('keydown', e => {
  if (e.key === 'Enter' && e.target.id === 'name') sheetFor();
  if (e.key === 'Enter' && e.target.id === 'q') e.target.blur();
  if (e.key === 'Escape') $('sheet').hidden ? ($('player').hidden = true) : closeSheet();
});
document.addEventListener('input', e => {
  if (e.target.id === 'q') { query = e.target.value; $('found').innerHTML = found(); }
  if (e.target.id === 'seek') { dragging = true; const s = e.target.value / 1000 * pl.duration(); e.target.style.setProperty('--v', e.target.value / 10 + '%'); $('t0').textContent = clock(s); $('t1').textContent = '−' + clock(pl.duration() - s); }
});
document.addEventListener('change', e => {
  if (e.target.id === 'seek') { dragging = false; pl.seek(e.target.value / 1000 * pl.duration()); }
  if (e.target.id === 'pick') { const fs = [...e.target.files]; importFiles(fs).finally(() => { $('pick').value = ''; }); }
});

// ---- Início ----
const isIOS = /iPhone|iPad|iPod/.test(navigator.userAgent) || (/Macintosh/.test(navigator.userAgent) && navigator.maxTouchPoints > 1);
const installed = navigator.standalone || matchMedia('(display-mode: standalone)').matches;
function guide() {
  $('dock').hidden = true;
  $('view').innerHTML = `<div class="guide"><img src="img/icon-180.png" alt=""><div><h1>Music Player</h1><p class="mut" style="margin-top:8px">Toca as músicas guardadas no seu iPhone. Sem anúncios e sem cadastro.</p></div>
    <h2>Para instalar</h2><ol><li><span>Abra esta página no <b>Safari</b>.</span></li><li><span>Toque em <b>Compartilhar</b>, o quadrado com a seta para cima. Se ele não aparecer, toque antes nos três pontos.</span></li><li><span>Escolha <b>Adicionar à Tela de Início</b> e toque em <b>Adicionar</b>.</span></li><li><span>Abra o app pelo ícone novo e adicione suas músicas.</span></li></ol>
    <p class="mut">Adicione as músicas só depois de abrir pelo ícone. O que for guardado aqui no Safari não aparece no app instalado.</p><button class="btn sec2" data-a="anyway">Usar no Safari mesmo assim</button></div>`;
}
async function boot() {
  if (isIOS && !installed && !sessionStorage.getItem('anyway')) return guide();
  $('dock').hidden = false;
  try {
    await db.open();
    for (const t of await db.all('tracks')) tracks.set(t.id, t);
    for (const c of await db.all('covers')) covers.set(c.id, { url: URL.createObjectURL(c.blob), tone: c.tone });
    lists = await db.get('kv', 'lists') || [];
  } catch {
    $('dock').hidden = true;
    $('view').innerHTML = '<div class="empty"><h1>Não foi possível abrir</h1><p class="mut">O Safari não liberou espaço para guardar músicas. Saia da navegação privada ou libere espaço no iPhone e abra de novo.</p></div>';
    return;
  }
  await pl.init({
    track: id => tracks.get(id),
    art: t => ({ src: covers.get(t.cover)?.url || new URL('img/icon-512.png', location.href).href, sizes: covers.has(t.cover) ? '800x800' : '512x512', type: covers.has(t.cover) ? 'image/jpeg' : 'image/png' }),
    change: bars, time: tick,
    played: id => { const t = tracks.get(id); if (t) { t.plays++; t.last = Date.now(); saveTrack(t); } },
    error: id => toast(`Não foi possível tocar ${tracks.get(id)?.title || 'esta música'}.`),
  });
  render(true);
}
navigator.serviceWorker?.register('sw.js').catch(() => {});
boot();
