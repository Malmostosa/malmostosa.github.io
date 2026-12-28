// Port of DraftCheck.kt: notes on a draft before sending it, from this chat (no model). None is a verdict.
import type { Chat, Msg } from './model';
import { Profile } from './profile';
import { SYSTEM } from './stats-consts';
import { rx, words } from './util';

const DAY = 24 * 3_600_000;
const CLOSING = rx('\\b(buona ?notte|notte|a domani|ci sentiamo|devo andare|vado a dormire)\\b', 'i');

export interface Note { text: string; warning: boolean }

const text = (m: Msg) => (m.text && m.text.trim() && !SYSTEM.test(m.text) ? m.text : null);

/** received: what she just wrote, if pasted (then the chat is not waiting on her). */
export function check(draft: string, chat: Chat | null | undefined, received: string, p: Profile = Profile.DEFAULT): Note[] {
  const d = draft.trim();
  if (!d) return [];
  const ms = chat?.messages ?? [];
  const notes: Note[] = [];

  if (received.trim() === '') {
    let unanswered = 0;
    for (let i = ms.length - 1; i >= 0 && ms[i].mine; i--) unanswered++;
    if (unanswered >= 1) notes.push({
      text: `Sarebbe il ${unanswered + 1}° messaggio di fila senza una sua risposta` +
        (unanswered >= 2 ? ': rischi di sembrare insistente.' : `. Se non è passato molto, aspetta ${p.lei}.`),
      warning: unanswered >= 2,
    });
  }

  const herWords = ms.filter((m) => !m.mine).map(text).filter((t): t is string => t !== null).slice(-30).map(words).sort((a, b) => a - b);
  const w = words(d);
  if (herWords.length >= 5) {
    const med = herWords[herWords.length >> 1];
    if (w > 15 && w > 3 * Math.max(med, 1)) notes.push({ text: `È lunga (${w} parole) rispetto ai suoi messaggi (di solito ${med}): accorciala.`, warning: true });
    else if (med >= 8 && w <= 2) notes.push({ text: `${p.leiCap} di solito scrive frasi intere (${med} parole), tu rispondi con ${w}: rischia di sembrare ${p.i('fredda', 'freddo')}.`, warning: true });
  }

  const q = [...d].filter((c) => c === '?').length;
  if (q >= 3) notes.push({ text: `${q} domande insieme: sembra un interrogatorio, tienine una.`, warning: true });
  if (q === 0 && ms.length >= 40) {
    const nextHer = new Array<number>(ms.length);
    let after = Infinity;
    for (let i = ms.length - 1; i >= 0; i--) { nextHer[i] = after; if (!ms[i].mine) after = ms[i].ts; }
    const answered: [boolean, boolean][] = [];
    ms.forEach((m, i) => {
      const t = m.mine ? text(m) : null;
      if (t !== null) answered.push([t.includes('?'), nextHer[i] !== Infinity && nextHer[i] - m.ts <= DAY]);
    });
    const yes = answered.filter((a) => a[0]), no = answered.filter((a) => !a[0]);
    if (yes.length >= 10 && no.length >= 10) {
      const a = Math.trunc((yes.filter((x) => x[1]).length * 100) / yes.length), b = Math.trunc((no.filter((x) => x[1]).length * 100) / no.length);
      if (a - b >= 10) notes.push({ text: `Con ${p.lei} le domande funzionano: risponde nel ${a}% dei casi contro il ${b}% senza.`, warning: false });
    }
  }

  if (CLOSING.test(d)) notes.push({ text: `Suona come una chiusura: va bene se vuoi chiudere tu, ma lascia a ${p.lei} l'ultima parola.`, warning: false });
  if (d.split(/\r\n|\n|\r/).length > 4) notes.push({ text: 'Tante righe: in chat meglio due o tre messaggi brevi che uno lungo.', warning: false });
  if (!notes.length) notes.push({ text: 'Niente da segnalare.', warning: false });
  return notes;
}
