// The QR code on the shareable recap, encoded on the device (qrcode-generator, MIT; no network).
import qrcode from 'qrcode-generator';

export const SITE = 'https://davide-santaniello-eng.github.io/Malmostosa/';
export const SITE_SHORT = 'davide-santaniello-eng.github.io/Malmostosa';

/** The dark modules of the QR code for [text], row by row (no margin). */
export function qrMatrix(text: string): boolean[][] {
  const q = qrcode(0, 'L');
  q.addData(text, 'Byte');
  q.make();
  const n = q.getModuleCount();
  return Array.from({ length: n }, (_, r) => Array.from({ length: n }, (_, c) => q.isDark(r, c)));
}

/** The rectangles the recap paints for the code: a [size] px square at (x, y), cells overlapping by half a pixel as on Android. */
export function qrRects(text: string, x: number, y: number, size: number): [number, number, number, number][] {
  const m = qrMatrix(text);
  const cell = size / m.length;
  const out: [number, number, number, number][] = [];
  m.forEach((row, r) => row.forEach((dark, c) => { if (dark) out.push([x + c * cell, y + r * cell, cell + 0.5, cell + 0.5]); }));
  return out;
}
