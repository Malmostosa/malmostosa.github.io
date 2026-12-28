// Port of Verdicts.kt (verdicts.py): preciosa / misteriosa / malmostosa, how much she invests in a chat.
import { Likes } from './likes';
import type { ExportData, Msg } from './model';
import { Profile } from './profile';
import * as RedFlags from './redflags';
import { SYSTEM } from './stats-consts';
import { by, cmp, rint, words } from './util';

const H = 3_600_000, DAY = 24 * H, RECENT = 30 * DAY, HISTORY = 4 * 365 * DAY, NEW_CONV = 6 * H;
export const MIN_MSGS = 8;

const WEIGHTS: Record<string, number> = {
  messaggi: 0.5, quota: 0.25, condivisioni: 0.25, chiude: -0.25, corte: -0.15, storie: 0.15, like_in_chat: 0.15, like_che_chiudono: -0.1,
};
const FEATURES = Object.keys(WEIGHTS);
type Pair = [string | null, string | null];

function reasons(p: Profile): Record<string, Pair> {
  return {
    messaggi: ['scrive tanto', 'scrive poco'],
    quota: [`la conversazione la porta avanti ${p.lei}`, 'la conversazione la porti avanti tu'],
    condivisioni: ['ti manda post e reel', null],
    chiude: ["lascia a te l'ultima parola", `chiude ${p.lei} le conversazioni`],
    corte: ['risponde con frasi vere', 'risponde a monosillabi'],
    storie: ['risponde alle tue storie', null],
    like_in_chat: ['mette like e continua a scrivere', null],
    like_che_chiudono: [null, 'chiude con un like'],
  };
}
function myReasons(p: Profile): Record<string, Pair> {
  return {
    messaggi: ['scrivi tanto', 'scrivi poco'],
    quota: ['la conversazione la porti avanti tu', `la conversazione la porta avanti ${p.lei}`],
    condivisioni: [`${p.le} mandi post e reel`, null],
    chiude: [`lasci a ${p.lei} l'ultima parola`, 'chiudi tu le conversazioni'],
    corte: ['rispondi con frasi vere', 'rispondi a monosillabi'],
    storie: ['rispondi alle sue storie', null],
  };
}

export type Label = 'preciosa' | 'misteriosa' | 'malmostosa';

/** source: "recenti" (her last 30 days) or "storico" (last 4 years). her / me: 0-100, null when too few messages. */
export interface Verdict {
  id: string; name: string; label: Label; source: 'recenti' | 'storico'; messages: number; last: number;
  her: number | null; me: number | null; reasons: string[]; before: Label | null;
  flags: string[]; meLabel: Label | null; meReasons: string[];
}

const log1p = (x: number) => Math.log(1 + x);
const text = (m: Msg) => (m.text && !SYSTEM.test(m.text) ? m.text : null);

export function features(msgs: Msg[], likes: number[], mine: boolean): Record<string, number> {
  const own = msgs.filter((m) => m.mine === mine);
  const texts = own.map(text).filter((t): t is string => t !== null);
  const convs: Msg[][] = [];
  let cur: Msg[] = [];
  for (const m of msgs) {
    if (cur.length && m.ts - cur[cur.length - 1].ts >= NEW_CONV) { convs.push(cur); cur = []; }
    cur.push(m);
  }
  if (cur.length) convs.push(cur);
  let closing = 0, j = 0;
  for (const x of [...likes].sort((a, b) => a - b)) {
    while (j < msgs.length && msgs[j].ts <= x) j++;
    if (!(j < msgs.length && msgs[j].ts - x <= Likes.CLOSES_MS)) closing++;
  }
  return {
    messaggi: log1p(own.length),
    quota: msgs.length ? own.length / msgs.length : 0,
    condivisioni: log1p(own.filter((m) => m.share).length),
    chiude: convs.length ? convs.filter((c) => c[c.length - 1].mine === mine).length / convs.length : 0,
    corte: texts.length ? texts.filter((t) => words(t) <= 3).length / texts.length : 0,
    storie: log1p(own.filter((m) => m.story).length),
    like_in_chat: log1p(likes.length - closing),
    like_che_chiudono: log1p(closing),
  };
}

interface Row {
  c: ExportData['chats'][number]; source: 'recenti' | 'storico'; messages: number; flags: string[];
  her: Record<string, number> | null; me: Record<string, number> | null; prev: Record<string, number> | null;
}

export function compute(data: ExportData, ids: Set<string>, exportEndMs: number, profile: Profile = Profile.DEFAULT): Verdict[] {
  const REASONS = reasons(profile), MY_REASONS = myReasons(profile);
  const byId = new Map(data.chats.map((c) => [c.id, c]));
  const titles = RedFlags.titles(profile);
  const rows: Row[] = [];
  for (const id of [...ids].sort(cmp)) {
    const c = byId.get(id);
    if (!c) continue;
    const span = (a: number, b: number): [Msg[], number[]] => [c.messages.filter((m) => m.ts >= a && m.ts < b), c.likes.filter((t) => t >= a && t < b)];
    let [rec, recL] = span(exportEndMs - RECENT, exportEndMs + 1);
    let source: 'recenti' | 'storico' = 'recenti';
    if (rec.length < MIN_MSGS) { [rec, recL] = span(exportEndMs - HISTORY, exportEndMs + 1); source = 'storico'; }
    const [prev, prevL] = span(exportEndMs - 2 * RECENT, exportEndMs - RECENT);
    const ok = rec.length >= MIN_MSGS;
    const flags = RedFlags.of({ ...c, messages: rec }, profile).map((f) => `${titles[f.kind]} (${f.count === 1 ? 'una volta' : `${f.count} volte`})`);
    rows.push({
      c, source, messages: rec.length, flags,
      her: ok ? features(rec, recL, false) : null,
      me: ok ? features(rec, [], true) : null,
      prev: ok && prev.length >= MIN_MSGS && source === 'recenti' ? features(prev, prevL, false) : null,
    });
  }
  const scored = rows.filter((r) => r.her !== null);
  const mean: Record<string, number> = {}, std: Record<string, number> = {};
  for (const f of FEATURES) {
    const vals = scored.map((r) => r.her![f]);
    const m = vals.length ? vals.reduce((a, b) => a + b, 0) / vals.length : 0;
    const v = vals.length ? vals.reduce((a, x) => a + (x - m) * (x - m), 0) / vals.length : 0;
    mean[f] = m; std[f] = v > 1e-12 ? Math.sqrt(v) : 1;
  }
  const parts = (x: Record<string, number>) => Object.fromEntries(FEATURES.map((f) => [f, (WEIGHTS[f] * (x[f] - mean[f])) / std[f]]));
  const score = (x: Record<string, number>) => rint(Object.values(parts(x)).reduce((a, b) => a + b, 0) * 1e6) / 1e6;

  const herScores = scored.map((r) => score(r.her!)).sort((a, b) => a - b);
  const n = herScores.length;
  const loCut = n >= 3 ? herScores[Math.trunc(n / 3)] : null;
  const hiCut = n >= 3 && Math.trunc(n / 3) > 0 ? herScores[n - Math.trunc(n / 3)] : null;
  const label = (s: number): Label => (loCut === null || hiCut === null ? 'misteriosa' : s < loCut ? 'malmostosa' : s >= hiCut ? 'preciosa' : 'misteriosa');
  const pct = (s: number) => (n > 1 ? rint((100 * herScores.filter((x) => x < s).length) / Math.max(1, n - 1)) : 50);
  const ups = (p: Record<string, number>, r: Record<string, Pair>) =>
    [...FEATURES].sort(by<string>((f) => -p[f], (f) => f)).filter((f) => p[f] > 0.05).map((f) => r[f]?.[0]).filter((x): x is string => !!x);
  const downs = (p: Record<string, number>, r: Record<string, Pair>) =>
    [...FEATURES].sort(by<string>((f) => p[f], (f) => f)).filter((f) => p[f] < -0.05).map((f) => r[f]?.[1]).filter((x): x is string => !!x);
  const pick = (lab: Label, u: string[], d: string[]) => (lab === 'preciosa' ? u.slice(0, 2) : lab === 'malmostosa' ? d.slice(0, 2) : [...u.slice(0, 1), ...d.slice(0, 1)]);

  const out: Verdict[] = rows.map((r) => {
    const last = r.c.messages[r.c.messages.length - 1].ts;
    if (r.her === null) {
      return { id: r.c.id, name: r.c.name, label: 'misteriosa', source: r.source, messages: r.messages, last, her: null, me: null,
        reasons: ['troppo pochi messaggi per giudicare'], before: null, flags: r.flags, meLabel: null, meReasons: [] };
    }
    const s = score(r.her);
    const lab = label(s);
    const p = parts(r.her);
    const rs = pick(lab, ups(p, REASONS), downs(p, REASONS));
    const pl = r.prev ? label(score(r.prev)) : null;
    const before = pl !== null && pl !== lab ? pl : null;
    const mp = parts(r.me!);
    const meLab = label(score(r.me!));
    const myRs = pick(meLab, ups(mp, MY_REASONS), downs(mp, MY_REASONS));
    return { id: r.c.id, name: r.c.name, label: lab, source: r.source, messages: r.messages, last,
      her: Math.min(100, pct(s)), me: Math.min(100, pct(score(r.me!))), reasons: rs, before, flags: r.flags, meLabel: meLab, meReasons: myRs };
  });
  const rank: Record<string, number> = { preciosa: 0, misteriosa: 1, malmostosa: 2 };
  return out.sort(by<Verdict>((v) => rank[v.label], (v) => -(v.her ?? -1), (v) => -v.last, (v) => v.id));
}
