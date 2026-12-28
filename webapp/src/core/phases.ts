// Port of Phases.kt: "Falla innamorarla", by steps of falling for someone, from the owner's chats that developed.
import type { ExportData, Msg } from './model';
import { Profile } from './profile';
import { DATE, SYSTEM } from './stats-consts';
import type { Verdict } from './verdicts';
import { rx } from './util';

const H = 3_600_000, DAY = 24 * H, NEW_CONV = 6 * H;
export const YEARS = 3;
const REHOOK_DAYS = 21;

export type Phase = 'HOOK' | 'FIRST_TALK' | 'SHE_ANSWERS' | 'REHOOK' | 'PROPOSAL';
export const PHASES: Phase[] = ['HOOK', 'FIRST_TALK', 'SHE_ANSWERS', 'REHOOK', 'PROPOSAL'];

export function phaseTitle(ph: Phase, p: Profile = Profile.DEFAULT): string {
  return { HOOK: "L'aggancio", FIRST_TALK: 'La prima chiacchierata', SHE_ANSWERS: `${p.leiCap} ricambia`, REHOOK: 'Il riaggancio', PROPOSAL: 'La proposta' }[ph];
}
export function phaseNote(ph: Phase, p: Profile = Profile.DEFAULT): string {
  return {
    HOOK: 'Come hai aperto le chat che poi sono andate avanti.',
    FIRST_TALK: 'Come hai tenuto viva la prima conversazione: è lì che si decide molto.',
    SHE_ANSWERS: `Da qui in poi decide soprattutto ${p.lei}: questi sono i segnali da guardare.`,
    REHOOK: `Come hai riaperto la chat dopo settimane di silenzio, e ${p.lei} è ${p.t('ripartita', 'ripartito')}.`,
    PROPOSAL: 'Le tue proposte di vedervi che hanno avuto un sì.',
  }[ph];
}

/** An excerpt of a chat; key: the indexes of my lines worth reusing. */
export interface Example { chatId: string; name: string; ts: number; phase: Phase; messages: Msg[]; key: Set<number>; outcome: string[] }
export interface Fact { label: string; developed: string; died: string }
export interface PhasesResult { examples: Map<Phase, Example[]>; facts: Fact[]; proposalAt: number | null; developed: number; died: number }

const INTERVIEW = rx('\\b(di dove sei|dove abiti|cosa studi|che studi|che fai nella vita|lavori|quanti anni|di che anno|dove studi|che lavoro|che facolt)', 'i');
const PROPOSE = rx("\\b(usciamo|uscire insieme|vediamoci|ci vediamo (?!da)|prendiamo (un|qualcosa)|caff[eè] insieme|aperitiv|ti va di|" +
  'organizziamo|organizzare (un|una|qualcosa)|il tuo numero|mio numero|ti lascio il (mio )?numero|beviamo|andiamo a|ci becchiamo)', 'i');
const YES = rx("\\b(s[iì]+|certo|volentieri|ok+|va bene|perch[eé] no|ci sto|assolutamente|sicur[oa]|yes|adoro|ti prego|top+|vengo|ti scrivo|bella idea|mi piace|quando|dai)\\b", 'i');
const NO = rx("\\b(non posso|non riesco|purtroppo|magari un'?altra volta|sono impegnat[ao]|no grazie|non mi va)\\b", 'i');

const text = (m: Msg) => (m.text && m.text.trim() && !SYSTEM.test(m.text) ? m.text : null);
const proposal = (m: Msg) => { const t = m.mine ? text(m) : null; return t !== null && PROPOSE.test(t); };

/** A proposal to meet, by either side ("usciamo", "ci vediamo", "il tuo numero"). */
export function proposes(m: Msg): boolean {
  const t = text(m);
  return t !== null && PROPOSE.test(t);
}

/** My proposal to meet that got a yes: her first three messages within a day hold a yes and no refusal. */
export function accepted(ms: Msg[]): boolean {
  return ms.some((m, i) => {
    if (!proposal(m)) return false;
    const a = ms.slice(i + 1).filter((x) => !x.mine && x.ts - m.ts <= DAY).slice(0, 3);
    return a.some((x) => { const t = text(x); return t !== null && YES.test(t); }) && !NO.test(a.map(text).filter((t): t is string => t !== null).join(' '));
  });
}

interface Early { dev: boolean; story: boolean; firstReplyMin: number | null; herQ: number; interview: number; herShare: number; herReopens: boolean }

/** years: how far back from the end of the export (null = everything). */
export function compute(data: ExportData, ids: Set<string>, verdicts: Verdict[], exportEndMs: number, p: Profile = Profile.DEFAULT,
  years: number | null = YEARS): PhasesResult {
  const since = years !== null ? exportEndMs - years * 365 * DAY : -Infinity;
  const label = new Map(verdicts.map((v) => [v.id, v.label]));
  const ex = new Map<Phase, Example[]>(PHASES.map((ph) => [ph, []]));
  const early: Early[] = [];
  const proposalIdx: number[] = [];

  for (const c of data.chats) {
    if (!ids.has(c.id)) continue;
    const ms = c.messages;
    if (ms.length === 0 || !(ms[0].ts >= since && ms[0].ts < exportEndMs - 30 * DAY)) continue;
    const di = ms.slice(0, 300).findIndex((m) => { const t = text(m); return t !== null && DATE.test(t); });
    const dateAt = di >= 0 ? di : null;
    const developed = ms.length >= 200 || dateAt !== null || label.get(c.id) === 'preciosa';
    const sessions: Msg[][] = [];
    let cur: Msg[] = [];
    for (const m of ms) { if (cur.length && m.ts - cur[cur.length - 1].ts >= NEW_CONV) { sessions.push(cur); cur = []; } cur.push(m); }
    if (cur.length) sessions.push(cur);

    // the numbers: first 10 messages, same length for every chat
    if ((developed || ms.length < 20) && ms.length >= 10) {
      const f = ms.slice(0, 10);
      const fr = ms.find((m) => m.mine !== ms[0].mine);
      early.push({
        dev: developed, story: ms[0].story, firstReplyMin: fr ? (fr.ts - ms[0].ts) / 60000 : null,
        herQ: f.filter((m) => !m.mine && text(m)?.includes('?') === true).length,
        interview: f.filter((m) => { const t = text(m); return t !== null && INTERVIEW.test(t); }).length,
        herShare: f.filter((m) => !m.mine).length / 10,
        herReopens: sessions.length > 1 && !sessions[1][0].mine,
      });
    }
    if (!developed) continue;
    const why = [dateAt !== null ? 'si è parlato di vedersi' : null, label.get(c.id) === 'preciosa' ? `oggi è ${p.label('preciosa')}` : null, `${ms.length} messaggi`]
      .filter((x): x is string => x !== null);

    // 1. the hook: my opening turn, her answer, and what came next
    if (ms[0].mine) {
      let turn = 0;
      while (turn < ms.length && ms[turn].mine) turn++;
      const excerpt = ms.slice(0, Math.min(ms.length, turn + 3));
      const key = new Set<number>();
      for (let i = 0; i < turn; i++) if (text(excerpt[i]) !== null || excerpt[i].story) key.add(i);
      ex.get('HOOK')!.push({ chatId: c.id, name: c.name, ts: ms[0].ts, phase: 'HOOK', messages: excerpt, key, outcome: [...(ms[0].story ? ['da una sua storia'] : []), ...why] });
    }
    // 2. the first talk: the rest of the first conversation, my lines she answered (no interview questions)
    const s0 = sessions[0];
    if (s0.length >= 6) {
      const excerpt = s0.slice(2, 10);
      const key = new Set<number>();
      excerpt.forEach((m, i) => {
        const t = text(m);
        if (m.mine && t !== null && !INTERVIEW.test(t) && excerpt.slice(i + 1).some((x) => !x.mine)) key.add(i);
      });
      if (key.size) ex.get('FIRST_TALK')!.push({ chatId: c.id, name: c.name, ts: s0[2].ts, phase: 'FIRST_TALK', messages: excerpt, key, outcome: [`prima conversazione di ${s0.length} messaggi`, ...why] });
    }
    // 4. re-hooks: my message after a long silence that started a real conversation again
    for (let i = 1; i < ms.length; i++) {
      const m = ms[i];
      if (!m.mine || m.ts - ms[i - 1].ts < REHOOK_DAYS * DAY || m.ts < since || m.ts > exportEndMs - 30 * DAY) continue;
      let j = i + 1;
      while (j < ms.length && ms[j].ts - ms[j - 1].ts < NEW_CONV) j++;
      const conv = ms.slice(i, j);
      if (conv.filter((x) => !x.mine).length >= 4 && conv.length >= 10 && text(m) !== null) {
        ex.get('REHOOK')!.push({ chatId: c.id, name: c.name, ts: m.ts, phase: 'REHOOK', messages: conv.slice(0, 6), key: new Set([0]),
          outcome: [`dopo ${Math.trunc((m.ts - ms[i - 1].ts) / DAY)} giorni di silenzio`, `${conv.length} messaggi di fila`] });
        break;
      }
    }
    // 5. the proposal: my first proposal to meet that got a yes
    const firstProp = ms.findIndex(proposal);
    if (firstProp >= 0) proposalIdx.push(firstProp);
    const answersTo = (i: number) => ms.slice(i + 1).filter((x) => !x.mine && x.ts - ms[i].ts <= DAY).slice(0, 3);
    const saidOf = (a: Msg[]) => a.map(text).filter((t): t is string => t !== null).join(' ');
    const isYes = (m: Msg) => { const t = text(m); return t !== null && YES.test(t); };
    const pi = ms.findIndex((m, i) => proposal(m) && (() => { const a = answersTo(i); return a.some(isYes) && !NO.test(saidOf(a)); })());
    if (pi >= 0) {
      const answers = answersTo(pi);
      const reply = answers.find(isYes);
      if (reply && !NO.test(saidOf(answers))) {
        const from = Math.max(0, pi - 2);
        const excerpt = ms.slice(from, Math.min(ms.length, ms.indexOf(reply) + 2));
        ex.get('PROPOSAL')!.push({ chatId: c.id, name: c.name, ts: ms[pi].ts, phase: 'PROPOSAL', messages: excerpt.slice(0, 8), key: new Set([pi - from]),
          outcome: [`al messaggio n. ${pi + 1}`, 'ha detto sì'] });
      }
    }
  }

  const dev = early.filter((e) => e.dev), died = early.filter((e) => !e.dev);
  const pct = (l: Early[], f: (e: Early) => boolean) => (l.length ? `${Math.round((100 * l.filter(f).length) / l.length)}%` : '–');
  const avg = (l: Early[], f: (e: Early) => number) => (l.length ? (l.reduce((a, e) => a + f(e), 0) / l.length).toFixed(1).replace('.', ',') : '–');
  const med = (l: Early[]) => {
    const s = l.map((e) => e.firstReplyMin).filter((x): x is number => x !== null).sort((a, b) => a - b);
    return s.length ? `${Math.round(s[s.length >> 1])} min` : '–';
  };
  const share = (l: Early[]) => `${Math.round((100 * l.reduce((a, e) => a + e.herShare, 0)) / Math.max(1, l.length))}%`;
  const facts: Fact[] = [
    { label: 'hai aperto da una sua storia', developed: pct(dev, (e) => e.story), died: pct(died, (e) => e.story) },
    { label: 'la sua prima risposta è arrivata dopo', developed: med(dev), died: med(died) },
    { label: 'le sue domande nei primi 10 messaggi', developed: avg(dev, (e) => e.herQ), died: avg(died, (e) => e.herQ) },
    { label: 'la sua parte dei primi 10 messaggi', developed: share(dev), died: share(died) },
    { label: `la seconda conversazione la riapre ${p.lei}`, developed: pct(dev, (e) => e.herReopens), died: pct(died, (e) => e.herReopens) },
    { label: 'domande da colloquio (di dove sei, cosa studi…)', developed: avg(dev, (e) => e.interview), died: avg(died, (e) => e.interview) },
  ];
  const examples = new Map<Phase, Example[]>();
  for (const [ph, l] of ex) examples.set(ph, [...l].sort((a, b) => b.ts - a.ts));
  const sortedProp = [...proposalIdx].sort((a, b) => a - b);
  return { examples, facts, proposalAt: sortedProp.length ? sortedProp[sortedProp.length >> 1] + 1 : null, developed: dev.length, died: died.length };
}
