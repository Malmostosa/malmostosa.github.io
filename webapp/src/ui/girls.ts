// Port of GirlsScreen.kt: "Malmostometro", the chats that count by how much she invests.
import * as Links from '../core/links';
import * as Outside from '../core/outside';
import type { Profile } from '../core/profile';
import * as Stats from '../core/stats';
import { capitalize, MESI } from '../core/util';
import type { Verdict } from '../core/verdicts';
import { changed, openContact, vm, zone, type Loaded } from '../state';
import { zoned } from '../core/util';
import { avatar, demoBanner, lineButton, mascot, panel, screenTitle, type Mood } from './brand';
import { malamentePanel } from './stats';
import { h } from './dom';

interface Group { label: string; title: string; note: string; mood: Mood }

function groups(p: Profile): Group[] {
  return [
    { label: 'malmostosa', title: p.labels('malmostosa'), note: `${p.t('Chiuse', 'Chiusi')} in chat: scrivono poco, lasciano fare tutto a te.`, mood: 'GRUMPY' },
    { label: 'preciosa', title: p.labels('preciosa'), note: 'Rispondono bene e ci mettono del loro: approfondisci la conoscenza.', mood: 'PRECIOSA' },
    { label: 'misteriosa', title: p.labels('misteriosa'), note: 'Segnali misti, o troppo pochi messaggi per dire.', mood: 'SMILE' },
  ];
}

export const monthYear = (ts: number) => { const d = zoned(ts, zone); return `${MESI[d.month - 1]} ${d.year}`; };
export const dayMonthYear = (ts: number) => { const d = zoned(ts, zone); return `${d.day} ${MESI[d.month - 1]} ${d.year}`; };

let showFew = false;
const openGroups = new Set<string>();

/** A group's totals in one line: how much they write on average against you, and how many messages in all. */
function summary(vs: Verdict[], p: Profile): string | null {
  if (!vs.length) return null;
  const scored = vs.filter((v) => v.her !== null);
  const parts = [`${vs.reduce((a, v) => a + v.messages, 0)} messaggi`];
  if (scored.length) {
    const her = Math.trunc(scored.reduce((a, v) => a + v.her!, 0) / scored.length), me = Math.trunc(scored.reduce((a, v) => a + (v.me ?? 0), 0) / scored.length);
    parts.unshift(`in media ${p.lei} ${her}, tu ${me}`);
  }
  const flagged = vs.filter((v) => v.flags.length).length;
  if (flagged > 0) parts.push(`${flagged} con red flag`);
  return parts.join(' · ');
}

/** One chat with its label: her index and mine, the reasons, red flags. */
export function verdictRow(v: Verdict, extra: string | null = null, reasons = true): HTMLElement {
  const pf = vm.profile;
  const recent = Date.now() - v.last < 30 * 24 * 3_600_000;
  const meta = [
    extra,
    v.source === 'storico' && v.her !== null ? (recent ? "pochi messaggi nell'ultimo mese, conta anche lo storico" : `dallo storico · ultimo messaggio ${monthYear(v.last)}`) : null,
    v.before ? `prima era ${pf.label(v.before)}` : null,
  ].filter(Boolean).join(' · ');
  return h('button', { type: 'button', class: 'verdict-row', onclick: () => openContact(v.id) },
    avatar(v.name),
    h('span', { class: 'verdict-main' },
      h('span', { class: 'verdict-top' },
        h('span', { class: 'name' }, v.name),
        v.her !== null ? h('span', { class: 'chip pink' }, `${pf.lei} ${v.her}`) : null,
        v.her !== null ? h('span', { class: 'chip' }, `tu ${v.me}`) : null),
      reasons && v.reasons.length ? h('span', { class: 'sub' }, capitalize(v.reasons.join(' · '))) : null,
      v.flags.length ? h('span', { class: 'sub pink bold' }, 'Red flag: ' + v.flags.join(' · ')) : null,
      meta ? h('span', { class: 'tiny muted' }, meta) : null));
}

/** "la insegui": many likes to her stories from me, no replies to mine from her (last 12 months). */
function chasing(l: Loaded, id: string, p: Profile): string | null {
  const u = vm.links.get(id);
  if (!u) return null;
  const o = Outside.summary(l.data, l.data.chats.find((c) => c.id === id), u, Stats.exportEnd(l.data, Date.now()));
  return o.chasing ? `${p.la} insegui: ${o.storyLikes + o.stickers} tuoi like e risposte alle sue storie, ${p.lei} 0 alle tue` : null;
}

/** Closed: the group's totals only; a tap opens the chats. */
function groupHeader(g: Group, n: number, open: boolean, sum: string | null): HTMLElement {
  return h('button', { type: 'button', class: 'group-head toggle', 'aria-expanded': String(open),
    onclick: () => { if (open) openGroups.delete(g.label); else openGroups.add(g.label); changed(); } },
    mascot(g.mood, 'mascot-group'),
    h('span', { class: 'grow block' },
      h('span', { class: 'count-line' }, h('span', { class: 'paint big' }, String(n)), h('span', { class: 'brush' }, g.title.toLowerCase()),
        h('span', { class: 'tiny muted open-label' }, open ? 'Chiudi' : 'Apri')),
      h('span', { class: 'muted small block' }, g.note),
      sum ? h('span', { class: 'note pink block' }, sum) : null));
}

export function girlsScreen(l: Loaded): HTMLElement {
  const pf = vm.profile;
  const list = vm.verdicts;
  const out: (HTMLElement | null)[] = [l.demo ? demoBanner() : null,
    screenTitle('Malmostometro', "Quanto ci mettono in chat con te, nell'ultimo mese. Con chi hai scritto poco di recente conta lo storico.")];
  if (!list) return h('div', { class: 'screen' }, ...out, h('p', { class: 'muted small' }, 'Un attimo…'));
  for (const g of groups(pf)) {
    const inGroup = list.filter((v) => v.label === g.label);
    const judged = inGroup.filter((v) => v.her !== null).sort((a, b) => Number(a.source !== 'recenti') - Number(b.source !== 'recenti') || (b.her ?? 0) - (a.her ?? 0));
    const few = inGroup.filter((v) => v.her === null);
    const isOpen = openGroups.has(g.label);
    out.push(h('section', { class: 'group' },
      groupHeader(g, judged.length + few.length, isOpen, summary(inGroup, pf)),
      ...(!isOpen ? [] : [
        !judged.length && !few.length ? h('p', { class: 'muted small' }, `${pf.t('Nessuna', 'Nessuno')}, per ora.`) : null,
        ...judged.map((v) => verdictRow(v, chasing(l, v.id, pf))),
        few.length ? lineButton(showFew ? `Nascondi ${pf.t('le', 'i')} ${few.length} con pochi messaggi` : `Mostra ${pf.t('le', 'i')} ${few.length} con pochi messaggi`,
          () => { showFew = !showFew; changed(); }, { cls: 'few' }) : null,
        ...(showFew ? few.map((v) => verdictRow(v)) : [])])));
  }
  // your own side of the same chats, right before the chances you lost
  out.push(panel(pf.myTitle, { note: `Il tuo lato di ogni chat, con la stessa formula ${pf.t('delle ragazze', 'dei ragazzi')}: quanto scrivi, quanto porti avanti la conversazione, chi chiude, monosillabi, risposte alle sue storie. Stesse soglie: ${pf.myLabel('preciosa')}, ${pf.myLabel('misteriosa')} o ${pf.myLabel('malmostosa')}.` },
    malamentePanel(list)));
  // chances lost and dropped: need each chat linked to its account, and the follower lists
  const noFollowData = l.data.followers.size === 0 && l.data.following.size === 0;
  const lost = Links.lost(l.data, list, vm.links), dropped = Links.dropped(l.data, list, vm.links);
  const unlinked = list.filter((v) => v.label === 'preciosa' && !vm.links.has(v.id)).length;
  out.push(h('section', { class: 'chances' },
    h('h2', { class: 'title-2' }, 'Occasioni perse'),
    h('p', { class: 'muted small' }, noFollowData ? 'Serve un export con «Follower e seguiti» per vedere chi hai perso.'
      : unlinked > 0 ? `${unlinked} ${pf.labels('preciosa')} non hanno ancora un profilo collegato: apri${pf.t('le', 'li')} in Rispondi e tocca «Collega profilo». Finché non sono ${pf.t('collegate', 'collegati')} qui non compaiono.`
      : `${pf.t('Tutte le', 'Tutti i')} ${pf.labels('preciosa')} hanno un profilo collegato.`)));
  const blocks: [string, string, Links.Chance[], boolean][] = [
    [`${pf.labels('preciosa')} sfuggenti`, `${capitalize(pf.labels('preciosa'))} che non ti seguono più: ${pf.t('le hai perse', 'li hai persi')}.`, lost, true],
    [`${pf.t('trattate', 'trattati')} malamente`, `${pf.t('Le hai trattate', 'Li hai trattati')} malamente: ti seguono ancora, ma tu non ${pf.t('le', 'li')} segui più.`, dropped, false],
  ];
  for (const [title, note, rows, isLost] of blocks) {
    out.push(h('section', { class: 'group' },
      h('div', { class: 'count-line' }, h('span', { class: 'paint' }, String(rows.length)), h('span', { class: 'brush' }, title)),
      h('p', { class: 'muted small' }, note),
      !rows.length ? h('p', { class: 'muted small' }, `${pf.t('Nessuna tra quelle collegate', 'Nessuno tra quelli collegati')}.`) : null,
      ...rows.map((ch) => {
        const day = ch.since !== null ? dayMonthYear(ch.since) : null;
        const what = isLost ? (day ? `ha smesso di seguirti il ${day}` : 'non ti segue') : (day ? `hai smesso di seguir${pf.la} il ${day}` : `non ${pf.la} segui`);
        return verdictRow(ch.verdict, `@${ch.username} · ${what}`);
      })));
  }
  return h('div', { class: 'screen' }, ...out);
}
