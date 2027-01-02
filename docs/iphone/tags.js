// Lê título, artista, álbum, número e capa de MP3 (ID3v2), M4A (ilst) e FLAC. Nunca lança erro: sem etiqueta, usa o nome do arquivo.
const text = (enc, b) => new TextDecoder(enc).decode(b);
const fourcc = (b, o) => String.fromCharCode(b[o], b[o + 1], b[o + 2], b[o + 3]);

function id3Text(b) {
  const body = b.subarray(1);
  let s;
  if (b[0] === 1) s = body[0] === 0xfe && body[1] === 0xff ? text('utf-16be', body) : text('utf-16le', body);
  else s = text(['windows-1252', '', 'utf-16be', 'utf-8'][b[0]] || 'windows-1252', body);
  return s.replace(/^\0+/, '').split('\0')[0].trim();
}

function unsync(b) {
  const out = new Uint8Array(b.length);
  let n = 0;
  for (let i = 0; i < b.length; i++) {
    out[n++] = b[i];
    if (b[i] === 0xff && b[i + 1] === 0) i++;
  }
  return out.subarray(0, n);
}

function picture(b, v22) {
  const wide = b[0] === 1 || b[0] === 2;
  let p = 1, mime;
  if (v22) { mime = text('latin1', b.subarray(1, 4)) === 'PNG' ? 'image/png' : 'image/jpeg'; p = 4; }
  else { const e = b.indexOf(0, 1); mime = text('latin1', b.subarray(1, e)); p = e + 1; }
  p++; // tipo da imagem
  if (wide) { while (p + 1 < b.length && (b[p] || b[p + 1])) p += 2; p += 2; }
  else p = b.indexOf(0, p) + 1;
  return new Blob([b.slice(p)], { type: mime.includes('/') ? mime : 'image/jpeg' });
}

function id3(b, t) {
  const ver = b[3], safe = (x, o) => (x[o] << 21) | (x[o + 1] << 14) | (x[o + 2] << 7) | x[o + 3];
  const big = (x, o) => x[o] * 16777216 + (x[o + 1] << 16) + (x[o + 2] << 8) + x[o + 3];
  let d = b.subarray(10, 10 + safe(b, 6)), p = 0;
  if (b[5] & 0x80 && ver < 4) d = unsync(d);
  if (b[5] & 0x40 && ver > 2) p = ver === 4 ? safe(d, 0) : big(d, 0) + 4;
  const head = ver === 2 ? 6 : 10;
  const map = { TIT2: 'title', TT2: 'title', TPE1: 'artist', TP1: 'artist', TPE2: 'albumArtist', TP2: 'albumArtist', TALB: 'album', TAL: 'album', TRCK: 'no', TRK: 'no' };
  while (p + head < d.length && d[p]) {
    const id = text('latin1', d.subarray(p, p + (ver === 2 ? 3 : 4)));
    const size = ver === 2 ? (d[p + 3] << 16) | (d[p + 4] << 8) | d[p + 5] : ver === 4 ? safe(d, p + 4) : big(d, p + 4);
    const fl = ver === 2 ? 0 : d[p + 9];
    p += head;
    if (size <= 0 || p + size > d.length) break;
    let f = d.subarray(p, p + size);
    p += size;
    if (ver === 4) { if (fl & 1) f = f.subarray(4); if (fl & 2) f = unsync(f); if (fl & 12) continue; }
    else if (ver === 3 && fl & 0xc0) continue;
    if (map[id]) t[map[id]] ||= id3Text(f);
    else if ((id === 'APIC' || id === 'PIC') && !t.picture) t.picture = picture(f, ver === 2);
  }
}

function mp4(b, t) {
  const dv = new DataView(b.buffer, b.byteOffset, b.byteLength);
  const walk = (s, e, fn) => {
    while (s + 8 <= e) {
      let n = dv.getUint32(s), h = 8;
      if (n === 1) { n = Number(dv.getBigUint64(s + 8)); h = 16; }
      if (n === 0) n = e - s;
      if (n < h || s + n > e) return;
      fn(fourcc(b, s + 4), s + h, s + n);
      s += n;
    }
  };
  const map = { '©nam': 'title', '©ART': 'artist', aART: 'albumArtist', '©alb': 'album' };
  const item = (k, s, e) => walk(s, e, (d, x, y) => {
    if (d !== 'data') return;
    const v = b.subarray(x + 8, y);
    if (map[k]) t[map[k]] ||= text('utf-8', v).trim();
    else if (k === 'trkn') t.no ||= String((v[2] << 8) | v[3]);
    else if (k === 'covr') t.picture ||= new Blob([v.slice()], { type: v[0] === 0x89 ? 'image/png' : 'image/jpeg' });
  });
  const down = (k, s, e) => {
    if (k === 'moov' || k === 'udta') walk(s, e, down);
    else if (k === 'meta') walk(s + 4, e, down);
    else if (k === 'ilst') walk(s, e, item);
  };
  walk(0, b.length, down);
}

function flac(b, t) {
  const dv = new DataView(b.buffer, b.byteOffset, b.byteLength);
  const map = { TITLE: 'title', ARTIST: 'artist', ALBUMARTIST: 'albumArtist', ALBUM: 'album', TRACKNUMBER: 'no' };
  let p = 4, last = false;
  while (!last && p + 4 < b.length) {
    last = !!(b[p] & 0x80);
    const type = b[p] & 0x7f, n = dv.getUint32(p) & 0xffffff;
    let q = p + 4;
    p = q + n;
    if (type === 4) {
      q += 4 + dv.getUint32(q, true);
      let c = dv.getUint32(q, true);
      for (q += 4; c-- > 0 && q < p;) {
        const len = dv.getUint32(q, true), s = text('utf-8', b.subarray(q + 4, q + 4 + len)), i = s.indexOf('=');
        const k = map[s.slice(0, i).toUpperCase()];
        if (k) t[k] ||= s.slice(i + 1).trim();
        q += 4 + len;
      }
    } else if (type === 6 && !t.picture) {
      const m = dv.getUint32(q + 4), mime = text('latin1', b.subarray(q + 8, q + 8 + m));
      q += 8 + m;
      q += 4 + dv.getUint32(q) + 16;
      t.picture = new Blob([b.slice(q + 4, q + 4 + dv.getUint32(q))], { type: mime });
    }
  }
}

export function readTags(buffer, name) {
  const b = new Uint8Array(buffer), t = {};
  try {
    if (text('latin1', b.subarray(0, 3)) === 'ID3') id3(b, t);
    else if (fourcc(b, 4) === 'ftyp') mp4(b, t);
    else if (fourcc(b, 0) === 'fLaC') flac(b, t);
  } catch { /* etiqueta danificada: fica o que já foi lido */ }
  if (!t.title) {
    const base = name.replace(/\.[^.]+$/, '').replace(/_/g, ' ').trim();
    const m = !t.artist && base.match(/^(?!\d+ - )(.+?) - (.+)$/);
    if (m) { t.artist = m[1]; t.title = m[2]; } else t.title = base;
  }
  return { title: t.title, artist: t.artist || t.albumArtist || '', albumArtist: t.albumArtist || '', album: t.album || '', no: parseInt(t.no) || 0, picture: t.picture };
}
