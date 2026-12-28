// Port of Export.kt (ExportParser, Likes) and HtmlChat.kt: reads the official Instagram export, JSON or HTML.
import type { ExportData, Media, OutsideKind, OutsideMap } from './model';
import * as Outside from './outside';
import { fixText } from './text';
import { localToEpoch, MONTHS, isLetter } from './util';
import { merge } from './merge';
export { Likes } from './likes';

// ---------------- raw export ----------------

/** storyUser: the username in a shared story link; owner: whose post was shared. */
export interface RawMsg {
  sender: string | null; ts: number; text: string | null; share: boolean; story: boolean; reactors: (string | null)[];
  storyUser: string | null; owner: string | null; media: Media; callSec: number; link: string | null;
  emojis: (string | null)[]; coarse: boolean;
}
export interface RawThread { participants: Set<string>; messages: RawMsg[] }
export interface RawExport {
  threads: Map<string, RawThread>;
  followers: Map<string, number | null> | null;
  following: Map<string, number | null> | null;
  followFormat: 'json' | 'html';
  outside: OutsideMap;
}

const FOLLOWERS = /followers_and_following\/followers(_\d+)?\.json$/;
const FOLLOWING = /followers_and_following\/following\.json$/;
const INBOX = /messages\/inbox\/([^/]+)\/message_\d+\.json$/;
const INBOX_HTML = /messages\/inbox\/([^/]+)\/message_\d+\.html$/;
const FOLLOWERS_HTML = /followers_and_following\/followers(_\d+)?\.html$/;
const FOLLOWING_HTML = /followers_and_following\/following\.html$/;
const HTML_ENTRY = /href="https:\/\/www\.instagram\.com\/(?:_u\/)?([^"/?#]+)[^"]*".*?<div>([A-Za-zà]{3}) (\d{1,2}), (\d{4}) (\d{1,2}):(\d{2}) ([ap]m)<\/div>/s;
const STORY_USER = /instagram\.com\/stories\/([A-Za-z0-9._]+)\//;

export function wanted(path: string): boolean {
  return [FOLLOWERS, FOLLOWING, INBOX, INBOX_HTML, FOLLOWERS_HTML, FOLLOWING_HTML].some((r) => r.test(path)) || Outside.kindOf(path) !== null;
}

/** {username: follow date in seconds} from followers_N.html / following.html (date to the minute, read as UTC). */
export function peopleFromHtml(html: string): Map<string, number | null> {
  const out = new Map<string, number | null>();
  for (const block of html.split('uiBoxWhite noborder').slice(1)) {
    const g = HTML_ENTRY.exec(block);
    if (!g) continue;
    const month = MONTHS[g[2].toLowerCase()];
    const ts = month ? Date.UTC(Number(g[4]), month - 1, Number(g[3]), (Number(g[5]) % 12) + (g[7] === 'pm' ? 12 : 0), Number(g[6])) / 1000 : null;
    out.set(g[1].toLowerCase(), ts);
  }
  return out;
}

/** Older exports put the username in string_list_data[0].value; newer ones in title. */
export function username(entry: unknown): [string, number | null] | null {
  if (!entry || typeof entry !== 'object' || Array.isArray(entry)) return null;
  const e = entry as Record<string, unknown>;
  const list = e.string_list_data;
  const sld0 = Array.isArray(list) ? list[0] : undefined;
  const sld = (sld0 && typeof sld0 === 'object' && !Array.isArray(sld0) ? sld0 : {}) as Record<string, unknown>;
  let name: string | null = typeof e.title === 'string' && e.title ? e.title : typeof sld.value === 'string' && sld.value ? sld.value : null;
  if (name === null) name = /instagram\.com\/(?:_u\/)?([^/?#]+)/.exec(typeof sld.href === 'string' ? sld.href : '')?.[1] ?? null;
  const u = fixText(name ?? '').toLowerCase();
  const ts = typeof sld.timestamp === 'number' ? Math.trunc(sld.timestamp) : null;
  return u ? [u, ts] : null;
}

const str = (x: unknown) => (typeof x === 'string' ? x : null);
const nonEmptyList = (x: unknown) => Array.isArray(x) && x.length > 0;

export class Builder {
  private followers = new Map<string, number | null>();
  private following = new Map<string, number | null>();
  private threads = new Map<string, RawThread>();
  private outside: OutsideMap = new Map();
  private sawFollowers = false;
  private sawFollowing = false;
  found = false;
  followFormat: 'json' | 'html' = 'json';

  private thread(folder: string): RawThread {
    let t = this.threads.get(folder);
    if (!t) { t = { participants: new Set(), messages: [] }; this.threads.set(folder, t); }
    return t;
  }

  add(path: string, text: string): void {
    let m: RegExpExecArray | null;
    let k: OutsideKind | null;
    if ((m = INBOX_HTML.exec(path))) {
      this.found = true;
      readHtmlChat(text, this.thread(m[1]));
    } else if ((k = Outside.kindOf(path)) !== null) {
      this.found = true;
      const read = path.endsWith('.html') ? Outside.parseHtml(text) : Outside.parse(text);
      const prev = this.outside.get(k) ?? new Map();
      this.outside.set(k, Outside.merge(new Map([[k, prev]]), new Map([[k, read]])).get(k) ?? new Map());
    } else if (FOLLOWERS_HTML.test(path)) {
      this.found = true; this.sawFollowers = true; this.followFormat = 'html';
      for (const [u, t] of peopleFromHtml(text)) this.followers.set(u, t);
    } else if (FOLLOWING_HTML.test(path)) {
      this.found = true; this.sawFollowing = true; this.followFormat = 'html';
      for (const [u, t] of peopleFromHtml(text)) this.following.set(u, t);
    } else if (FOLLOWERS.test(path)) {
      this.found = true; this.sawFollowers = true;
      const data = JSON.parse(text);
      const items = Array.isArray(data) ? data : Array.isArray(data?.relationships_followers) ? data.relationships_followers : [];
      for (const e of items) { const r = username(e); if (r) this.followers.set(r[0], r[1]); }
    } else if (FOLLOWING.test(path)) {
      this.found = true; this.sawFollowing = true;
      const data = JSON.parse(text);
      const items = data && !Array.isArray(data) && Array.isArray(data.relationships_following) ? data.relationships_following : [];
      for (const e of items) { const r = username(e); if (r) this.following.set(r[0], r[1]); }
    } else if ((m = INBOX.exec(path))) {
      this.found = true;
      const data = JSON.parse(text);
      if (!data || typeof data !== 'object' || Array.isArray(data)) return;
      const t = this.thread(m[1]);
      if (Array.isArray(data.participants)) for (const p of data.participants) { const n = str(p?.name); if (n !== null) t.participants.add(fixText(n)); }
      if (!Array.isArray(data.messages)) return;
      for (const mm of data.messages) {
        if (!mm || typeof mm !== 'object' || Array.isArray(mm)) continue;
        const ts = mm.timestamp_ms;
        if (typeof ts !== 'number') continue;
        const share = mm.share && typeof mm.share === 'object' && !Array.isArray(mm.share) ? mm.share : null;
        const link = str(share?.link) ?? '';
        const rx: (Record<string, unknown> | null)[] = (Array.isArray(mm.reactions) ? mm.reactions : []).map((r: unknown) => (r && typeof r === 'object' ? r as Record<string, unknown> : null));
        const reactors = rx.map((r) => { const a = str(r?.actor); return a === null ? null : fixText(a); });
        const emojis = rx.map((r) => { const a = str(r?.reaction); return a === null ? null : fixText(a); });
        const media: Media = nonEmptyList(mm.photos) ? 'PHOTO' : nonEmptyList(mm.videos) ? 'VIDEO' : nonEmptyList(mm.audio_files) ? 'AUDIO' : nonEmptyList(mm.gifs) ? 'GIF' : 'NONE';
        const call = typeof mm.call_duration === 'number' ? Math.trunc(mm.call_duration) : 0;
        const sender = str(mm.sender_name), content = str(mm.content), owner = str(share?.original_content_owner);
        t.messages.push({
          sender: sender === null ? null : fixText(sender), ts: Math.trunc(ts), text: content === null ? null : fixText(content),
          share: 'share' in mm, story: link.includes('/stories/'), reactors,
          storyUser: STORY_USER.exec(link)?.[1]?.toLowerCase() ?? null, owner: owner?.toLowerCase() ?? null,
          media, callSec: call, link: link || null, emojis, coarse: false,
        });
      }
    }
  }

  raw(): RawExport {
    if (!this.found) throw new Error("Nell'export non ho trovato né follower né messaggi. È in formato JSON?");
    return {
      threads: this.threads,
      followers: this.sawFollowers ? this.followers : null,
      following: this.sawFollowing ? this.following : null,
      followFormat: this.followFormat,
      outside: this.outside,
    };
  }

  /** One-shot: this export alone, as a fresh history (demo, tests). */
  build(nowMs = Date.now()): ExportData {
    return merge(null, this.raw(), ['export'], nowMs).data;
  }
}

// ---------------- HTML chats (HtmlChat.kt) ----------------

const PACIFIC = 'America/Los_Angeles';
const TITLE = /<title>(.*?)<\/title>/s;
const SENDER = /<h2[^>]*>(.*?)<\/h2>/s;
const DATE = /_a6-o">([A-Za-zà]{3}) (\d{1,2}), (\d{4}) (\d{1,2}):(\d{2}) ([ap]m)</;
const HREF = /href="([^"]+)"/;
const TAG = /<[^>]+>/g;
const BIDI = /[‎‏‪-‮⁦-⁩]/g;
const REACTION = /<li><span>(.*?)<\/span><\/li>/gs;

export function unescapeHtml(s: string): string {
  return s.replace(/&(#x?[0-9a-fA-F]+|amp|lt|gt|quot|apos|nbsp);/g, (all, e: string) => {
    switch (e) {
      case 'amp': return '&';
      case 'lt': return '<';
      case 'gt': return '>';
      case 'quot': return '"';
      case 'apos': return "'";
      case 'nbsp': return ' ';
    }
    const n = e.startsWith('#x') ? parseInt(e.slice(2), 16) : /^#\d+$/.test(e) ? parseInt(e.slice(1), 10) : NaN;
    try { return Number.isNaN(n) ? all : String.fromCodePoint(n); } catch { return all; }
  });
}

/** Visible text of a fragment: tags dropped, <br> as new lines, entities decoded, direction marks removed. */
export function htmlText(fragment: string): string {
  return unescapeHtml(fragment.replace(/<br\s*\/?>/g, '\n').replace(TAG, '')).replace(BIDI, '').trim();
}

/** Inner HTML of the top-level <div> elements of a fragment. */
export function children(fragment: string): string[] {
  const out: string[] = [];
  let depth = 0, start = -1, i = 0;
  while (i < fragment.length) {
    if (fragment.startsWith('<div', i)) {
      const end = fragment.indexOf('>', i);
      const selfClosing = end > 0 && fragment[end - 1] === '/';
      if (!selfClosing) { if (depth === 0) start = end + 1; depth++; }
      i = end + 1;
      if (end < 0) break;
      continue;
    }
    if (fragment.startsWith('</div>', i)) {
      depth--;
      if (depth === 0 && start >= 0) { out.push(fragment.substring(start, i)); start = -1; }
      i += 6;
      continue;
    }
    i++;
  }
  return out;
}

/** Adds an HTML page's messages to the thread (title and senders become participants). Times in US Pacific. */
export function readHtmlChat(html: string, t: RawThread): void {
  const title = TITLE.exec(html);
  if (title) { const x = htmlText(title[1]); if (x) t.participants.add(x); }
  const blocks = html.split('uiBoxWhite noborder').slice(1);
  for (const b of blocks) { const s = SENDER.exec(b); if (s) t.participants.add(htmlText(s[1])); }
  const names = [...t.participants].sort((a, b) => b.length - a.length);
  for (const b of blocks) {
    const s = SENDER.exec(b);
    if (!s) continue;
    const sender = htmlText(s[1]);
    const d = DATE.exec(b);
    if (!d) continue;
    const month = MONTHS[d[1].toLowerCase()];
    if (!month) continue;
    const ts = localToEpoch(Number(d[3]), month, Number(d[2]), (Number(d[4]) % 12) + (d[6] === 'pm' ? 12 : 0), Number(d[5]), PACIFIC);
    const bodyStart = b.indexOf('_a6-p">');
    if (bodyStart < 0) continue;
    const bodyEnd = b.indexOf('<div class="_3-94 _a6-o">');
    if (bodyEnd <= bodyStart) continue;
    const first = children(b.substring(bodyStart + 7, bodyEnd))[0];
    const c = first !== undefined ? children(first) : [];
    const content = c[1] !== undefined ? htmlText(c[1]) || null : null;
    const shareBlock = c[2] !== undefined && c[2].trim() ? c[2] : null;
    const href = shareBlock ? HREF.exec(shareBlock)?.[1] : undefined;
    const link = href !== undefined ? unescapeHtml(href) : null;
    const rest = c.slice(4).join('');
    const media: Media = rest.includes('<audio') ? 'AUDIO' : rest.includes('<video') || rest.includes('Clicca per il video') ? 'VIDEO' : rest.includes('<img') ? 'PHOTO' : 'NONE';
    const reactions = [...rest.matchAll(REACTION)].map((mm) => htmlText(mm[1])).map((r): [string, string] => {
      const who = names.find((n) => r.endsWith(n));
      if (who !== undefined) return [who, r.slice(0, r.length - who.length)];
      let i = 0;
      while (i < r.length && !isLetter(r[i])) i++;
      return [r.slice(i), r.slice(0, i)];
    });
    t.messages.push({
      sender, ts, text: content, share: shareBlock !== null, story: link?.includes('/stories/') === true,
      reactors: reactions.map((x) => x[0]), storyUser: STORY_USER.exec(link ?? '')?.[1]?.toLowerCase() ?? null, owner: null,
      media, callSec: 0, link, emojis: reactions.map((x) => x[1]), coarse: true,
    });
  }
}
