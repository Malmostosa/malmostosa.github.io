// Port of Recap.kt: the shareable recap of "Sei un Malamente?", a 1080x1920 story drawn on the device (no network), on
// a black or white ground, previewed, then handed to the share sheet. It points back to Malmostosa three ways: the
// wordmark, a QR code to the site and the address in words; the link also goes to the clipboard, for Instagram's link
// sticker. Only the owner's own counts and label go in it: no names, no messages.
import logoUrl from '../../../site/img/logo.png';
import mascotSvg from '../../../web/assets/mascotte.svg?raw';
import type { Profile } from '../core/profile';
import { qrRects, SITE, SITE_SHORT } from '../core/qr';
import { capitalize } from '../core/util';
import { choice, lineButton, paintButton } from './brand';
import { h } from './dom';

export interface RecapData { label: string; mal: number; mis: number; pre: number; why: string[]; next: string | null; progress: number }

const W = 1080, H = 1920;

interface Look { bg: string; surface: string; ink: string; ink2: string; pink: string; band: string; onBand: string; track: string }
const DARK: Look = { bg: '#090909', surface: '#1B181A', ink: '#F3EEF0', ink2: '#A79DA2', pink: '#FF2E88', band: '#E8106E', onBand: '#090909', track: '#2A2629' };
const LIGHT: Look = { bg: '#F7F3F5', surface: '#FFFFFF', ink: '#161214', ink2: '#675C62', pink: '#C4095B', band: '#E8106E', onBand: '#090909', track: '#E4D9DF' };

const PAINT = '"Rubik Wet Paint", sans-serif', BRUSH = '"Nanum Brush Script", cursive', TEXT = '"Montserrat", sans-serif';

/**
 * The recap's two phrases for the level reached: the line under the bar and the question in the band to whoever sees
 * the story. The top (malamente or malmostosa) is the goal, so the tone goes from apologetic to proud.
 */
export function lines(p: Profile, d: RecapData): [string, string] {
  const boy = p.me === 'M';
  if (d.label === 'malmostosa') return [boy ? 'Gli occhi, chico. Non mentono mai.' : 'Malmostosa e peligrosa: visualizzo e non rispondo.', 'Riesci a fare peggio di me?'];
  if (d.label === 'misteriosa') return [boy ? 'Né carne né pesce: rispondo quando mi va.' : "Un po' angelo, un po' visualizzato.", `E tu quanto sei ${boy ? 'malamente' : 'malmostosa'}?`];
  return [boy ? "Husband material: manca solo l'anello." : 'Wifey material: mi basta fare gli occhi dolci.', `Scommetti che sei più ${p.myLabel('malmostosa')} di me?`];
}

/** "scrivi poco" said by the owner about themself: "scrivo poco". */
export function firstPerson(reason: string): string {
  return reason.replaceAll('scrivi', 'scrivo').replaceAll('chiudi tu', 'chiudo io').replaceAll('rispondi', 'rispondo');
}

function image(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = reject;
    img.src = src;
  });
}

/** The symbols that draw the owner at a level, as in the app: malamente in shades, misterioso, precioso; she sulks, smiles or glows. */
export function mascotIds(boy: boolean, label: string): [string, string, string] {
  if (boy) return ['m-malamente-fill', 'm-malamente-body', label === 'malmostosa' ? 'm-malamente' : label === 'misteriosa' ? 'm-boy-mystery' : 'm-boy-precioso'];
  if (label === 'malmostosa') return ['m-fill', 'm-body', 'm-grumpy'];
  if (label === 'misteriosa') return ['m-fill', 'm-body', 'm-smile'];
  return ['m-preciosa-fill', 'm-preciosa-body', 'm-preciosa'];
}

/** The owner's own figure at their level, as a standalone SVG. */
async function mascotImage(boy: boolean, label: string, k: Look, strokeWidth: number): Promise<HTMLImageElement> {
  const symbols = mascotSvg.replace(/^[\s\S]*?<svg[^>]*>/, '').replace(/<\/svg>\s*$/, '').replace(/<use [^>]*\/>/g, '');
  const ids = mascotIds(boy, label);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 707 952" width="707" height="952" color="${k.pink}" stroke-width="${strokeWidth}">${symbols}` +
    `<use href="#${ids[0]}" color="${k.bg}"/><use href="#${ids[1]}"/><use href="#${ids[2]}"/></svg>`;
  const url = URL.createObjectURL(new Blob([svg], { type: 'image/svg+xml' }));
  try { return await image(url); } finally { setTimeout(() => URL.revokeObjectURL(url), 1000); }
}

function round(cv: CanvasRenderingContext2D, x: number, y: number, w: number, hh: number, r: number, color: string) {
  cv.fillStyle = color;
  cv.beginPath();
  cv.roundRect(x, y, w, hh, r);
  cv.fill();
}

/** Wraps text into lines that fit [width]; draws them from [y] (top) and returns the y below the block. */
function block(cv: CanvasRenderingContext2D, s: string, x: number, y: number, font: string, size: number, color: string, width = W - 160): number {
  cv.font = font; cv.fillStyle = color; cv.textBaseline = 'top';
  const lh = size * 1.25;
  for (const para of s.split('\n')) {
    let line = '';
    for (const w of para.split(' ')) {
      const t = line ? `${line} ${w}` : w;
      if (line && cv.measureText(t).width > width) { cv.fillText(line, x, y); y += lh; line = w; } else line = t;
    }
    cv.fillText(line, x, y); y += lh;
  }
  return y;
}

/** A letter-spaced line (canvas letterSpacing is not in Safari 16.4). */
function spaced(cv: CanvasRenderingContext2D, s: string, x: number, y: number, font: string, color: string, em: number, size: number) {
  cv.font = font; cv.fillStyle = color; cv.textBaseline = 'top';
  for (const ch of s) { cv.fillText(ch, x, y); x += cv.measureText(ch).width + em * size; }
}

export async function drawRecap(p: Profile, d: RecapData, light = false): Promise<HTMLCanvasElement> {
  const k = light ? LIGHT : DARK;
  await Promise.all([`168px ${PAINT}`, `88px ${BRUSH}`, `500 40px ${TEXT}`, `700 40px ${TEXT}`].map((f) => document.fonts.load(f).catch(() => [])));
  const canvas = document.createElement('canvas');
  canvas.width = W; canvas.height = H;
  const cv = canvas.getContext('2d')!;
  cv.fillStyle = k.bg; cv.fillRect(0, 0, W, H);

  // the rhinestone wordmark, always on its own dark ground (as in the app's header)
  const logo = await image(logoUrl);
  const lw = 520, lh = (lw * logo.naturalHeight) / logo.naturalWidth;
  if (light) round(cv, 60, 84, lw + 40, lh + 40, 28, '#090909');
  cv.drawImage(logo, 80, 104, lw, lh);
  spaced(cv, `IL MIO MALMOSTOMETRO · ${new Date().getFullYear()}`, 80, 270, `700 34px ${TEXT}`, k.pink, 0.12, 34);

  // the owner's own mascot, big, on the right (stroke 12 px once scaled, as on Android)
  const s = 460 / 952;
  cv.drawImage(await mascotImage(p.me === 'M', d.label, k, 12 / s), W - 707 * s - 40, 330, 707 * s, 460);

  // the verdict and how far to the top
  block(cv, `Con ${p.t('le', 'i')} ${p.girls}\nsono`, 80, 400, `500 66px ${TEXT}`, 66, k.ink, 470);
  // the label on one line: the size comes down until it fits ("Malamente" is wider than "Preciosa")
  const label = capitalize(p.myLabel(d.label));
  let size = 168;
  cv.font = `${size}px ${PAINT}`;
  while (cv.measureText(label).width > W - 150 && size > 90) { size -= 4; cv.font = `${size}px ${PAINT}`; }
  let y = block(cv, label, 74, 790 + (168 - size) * 0.7, `${size}px ${PAINT}`, size, k.pink, W - 120);
  y = block(cv, `${p.myLabel('malmostosa')} al ${Math.round(d.progress * 100)}%`, 80, y - 10, `88px ${BRUSH}`, 88, k.ink);
  y += 16;
  round(cv, 80, y, W - 160, 30, 15, k.track);
  round(cv, 80, y, (W - 160) * Math.min(1, Math.max(0.04, d.progress)), 30, 15, k.pink);
  y += 64;

  // the line under the bar, by level: ironic, in the first person
  const [under, question] = lines(p, d);
  y = block(cv, under, 80, y, `500 40px ${TEXT}`, 40, k.ink) + 40;

  // three cards: the chats per level
  const cw = (W - 160 - 2 * 24) / 3;
  ([[d.mal, p.myLabel('malmostosa')], [d.mis, p.myLabel('misteriosa')], [d.pre, p.myLabel('preciosa')]] as [number, string][]).forEach(([n, name], i) => {
    const x = 80 + i * (cw + 24);
    round(cv, x, y, cw, 190, 28, k.surface);
    cv.textBaseline = 'alphabetic';
    cv.font = `92px ${PAINT}`; cv.fillStyle = k.pink; cv.fillText(String(n), x + 30, y + 104);
    cv.font = `500 28px ${TEXT}`; cv.fillStyle = k.ink2; cv.fillText('chat da', x + 30, y + 140);
    cv.font = `700 28px ${TEXT}`; cv.fillStyle = k.ink; cv.fillText(name, x + 30, y + 172);
  });

  // the way back to Malmostosa: a band with the QR code to the site and the address in words
  const top = H - 350;
  round(cv, 60, top, W - 120, 280, 40, k.band);
  const q = 210, qx = 100, qy = top + 30;
  round(cv, qx - 10, qy - 10, q + 20, q + 20, 18, '#FFFFFF');
  cv.fillStyle = '#090909';
  for (const [x, yy, w, hh] of qrRects(SITE, qx, qy, q)) cv.fillRect(x, yy, w, hh);
  const tx = qx + q + 50, tw = W - 100 - tx;
  let ty = block(cv, question, tx, top + 28, `700 42px ${TEXT}`, 42, k.onBand, tw);
  ty = block(cv, 'Inquadra il codice e scoprilo con Malmostosa.', tx, ty + 8, `500 28px ${TEXT}`, 28, k.onBand, tw);
  block(cv, SITE_SHORT, tx, ty + 12, `700 22px ${TEXT}`, 22, k.onBand, tw);
  return canvas;
}

function download(blob: Blob, name: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url; a.download = name;
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 5000);
}

/**
 * "Crea il recap": the recap as it will be shared, black or white, before leaving the app. The picture is ready before
 * the tap on Condividi, because Safari opens the share sheet only right on a tap.
 */
export function openRecap(p: Profile, d: RecapData) {
  let light = false;
  let file: File | null = null;
  let url: string | null = null;
  const status = h('p', { class: 'small pink center', role: 'status' });
  const img = h('img', { class: 'recap-full', alt: 'Anteprima del recap da condividere', width: '1080', height: '1920' });
  const looks = h('div', { class: 'recap-looks' });
  const render = async () => {
    looks.replaceChildren(choice<boolean>([[false, 'Sfondo nero'], [true, 'Sfondo bianco']], light, (v) => { light = v; void render(); }, 'Sfondo'));
    file = null;
    const canvas = await drawRecap(p, d, light);
    const blob = await new Promise<Blob | null>((r) => canvas.toBlob(r, 'image/png'));
    if (!blob) return;
    file = new File([blob], 'malmostosa-recap.png', { type: 'image/png' });
    if (url) URL.revokeObjectURL(url);
    url = URL.createObjectURL(blob);
    img.src = url;
  };
  const share = () => {
    const f = file;
    if (!f) return;
    // both start on the tap: the link for Instagram's link sticker, then the share sheet
    navigator.clipboard?.writeText(SITE).then(() => { status.textContent = 'Link copiato: nella storia incollalo con lo sticker Link'; }, () => {});
    if (navigator.canShare?.({ files: [f] })) {
      navigator.share({ files: [f], text: `Misurati anche tu con Malmostosa: ${SITE}` }).catch((e) => {
        if (!(e instanceof DOMException && e.name === 'AbortError')) download(f, f.name);
      });
    } else download(f, f.name);
  };
  const dlg = h('dialog', { class: 'recap-sheet', 'aria-labelledby': 'recap-title' },
    h('div', { class: 'row-between' }, h('h2', { id: 'recap-title' }, 'Il tuo recap'), lineButton('Chiudi', () => dlg.close())),
    looks,
    h('div', { class: 'recap-frame' }, img),
    h('p', { class: 'muted small center' }, 'Condividendo, il link a Malmostosa finisce negli appunti: nella storia incollalo con lo sticker Link.'),
    status,
    h('div', { class: 'center recap-share' }, paintButton('Condividi', share)));
  dlg.addEventListener('close', () => { dlg.remove(); if (url) URL.revokeObjectURL(url); });
  document.body.append(dlg);
  dlg.showModal();
  void render();
}
