// Port of StatsScreen.kt: "Le tue chat", the analytics.
import * as Funnel from '../core/funnel';
import * as Links from '../core/links';
import type { Profile } from '../core/profile';
import * as RedFlags from '../core/redflags';
import * as Stats from '../core/stats';
import { capitalize, MESI } from '../core/util';
import type { Verdict } from '../core/verdicts';
import { changed, counted, openContact, setLabel, setLink, setOnlyMarked, setPeriod, vm, zone, type Loaded } from '../state';
import { shareRecap } from './recap';
import { aliasText, avatar, demoBanner, hairline, lineButton, mascot, panel, screenTitle } from './brand';
import { h, n, s } from './dom';
import { linkPicker } from './linkpicker';

const pct = (p: number | null) => (p === null || Number.isNaN(p) ? '—' : `${Math.round(p * 100)}%`);
export const minutes = (m: number | null) => m === null ? '—' : m < 1 ? '<1 min' : m < 60 ? `${m} min` : m < 1440 ? `${Math.round(m / 60)} h` : `${Math.round(m / 1440)} g`;
const monthShort = (ym: string) => `${MESI[Number(ym.slice(5)) - 1]} ${ym.slice(2, 4)}`;
const GIORNI = ['Lun', 'Mar', 'Mer', 'Gio', 'Ven', 'Sab', 'Dom'];
const plural = (k: number, one: string, many: string) => `${n(k)} ${k === 1 ? one : many}`;

const ui = { whoOpen: false, linking: null as string | null, flagsAll: false, badAll: false, unlinkedAll: false };

export function statsScreen(l: Loaded): HTMLElement {
  const pf = vm.profile;
  if (ui.linking) {
    const ch = l.data.chats.find((c) => c.id === ui.linking);
    if (ch) return linkPicker(l.data, ch, vm.links.get(ch.id) ?? null, (u) => { ui.linking = null; setLink(ch.id, u); }, () => { ui.linking = null; changed(); });
  }
  const only = vm.onlyMarked;
  const shown = only ? vm.markedAnalytics : l.analytics;
  const a = shown ?? l.analytics;
  const countedN = l.data.chats.filter((c) => counted(l, c.id)).length;
  const subtitle = shown === null ? 'Calcolo…'
    : a.rangeFrom === null ? (only ? 'Nessuna chat segnata: scegline qualcuna da "Scegli chi conta".' : "Nessuna chat privata nell'export.")
    : `${only ? 'Solo le chat segnate' : 'Chat private'}, da ${a.rangeFrom} a ${a.rangeTo}`;
  const unlinked = l.data.chats.filter((c) => counted(l, c.id) && !vm.links.has(c.id) && !vm.manualLinks.has(c.id)).sort((x, y) => y.messages.length - x.messages.length);
  return h('div', { class: 'screen stats' },
    l.demo ? demoBanner() : null,
    h('div', { class: 'stats-title' }, screenTitle('Le tue chat', subtitle), mascot('GRUMPY', 'mascot-stats')),
    facts(a),
    h('div', { class: 'stack-3' },
      h('div', { class: 'choice', role: 'radiogroup', 'aria-label': 'Quali chat' },
        ...([[false, 'Tutte le chat'], [true, `Solo segnate · ${countedN}`]] as [boolean, string][]).map(([v, label]) =>
          h('button', { type: 'button', role: 'radio', 'aria-checked': String(v === only), class: v === only ? 'on' : '', onclick: () => setOnlyMarked(v) }, label))),
      // who counts, and over how long: the period also sets the steps of "Falla innamorarla" and the funnel
      h('div', { class: 'scope-row' },
        lineButton(ui.whoOpen ? 'Chiudi' : 'Scegli chi conta', () => { ui.whoOpen = !ui.whoOpen; changed(); }, { active: ui.whoOpen }),
        ...PERIODS.map(([y, label]) => lineButton(label, () => setPeriod(y), { active: y === vm.period })))),
    ui.whoOpen ? panel('Chi conta nelle analytics', { note: `Sono accese le chat che sembrano con ${pf.t('una ragazza', 'un ragazzo')}, stimate da come scrivete ("sono ${pf.t('stanca', 'stanco')}", "sei ${pf.t('seria', 'serio')}") o dal nome. Spegni ${pf.t('amiche', 'amici')} e parenti, accendi chi manca.` }, whoList(l)) : null,
    panel('Messaggi al mese', { legend: true }, monthlyChart(a.monthly)),
    panel('Quando scrivi', { note: 'I tuoi messaggi per giorno e ora' }, heatmap(a.heatmap)),
    panel('Quando ti rispondono prima', { note: 'Quanto ci mettono a risponderti quando riapri tu una chat, per giorno e ora del tuo messaggio. Più intenso = più veloce' }, speedGrid(a.replySpeed)),
    panel('Dove arrivano le chat che apri', { note: 'Chat iniziate da te, escluse le ultime 2 settimane' }, funnel(a.funnel)),
    panel("Dalla chat all'appuntamento", { note: `Le chat che contano (${pf.girls} e quelle segnate da te) e quante passano ogni passo, fino a quelle andate bene. La percentuale è su quelle rimaste al passo prima.` },
      girlsFunnelChart(vm.girlsFunnel)),
    panel('Chi ti cerca', { note: 'Risposte alle tue storie e reazioni ai tuoi messaggi negli ultimi 12 mesi, cose che fanno senza che tu chieda. Un like dopo cui nessuno scrive per 6 ore chiude il discorso: non conta come interesse, lo vedi a parte. In cima chi ne ha fatti di più negli ultimi 3 mesi.' }, interestList(a.interest, a.interestCount)),
    panel('Con chi parli di più', { legend: true, legendThem: 'Loro' }, topContacts(a.topContacts)),
    panel('Lasciate in sospeso', { note: "L'ultimo messaggio è tuo e nessuno ha risposto" },
      a.pending.length === 0 ? h('p', { class: 'muted small' }, 'Nessuna chat lasciata a metà.') : null,
      ...a.pending.map((p, i) => [i > 0 ? hairline() : null, h('div', { class: 'list-row' }, avatar(p.name),
        h('div', { class: 'grow' }, h('p', { class: 'label' }, p.name), h('p', { class: 'muted small' }, `Il tuo ultimo messaggio: ${p.since}`)),
        lineButton('Rispondi', () => openContact(p.id)))]),
      a.pendingCount > a.pending.length ? h('p', { class: 'muted small' }, `e altre ${a.pendingCount - a.pending.length}`) : null),
    panel(pf.myTitle, { note: `Il tuo lato di ogni chat, con la stessa formula ${pf.t('delle ragazze', 'dei ragazzi')}: quanto scrivi, quanto porti avanti la conversazione, chi chiude, monosillabi, risposte alle sue storie. Stesse soglie: ${pf.myLabel('preciosa')}, ${pf.myLabel('misteriosa')} o ${pf.myLabel('malmostosa')}.` },
      malamentePanel(vm.verdicts ?? [])),
    panel('Red flag', { note: redFlagNote(pf) }, redFlagList(a.redFlags)),
    panel('Chat senza profilo', { note: "Chat che contano, ma l'export non dice a quale account Instagram corrispondono. Collegale per vedere chi ti segue, chi hai perso e cosa fa fuori dalla chat." },
      unlinkedList(l, unlinked)));
}

function facts(a: Stats.Analytics): HTMLElement {
  const items: [string, string][] = [
    [n(a.messages), `messaggi in ${a.contacts} chat. Il ${pct(a.messages > 0 ? a.sent / a.messages : null)} li hai scritti tu.`],
    [pct(a.startedByMe), 'delle conversazioni le inizi tu, dopo almeno 6 ore di silenzio.'],
    [minutes(a.replyMinutesMe), `è il tuo tempo di risposta tipico. Gli altri ci mettono ${minutes(a.replyMinutesThem)}.`],
    [n(a.sharesSent), `reel e post che hai mandato. Ne hai ricevuti ${n(a.sharesReceived)}.`],
  ];
  return h('div', { class: 'facts' }, ...items.map(([num, text]) => h('div', { class: 'fact' }, h('p', { class: 'paint' }, num), h('p', { class: 'muted small' }, text))));
}

const PERIODS: [number | null, string][] = [[1, '1 anno'], [3, '3 anni'], [5, '5 anni'], [null, 'Tutto']];

function girlsFunnelChart(steps: Funnel.FunnelStep[] | null): HTMLElement {
  if (steps === null) return h('p', { class: 'muted small' }, 'Calcolo…');
  const top = steps[0]?.n ?? 0;
  if (top === 0) return h('p', { class: 'muted small' }, 'Nessuna chat che conta in questo periodo.');
  return h('div', { class: 'stack-3' },
    ...steps.map((st, i) => h('div', { class: 'gfunnel' },
      h('div', { class: 'row-between' },
        h('span', { class: 'label one-line grow' }, st.label),
        h('span', { class: 'label' }, n(st.n)),
        i > 0 ? h('span', { class: 'tiny pink' }, pct(steps[i - 1].n > 0 ? st.n / steps[i - 1].n : null)) : null),
      // a funnel: each bar centred, as wide as its share of the first step
      h('div', { class: 'gfunnel-track' }, st.n > 0
        ? h('i', { class: i === steps.length - 1 ? 'last' : '', style: { width: `${(st.n / top) * 100}%` } })
        : h('i', { class: 'none' })))),
    h('p', { class: 'muted note' }, 'Proposta e sì li riconosce da parole come usciamo, ci vediamo, il tuo numero, e da un sì entro un giorno: è una stima.'));
}

/** Tips for the next level, one per reason the owner gets the bad label, plus one for where they stand. Ironic on purpose. */
function tips(overall: string, why: string[], p: Profile): string[] {
  const byReason = why.map((r) =>
    r.startsWith('scrivi poco') ? 'Scrivi poco. I messaggi sono gratis: abbiamo controllato.'
    : r.startsWith('la conversazione la porta avanti') ? `La conversazione la porta avanti ${p.lei}. Una domanda ogni tanto non ti farà male, promesso.`
    : r.startsWith('chiudi tu') ? 'Chiudi tu le conversazioni. Non è una gara a chi sparisce per primo.'
    : r.startsWith('rispondi a monosillabi') ? 'Rispondi a monosillabi. «ok» non è una risposta, è una resa.'
    : null).filter((x): x is string => x !== null);
  const general = overall === 'malmostosa' ? 'Il telefono funziona anche per rispondere, non solo per guardare le storie.'
    : overall === 'misteriosa' ? 'Sei a metà strada: un filo di entusiasmo in più e sali di livello.'
    : `Sei ${p.myLabel('preciosa')}. Adesso non montarti la testa.`;
  return [...byReason, general].slice(0, 3);
}

const GENDER: Record<string, string> = { f: 'ragazza', m: 'ragazzo' };
const SOURCE: Record<string, string> = { messaggi: 'dai messaggi', nome: 'dal nome' };

function whoList(l: Loaded): HTMLElement {
  const pf = vm.profile;
  // undecided chats first, the ones with most messages on top: those are the ones to check by hand
  const list = [...l.contacts].sort((x, y) => Number(l.gender.get(x.id)?.guess != null) - Number(l.gender.get(y.id)?.guess != null) || y.messages - x.messages);
  const unsure = list.filter((c) => l.gender.get(c.id)?.guess == null && !vm.labels.has(c.id)).length;
  return h('div', null,
    unsure > 0 ? h('p', { class: 'muted small' }, `${n(unsure)} da controllare, in cima.`) : null,
    ...list.map((ct, i) => {
      const g = l.gender.get(ct.id);
      const manual = vm.labels.has(ct.id);
      const on = vm.labels.get(ct.id) ?? g?.guess === pf.genderKey;
      const alias = aliasText(l.data.chats.find((c) => c.id === ct.id));
      return [i > 0 ? hairline() : null, h('div', { class: 'list-row' },
        avatar(ct.name, 36),
        h('div', { class: 'grow' },
          h('p', { class: 'label one-line' }, ct.name),
          alias ? h('p', { class: 'muted small italic' }, alias) : null,
          h('p', { class: 'muted small' }, (g?.guess ? `${GENDER[g.guess]} ${SOURCE[g.source!]}` : 'non so') + (manual ? ' · a mano' : '')),
          manual ? h('button', { type: 'button', class: 'link pink small bold', onclick: () => setLabel(ct.id, null) }, 'torna alla stima') : null),
        h('label', { class: 'switch' },
          h('input', { type: 'checkbox', role: 'switch', checked: on, 'aria-label': `Conta ${ct.name} nelle analytics`, onchange: (e: Event) => setLabel(ct.id, (e.target as HTMLInputElement).checked) }),
          h('span', { class: 'track' })))];
    }));
}

function niceMax(v: number): number {
  if (v <= 0) return 1;
  const p = 10 ** Math.floor(Math.log10(v));
  return [1, 2, 2.5, 5, 10].map((x) => x * p).find((x) => x >= v)!;
}

/** Two lines, me and the others, with direct labels; tap or drag for a month's values. */
function monthlyChart(rows: Stats.Month[]): HTMLElement {
  if (rows.length < 2) return h('p', { class: 'muted small' }, 'Servono almeno due mesi di messaggi.');
  const W = 340, H = 200, L = 40, R = W - 36, T = 8, B = H - 22;
  const max = niceMax(Math.max(...rows.map((r) => Math.max(r.sent, r.received))));
  const x = (i: number) => L + (i * (R - L)) / (rows.length - 1);
  const y = (v: number) => T + (B - T) * (1 - v / max);
  const line = (f: (r: Stats.Month) => number) => rows.map((r, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)} ${y(f(r)).toFixed(1)}`).join('');
  const me = line((r) => r.sent);
  const step = Math.max(1, Math.ceil(rows.length / ((R - L) / 56)));
  const last = rows[rows.length - 1];
  let yMe = y(last.sent), yThem = y(last.received);
  if (Math.abs(yMe - yThem) < 14) { const mid = (yMe + yThem) / 2, up = last.sent >= last.received; yMe = mid + (up ? -7 : 7); yThem = mid + (up ? 7 : -7); }
  const caption = h('p', { class: 'muted small' }, 'Tocca il grafico per vedere i valori di un mese.');
  const cursor = s('g', { class: 'cursor', visibility: 'hidden' },
    s('line', { y1: T, y2: B, class: 'cursor-line' }), s('circle', { r: 4.5, class: 'dot them' }), s('circle', { r: 4.5, class: 'dot me' }));
  const svg = s('svg', { class: 'chart', viewBox: `0 0 ${W} ${H}`, role: 'img', 'aria-label': `Messaggi al mese da ${monthShort(rows[0].month)} a ${monthShort(last.month)}` },
    ...[0, max / 2, max].map((v) => [s('line', { x1: L, x2: R, y1: y(v), y2: y(v), class: 'grid' }), s('text', { x: L - 6, y: y(v) + 3, 'text-anchor': 'end', class: 'axis' }, n(v))]).flat(),
    ...rows.map((r, i) => (i === rows.length - 1 || (i % step === 0 && rows.length - 1 - i >= step))
      ? s('text', { x: Math.min(Math.max(x(i), 16), W - 16), y: B + 16, 'text-anchor': 'middle', class: 'axis' }, monthShort(r.month)) : null),
    s('path', { d: `${me}L${x(rows.length - 1)} ${y(0)}L${x(0)} ${y(0)}Z`, class: 'area me' }),
    s('path', { d: line((r) => r.received), class: 'series them' }),
    s('path', { d: me, class: 'series me' }),
    s('text', { x: R + 6, y: yMe + 3, class: 'end-label' }, 'Tu'),
    s('text', { x: R + 6, y: yThem + 3, class: 'end-label' }, 'Altri'),
    cursor);
  const pick = (ev: PointerEvent) => {
    const box = svg.getBoundingClientRect();
    const px = ((ev.clientX - box.left) / box.width) * W;
    const i = Math.min(rows.length - 1, Math.max(0, Math.round(((px - L) / (R - L)) * (rows.length - 1))));
    cursor.setAttribute('visibility', 'visible');
    cursor.querySelector('line')!.setAttribute('x1', String(x(i)));
    cursor.querySelector('line')!.setAttribute('x2', String(x(i)));
    const [them, mine] = [...cursor.querySelectorAll('circle')];
    them.setAttribute('cx', String(x(i))); them.setAttribute('cy', String(y(rows[i].received)));
    mine.setAttribute('cx', String(x(i))); mine.setAttribute('cy', String(y(rows[i].sent)));
    caption.textContent = `${monthShort(rows[i].month)}: tu ${n(rows[i].sent)} · altri ${n(rows[i].received)}`;
    caption.className = 'small';
  };
  svg.addEventListener('pointerdown', pick);
  svg.addEventListener('pointermove', (e) => { if (e.buttons || e.pointerType === 'touch') pick(e); });
  return h('div', null, svg, caption);
}

function heatmap(heat: number[][]): HTMLElement {
  const max = Math.max(1, ...heat.flat());
  const caption = h('p', { class: 'muted small' }, 'Tocca un quadrato per il numero esatto.');
  const alphas = [0, 0.18, 0.36, 0.56, 0.78, 1];
  let selected: HTMLElement | null = null;
  const grid = h('div', { class: 'heat', role: 'img', 'aria-label': 'Mappa dei tuoi messaggi per giorno della settimana e ora' },
    h('span'), ...Array.from({ length: 24 }, (_, hr) => h('span', { class: 'axis' }, hr % 6 === 0 ? `${hr}:00` : '')),
    ...heat.map((row, d) => [h('span', { class: 'axis day' }, GIORNI[d]), ...row.map((v, hr) => {
      const lv = v === 0 ? 0 : Math.ceil((v / max) * 5);
      const cell = h('button', { type: 'button', class: lv ? 'cell' : 'cell empty', style: lv ? { opacity: String(alphas[lv]) } : {}, 'aria-label': `${GIORNI[d]} alle ${hr}:00, ${v} messaggi` });
      cell.addEventListener('click', () => {
        selected?.classList.remove('sel');
        cell.classList.add('sel'); selected = cell;
        caption.textContent = `${GIORNI[d]} alle ${hr}:00 · ${n(v)} messaggi`;
        caption.className = 'small';
      });
      return h('span', { class: 'cell-wrap' }, cell);
    })]).flat());
  return h('div', null, grid, caption);
}

function speedGrid(rs: Stats.ReplySpeed): HTMLElement {
  const slots = rs.median[0].length;
  const range = (k: number) => `${k * Stats.SLOT_H}–${(k + 1) * Stats.SLOT_H}`;
  const vals = rs.median.flat().filter((v): v is number => v !== null);
  const lo = vals.length ? Math.min(...vals) : 0, hi = vals.length ? Math.max(...vals) : 0;
  const alpha = (v: number) => (hi === lo ? 1 : 1 - ((v - lo) / (hi - lo)) * 0.82);
  const def = rs.best.length === 0 ? `Servono almeno ${Stats.MIN_REPLIES} risposte in una fascia per dire qualcosa.`
    : 'Ti rispondono più in fretta ' + rs.best.map((b) => `${GIORNI[b.day].toLowerCase()} ${range(b.slot)} (${minutes(b.median)})`).join(', ') + '.';
  const caption = h('p', { class: 'muted small' }, def);
  let selected: HTMLElement | null = null;
  const grid = h('div', { class: 'speed', role: 'img', 'aria-label': 'Tempo di risposta degli altri per giorno e fascia oraria del tuo messaggio' },
    h('span'), ...Array.from({ length: slots }, (_, k) => h('span', { class: 'axis center' }, range(k))),
    ...rs.median.map((row, d) => [h('span', { class: 'axis day' }, GIORNI[d]), ...row.map((v, k) => {
      const cell = h('button', { type: 'button', class: v === null ? 'cell empty' : 'cell', style: v === null ? {} : { opacity: String(alpha(v)) } });
      cell.addEventListener('click', () => {
        selected?.classList.remove('sel'); cell.classList.add('sel'); selected = cell;
        caption.textContent = `${GIORNI[d]} ${range(k)} · ` + (v === null ? `troppo poche risposte (${rs.n[d][k]})` : `rispondono in ${minutes(v)}, ${n(rs.n[d][k])} risposte`);
        caption.className = 'small';
      });
      return h('span', { class: 'cell-wrap' }, cell);
    })]).flat());
  return h('div', null, grid, caption);
}

function funnel(f: Stats.Funnel): HTMLElement {
  const steps: [string, number][] = [['Hai scritto tu', f.opened], ['Ha risposto', f.replied], ['20+ messaggi', f.talked], ['Vedersi (stima)', f.date]];
  return h('div', { class: 'stack-3' },
    ...steps.map(([label, v], i) => h('div', { class: 'bar-row' },
      h('span', { class: 'label one-line bar-label' }, label),
      h('span', { class: 'bar' }, h('i', { class: 'me', style: { width: `${f.opened > 0 ? (v / f.opened) * 100 : 0}%` } })),
      h('span', { class: 'bar-value' }, h('b', null, n(v)), i > 0 ? h('small', { class: 'muted' }, pct(steps[i - 1][1] > 0 ? v / steps[i - 1][1] : null)) : null))),
    h('p', { class: 'muted note' }, (f.theyOpened > 0 ? `Altre ${n(f.theyOpened)} chat le hanno aperte loro. ` : '') +
      '"Vedersi" cerca parole come caffè, usciamo, ci vediamo, numero nei primi messaggi: è approssimativo.'));
}

const TREND: Record<string, string> = { up: 'in crescita', down: 'in calo', flat: 'stabile' };

function interestList(list: Stats.Interest[], total: number): HTMLElement {
  if (!list.length) return h('p', { class: 'muted small' }, 'Nessuna risposta alle tue storie né reazioni negli ultimi 12 mesi.');
  const max = Math.max(1, ...list.flatMap((x) => x.monthly));
  return h('div', null,
    ...list.map((x, i) => [i > 0 ? hairline() : null, h('div', { class: 'list-row' }, avatar(x.name, 36),
      h('div', { class: 'grow' },
        h('div', { class: 'row-between' }, h('p', { class: 'label one-line' }, x.name), h('span', { class: `tiny bold ${x.trend === 'up' ? 'pink' : 'muted'}` }, TREND[x.trend])),
        h('p', { class: 'muted note' }, `${plural(x.storyReplies, 'risposta alle storie', 'risposte alle storie')} · ${plural(x.reactions, 'reazione', 'reazioni')}` +
          (x.closingLikes > 0 ? ` · ${plural(x.closingLikes, 'like che chiude', 'like che chiudono')}` : '')),
        h('p', { class: 'muted tiny' }, `Da parte tua: ${plural(x.myStoryReplies, 'risposta', 'risposte')} · ${plural(x.myReactions, 'reazione', 'reazioni')}`),
        s('svg', { class: 'spark', viewBox: '0 0 120 18', role: 'img', 'aria-label': `Segnali per mese, ultimi 12 mesi: ${x.monthly.join(', ')}` },
          ...x.monthly.map((v, k) => { const hh = v === 0 ? 1 : Math.max(2, (v / max) * 18); return s('rect', { x: k * 10 + 1, y: 18 - hh, width: 7, height: hh, rx: 1, class: v === 0 ? 'zero' : 'me' }); }))))]),
    h('p', { class: 'muted note gap-top' }, (total > list.length ? `Le prime ${list.length} di ${n(total)} persone con almeno un segnale. ` : '') +
      '"In crescita" o "in calo": gli ultimi 3 mesi contro i 3 prima.'));
}

function topContacts(list: Stats.TopContact[]): HTMLElement {
  const max = Math.max(1, ...list.map((t) => t.messages));
  return h('div', { class: 'stack-3' }, ...list.map((t) => {
    const detail = h('p', { class: 'small top-detail', hidden: true }, `Scrivi tu il ${pct(t.mineShare)} dei messaggi · inizi tu il ${pct(t.startedByMe)} delle conversazioni`);
    return h('button', { type: 'button', class: 'top-row', onclick: () => { detail.hidden = !detail.hidden; } },
      h('span', { class: 'bar-row' },
        h('span', { class: 'label one-line top-name' }, t.name),
        h('span', { class: 'split', style: { width: `${(t.messages / max) * 100}%` } },
          t.mineShare > 0 ? h('i', { class: 'me', style: { flexGrow: String(Math.max(0.01, t.mineShare)) } }) : null,
          t.mineShare < 1 ? h('i', { class: 'them', style: { flexGrow: String(Math.max(0.01, 1 - t.mineShare)) } }) : null),
        h('span', { class: 'muted note top-n' }, n(t.messages))),
      detail);
  }));
}

function redFlagList(flags: RedFlags.Flag[]): HTMLElement {
  if (!flags.length) return h('p', { class: 'muted small' }, 'Nessuna red flag nei suoi messaggi.');
  const shown = ui.flagsAll ? flags : flags.slice(0, 8);
  const titles = RedFlags.titles(vm.profile);
  return h('div', null,
    ...shown.map((f, i) => [i > 0 ? hairline() : null, h('div', { class: 'list-row' }, avatar(f.name),
      h('div', { class: 'grow' },
        h('p', { class: 'label one-line' }, f.name),
        h('p', { class: 'small pink' }, `${titles[f.kind]} · ${f.count === 1 ? 'una volta' : `${n(f.count)} volte`} · ultima: ${Stats.monthLabel(f.last, zone)}`),
        h('p', { class: 'muted small italic clamp-2' }, `“${f.example}”`)),
      lineButton('Apri', () => openContact(f.id)))]),
    flags.length > 8 ? lineButton(ui.flagsAll ? 'Mostra meno' : `Mostra tutte (${n(flags.length)})`, () => { ui.flagsAll = !ui.flagsAll; changed(); }, { cls: 'gap-top' }) : null);
}

function malamentePanel(verdicts: Verdict[]): HTMLElement {
  const pf = vm.profile;
  const judged = verdicts.filter((v) => v.meLabel !== null);
  if (!judged.length) return h('p', { class: 'muted small' }, 'Ancora troppo pochi messaggi per giudicarti.');
  const count = (k: string) => judged.filter((v) => v.meLabel === k).length;
  const mal = count('malmostosa'), mis = count('misteriosa'), pre = count('preciosa');
  const overall = Funnel.overall(mal, mis, pre);
  const bad = judged.filter((v) => v.meLabel === 'malmostosa');
  const why = new Map<string, number>();
  for (const v of bad) for (const r of v.meReasons) why.set(r, (why.get(r) ?? 0) + 1);
  const top = [...why].sort((a, b) => b[1] - a[1]).slice(0, 2).map((e) => e[0]);
  const nx = Funnel.next(mal, mis, pre);
  const order: Record<string, number> = { preciosa: 0, misteriosa: 1, malmostosa: 2 };
  const list = [...bad].sort((a, b) => order[a.label] - order[b.label] || b.last - a.last);
  return h('div', null,
    h('div', { class: 'malamente' }, mascot('MALAMENTE', 'mascot-malamente'),
      h('div', { class: 'grow' },
        h('p', { class: 'muted small' }, `Con ${pf.t('le', 'i')} ${pf.girls} sei`),
        h('p', { class: 'title pink' }, capitalize(pf.myLabel(overall))),
        h('p', { class: 'small' }, `${capitalize(pf.myLabel('malmostosa'))} con ${n(mal)}, ${pf.myLabel('misteriosa')} con ${n(mis)}, ${pf.myLabel('preciosa')} con ${n(pre)}.`),
        top.length ? h('p', { class: 'muted small' }, `Quando sei ${pf.myLabel('malmostosa')}: ${top.join(', ')}.`) : null)),
    // how far to the next level, with a tip that does not take you too seriously
    h('div', { class: 'level' },
      h('div', { class: 'row-between' },
        h('span', { class: 'label' }, nx.label ? `Prossimo livello: ${pf.myLabel(nx.label)}` : 'Livello massimo'),
        h('span', { class: 'label pink' }, `${Math.round(nx.progress * 100)}%`)),
      h('div', { class: 'level-track', role: 'progressbar', 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': String(Math.round(nx.progress * 100)) },
        h('i', { style: { width: `${Math.min(1, Math.max(0.03, nx.progress)) * 100}%` } })),
      nx.label ? h('p', { class: 'muted small' }, `Ti ${nx.chats === 1 ? 'manca una chat' : `mancano ${n(nx.chats)} chat`} in cui fare meglio.`) : null,
      ...tips(overall, top, pf).map((t) => h('p', { class: 'small pink' }, `· ${t}`)),
      h('div', null, lineButton('Condividi il recap', () => void shareRecap(pf, { label: overall, mal, mis, pre, why: top, next: nx.label, progress: nx.progress })))),
    bad.length ? h('p', { class: 'label gap-top' }, pf.i('Con chi sei malmostosa', `${pf.t('Le', 'Li')} tratti malamente`)) : null,
    ...(ui.badAll ? list : list.slice(0, 6)).map((v, i) => [i > 0 ? hairline() : null, h('div', { class: 'list-row' }, avatar(v.name),
      h('div', { class: 'grow' },
        h('p', { class: 'label one-line' }, v.name),
        h('p', { class: `small ${v.label === 'preciosa' ? 'pink' : 'muted'}` }, `${pf.lei} è ${pf.label(v.label)}` + (v.label === 'preciosa' ? ': ci mette del suo, tu no' : '')),
        v.meReasons.length ? h('p', { class: 'muted note' }, capitalize(v.meReasons.join(' · '))) : null),
      lineButton('Apri', () => openContact(v.id)))]),
    list.length > 6 ? lineButton(ui.badAll ? 'Mostra meno' : `Mostra ${pf.t('tutte', 'tutti')} (${n(list.length)})`, () => { ui.badAll = !ui.badAll; changed(); }, { cls: 'gap-top' }) : null);
}

function redFlagNote(p: Profile): string {
  const bro = p.me === p.them ? null : p.me === 'F' ? 'quando ti chiama bro, fra o sorella' : 'quando ti chiama bro, zio o fra';
  const parts = [bro, `quando parla ${p.t('del suo ragazzo', 'della sua ragazza')}`, 'quando ti tiene a distanza ("solo amici", "non cerco niente")'].filter(Boolean);
  const tail = p.me === 'M' && p.them === 'F' ? ' Nelle tue chat bro e fra compaiono più spesso in quelle andate bene: da soli non bastano, guarda il contesto.'
    : ' Da sole queste parole non bastano: guarda il contesto.';
  return 'Nei suoi messaggi: ' + parts.join(', ') + '.' + tail;
}

function unlinkedList(l: Loaded, chats: Loaded['data']['chats']): HTMLElement {
  const pf = vm.profile;
  if (!chats.length) return h('p', { class: 'muted small' }, `${pf.t('Tutte collegate', 'Tutti collegati')}.`);
  return h('div', null,
    h('p', { class: 'label pink' }, `${chats.length} da collegare`),
    ...(ui.unlinkedAll ? chats : chats.slice(0, 8)).map((ch) => {
      const guess = Links.candidates(l.data, ch, 1)[0];
      return h('div', { class: 'list-row' }, avatar(ch.name, 36),
        h('div', { class: 'grow' }, h('p', { class: 'label one-line' }, ch.name), h('p', { class: 'muted tiny' }, `${ch.messages.length} messaggi` + (guess ? ` · forse @${guess}` : ''))),
        lineButton('Collega', () => { ui.linking = ch.id; changed(); }));
    }),
    chats.length > 8 ? lineButton(ui.unlinkedAll ? 'Mostra meno' : `Mostra tutte (${chats.length})`, () => { ui.unlinkedAll = !ui.unlinkedAll; changed(); }, { cls: 'gap-top' }) : null);
}
