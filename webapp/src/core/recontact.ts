// Port of Recontact.kt: preciose and misteriose whose chat has gone quiet for 1 to 4 weeks, with when she writes.
import type { Chat, ExportData } from './model';
import { by, maxEntry, zoned } from './util';
import type { Verdict } from './verdicts';

const DAY = 24 * 3_600_000;
export const MIN_DAYS = 7;
export const MAX_DAYS = 30;
const DAYS = ['lunedì', 'martedì', 'mercoledì', 'giovedì', 'venerdì', 'sabato', 'domenica'];
const SLOTS = ['di notte', 'la mattina presto', 'la mattina', 'il primo pomeriggio', 'il tardo pomeriggio', 'la sera'];

export interface RecontactItem { verdict: Verdict; days: number; lastMine: boolean; when: string | null }

/** The weekday and 4-hour slot with most of her messages in the last year (10+ needed). */
export function usualTime(chat: Chat, nowMs: number, zone: string): string | null {
  const hers = chat.messages.filter((m) => !m.mine && m.ts >= nowMs - 365 * DAY);
  if (hers.length < 10) return null;
  const z = hers.map((m) => zoned(m.ts, zone));
  const days = new Map<number, number>(), slots = new Map<number, number>();
  for (const d of z) {
    days.set(d.dow - 1, (days.get(d.dow - 1) ?? 0) + 1);
    slots.set(Math.floor(d.hour / 4), (slots.get(Math.floor(d.hour / 4)) ?? 0) + 1);
  }
  return `${DAYS[maxEntry(days)!]}, ${SLOTS[maxEntry(slots)!]}`;
}

export function compute(data: ExportData, verdicts: Verdict[], nowMs: number, zone: string): RecontactItem[] {
  const rank: Record<string, number> = { preciosa: 0, misteriosa: 1 };
  const out: RecontactItem[] = [];
  for (const v of verdicts) {
    if (!(v.label in rank) || v.her === null) continue;
    const c = data.chats.find((x) => x.id === v.id);
    const last = c?.messages[c.messages.length - 1];
    if (!c || !last) continue;
    const days = Math.trunc((nowMs - last.ts) / DAY);
    if (days < MIN_DAYS || days > MAX_DAYS) continue;
    out.push({ verdict: v, days, lastMine: last.mine, when: usualTime(c, nowMs, zone) });
  }
  return out.sort(by<RecontactItem>((i) => rank[i.verdict.label], (i) => i.days));
}
