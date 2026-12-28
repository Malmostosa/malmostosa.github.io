// Port of Gender.kt (gender.py): guesses whether a 1:1 chat is with a woman or a man from Italian grammar.
import type { Chat } from './model';
import { rx } from './util';

export interface Guess { guess: 'f' | 'm' | null; source: 'messaggi' | 'nome' | null; f: number; m: number }

const STEMS = 'stanch|stanc|pront|arrivat|uscit|tornat|andat|stat|sicur|content|mort|distrutt|cott|ubriac|svegli|' +
  'nervos|incazzat|arrabbiat|innamorat|fidanzat|malat|impegnat|occupat|rimast|partit|entrat|nat|vestit|' +
  'preparat|curios|gelos|fortunat|sfigat|scem|offes|dispiaciut|preoccupat|emozionat|agitat|rilassat|' +
  'annoiat|addormentat|pers|finit|seri|brav|bell|matt|pazz|simpatic|carin|stupend|fantastic|fig';
const MOD = "(?:(?:così|cosi|molto|troppo|super|davvero|proprio|già|gia|appena|ancora|parecchio|un po')\\s+)?";
const TAIL = `${MOD}(?:${STEMS})(?:h?issim)?([ao])\\b`;
const SELF = rx(`\\b(?:sono|ero|sarò|saro|sarei|son)\\s+${TAIL}`, 'gi');
const YOU = rx(`\\b(?:sei|eri|sarai|saresti)\\s+${TAIL}`, 'gi');
const VOCATIVE = rx('\\b(?:ciao|ehi|ehy|hey|ei|buongiorno|buonanotte|notte|grazie|auguri)[\\s,!]+(bell[ao]|bellissim[ao]|car[ao]|amic[ao])\\b', 'gi');

export const MIN_SIGNALS = 1;
export const MAJORITY = 0.75;
const MALE_A = new Set(['andrea', 'luca', 'nicola', 'mattia', 'elia', 'enea', 'tobia', 'gianluca', 'battista', 'zaccaria', 'joshua', 'ilya', 'misha']);
const FEMALE_OTHER = new Set(['alice', 'beatrice', 'irene', 'rachele', 'adele', 'noemi', 'agnese', 'matilde', 'ester', 'carmen', 'miriam', 'nicole', 'chloe', 'sharon', 'ines', 'desiree', 'elisabeth', 'sarah', 'sara', 'hannah', 'deborah', 'rebecca', 'carly', 'kelly', 'emily', 'ashley', 'lily', 'lilly', 'molly', 'megan', 'giuls', 'giuly', 'giuli', 'marty', 'ely', 'elly', 'bea', 'cate', 'chiaretta', 'jessy', 'jenny', 'betty', 'sofy', 'sophie', 'zoe', 'zoé', 'nathalie', 'natalie', 'isabel', 'rachel', 'esther', 'ruth', 'eleonore', 'stefanie', 'melanie', 'valerie', 'caroline', 'charlotte', 'jasmine', 'yasmine', 'rose', 'grace', 'eve', 'elisabet', 'giusi', 'titti', 'vivi', 'lulu', 'noemie']);
const MALE_OTHER = new Set(['daniele', 'gabriele', 'emanuele', 'michele', 'samuele', 'raffaele', 'davide', 'simone', 'giuseppe', 'cristian', 'christian', 'kevin', 'manuel', 'joel', 'gioele', 'mohamed', 'ivan', 'omar', 'ali', 'andre', 'adam', 'nathan', 'jonathan', 'william', 'michael', 'john', 'mark', 'max', 'leo', 'teo', 'matte', 'pietro', 'giacomo', 'thomas', 'tommy', 'jack', 'james', 'david', 'daniel', 'samuel', 'gabriel', 'luis', 'louis', 'carlos', 'ahmed', 'youssef', 'amir', 'karim', 'hamza', 'angel', 'miguel', 'felix', 'oscar', 'victor', 'hector', 'igor', 'yuri', 'vlad', 'denis', 'alexis', 'francis', 'frank', 'paul', 'peter', 'steve', 'brian', 'ryan', 'dylan', 'justin', 'patrick', 'edoardo', 'riccardo', 'lorenzo', 'filippo', 'giorgio', 'nicolò', 'nicolo', 'christopher']);
const FIRST = /[a-zàèéìòù]+/;

export function fromName(name: string | null | undefined): 'f' | 'm' | null {
  const first = FIRST.exec((name ?? '').normalize('NFKC').toLowerCase())?.[0];
  if (!first) return null;
  if (MALE_A.has(first) || MALE_OTHER.has(first)) return 'm';
  if (FEMALE_OTHER.has(first)) return 'f';
  if (first.length >= 3 && first.endsWith('a')) return 'f';
  if (first.length >= 3 && first.endsWith('o')) return 'm';
  return null;
}

export function guess(chat: Chat): Guess {
  let f = 0, m = 0;
  for (const msg of chat.messages) {
    const text = msg.text;
    if (!text) continue;
    const ends = msg.mine
      ? [...[...text.matchAll(YOU)].map((x) => x[1]), ...[...text.matchAll(VOCATIVE)].map((x) => x[1].slice(-1))]
      : [...text.matchAll(SELF)].map((x) => x[1]);
    for (const e of ends) if (e.toLowerCase() === 'a') f++; else m++;
  }
  const total = f + m;
  if (total >= MIN_SIGNALS && Math.max(f, m) / total >= MAJORITY) return { guess: f > m ? 'f' : 'm', source: 'messaggi', f, m };
  const g = fromName(chat.name) ?? fromName(chat.handle);
  return { guess: g, source: g !== null ? 'nome' : null, f, m };
}
