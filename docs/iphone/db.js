// Tudo fica no IndexedDB deste aparelho. Nada é enviado.
let db;
const wait = r => new Promise((ok, no) => { r.onsuccess = () => ok(r.result); r.onerror = () => no(r.error); });

export async function open() {
  const r = indexedDB.open('music-player', 1);
  r.onupgradeneeded = () => {
    r.result.createObjectStore('tracks', { keyPath: 'id' });
    r.result.createObjectStore('covers', { keyPath: 'id' });
    r.result.createObjectStore('files');
    r.result.createObjectStore('kv');
  };
  db = await wait(r);
}
export const all = store => wait(db.transaction(store).objectStore(store).getAll());
export const get = (store, key) => wait(db.transaction(store).objectStore(store).get(key));

// Grava várias coisas juntas: ou entra tudo, ou nada.
export function write(stores, fn) {
  return new Promise((ok, no) => {
    const tx = db.transaction(stores, 'readwrite');
    tx.oncomplete = () => ok();
    tx.onabort = tx.onerror = () => no(tx.error || new Error('gravação cancelada'));
    fn(s => tx.objectStore(s));
  });
}
export const setKv = (k, v) => write(['kv'], s => s('kv').put(v, k));
