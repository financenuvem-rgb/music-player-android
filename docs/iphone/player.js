// Um único <audio>. A próxima música é carregada antes, porque com a tela bloqueada o iOS
// pode suspender a página se a troca depender de uma leitura demorada.
import * as db from './db.js';

const audio = new Audio();
audio.preload = 'auto';
export const P = { ids: [], pos: -1, orig: null, repeat: 'off', shuffle: false, playing: false, time: 0 };
let hooks, next = null, url = null, loadedId = null, stale = true, seekTo = 0, counted = false, token = 0, errors = 0;

export const current = () => P.ids[P.pos];
export const duration = () => (isFinite(audio.duration) && loadedId === current() && audio.duration) || hooks.track(current())?.dur || 0;

const nextPos = auto => {
  if (auto && P.repeat === 'one') return P.pos;
  if (P.pos + 1 < P.ids.length) return P.pos + 1;
  return P.repeat === 'off' ? -1 : 0;
};
const save = () => db.setKv('queue', { ...P, playing: false }).catch(() => {});
const changed = () => { meta(); hooks.change(); };

async function prepare() {
  const id = P.ids[nextPos(false)];
  if (next?.id === id) return;
  if (next) URL.revokeObjectURL(next.url);
  next = null;
  if (!id || id === current()) return;
  const mine = token, file = await db.get('files', id).catch(() => null);
  if (file && mine === token && !next && P.ids[nextPos(false)] === id) next = { id, url: URL.createObjectURL(file) };
}

function attach(u, id, at) {
  if (url && url !== u) { const old = url; setTimeout(() => URL.revokeObjectURL(old), 2000); }
  url = u; loadedId = id; stale = false; seekTo = at;
  audio.src = u;
}
function start() {
  const p = audio.play();
  p?.catch(e => { if (e.name === 'NotAllowedError') { P.playing = false; changed(); } });
}

export async function go(pos, at = 0, play = true) {
  const mine = ++token;
  P.pos = pos; P.time = at; counted = false;
  const id = current();
  if (!id) return stop();
  if (next?.id === id) { const u = next.url; next = null; attach(u, id, at); if (play) start(); }
  else {
    if (play) audio.pause();
    const file = await db.get('files', id).catch(() => null);
    if (mine !== token) return;
    if (!file) { hooks.error(id); return; }
    attach(URL.createObjectURL(file), id, at);
    if (play) start();
  }
  changed(); save(); prepare();
}

export function playList(ids, pos, shuffle = P.shuffle) {
  P.shuffle = shuffle; P.orig = null; P.ids = [...ids]; errors = 0;
  if (shuffle) {
    P.orig = [...ids];
    const first = pos == null ? Math.floor(Math.random() * ids.length) : pos;
    const [f] = P.ids.splice(first, 1);
    P.ids = [f, ...mix(P.ids)];
    pos = 0;
  }
  return go(pos || 0);
}
const mix = a => { for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };

export function toggleShuffle() {
  const id = current();
  P.shuffle = !P.shuffle;
  if (P.shuffle) { P.orig = [...P.ids]; P.ids = [id, ...mix(P.ids.filter((_, i) => i !== P.pos))]; P.pos = 0; }
  else { P.ids = P.orig || P.ids; P.orig = null; P.pos = Math.max(0, P.ids.indexOf(id)); }
  changed(); save(); prepare();
}
export function cycleRepeat() {
  P.repeat = { off: 'all', all: 'one', one: 'off' }[P.repeat];
  changed(); save(); prepare();
}

export function toggle() {
  if (!current()) return;
  if (!audio.paused) return audio.pause();
  if (loadedId !== current()) return go(P.pos, P.time);
  // iOS 26 pode ficar mudo ao voltar para o app (WebKit 295518): trocar o src antes do play evita isso.
  if (stale) attach(url, loadedId, P.time);
  start();
}
export function seek(s) {
  P.time = s;
  if (audio.readyState > 0 && !stale) audio.currentTime = s; else seekTo = s;
  hooks.time(); position();
}
export function skip(auto = false) {
  const n = nextPos(auto);
  if (n < 0) { if (auto) { P.pos = 0; P.time = 0; loadedId = null; P.playing = false; changed(); save(); } return; }
  if (n === P.pos) { counted = false; audio.currentTime = 0; start(); return; }
  return go(n);
}
export function back() {
  if (P.time > 3 || (P.pos === 0 && P.repeat !== 'all')) return seek(0);
  return go(P.pos > 0 ? P.pos - 1 : P.ids.length - 1);
}
export function enqueue(id, playNext) {
  if (!P.ids.length) return go((P.ids = [id], 0), 0, false);
  P.ids.splice(playNext ? P.pos + 1 : P.ids.length, 0, id);
  P.orig?.push(id);
  changed(); save(); prepare();
}
export function removeAt(i) {
  const id = P.ids[i], was = i === P.pos, playing = P.playing;
  P.ids.splice(i, 1);
  if (P.orig) P.orig.splice(P.orig.indexOf(id), 1);
  if (i < P.pos) P.pos--;
  if (!P.ids.length) return stop();
  if (was) return go(P.pos % P.ids.length, 0, playing);
  changed(); save(); prepare();
}
export function forget(id) { for (let i; (i = P.ids.lastIndexOf(id)) >= 0;) removeAt(i); }
export function stop() {
  token++; audio.pause(); audio.removeAttribute('src'); audio.load();
  Object.assign(P, { ids: [], pos: -1, orig: null, playing: false, time: 0 });
  loadedId = null; changed(); save();
}

const ms = navigator.mediaSession;
function meta() {
  if (!ms) return;
  const t = hooks.track(current());
  ms.metadata = t ? new MediaMetadata({ title: t.title, artist: t.artist, album: t.album, artwork: [hooks.art(t)] }) : null;
  ms.playbackState = !t ? 'none' : P.playing ? 'playing' : 'paused';
  position();
}
function position() {
  const d = duration();
  try { if (d) ms?.setPositionState?.({ duration: d, position: Math.min(P.time, d), playbackRate: 1 }); } catch { /* valores ainda indisponíveis */ }
}

export async function init(h) {
  hooks = h;
  Object.assign(P, await db.get('kv', 'queue'), { playing: false });
  const id = current();
  P.ids = P.ids.filter(h.track);
  P.pos = P.ids.length ? Math.max(0, P.ids.indexOf(id)) : -1;
  if (current() !== id) P.time = 0;
  audio.onloadedmetadata = () => { if (seekTo) audio.currentTime = seekTo; seekTo = 0; position(); };
  audio.onplaying = () => { errors = 0; };
  audio.onplay = () => { P.playing = true; changed(); };
  audio.onpause = () => { if (audio.ended) return; P.playing = false; changed(); save(); };
  audio.ontimeupdate = () => {
    if (loadedId !== current() || stale || seekTo) return;
    P.time = audio.currentTime;
    if (!counted && P.time > Math.min(30, duration() / 2)) { counted = true; hooks.played(current()); }
    hooks.time();
  };
  audio.onended = () => skip(true);
  audio.onerror = () => {
    if (!audio.getAttribute('src')) return;
    hooks.error(current());
    if (++errors < P.ids.length && P.repeat !== 'one' && nextPos(true) >= 0) skip(true);
    else { P.playing = false; loadedId = null; changed(); }
  };
  document.addEventListener('visibilitychange', () => { if (document.hidden) save(); else if (audio.paused) stale = true; });
  addEventListener('pagehide', save);
  if (ms) {
    const on = (a, f) => { try { ms.setActionHandler(a, f); } catch { /* ação não suportada */ } };
    on('play', () => audio.paused && toggle());
    on('pause', () => audio.pause());
    on('nexttrack', () => skip());
    on('previoustrack', back);
    on('seekto', d => seek(d.seekTime));
    // Com avanço de 10 s registrado, o iOS troca os botões de faixa por eles: ficam desligados.
    on('seekforward', null); on('seekbackward', null);
  }
  meta(); prepare();
}
