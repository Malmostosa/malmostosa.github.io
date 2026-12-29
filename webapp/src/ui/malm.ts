// Port of MalmScreen.kt: "Mentirose", the accounts you follow that don't follow you back.
import type { Malmostosa } from '../core/stats';
import { vm, type Loaded } from '../state';
import * as Stats from '../core/stats';
import type { Profile } from '../core/profile';
import { avatar, demoBanner, hairline, mascot, panel, searchField } from './brand';
import { fill, h, n } from './dom';
import { dayMonthYear } from './girls';

let query = '';

function rows(l: Loaded, list: HTMLElement) {
  const pf = vm.profile;
  const q = query.trim().toLowerCase();
  const items = l.malmostose.filter((m) => !q || m.username.includes(q));
  const empty = l.malmostose.length ? 'Nessun nome utente trovato.'
    : l.data.following.size === 0 ? 'Questo export non contiene follower e seguiti. Riscaricalo da Instagram includendo «Follower e seguiti».'
    : `${pf.t('Nessuna', 'Nessun')} ${pf.liar}: ti seguono tutti.`;
  fill(list, 
    items.length ? null : h('p', { class: 'muted small' }, empty),
    ...items.slice(0, 500).map((m: Malmostosa) => h('div', null,
      h('div', { class: 'list-row' }, avatar(m.username),
        h('div', { class: 'grow' },
          h('p', { class: 'label' }, `@${m.username}`),
          m.followedLabel ? h('p', { class: 'muted note' }, `${pf.t('La', 'Lo')} segui da ${m.followedLabel.replace(/ fa$/, '')}`) : null),
        h('a', { class: 'btn-line', href: `https://www.instagram.com/${encodeURIComponent(m.username)}/`, target: '_blank', rel: 'noopener noreferrer' }, 'Profilo')),
      hairline())),
    items.length > 500 ? h('p', { class: 'muted small' }, `e altri ${items.length - 500}: cerca un nome utente.`) : null);
}

export function myLiarVerdict(level: Stats.MyLiar['level'], pf: Profile): string {
  if (level === 'si') return `Sì, ${pf.i('una mentirosa', 'un mentiroso')} di prima categoria: ti seguono e fai finta di niente.`;
  if (level === 'poco') return `Un po' ${pf.myLiar}: qualche follow lo lasci cadere.`;
  return `No, ricambi quasi tutti. Fin troppo ${pf.i('buona', 'buono')}.`;
}

/** "E tu sei una mentirosa?": the followers you don't follow back, as a share of all your followers. */
function myLiarPanel(l: Loaded): HTMLElement {
  const pf = vm.profile;
  const me = Stats.myLiar(l.data);
  const note = { note: 'Lo stesso conto, al contrario: chi ti segue e tu non segui.' };
  if (!me) return panel(pf.myLiarTitle, note, h('p', { class: 'muted small' }, 'Serve un export con «Follower e seguiti».'));
  const pct = Math.round(me.share * 100);
  return panel(pf.myLiarTitle, note, h('div', { class: 'level' },
    h('div', { class: 'row-between' },
      h('span', { class: 'label' }, `Quanto sei ${pf.myLiar}`),
      h('span', { class: 'label pink' }, `${pct}%`)),
    h('div', { class: 'level-track', role: 'progressbar', 'aria-label': `Quanto sei ${pf.myLiar}`, 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': String(pct) },
      h('i', { style: { width: `${Math.min(1, Math.max(0.03, me.share)) * 100}%` } })),
    h('p', { class: 'label pink' }, myLiarVerdict(me.level, pf)),
    h('p', { class: 'muted small' }, `${n(me.notBack)} su ${n(me.followers)} follower ti seguono e tu non ricambi. A te non ricambiano in ${n(l.malmostose.length)}.`)));
}

/** Between the last two follower snapshots: needs two complete imports at different times. */
function unfollowers(l: Loaded): HTMLElement | null {
  if (l.demo) return null;
  const ch = l.changes;
  const box = h('section', { class: 'stack-2 unfollowers' }, h('h3', null, 'Cosa è cambiato'));
  if (!ch) {
    box.append(h('p', { class: 'muted small' }, l.data.follow.length === 0 ? 'Importa un export con follower e seguiti.' : "Al prossimo import con follower e seguiti vedrai chi se n'è andato rispetto a oggi."));
    return box;
  }
  box.append(h('p', { class: 'muted note' }, `Tra l'import del ${dayMonthYear(ch.since)} e quello del ${dayMonthYear(ch.at)}`));
  const group = (title: string, users: string[]) => users.length
    ? [h('p', { class: 'label' }, `${title} · ${users.length}`), h('p', { class: 'small pink' }, users.map((u) => `@${u}`).join(', '))] : [];
  box.append(...group("Hanno smesso di seguirti", ch.unfollowedYou), ...group('Nuovi follower', ch.newFollowers));
  if (ch.renamed.length) box.append(
    h('p', { class: 'label' }, `Hanno cambiato username · ${ch.renamed.length}`),
    h('p', { class: 'small pink' }, ch.renamed.map((r) => `@${r.from} → @${r.to}`).join(', ')),
    h('p', { class: 'muted note' }, 'Riconosciuti dalla data del follow, uguale al secondo: non li conto come persi.'));
  if (!ch.renamesChecked) box.append(h('p', { class: 'muted note' }, "Uno dei due export era in HTML (date al minuto): i cambi di username non si possono riconoscere e risultano come un account perso e uno nuovo."));
  if (!ch.unfollowedYou.length && !ch.newFollowers.length && !ch.renamed.length) box.append(h('p', { class: 'muted small' }, 'Nessun cambiamento nei follower.'));
  return box;
}

export function malmScreen(l: Loaded): HTMLElement {
  const pf = vm.profile;
  const list = h('div', { class: 'malm-list' });
  rows(l, list);
  return h('div', { class: 'screen' },
    l.demo ? demoBanner() : null,
    myLiarPanel(l),
    h('div', { class: 'group-head' }, mascot('GRUMPY', 'mascot-malm'),
      h('div', null,
        h('div', { class: 'count-line' }, h('span', { class: 'paint huge' }, String(l.malmostose.length)), h('span', { class: 'brush big' }, pf.liars.toLowerCase())),
        h('p', { class: 'muted small' }, `Account che segui ma che non ti seguono. ${pf.t('Dalle', 'Dai')} più recenti.`))),
    unfollowers(l),
    searchField(query, 'Cerca un nome utente', (v) => { query = v; rows(l, list); }),
    list);
}
