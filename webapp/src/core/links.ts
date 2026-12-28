// Port of Links.kt: which Instagram account a chat is (the export does not say), and the chances lost.
import type { Chat, ExportData, FollowSnap } from './model';
import { similarity } from './text';
import { by } from './util';
import type { Verdict } from './verdicts';

/** Lowercase ASCII letters and digits: stylised letters and accents folded, everything else dropped. */
export function norm(s: string): string {
  return s.normalize('NFKC').normalize('NFKD').toLowerCase().replace(/[^a-z0-9]/g, '');
}

export function accounts(d: ExportData): Set<string> {
  return new Set([...d.followers.keys(), ...d.following.keys()]);
}

/** chat id -> username: first from the chat's story links, then by name where it matches exactly one account. */
export function automatic(d: ExportData, ids: Iterable<string>): Map<string, string> {
  const idList = [...ids];
  const byId = new Map(d.chats.map((c) => [c.id, c]));
  const mineCount = new Map<string, number>(), spread = new Map<string, number>();
  for (const c of d.chats) for (const k of c.hints.keys()) {
    if (k.startsWith('~')) mineCount.set(k.slice(1), (mineCount.get(k.slice(1)) ?? 0) + 1);
    else spread.set(k, (spread.get(k) ?? 0) + 1);
  }
  const mine = new Set([...mineCount].filter(([, n]) => n >= 3).map(([u]) => u));
  const fromShares = new Map<string, string>();
  for (const id of idList) {
    const c = byId.get(id);
    if (!c) continue;
    const best = [...c.hints].filter(([k]) => !k.startsWith('~') && !mine.has(k) && (spread.get(k) ?? 0) < 3)
      .sort(by<[string, number]>((e) => -e[1], (e) => e[0]))[0];
    if (best) fromShares.set(id, best[0]);
  }
  const taken = new Set(fromShares.values());
  const out = new Map<string, string>();
  for (const [id, u] of byName(d, idList.filter((id) => !fromShares.has(id)))) if (!taken.has(u)) out.set(id, u);
  for (const [id, u] of fromShares) out.set(id, u);
  return out;
}

function byName(d: ExportData, ids: string[]): Map<string, string> {
  const byNorm = new Map<string, string[]>();
  for (const u of accounts(d)) { const k = norm(u); if (!byNorm.has(k)) byNorm.set(k, []); byNorm.get(k)!.push(u); }
  const byId = new Map(d.chats.map((c) => [c.id, c]));
  const hits: [string, string][] = [];
  for (const id of ids) {
    const c = byId.get(id);
    if (!c) continue;
    const keys = [...new Set([norm(c.handle), norm(c.name)])].filter((k) => k.length >= 3);
    const found = [...new Set(keys.flatMap((k) => byNorm.get(k) ?? []))];
    if (found.length === 1) hits.push([id, found[0]]);
  }
  const taken = new Map<string, number>();
  for (const [, u] of hits) taken.set(u, (taken.get(u) ?? 0) + 1);
  return new Map(hits.filter(([, u]) => taken.get(u) === 1));
}

/** Most likely accounts for a chat, best first. */
export function candidates(d: ExportData, chat: Chat, limit = 6): string[] {
  const keys = [...new Set([norm(chat.handle), norm(chat.name)])].filter((k) => k.length >= 3);
  if (!keys.length) return [];
  const scored: [string, number][] = [];
  for (const u of accounts(d)) {
    const nu = norm(u);
    const s = Math.max(...keys.map((k) => (nu === k ? 2 : k.length >= 4 && nu.includes(k) ? 1 + similarity(k, nu) / 2 : similarity(k, nu))));
    if (s >= 0.6) scored.push([u, s]);
  }
  return scored.sort(by<[string, number]>((e) => -e[1], (e) => e[0])).slice(0, limit).map((e) => e[0]);
}

export interface Chance { verdict: Verdict; username: string; since: number | null }

/** Preciose who don't follow you any more. */
export function lost(d: ExportData, verdicts: Verdict[], links: Map<string, string>): Chance[] {
  return chances(d, verdicts, links, (s) => s.followers, (u) => !d.followers.has(u));
}

/** Preciose who still follow you, while you don't follow them. */
export function dropped(d: ExportData, verdicts: Verdict[], links: Map<string, string>): Chance[] {
  return chances(d, verdicts, links, (s) => s.following, (u) => d.followers.has(u) && !d.following.has(u));
}

function chances(d: ExportData, verdicts: Verdict[], links: Map<string, string>, side: (s: FollowSnap) => Map<string, number | null>, test: (u: string) => boolean): Chance[] {
  if (d.followers.size === 0 && d.following.size === 0) return [];
  const out: Chance[] = [];
  for (const v of verdicts) {
    if (v.label !== 'preciosa') continue;
    const u = links.get(v.id);
    if (u === undefined || !test(u)) continue;
    const snaps = d.follow;
    let lastWith = -1;
    for (let i = snaps.length - 1; i >= 0; i--) if (side(snaps[i]).has(u)) { lastWith = i; break; }
    out.push({ verdict: v, username: u, since: lastWith >= 0 && lastWith + 1 < snaps.length ? snaps[lastWith + 1].at : null });
  }
  return out;
}
