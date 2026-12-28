// Port of RedFlags.kt: bro / zio / fra, a partner, "solo amici". Only her messages, only words addressed to you.
import type { Chat, ExportData } from './model';
import { Profile } from './profile';
import { SYSTEM } from './stats-consts';
import { by, rx } from './util';

export interface Flag { id: string; name: string; kind: string; count: number; last: number; example: string }

export const BRO = 'bro', TAKEN = 'fidanzata', DISTANCE = 'distanza';

export function titles(p: Profile = Profile.DEFAULT): Record<string, string> {
  return {
    [BRO]: p.me === 'F' ? 'ti chiama bro, fra o sorella' : 'ti chiama bro, zio o fra',
    [TAKEN]: `parla ${p.t('del suo ragazzo', 'della sua ragazza')}`,
    [DISTANCE]: 'ti tiene a distanza',
  };
}

const W = '(bro|brò|brother|zio|zi|fra|frà|frate|fratè|fratello|socio|compà|amico mio|amica mia|bestie|sorella|sorè|sore|sis|sister)';
const END = '\\s*[!?.❤♥😂🤣\\uFE0F]*\\s*$';
const VOC = [
  `^\\s*${W}\\b(?!\\s+(poco|di|il|la|le|i|gli|un|una|me|te|noi|loro|questi|queste|quell))`,
  `(?<!\\bmio )(?<!\\btuo )(?<!\\bsuo )(?<!\\bil )(?<!\\blo )(?<!\\bda )(?<!\\bdi )\\b${W}${END}`,
].map((s) => rx(s, 'i'));
const KINDS: [string, RegExp[]][] = [
  [BRO, VOC],
  [TAKEN, [rx('\\b(il mio ragazzo|mio moroso|il mio fidanzato|la mia ragazza|mia morosa|la mia fidanzata|sono fidanzat[ao]|ho il ragazzo|ho la ragazza|sto con (un|il) ragazzo|sto con (una|la) ragazza)\\b', 'i')]],
  [DISTANCE, [rx("\\b(solo amici|ti vedo come (un |un'|una )amic[ao]|sei come un fratello|sei come una sorella|sei un (caro |buon )?amico|sei una (cara |buona )?amica|non (sono|mi sento) pront[ao]|non cerco (niente|nessuno|una relazione)|non voglio impegni|non è il momento)\\b", 'i')]],
];

export function of(c: Chat, p: Profile = Profile.DEFAULT): Flag[] {
  const out: Flag[] = [];
  for (const [kind, rxs] of KINDS) {
    if (kind === BRO && p.me === p.them) continue;
    const hits = c.messages.filter((m) => !m.mine && !!m.text && !SYSTEM.test(m.text) && rxs.some((r) => r.test(m.text!)));
    const last = hits[hits.length - 1];
    if (last) out.push({ id: c.id, name: c.name, kind, count: hits.length, last: last.ts, example: last.text!.slice(0, 90) });
  }
  return out;
}

/** Most recent first. */
export function all(data: ExportData, p: Profile = Profile.DEFAULT): Flag[] {
  return data.chats.flatMap((c) => of(c, p)).sort(by<Flag>((f) => -f.last, (f) => f.id, (f) => f.kind));
}
