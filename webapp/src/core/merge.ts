// Port of Merge.kt: merges Instagram exports into one history, so a later export can cover just the last month.
import type { RawExport } from './export';
import { Likes } from './likes';
import type { Alias, Chat, ExportData, FollowSnap, ImportReport, Msg } from './model';
import * as Outside from './outside';
import { plain } from './text';
import { by, cmp } from './util';

export const PARTIAL_RATIO = 0.7;
const KEY = /_(\d+)$/;

export function threadKey(folder: string): string {
  return KEY.exec(folder)?.[1] ?? folder;
}

/** Same message in two exports: same instant, same text, same kind. The sender is left out. */
function key(m: Msg): string {
  return `${m.ts}\u0000${m.text === null ? '\u0001' : 's' + m.text}\u0000${m.share ? 1 : 0}${m.story ? 1 : 0}`;
}

export interface MergeResult { data: ExportData; report: ImportReport; moved: Map<string, string> }

/** The owner is in every thread. With few threads counts tie, so a name known from earlier imports wins. */
export function detectMe(raw: RawExport, known: string[]): string | null {
  const counts = new Map<string, number>();
  for (const t of raw.threads.values()) for (const p of t.participants) counts.set(p, (counts.get(p) ?? 0) + 1);
  if (counts.size === 0) return null;
  const max = Math.max(...counts.values());
  for (let i = known.length - 1; i >= 0; i--) if (counts.get(known[i]) === max) return known[i];
  for (const [k, v] of counts) if (v === max) return k;
  return null;
}

function countKeys(ms: Msg[]): Map<string, number> {
  const m = new Map<string, number>();
  for (const x of ms) { const k = key(x); m.set(k, (m.get(k) ?? 0) + 1); }
  return m;
}

/** Per key keep max(old copies, new copies), newer copies first, then a stable sort by time. */
function mergeMessages(old: Msg[], neu: Msg[]): [Msg[], number] {
  const newCount = countKeys(neu), oldCount = countKeys(old);
  const seen = new Map<string, number>();
  const out = [...neu];
  for (const m of old) {
    const k = key(m);
    const s = (seen.get(k) ?? 0) + 1;
    seen.set(k, s);
    if (s > (newCount.get(k) ?? 0)) out.push(m);
  }
  out.sort((a, b) => a.ts - b.ts);
  let added = 0;
  for (const [k, c] of newCount) added += Math.max(0, c - (oldCount.get(k) ?? 0));
  return [out, added];
}

const sameText = (a: Msg) => `${a.mine}|${a.share}|${a.text === null ? '\u0001' : plain(a.text)}`;

/** Old minute-precise copies of messages the new import has precisely are dropped; new minute-precise ones already stored are skipped. */
function acrossFormats(old: Msg[], neu: Msg[]): [Msg[], Msg[]] {
  if (!old.some((m) => m.coarse) && !neu.some((m) => m.coarse)) return [old, neu];
  const index = (ms: Msg[]) => {
    const ix = new Map<string, number[]>();
    for (const m of ms) { const k = sameText(m); if (!ix.has(k)) ix.set(k, []); ix.get(k)!.push(m.ts); }
    return ix;
  };
  const newFine = index(neu.filter((m) => !m.coarse));
  const near = (ix: Map<string, number[]>, m: Msg) => ix.get(sameText(m))?.some((t) => Math.abs(t - m.ts) < 60_000) === true;
  const keptOld = old.filter((m) => !(m.coarse && near(newFine, m)));
  const oldAll = index(keptOld);
  const keptNew = neu.filter((m) => !(m.coarse && oldAll.get(sameText(m))?.some((t) => Math.abs(t - m.ts) < 60_000 && t !== m.ts) === true));
  return [keptOld, keptNew];
}

export function merge(old: ExportData | null, raw: RawExport, sources: string[], nowMs: number): MergeResult {
  const meNames = [...(old?.meNames ?? [])];
  const me = detectMe(raw, meNames) ?? old?.me ?? null;
  if (me !== null && !meNames.includes(me)) meNames.push(me);
  const chats = new Map<string, Chat>();
  for (const c of old?.chats ?? []) chats.set(c.id, c);
  const otherThreads = new Set(old?.otherThreads ?? []);
  let newMessages = 0, newChats = 0, renamed = 0;

  for (const [folder, t] of raw.threads) {
    const k = threadKey(folder);
    if (!chats.has(k) && !otherThreads.has(k)) newChats++;
    const others = [...t.participants].filter((p) => p !== me).sort(cmp);
    if (others.length !== 1) { // a group: counted, its messages aren't used
      chats.delete(k); otherThreads.add(k);
      continue;
    }
    const msgs: Msg[] = t.messages.map((m) => {
      const mineRx = m.reactors.filter((r) => r === me).length;
      const emo = (mine: boolean) => m.reactors.map((r, i) => ((r === me) === mine ? m.emojis[i] : null)).filter((e): e is string => e != null).join('');
      return {
        mine: m.sender === me, ts: m.ts, text: m.text, share: m.share, story: m.story,
        theirRx: m.reactors.length - mineRx, myRx: mineRx, shot: false, estTs: false,
        media: m.media, callSec: m.callSec, link: m.link, theirEmoji: emo(false), myEmoji: emo(true), coarse: m.coarse,
      };
    });
    const prev = chats.get(k);
    const name = others[0];
    const handle = folder.includes('_') ? folder.slice(0, folder.lastIndexOf('_')) : prev?.handle ?? folder;
    let names: Alias[] = prev?.names ?? [];
    const last = names[names.length - 1];
    if (!last || last.name !== name || last.handle !== handle) {
      if (last) renamed++;
      names = [...names, { name, handle, seen: nowMs }];
    }
    // messages read from screenshots give way to the export's copies
    const coveredUntil = msgs.length ? msgs.reduce((x, m) => Math.max(x, m.ts), -Infinity) : null;
    const exportTexts = new Set(msgs.filter((m) => m.text !== null).map((m) => `${m.mine}|${plain(m.text!)}`));
    const kept = (prev?.messages ?? []).filter((o) =>
      !(o.shot && coveredUntil !== null && (o.ts <= coveredUntil || (o.text !== null && exportTexts.has(`${o.mine}|${plain(o.text)}`)))));
    // which account she is: story links in my messages name her, in hers name me ("~user")
    const seen = new Map<string, number>();
    for (const m of t.messages) {
      if (m.storyUser === null) continue;
      const hk = m.sender === me ? m.storyUser : '~' + m.storyUser;
      seen.set(hk, (seen.get(hk) ?? 0) + 1);
    }
    const hints = new Map(prev?.hints ?? []);
    for (const [u, n] of seen) hints.set(u, Math.max(hints.get(u) ?? 0, n));
    const notices = msgs.filter(Likes.isNotice), real = msgs.filter((m) => !Likes.isNotice(m));
    const likes = [...new Set([...(prev?.likes ?? []), ...notices.filter((m) => !m.mine).map((m) => m.ts)])].sort((a, b) => a - b);
    const [kept2, real2] = acrossFormats(kept, real);
    const [merged, added] = mergeMessages(kept2, real2);
    newMessages += added;
    if (merged.length === 0) { otherThreads.add(k); continue; }
    otherThreads.delete(k);
    chats.set(k, { id: k, name, handle, messages: merged, names, likes, hints });
  }

  // a chat known only from screenshots ("shot:…") becomes the export's chat once the export holds it
  const touched = new Set([...raw.threads.keys()].map(threadKey));
  const moved = new Map<string, string>();
  for (const s of [...chats.values()].filter((c) => c.id.startsWith('shot:'))) {
    const target = shotTarget(s, [...chats.values()].filter((c) => touched.has(c.id)));
    if (!target) continue;
    const coveredUntil = target.messages.reduce((x, m) => Math.max(x, m.ts), -Infinity);
    const texts = new Set(target.messages.filter((m) => m.text !== null).map((m) => `${m.mine}|${plain(m.text!)}`));
    const rest = s.messages.filter((o) => !(o.ts <= coveredUntil || (o.text !== null && texts.has(`${o.mine}|${plain(o.text)}`))));
    chats.set(target.id, { ...target, messages: [...target.messages, ...rest].sort((a, b) => a.ts - b.ts) });
    chats.delete(s.id);
    moved.set(s.id, target.id);
  }

  let follow: FollowSnap[] = old?.follow ?? [];
  let followStatus: string;
  if (raw.followers !== null && raw.following !== null) {
    const snap: FollowSnap = { at: nowMs, followers: raw.followers, following: raw.following, format: raw.followFormat };
    const prev = follow[follow.length - 1];
    if (prev && (snap.followers.size < PARTIAL_RATIO * prev.followers.size || snap.following.size < PARTIAL_RATIO * prev.following.size)) {
      followStatus = 'partial';
    } else { follow = [...follow, snap]; followStatus = 'used'; }
  } else if (raw.followers !== null || raw.following !== null) followStatus = 'incomplete';
  else followStatus = 'missing';

  const report: ImportReport = { sources, at: nowMs, newMessages, newChats, chats: raw.threads.size, renamedChats: renamed, follow: followStatus };
  const list = [...chats.values()].sort(by<Chat>((c) => -c.messages.length, (c) => c.id));
  const snap = follow[follow.length - 1];
  return {
    data: {
      me, chats: list, followers: snap?.followers ?? new Map(), following: snap?.following ?? new Map(),
      threadCount: list.length + otherThreads.size, meNames, otherThreads, follow,
      imports: [...(old?.imports ?? []), report],
      outside: Outside.merge(old?.outside ?? new Map(), raw.outside),
    },
    report,
    moved,
  };
}

/** The export chat a screenshot-only chat is: two of its texts in that chat, or one plus the same name. */
function shotTarget(s: Chat, candidates: Chat[]): Chat | null {
  const mine = new Set(s.messages.filter((m) => m.text !== null).map((m) => [m.mine, plain(m.text!)] as const)
    .filter(([, t]) => t.length >= 6).map(([mi, t]) => `${mi}|${t}`));
  if (mine.size === 0) return null;
  const hits = candidates.filter((c) => {
    const texts = new Set(c.messages.filter((m) => m.text !== null).map((m) => `${m.mine}|${plain(m.text!)}`));
    let n = 0;
    for (const x of mine) if (texts.has(x)) n++;
    const eq = (a: string) => a.toLowerCase() === s.name.toLowerCase();
    const sameName = s.name.trim() !== '' && (eq(c.name) || c.names.some((a) => eq(a.name)));
    return n >= 2 || (n >= 1 && sameName);
  });
  return hits.length === 1 ? hits[0] : null;
}

export interface Rename { from: string; to: string }
export interface FollowChanges {
  since: number; at: number;
  unfollowedYou: string[]; newFollowers: string[]; youUnfollowed: string[]; youFollowed: string[];
  renamed: Rename[]; renamesChecked: boolean;
}

/** A gone/new pair with the same, unique follow date (to the second) is a rename. Only between same-format snapshots. */
export function followChanges(prev: FollowSnap, neu: FollowSnap): FollowChanges {
  const comparable = prev.format === neu.format;
  const diff = (a0: Map<string, number | null>, b0: Map<string, number | null>): [string[], string[], Rename[]] => {
    const a = comparable ? a0 : new Map([...a0.keys()].map((k) => [k, null]));
    const b = comparable ? b0 : new Map([...b0.keys()].map((k) => [k, null]));
    const gone = [...a.keys()].filter((k) => !b.has(k));
    const added = [...b.keys()].filter((k) => !a.has(k));
    const goneTs = new Map<number, number>();
    for (const u of gone) { const t = a.get(u); if (t != null) goneTs.set(t, (goneTs.get(t) ?? 0) + 1); }
    const addedByTs = new Map<number, string[]>();
    for (const u of added) { const t = b.get(u); if (t != null) { if (!addedByTs.has(t)) addedByTs.set(t, []); addedByTs.get(t)!.push(u); } }
    const renames: Rename[] = [];
    for (const u of [...gone].sort(cmp)) {
      const t = a.get(u);
      if (t == null) continue;
      const cands = addedByTs.get(t) ?? [];
      if (goneTs.get(t) === 1 && cands.length === 1) renames.push({ from: u, to: cands[0] });
    }
    const froms = new Set(renames.map((r) => r.from)), tos = new Set(renames.map((r) => r.to));
    return [gone.filter((u) => !froms.has(u)).sort(cmp), added.filter((u) => !tos.has(u)).sort(cmp), renames];
  };
  const [lost, gained, r1] = diff(prev.followers, neu.followers);
  const [dropped, followed, r2] = diff(prev.following, neu.following);
  const seen = new Set<string>();
  const renamed = [...r1, ...r2].filter((r) => { const k = r.from + '\u0000' + r.to; if (seen.has(k)) return false; seen.add(k); return true; })
    .sort(by<Rename>((r) => r.from));
  return { since: prev.at, at: neu.at, unfollowedYou: lost, newFollowers: gained, youUnfollowed: dropped, youFollowed: followed, renamed, renamesChecked: comparable };
}

export function changes(d: ExportData): FollowChanges | null {
  return d.follow.length >= 2 ? followChanges(d.follow[d.follow.length - 2], d.follow[d.follow.length - 1]) : null;
}
