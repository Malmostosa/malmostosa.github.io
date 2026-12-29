// Port of Stats.kt (importer.py + analytics.py): same numbers, same rounding.
import { Likes } from './likes';
import type { ExportData, Msg } from './model';
import { Profile } from './profile';
import * as RedFlags from './redflags';
import { DATE, SYSTEM } from './stats-consts';
import { by, median, MESI, rint, round2, zoned } from './util';

export { DATE, SYSTEM };
export const H = 3_600_000;
export const DAY = 86_400_000;
export const REPLY_WINDOW_MS = 24 * H;
export const RECENT_CUTOFF_MS = 14 * DAY;
export const NEW_CONVERSATION_MS = 6 * H;
export const LONG_CHAT = 20;
export const DATE_WITHIN = 150;
export const SLOT_H = 4;
export const INTEREST_MONTHS = 12;
export const MIN_REPLIES = 15;

export function relative(tsMs: number, nowMs: number): string {
  const days = Math.floor((nowMs - tsMs) / DAY);
  if (days <= 0) return 'oggi';
  if (days === 1) return 'ieri';
  if (days < 14) return `${days} giorni fa`;
  if (days < 60) return `${Math.trunc(days / 7)} settimane fa`;
  if (days < 730) return `${Math.trunc(days / 30)} mesi fa`;
  return `${Math.trunc(days / 365)} anni fa`;
}

export function monthLabel(tsMs: number, zone: string): string {
  const d = zoned(tsMs, zone);
  return `${MESI[d.month - 1]} ${d.year}`;
}

export function exportEnd(data: ExportData, nowMs: number): number {
  let end: number | null = null;
  for (const c of data.chats) for (const m of c.messages) if (end === null || m.ts > end) end = m.ts;
  return end ?? nowMs;
}

// ---------------- contacts ----------------

export interface Contact { id: string; name: string; handle: string; messages: number; last: string; replyRate: number | null; medianReplyMin: number | null; myTurns: number }

interface Turn { mine: boolean; start: number; end: number }

function turns(msgs: Msg[]): Turn[] {
  const out: Turn[] = [];
  for (const m of msgs) {
    const last = out[out.length - 1];
    if (last && last.mine === m.mine) last.end = m.ts;
    else out.push({ mine: m.mine, start: m.ts, end: m.ts });
  }
  return out;
}

export function contacts(data: ExportData, nowMs: number, exportEndMs = exportEnd(data, nowMs)): Contact[] {
  return data.chats.map((c) => {
    const t = turns(c.messages);
    let asked = 0, answered = 0;
    const gaps: number[] = [];
    t.forEach((turn, i) => {
      if (!turn.mine || turn.end > exportEndMs - RECENT_CUTOFF_MS) return;
      asked++;
      const next = t[i + 1];
      if (next && next.start - turn.end <= REPLY_WINDOW_MS) {
        answered++;
        gaps.push((next.start - turn.end) / 60000);
      }
    });
    const med = median(gaps);
    return {
      id: c.id, name: c.name, handle: c.handle, messages: c.messages.length,
      last: relative(c.messages.reduce((x, m) => Math.max(x, m.ts), -Infinity), nowMs),
      replyRate: asked > 0 ? round2(answered / asked) : null,
      medianReplyMin: med === null ? null : rint(med),
      myTurns: asked,
    };
  });
}

// ---------------- malmostose ----------------

export interface Malmostosa { username: string; followedAt: number | null; followedLabel: string | null }

export function malmostose(data: ExportData, nowMs: number): Malmostosa[] {
  return [...data.following].filter(([u]) => !data.followers.has(u))
    .map(([u, ts]) => ({ username: u, followedAt: ts, followedLabel: ts == null ? null : relative(ts * 1000, nowMs) }))
    .sort((a, b) => (b.followedAt ?? 0) - (a.followedAt ?? 0));
}

/** The same count the other way round: who follows you and you don't follow back. Level "si" from half up, "poco" from a fifth. */
export interface MyLiar { followers: number; notBack: number; share: number; level: 'si' | 'poco' | 'no' }

export function myLiar(data: ExportData): MyLiar | null {
  if (data.followers.size === 0) return null;
  const notBack = [...data.followers.keys()].filter((u) => !data.following.has(u)).length;
  const share = notBack / data.followers.size;
  return { followers: data.followers.size, notBack, share, level: share >= 0.5 ? 'si' : share >= 0.2 ? 'poco' : 'no' };
}

// ---------------- analytics ----------------

export interface TopContact { id: string; name: string; messages: number; mineShare: number; startedByMe: number | null }
export interface Pending { id: string; name: string; ts: number; since: string }
export interface Month { month: string; sent: number; received: number }
export interface Funnel { opened: number; replied: number; talked: number; date: number; theyOpened: number }
export interface Best { day: number; slot: number; median: number; n: number }
export interface Interest {
  id: string; name: string; storyReplies: number; reactions: number; myStoryReplies: number; myReactions: number;
  monthly: number[]; recent: number; before: number; trend: 'up' | 'down' | 'flat'; closingLikes: number;
}
export interface ReplySpeed { median: (number | null)[][]; n: number[][]; best: Best[] }
export interface Analytics {
  rangeFrom: string | null; rangeTo: string | null;
  contacts: number; messages: number; sent: number; received: number;
  sharesSent: number; sharesReceived: number;
  startedByMe: number | null; replyMinutesMe: number | null; replyMinutesThem: number | null;
  heatmap: number[][]; monthly: Month[];
  topContacts: TopContact[]; pending: Pending[]; pendingCount: number;
  redFlags: RedFlags.Flag[];
  funnel: Funnel; replySpeed: ReplySpeed;
  interest: Interest[]; interestCount: number;
}

export function trend(recent: number, before: number): 'up' | 'down' | 'flat' {
  if (recent >= 3 && recent > before && 2 * recent >= 3 * before) return 'up';
  if (before >= 3 && before > recent && 2 * before >= 3 * recent) return 'down';
  return 'flat';
}

const sum = (xs: number[]) => xs.reduce((a, b) => a + b, 0);
const pad = (n: number, w: number) => String(n).padStart(w, '0');

export function analytics(data: ExportData, zone: string, nowMs: number, exportEndMs = exportEnd(data, nowMs), profile: Profile = Profile.DEFAULT): Analytics {
  let sent = 0, received = 0, sharesSent = 0, sharesReceived = 0, starts = 0, startsMe = 0;
  const heat = Array.from({ length: 7 }, () => new Array(24).fill(0));
  const months = new Map<string, [number, number]>();
  const myGaps: number[] = [], theirGaps: number[] = [];
  const top: TopContact[] = [], pending: Pending[] = [];
  let first: number | null = null, lastTs: number | null = null;
  const endDt = zoned(exportEndMs, zone);
  const endMonth = endDt.year * 12 + endDt.month;
  const interest: Interest[] = [];
  let fOpened = 0, fReplied = 0, fTalked = 0, fDate = 0, fTheyOpened = 0;
  const speed: number[][][] = Array.from({ length: 7 }, () => Array.from({ length: 24 / SLOT_H }, () => []));

  for (const c of data.chats) {
    let cMine = 0, cStarts = 0, cStartsMe = 0;
    let prev: Msg | null = null;
    let gotReply = false, dateTalk = false;
    let openedAt: number | null = null;
    let sStory = 0, sRx = 0, sMyStory = 0, sMyRx = 0;
    const sMonths = new Array(INTEREST_MONTHS).fill(0);
    c.messages.forEach((m, i) => {
      const dt = zoned(m.ts, zone);
      first = Math.min(first ?? m.ts, m.ts);
      lastTs = Math.max(lastTs ?? m.ts, m.ts);
      const mk = `${pad(dt.year, 4)}-${pad(dt.month, 2)}`;
      let row = months.get(mk);
      if (!row) { row = [0, 0]; months.set(mk, row); }
      row[m.mine ? 0 : 1]++;
      if (m.mine) {
        sent++; cMine++;
        heat[dt.dow - 1][dt.hour]++;
        if (m.share) sharesSent++;
      } else {
        received++;
        gotReply = true;
        if (m.share) sharesReceived++;
        const o = openedAt;
        if (o !== null && !m.estTs && m.ts - o <= REPLY_WINDOW_MS) {
          const pd = zoned(o, zone);
          speed[pd.dow - 1][Math.floor(pd.hour / SLOT_H)].push((m.ts - o) / 60000);
        }
        openedAt = null;
      }
      const k = endMonth - (dt.year * 12 + dt.month);
      if (k >= 0 && k < INTEREST_MONTHS) {
        if (m.mine) { if (m.story) sMyStory++; } else if (m.story) sStory++;
        sRx += m.theirRx; sMyRx += m.myRx;
        sMonths[INTEREST_MONTHS - 1 - k] += (m.story && !m.mine ? 1 : 0) + m.theirRx;
      }
      const tx = m.text ?? '';
      if (!dateTalk && i < DATE_WITHIN && DATE.test(tx) && !SYSTEM.test(tx)) dateTalk = true;
      const p = prev;
      if (p === null || m.ts - p.ts >= NEW_CONVERSATION_MS) {
        openedAt = m.mine && !m.estTs ? m.ts : null;
        starts++; cStarts++;
        if (m.mine) { startsMe++; cStartsMe++; }
      } else if (p.mine !== m.mine && !m.estTs && !p.estTs && m.ts - p.ts <= REPLY_WINDOW_MS) {
        (m.mine ? myGaps : theirGaps).push((m.ts - p.ts) / 60000);
      }
      prev = m;
    });
    top.push({ id: c.id, name: c.name, messages: c.messages.length, mineShare: round2(cMine / c.messages.length), startedByMe: cStarts > 0 ? round2(cStartsMe / cStarts) : null });
    // their likes: one nobody follows up closes the exchange; out of the interest signals, shown on its own
    let closing = 0, j = 0;
    for (const like of [...c.likes].sort((a, b) => a - b)) {
      while (j < c.messages.length && c.messages[j].ts <= like) j++;
      if (j < c.messages.length && c.messages[j].ts - like <= Likes.CLOSES_MS) continue;
      const ld = zoned(like, zone);
      const k = endMonth - (ld.year * 12 + ld.month);
      if (k >= 0 && k < INTEREST_MONTHS) {
        closing++;
        const idx = INTEREST_MONTHS - 1 - k;
        if (sMonths[idx] > 0) { sMonths[idx]--; sRx = Math.max(0, sRx - 1); }
      }
    }
    if (sum(sMonths) > 0) {
      const recent = sum(sMonths.slice(-3)), before = sum(sMonths.slice(INTEREST_MONTHS - 6, INTEREST_MONTHS - 3));
      interest.push({ id: c.id, name: c.name, storyReplies: sStory, reactions: sRx, myStoryReplies: sMyStory, myReactions: sMyRx, monthly: sMonths, recent, before, trend: trend(recent, before), closingLikes: closing });
    }
    if (c.messages[0].ts < exportEndMs - DAY * 14) {
      if (c.messages[0].mine) {
        fOpened++;
        if (gotReply) fReplied++;
        if (gotReply && c.messages.length >= LONG_CHAT) fTalked++;
        if (gotReply && c.messages.length >= LONG_CHAT && dateTalk) fDate++;
      } else fTheyOpened++;
    }
    const tail = c.messages[c.messages.length - 1];
    if (tail.mine && tail.ts < exportEndMs - DAY * 14) pending.push({ id: c.id, name: c.name, ts: tail.ts, since: monthLabel(tail.ts, zone) });
  }
  const sortedTop = top.sort(by<TopContact>((t) => -t.messages, (t) => t.id));
  const sortedPending = pending.sort(by<Pending>((p) => -p.ts, (p) => p.id));
  const keys = [...months.keys()].sort().slice(-24);
  const speedN = speed.map((row) => row.map((x) => x.length));
  const speedMed = speed.map((row) => row.map((x) => { if (x.length < MIN_REPLIES) return null; const md = median(x); return md === null ? null : rint(md); }));
  const best: Best[] = [];
  for (let d = 0; d < 7; d++) speedMed[d].forEach((v, k) => { if (v !== null) best.push({ day: d, slot: k, median: v, n: speedN[d][k] }); });
  best.sort(by<Best>((b) => b.median, (b) => -b.n, (b) => b.day, (b) => b.slot));
  const startedByMe = starts > 0 ? round2(startsMe / starts) : null;
  const mMe = median(myGaps), mThem = median(theirGaps);
  return {
    rangeFrom: first !== null ? monthLabel(first, zone) : null, rangeTo: lastTs !== null ? monthLabel(lastTs, zone) : null,
    contacts: data.chats.length, messages: sent + received, sent, received, sharesSent, sharesReceived,
    startedByMe, replyMinutesMe: mMe === null ? null : rint(mMe), replyMinutesThem: mThem === null ? null : rint(mThem),
    heatmap: heat,
    monthly: keys.map((k) => ({ month: k, sent: months.get(k)![0], received: months.get(k)![1] })),
    topContacts: sortedTop.slice(0, 8), pending: sortedPending.slice(0, 6), pendingCount: sortedPending.length,
    redFlags: RedFlags.all(data, profile),
    funnel: { opened: fOpened, replied: fReplied, talked: fTalked, date: fDate, theyOpened: fTheyOpened },
    replySpeed: { median: speedMed, n: speedN, best: best.slice(0, 3) },
    interest: interest.sort(by<Interest>((x) => -x.recent, (x) => -sum(x.monthly), (x) => x.id)).slice(0, 10),
    interestCount: interest.length,
  };
}
