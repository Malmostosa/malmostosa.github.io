// Port of Brand.kt / App.kt pieces: icons, the mascot, the rhinestone wordmark, buttons, avatars.
import mascotSvg from '../../../web/assets/mascotte.svg?raw';
import type { Chat } from '../core/model';
import { vm } from '../state';
import { h, s, type Child } from './dom';

// ---------------- icons (same strokes as the Android app, 24 x 24) ----------------

export const Icons: Record<string, string[]> = {
  chat: ['M4.5 12a7.5 7.5 0 1 1 3.4 6.3L4.5 19.5l1.2-3.3A7.4 7.4 0 0 1 4.5 12z'],
  chart: ['M4.5 19.5h15M7.5 16v-5M12 16V6.5M16.5 16v-8'],
  sulk: ['M7.5 9a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0 -9 0', 'M4.5 20c.8-3.6 3.8-5.5 7.5-5.5s6.7 1.9 7.5 5.5M7 18.5l10-1.5'],
  gear: ['M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0', 'M12 3.5v2.2M12 18.3v2.2M20.5 12h-2.2M5.7 12H3.5M18 6l-1.6 1.6M7.6 16.4 6 18M18 18l-1.6-1.6M7.6 7.6 6 6'],
  back: ['M14.5 5.5 8 12l6.5 6.5'],
  spark: ['M12 3.5c.6 4.2 2.3 5.9 6.5 6.5-4.2.6-5.9 2.3-6.5 6.5-.6-4.2-2.3-5.9-6.5-6.5 4.2-.6 5.9-2.3 6.5-6.5z', 'M18.5 15.5v4M16.5 17.5h4'],
  heart: ['M12 19.5s-7.5-4.4-7.5-9.6A4 4 0 0 1 12 7.6a4 4 0 0 1 7.5 2.3c0 5.2-7.5 9.6-7.5 9.6z'],
};

export function icon(name: string, label?: string): SVGElement {
  return s('svg', { class: 'icon', viewBox: '0 0 24 24', 'aria-hidden': label ? null : 'true', 'aria-label': label ?? null, role: label ? 'img' : null },
    ...Icons[name].map((d) => s('path', { d })));
}

// ---------------- mascot ----------------

export type Mood = 'GRUMPY' | 'THINKING' | 'SMILE' | 'PRECIOSA' | 'MALAMENTE';

/** The symbols of web/assets/mascotte.svg (tools/build_mascot.py), put once in the page; each mascot is a few <use> of them. */
export function installMascot() {
  const symbols = mascotSvg.replace(/^[\s\S]*?<svg[^>]*>/, '').replace(/<\/svg>\s*$/, '').replace(/<use [^>]*\/>/g, '');
  const holder = document.createElement('div');
  holder.hidden = true;
  holder.innerHTML = `<svg xmlns="http://www.w3.org/2000/svg">${symbols}</svg>`;
  document.body.prepend(holder);
}

/**
 * The embroidered girl with crossed arms (or the boy at his phone), as a line drawing, with a filled silhouette in
 * the background colour under the lines. MALAMENTE is the owner judged; the other moods are who they write to.
 */
export function mascot(mood: Mood, cls = '', label?: string): SVGElement {
  const p = vm.profile;
  const boy = mood === 'MALAMENTE' ? p.me === 'M' : p.them === 'M';
  const face = mood === 'MALAMENTE' ? 'GRUMPY' : mood;
  let parts: string[];
  if (!boy && face === 'PRECIOSA') parts = ['m-preciosa-fill', 'm-preciosa-body', 'm-preciosa'];
  else {
    const faceId = boy
      ? face === 'PRECIOSA' ? 'm-boy-precioso' : face === 'SMILE' || face === 'THINKING' ? 'm-boy-mystery' : 'm-malamente'
      : face === 'SMILE' ? 'm-smile' : 'm-grumpy';
    parts = boy ? ['m-malamente-fill', 'm-malamente-body', faceId] : ['m-fill', 'm-body', faceId];
  }
  return s('svg', { class: `mascot ${face === 'THINKING' ? 'thinking' : ''} ${cls}`, viewBox: '-20 -20 747 992', role: label ? 'img' : null,
    'aria-label': label ?? null, 'aria-hidden': label ? null : 'true' },
    ...parts.map((id, i) => s('use', { href: '#' + id, class: i === 0 ? 'knock' : 'line' })));
}

// ---------------- wordmark ----------------

export function wordmark(cls = ''): HTMLElement {
  return h('div', { class: `brand ${cls}`, role: 'img', 'aria-label': 'sei Malmostosa' },
    h('span', { class: 'brand-sei', 'aria-hidden': 'true' }, 'sei♥'),
    h('span', { class: 'wordmark-text', 'aria-hidden': 'true' }, 'MALMOSTOSA'));
}

// ---------------- controls ----------------

/** The pink pill with paint dripping from its bottom edge. */
export function paintButton(text: string, onclick: () => void, disabled = false): HTMLElement {
  return h('button', { class: 'btn-paint', type: 'button', disabled, onclick },
    text,
    s('svg', { class: 'drips', viewBox: '0 0 200 26', preserveAspectRatio: 'none', 'aria-hidden': 'true' },
      s('path', { d: 'M18 0h10v9c0 3-5 3-5 0zM52 0h8v17c0 4-6 4-6 0zM96 0h12v6c0 3-6 3-6 0zM131 0h8v21c0 4-7 4-7 0zM170 0h9v11c0 3.5-6 3.5-6 0z' })));
}

export function lineButton(text: string, onclick: () => void, opts: { active?: boolean; disabled?: boolean; cls?: string } = {}): HTMLElement {
  return h('button', { class: `btn-line ${opts.active ? 'done' : ''} ${opts.cls ?? ''}`, type: 'button', disabled: opts.disabled ?? false, onclick }, text);
}

/** One row of options, one of them on. */
export function choice<T>(options: [T, string][], selected: T, onSelect: (v: T) => void, label?: string): HTMLElement {
  return h('div', { class: 'choice', role: 'radiogroup', 'aria-label': label ?? null },
    ...options.map(([v, l]) => h('button', { type: 'button', role: 'radio', 'aria-checked': String(v === selected), class: v === selected ? 'on' : '', onclick: () => onSelect(v) }, l)));
}

export function avatar(name: string, size = 40): HTMLElement {
  // whole characters, not UTF-16 halves; stylised letters folded to plain ones
  const initials = name.normalize('NFKC').split(/\s+/).filter(Boolean).slice(0, 2).map((w) => String.fromCodePoint(w.codePointAt(0)!).toUpperCase()).join('');
  return h('span', { class: 'avatar', 'aria-hidden': 'true', style: { width: `${size}px`, height: `${size}px`, fontSize: `${Math.round(size * 0.33)}px` } }, initials);
}

export function searchField(value: string, placeholder: string, oninput: (v: string) => void): HTMLInputElement {
  return h('input', { class: 'search', type: 'search', value, placeholder, 'aria-label': placeholder, autocomplete: 'off', autocapitalize: 'off', spellcheck: 'false',
    oninput: (e: Event) => oninput((e.target as HTMLInputElement).value) });
}

export function screenTitle(title: string, subtitle: string | null): HTMLElement {
  return h('header', { class: 'screen-title' }, h('h1', null, title), subtitle ? h('p', { class: 'muted small' }, subtitle) : null);
}

export function demoBanner(onImport?: () => void): HTMLElement {
  return h('div', { class: 'demo' },
    h('p', null, 'Dati di esempio. Importa il tuo export dalle impostazioni per vedere le tue chat.'),
    onImport ? lineButton('Importa', onImport) : null);
}

export function hairline(): HTMLElement {
  return h('hr', { class: 'hairline' });
}

/** "prima: @giulia.rx, Giulia R." when the chat had another username or name in an earlier export. */
export function aliasText(chat: Chat | undefined): string | null {
  if (!chat) return null;
  const old = [...new Set(chat.names.slice(0, -1).flatMap((a) => [a.handle !== chat.handle ? `@${a.handle}` : null, a.name !== chat.name ? a.name : null]).filter((x): x is string => !!x))];
  return old.length ? `prima: ${old.join(', ')}` : null;
}

export function panel(title: string, opts: { note?: string; legend?: boolean; legendThem?: string }, ...content: Child[]): HTMLElement {
  return h('section', { class: 'panel' },
    h('div', { class: 'panel-head' },
      h('h2', null, title),
      opts.legend ? h('div', { class: 'legend' },
        h('span', null, h('i', { class: 'key me' }), 'Tu'),
        h('span', null, h('i', { class: 'key them' }), opts.legendThem ?? 'Gli altri')) : null),
    opts.note ? h('p', { class: 'note' }, opts.note) : null,
    h('div', { class: 'panel-body' }, ...content));
}
