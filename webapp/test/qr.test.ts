// As in FunnelTest.kt: the QR code drawn on the recap opens the site.
import jsQR from 'jsqr';
import { expect, it } from 'vitest';
import { qrMatrix, qrRects, SITE } from '../src/core/qr';

it('the recap QR code decodes to the site', () => {
  const m = qrMatrix(SITE);
  const cell = 6, quiet = 4, size = (m.length + 2 * quiet) * cell;
  const px = new Uint8ClampedArray(size * size * 4).fill(255);
  m.forEach((row, r) => row.forEach((dark, c) => {
    if (!dark) return;
    for (let y = 0; y < cell; y++) for (let x = 0; x < cell; x++) {
      const i = (((r + quiet) * cell + y) * size + (c + quiet) * cell + x) * 4;
      px[i] = px[i + 1] = px[i + 2] = 9;
    }
  }));
  expect(jsQR(px, size, size)?.data).toBe(SITE);
});

it('the code as the recap paints it (210 px, 10 px of white around) decodes too', () => {
  const W = 230, px = new Uint8ClampedArray(W * W * 4).fill(255);
  for (const [x, y, w, h] of qrRects(SITE, 10, 10, 210)) {
    for (let yy = Math.round(y); yy < Math.round(y + h); yy++) for (let xx = Math.round(x); xx < Math.round(x + w); xx++) {
      const i = (yy * W + xx) * 4;
      px[i] = px[i + 1] = px[i + 2] = 9;
    }
  }
  expect(jsQR(px, W, W)?.data).toBe(SITE);
});
