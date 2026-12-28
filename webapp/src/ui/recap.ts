// Port of Recap.kt: the shareable recap of "Sei un Malamente?", a 1080x1920 story drawn on the device (no network)
// and handed to the share sheet. Only the owner's own counts and label go in it: no names, no messages.
import logoUrl from '../../../site/img/logo.png';
import mascotSvg from '../../../site/img/malmostosa.svg?raw';
import type { Profile } from '../core/profile';
import { capitalize } from '../core/util';
import { lineButton } from './brand';
import { h } from './dom';

export interface RecapData { label: string; mal: number; mis: number; pre: number; why: string[]; next: string | null; progress: number }

const W = 1080, H = 1920;
const PINK = '#FF2E88', INK = '#F3EEF0', INK2 = '#A79DA2', BG = '#090909';

function image(src: string): Promise<HTMLImageElement> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = reject;
    img.src = src;
  });
}

/** The owner's own figure, as a standalone SVG: arms crossed (girl) or grumpy at the phone (boy). */
async function mascotImage(boy: boolean, strokeWidth: number): Promise<HTMLImageElement> {
  const symbols = mascotSvg.replace(/^[\s\S]*?<svg[^>]*>/, '').replace(/<\/svg>\s*$/, '').replace(/<use [^>]*\/>/g, '');
  const ids = boy ? ['m-malamente-fill', 'm-malamente-body', 'm-malamente'] : ['m-fill', 'm-body', 'm-grumpy'];
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 707 952" width="707" height="952" color="${PINK}" stroke-width="${strokeWidth}">${symbols}` +
    `<use href="#${ids[0]}" color="${BG}"/><use href="#${ids[1]}"/><use href="#${ids[2]}"/></svg>`;
  const url = URL.createObjectURL(new Blob([svg], { type: 'image/svg+xml' }));
  try { return await image(url); } finally { setTimeout(() => URL.revokeObjectURL(url), 1000); }
}

/** Wraps text into lines that fit [width]; draws them from [y] (top) and returns the y below the block. */
function block(cv: CanvasRenderingContext2D, s: string, x: number, y: number, font: string, size: number, color: string, width = W - 160): number {
  cv.font = font; cv.fillStyle = color; cv.textBaseline = 'top';
  const lh = size * 1.3;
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

export async function drawRecap(p: Profile, d: RecapData): Promise<HTMLCanvasElement> {
  const paint = '"Rubik Wet Paint", sans-serif', brush = '"Nanum Brush Script", cursive', text = '"Montserrat", sans-serif';
  await Promise.all([`150px ${paint}`, `72px ${brush}`, `500 44px ${text}`].map((f) => document.fonts.load(f).catch(() => [])));
  const canvas = document.createElement('canvas');
  canvas.width = W; canvas.height = H;
  const cv = canvas.getContext('2d')!;
  cv.fillStyle = BG; cv.fillRect(0, 0, W, H);

  // the rhinestone wordmark, as on the app's header
  const logo = await image(logoUrl);
  const lw = 620;
  cv.drawImage(logo, 80, 110, lw, (lw * logo.naturalHeight) / logo.naturalWidth);

  // the mascot, 500 px tall at the right
  const s = 500 / 952;
  const m = await mascotImage(p.me === 'M', 11 / 0.65);
  cv.drawImage(m, W - 707 * s - 60, 330, 707 * s, 500);

  // the verdict
  block(cv, `Con ${p.t('le', 'i')} ${p.girls}\nsono`, 80, 560, `500 62px ${text}`, 62, INK, 520);
  let y = block(cv, capitalize(p.myLabel(d.label)), 76, 820, `150px ${paint}`, 150, PINK, W - 120);

  y += 20;
  const rows: [string, number][] = [[p.myLabel('malmostosa'), d.mal], [p.myLabel('misteriosa'), d.mis], [p.myLabel('preciosa'), d.pre]];
  cv.textBaseline = 'alphabetic';
  for (const [name, n] of rows) {
    cv.font = `96px ${paint}`; cv.fillStyle = PINK;
    cv.fillText(String(n), 80, y + 90);
    const nw = cv.measureText(String(n)).width;
    cv.font = `72px ${brush}`; cv.fillStyle = INK;
    cv.fillText(`chat da ${name}`, 80 + nw + 28, y + 84);
    y += 104;
  }

  y += 10;
  if (d.why.length) {
    const mine = d.why.map((w) => w.replace('scrivi', 'scrivo').replace('chiudi', 'chiudo').replace('rispondi', 'rispondo')).join(', ');
    y = block(cv, `Quando sono ${p.myLabel('malmostosa')}: ${mine}.`, 80, y, `500 44px ${text}`, 44, INK);
  }

  // the bar to the next level
  y += 40;
  const bar = (w: number, color: string) => { cv.fillStyle = color; cv.beginPath(); cv.roundRect(80, y, w, 34, 17); cv.fill(); };
  bar(W - 160, '#2A2629');
  bar((W - 160) * Math.min(1, Math.max(0.04, d.progress)), PINK);
  block(cv, d.next ? `${Math.round(d.progress * 100)}% verso ${p.myLabel(d.next)}` : 'Livello massimo raggiunto', 80, y + 54, `500 40px ${text}`, 40, INK2);

  block(cv, 'Misurato sulle mie chat di Instagram, sul telefono, con Malmostosa.', 80, H - 130, `500 34px ${text}`, 34, INK2);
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
 * Draws the recap, then shows it with "Condividi": Safari lets the share sheet open only right on a tap, so the image
 * must be ready before it. iPhone: the share sheet with the image (Instagram story, post…); elsewhere a download.
 */
export async function shareRecap(p: Profile, d: RecapData): Promise<void> {
  const canvas = await drawRecap(p, d);
  const blob = await new Promise<Blob | null>((r) => canvas.toBlob(r, 'image/png'));
  if (!blob) return;
  const file = new File([blob], 'malmostosa-recap.png', { type: 'image/png' });
  const url = URL.createObjectURL(blob);
  const status = h('p', { class: 'small pink', role: 'status' });
  const canFiles = !!navigator.canShare?.({ files: [file] });
  const dlg = h('dialog', { class: 'sheet', 'aria-labelledby': 'recap-title' },
    h('h2', { id: 'recap-title' }, 'Il tuo recap'),
    h('p', { class: 'muted small' }, 'Solo le tue etichette e i tuoi numeri: niente nomi, niente messaggi.'),
    h('img', { class: 'recap-preview', src: url, alt: 'Il recap da condividere', width: '1080', height: '1920' }),
    status,
    h('div', { class: 'row-2 wrap' },
      lineButton(canFiles ? 'Condividi' : 'Scarica', async () => {
        if (!canFiles) { download(blob, file.name); return; }
        try { await navigator.share({ files: [file] }); }
        catch (e) {
          if (e instanceof DOMException && e.name === 'AbortError') return;
          download(blob, file.name);
          status.textContent = 'Non riesco ad aprire la condivisione: l\'ho scaricato.';
        }
      }, { active: true }),
      canFiles ? lineButton('Scarica', () => download(blob, file.name)) : null,
      lineButton('Chiudi', () => dlg.close())));
  dlg.addEventListener('close', () => { dlg.remove(); URL.revokeObjectURL(url); });
  document.body.append(dlg);
  dlg.showModal();
}
