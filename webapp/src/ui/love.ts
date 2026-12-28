// Port of LoveScreen.kt: "Falla innamorarla", the steps from the chats to pick up again (0) to the proposal (5).
import type { Msg } from '../core/model';
import * as Phases from '../core/phases';
import * as Recontact from '../core/recontact';
import * as Stats from '../core/stats';
import { capitalize } from '../core/util';
import { changed, vm, zone, type Loaded } from '../state';
import { avatar, demoBanner, lineButton, mascot } from './brand';
import { h, type Child } from './dom';
import { dayMonthYear, monthYear, verdictRow } from './girls';

const open = new Set<number>();
let copied: string | null = null;
const toggle = (i: number) => { if (open.has(i)) open.delete(i); else open.add(i); changed(); };

function stepCard(n: number, title: string, ...content: Child[]): HTMLElement {
  const isOpen = open.has(n);
  return h('section', { class: `step-card ${isOpen ? 'open' : ''}` },
    h('button', { type: 'button', class: 'step-head', 'aria-expanded': String(isOpen), onclick: () => toggle(n) },
      h('span', { class: 'paint' }, String(n)), h('span', { class: 'brush grow' }, title), h('span', { class: 'tiny muted' }, isOpen ? 'Chiudi' : 'Apri')),
    h('div', { class: 'step-body' }, ...content));
}

const bigStat = (value: string, label: string) => h('div', { class: 'big-stat' }, h('span', { class: 'paint' }, value), h('span', { class: 'muted small' }, label));
const tip = (text: string) => h('p', { class: 'small pink tip' }, text);

function factsCard(facts: Phases.Fact[], developed: number, died: number): HTMLElement {
  return h('div', { class: 'facts-card' },
    h('div', { class: 'facts-row head' }, h('span'), h('span', { class: 'tiny pink' }, 'andate avanti'), h('span', { class: 'tiny muted' }, 'morte presto')),
    ...facts.map((f) => h('div', { class: 'facts-row' }, h('span', { class: 'small' }, f.label), h('b', { class: 'pink' }, f.developed), h('b', { class: 'muted' }, f.died))),
    h('p', { class: 'tiny muted' }, `Primi 10 messaggi: ${developed} chat andate avanti, ${died} morte prima dei 20. Pochi casi: sono tendenze, non regole.`));
}

const line = (m: Msg) => (m.text && m.text.trim() && !Stats.SYSTEM.test(m.text) ? m.text : null);

async function copyLine(t: string) {
  try { await navigator.clipboard.writeText(t); copied = t; } catch { copied = null; }
  changed();
}

function bubble(m: Msg, key: boolean): HTMLElement {
  const t = line(m);
  const label = m.story && t !== null ? t : m.story ? 'risposta a una storia' : m.share ? 'post o reel'
    : t === null ? (m.media === 'AUDIO' ? 'vocale' : m.media === 'VIDEO' ? 'video' : 'foto o video') : t;
  const cls = `bubble ${m.mine ? 'mine' : 'hers'} ${t === null ? 'media' : key ? 'keyline' : ''}`;
  return h('div', { class: `bubble-line ${m.mine ? 'mine' : ''}` },
    key && t !== null ? h('button', { type: 'button', class: cls, title: 'Tocca per copiare', onclick: () => void copyLine(t) }, label) : h('span', { class: cls }, label));
}

function exampleCard(e: Phases.Example): HTMLElement {
  const keyText = [...e.key].sort((a, b) => a - b).map((i) => (e.messages[i] ? line(e.messages[i]) : null)).filter((x): x is string => x !== null).join('\n');
  return h('article', { class: 'example' },
    h('div', { class: 'list-row' }, avatar(e.name, 30),
      h('div', { class: 'grow' }, h('p', { class: 'label one-line' }, e.name), h('p', { class: 'tiny pink' }, `${monthYear(e.ts)} · ${e.outcome.join(' · ')}`))),
    ...e.messages.map((m, i) => bubble(m, e.key.has(i))),
    keyText ? lineButton('Usala come bozza', () => { vm.draftRequest = keyText; vm.tab = 'REPLY'; changed(); }, { cls: 'gap-top' }) : null);
}

export function loveScreen(l: Loaded): HTMLElement {
  const pf = vm.profile;
  const res = vm.phases;
  const now = Date.now();
  const again = vm.verdicts ? Recontact.compute(l.data, vm.verdicts, now, zone) : null;
  const out: Child[] = [l.demo ? demoBanner() : null,
    h('div', { class: 'group-head' }, mascot('PRECIOSA', 'mascot-love'),
      h('div', null, h('h1', { class: 'title-2' }, pf.love),
        h('p', { class: 'muted small' }, `Le chat che ${vm.period === null ? 'da sempre' : vm.period === 1 ? "nell'ultimo anno" : `negli ultimi ${vm.period} anni`} sono andate avanti, fase per fase. Tocca una fase per aprirla.`))),
    copied ? h('p', { class: 'tiny pink' }, `Copiata: «${copied.slice(0, 40)}»`) : null];

  const end = Stats.exportEnd(l.data, now);
  const stale = now - end > 7 * 24 * 3_600_000;
  out.push(stepCard(0, 'Da ricontattare',
    again === null ? h('p', { class: 'muted small' }, 'Un attimo…') : bigStat(String(again.length), 'da ricontattare: parti da qui'),
    open.has(0) ? h('p', { class: 'muted small' }, `${capitalize(pf.labels('preciosa'))} e ${pf.labels('misteriosa')} con la chat ferma da 1 a 4 settimane, e quando di solito scrivono.` +
      (stale ? ` Conta dagli ultimi messaggi che l'app conosce (${dayMonthYear(end)}): se vi siete scritti dopo, aggiorna con un export.` : '')) : null));
  if (open.has(0) && again) {
    if (!again.length) out.push(h('p', { class: 'muted small' }, `${pf.t('Nessuna', 'Nessuno')}, per ora.`));
    for (const a of again) {
      out.push(verdictRow(a.verdict, `ferma da ${a.days} giorni · ` + (a.lastMine ? "l'ultimo è tuo: riprova con leggerezza" : "l'ultimo è suo: tocca a te") + (a.when ? ` · scrive soprattutto ${a.when}` : ''), false));
    }
  }

  Phases.PHASES.forEach((ph, idx) => {
    const i = idx + 1;
    const examples = (res?.examples.get(ph) ?? []).slice(0, 30);
    let body: Child[];
    if (!res) body = [h('p', { class: 'muted small' }, 'Un attimo…')];
    else {
      const facts = ph === 'HOOK' ? res.facts.slice(0, 1) : ph === 'FIRST_TALK' ? res.facts.filter((f) => f.label.startsWith('domande da colloquio'))
        : ph === 'SHE_ANSWERS' ? res.facts.slice(1).filter((f) => !f.label.startsWith('domande da colloquio')) : [];
      body = [facts.length ? factsCard(facts, res.developed, res.died)
        : ph === 'PROPOSAL' && res.proposalAt !== null ? bigStat(`n. ${res.proposalAt}`, 'il messaggio della prima proposta, nelle chat andate avanti')
        : bigStat(String(examples.length), examples.length === 1 ? 'esempio dalle tue chat' : 'esempi dalle tue chat')];
      if (open.has(i)) {
        body.push(h('p', { class: 'muted small' }, Phases.phaseNote(ph, pf)));
        if (ph === 'FIRST_TALK') body.push(tip('Evita il colloquio («di dove sei», «cosa studi»): nelle chat morte quelle domande sono il triplo.'));
        if (ph === 'SHE_ANSWERS') body.push(tip(`Se nei primi messaggi ${pf.lei} risponde presto, ti fa domande e riapre ${pf.lei} la chat, sei sulla strada giusta: è quello che hanno in comune le chat andate avanti.`));
        if (ph === 'PROPOSAL' && res.proposalAt !== null) body.push(tip("Non c'è fretta, conta il momento."));
      }
    }
    out.push(stepCard(i, Phases.phaseTitle(ph, pf), ...body));
    if (open.has(i) && res) {
      if (ph !== 'SHE_ANSWERS' && !examples.length) out.push(h('p', { class: 'muted small' }, 'Nessun esempio per questa fase, per ora.'));
      out.push(...examples.map(exampleCard));
    }
  });
  return h('div', { class: 'screen love' }, ...out);
}
