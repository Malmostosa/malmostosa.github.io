// Port of Outside.kt: what I do toward an account outside the chat (likes to her stories, stories watched,
// sticker answers, likes to her posts). The export holds only my own actions.
import type { Chat, ExportData, OutsideKind, OutsideMap } from './model';
import { MONTHS } from './util';

const FILES: [RegExp, OutsideKind][] = [
  [/story_interactions\/story_likes\.(json|html)$/, 'STORY_LIKE'],
  [/story_interactions\/stories_viewed\.(json|html)$/, 'STORY_VIEW'],
  [/story_interactions\/(polls|quizzes|questions|emoji_sliders|countdowns|story_reaction_sticker_reactions|question_music_response)\.(json|html)$/, 'STICKER'],
  [/likes\/liked_posts\.(json|html)$/, 'POST_LIKE'],
];
const STORY = /instagram\.com\/stories\/([A-Za-z0-9._]+)\//;
const HANDLE = /^[A-Za-z0-9._]{2,30}$/;

export function kindOf(path: string): OutsideKind | null {
  return FILES.find(([r]) => r.test(path))?.[1] ?? null;
}

function walk(x: unknown, path: string, out: [string, unknown][]) {
  if (Array.isArray(x)) x.forEach((v, i) => walk(v, `${path}[${i}]`, out));
  else if (x !== null && typeof x === 'object') for (const [k, v] of Object.entries(x)) walk(v, `${path}/${k}`, out);
  else out.push([path, x]);
}

/** username -> times (ms). The username from a story link, a "Nome utente"/"Username" field, or the title. */
export function parse(text: string): Map<string, number[]> {
  const data = JSON.parse(text);
  let items: unknown[] = [];
  if (Array.isArray(data)) items = data;
  else if (data && typeof data === 'object') {
    const first = Object.values(data)[0];
    if (Array.isArray(first)) items = first;
  }
  const out = new Map<string, number[]>();
  for (const item of items) {
    const vals: [string, unknown][] = [];
    walk(item, '', vals);
    const byPath = new Map(vals);
    let user: string | null | undefined = null;
    for (const [, v] of vals) {
      if (typeof v === 'string') { const m = STORY.exec(v); if (m) { user = m[1]; break; } }
    }
    if (user == null) {
      const lab = vals.find(([p, v]) => p.endsWith('/label') && (v === 'Nome utente' || v === 'Username'));
      if (lab) { const v = byPath.get(lab[0].slice(0, -'/label'.length) + '/value'); user = typeof v === 'string' ? v : null; }
    }
    if (user == null && item && typeof item === 'object' && !Array.isArray(item)) {
      const t = (item as Record<string, unknown>).title;
      if (typeof t === 'string' && HANDLE.test(t)) user = t;
    }
    const ts = vals.find(([p, v]) => p.endsWith('timestamp') && typeof v === 'number')?.[1] as number | undefined;
    if (user == null || user.trim() === '' || ts == null) continue;
    const t = Math.trunc(ts);
    const ms = t < 100_000_000_000 ? t * 1000 : t;
    const u = user.toLowerCase();
    if (!out.has(u)) out.set(u, []);
    out.get(u)!.push(ms);
  }
  return out;
}

const TEXT = />([^<>]+)</g;
const DATE = /^([A-Za-zà]{3}) (\d{1,2}), (\d{4}) (\d{1,2}):(\d{2}) ([ap]m)$/;
const URL_USER = /instagram\.com\/(?:stories\/)?([A-Za-z0-9._]+)\//;
const NOT_USERS = new Set(['p', 'reel', 'reels', 'tv', 'explore', 'stories']);

/** HTML export: link, then owner ("Nome utente"/"Username"), then the date to the minute (read as UTC). */
export function parseHtml(html: string): Map<string, number[]> {
  const out = new Map<string, number[]>();
  let owner: string | null = null, fromUrl: string | null = null, nextIsUser = false;
  for (const m of html.matchAll(TEXT)) {
    const t = m[1].trim();
    if (!t) continue;
    if (nextIsUser) { owner = t; nextIsUser = false; continue; }
    if (t === 'Nome utente' || t === 'Username') { nextIsUser = true; continue; }
    if (fromUrl === null && t.startsWith('https://www.instagram.com/')) {
      const u = URL_USER.exec(t)?.[1];
      fromUrl = u && !NOT_USERS.has(u.toLowerCase()) ? u : null;
      continue;
    }
    const d = DATE.exec(t);
    if (!d) continue;
    const month = MONTHS[d[1].toLowerCase()];
    const user = (owner ?? fromUrl)?.toLowerCase();
    if (month && user && HANDLE.test(user)) {
      const h = (Number(d[4]) % 12) + (d[6] === 'pm' ? 12 : 0);
      const ts = Date.UTC(Number(d[3]), month - 1, Number(d[2]), h, Number(d[5]));
      if (!out.has(user)) out.set(user, []);
      out.get(user)!.push(ts);
    }
    owner = null; fromUrl = null;
  }
  return out;
}

/** Union of two imports: every time once. */
export function merge(a: OutsideMap, b: OutsideMap): OutsideMap {
  const out: OutsideMap = new Map();
  for (const k of new Set([...a.keys(), ...b.keys()])) {
    const x = a.get(k) ?? new Map(), y = b.get(k) ?? new Map();
    const m = new Map<string, number[]>();
    for (const u of new Set([...x.keys(), ...y.keys()])) {
      m.set(u, [...new Set([...(x.get(u) ?? []), ...(y.get(u) ?? [])])].sort((p, q) => p - q));
    }
    out.set(k, m);
  }
  return out;
}

export interface OutsideSummary { storyLikes: number; storyViews: number; stickers: number; postLikes: number; herStoryReplies: number; mine: number; chasing: boolean }

/** What I did toward her account in the 12 months before the export's end, and her replies to my stories. */
export function summary(d: ExportData, chat: Chat | null | undefined, username: string, exportEndMs: number): OutsideSummary {
  const from = exportEndMs - 365 * 24 * 3_600_000;
  const n = (k: OutsideKind) => (d.outside.get(k)?.get(username.toLowerCase()) ?? []).filter((t) => t >= from).length;
  const her = (chat?.messages ?? []).filter((m) => !m.mine && m.story && m.ts >= from).length;
  const s = { storyLikes: n('STORY_LIKE'), storyViews: n('STORY_VIEW'), stickers: n('STICKER'), postLikes: n('POST_LIKE'), herStoryReplies: her };
  return { ...s, mine: s.storyLikes + s.stickers + s.postLikes, chasing: s.storyLikes + s.stickers >= 10 && her === 0 };
}
