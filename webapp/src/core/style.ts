// Port of StyleProfile (Reply.kt): how the owner writes, measured on their own messages. Goes into the prompt.
import type { ExportData } from './model';
import { SYSTEM } from './stats-consts';
import { isLowerCaseChar, rx } from './util';

export interface StyleProfile {
  avgChars: number; emojiShare: number; lowercaseStart: number; questionShare: number; noFinalPeriod: number;
  laughter: string | null; topEmojis: string[];
}

const LAUGH = rx('\\b(a?h?ah(ah)+h*|ha(ha)+|ahah\\w*|hahah\\w*)\\b', 'i');
const EMOJI = /[\u{1F300}-\u{1FAFF}☀-➿]/u;
const EMOJI_G = /[\u{1F300}-\u{1FAFF}☀-➿]/gu;

export function describe(s: StyleProfile): string {
  const out = [`Messaggi brevi, in media ${s.avgChars} caratteri.`];
  if (s.lowercaseStart > 0.6) out.push('Scrivi quasi sempre tutto in minuscolo.');
  if (s.noFinalPeriod > 0.8) out.push('Non metti il punto alla fine.');
  if (s.emojiShare > 0.15) out.push(`Usi spesso emoji, soprattutto ${s.topEmojis.slice(0, 3).join(' ')}.`);
  else out.push('Usi poche emoji.');
  if (s.laughter) out.push(`Quando ridi scrivi "${s.laughter}".`);
  return out.join(' ');
}

export function styleOf(data: ExportData): StyleProfile {
  const mine = data.chats.flatMap((c) => c.messages.filter((m) => m.mine && m.text && m.text.trim() && !SYSTEM.test(m.text)).map((m) => m.text!));
  if (!mine.length) return { avgChars: 40, emojiShare: 0, lowercaseStart: 0, questionShare: 0, noFinalPeriod: 0, laughter: null, topEmojis: [] };
  const n = mine.length;
  const emojiCount = new Map<string, number>();
  for (const t of mine) for (const e of t.match(EMOJI_G) ?? []) emojiCount.set(e, (emojiCount.get(e) ?? 0) + 1);
  const laughs = new Map<string, number>();
  for (const t of mine) { const l = LAUGH.exec(t)?.[0]?.toLowerCase(); if (l) laughs.set(l, (laughs.get(l) ?? 0) + 1); }
  let laughter: string | null = null, lv = -1;
  for (const [k, v] of laughs) if (v > lv) { laughter = k; lv = v; }
  return {
    avgChars: Math.trunc(mine.reduce((a, t) => a + t.length, 0) / n),
    emojiShare: mine.filter((t) => EMOJI.test(t)).length / n,
    lowercaseStart: mine.filter((t) => isLowerCaseChar(t[0])).length / n,
    questionShare: mine.filter((t) => t.trimEnd().endsWith('?')).length / n,
    noFinalPeriod: mine.filter((t) => !t.trimEnd().endsWith('.')).length / n,
    laughter,
    topEmojis: [...emojiCount].sort((a, b) => b[1] - a[1]).map((e) => e[0]),
  };
}
