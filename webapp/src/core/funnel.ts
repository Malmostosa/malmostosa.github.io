// Port of Funnel.kt: GirlsFunnel (from the chats that count to the ones that went well) and MyLevel.
import type { ExportData } from './model';
import { accepted, proposes } from './phases';
import { Profile } from './profile';

const NEW_CONV = 6 * 3_600_000;
export const TALKED = 20;

export interface FunnelStep { label: string; n: number }

/**
 * Each step keeps only the chats that passed the one before, so every percentage is "of those still in".
 * sinceMs: messages before it are left out (null = the whole history).
 */
export function girlsFunnel(data: ExportData, ids: Set<string>, sinceMs: number | null, p: Profile = Profile.DEFAULT): FunnelStep[] {
  const counts = [0, 0, 0, 0, 0, 0];
  for (const c of data.chats) {
    if (!ids.has(c.id)) continue;
    const ms = sinceMs === null ? c.messages : c.messages.filter((m) => m.ts >= sinceMs);
    if (!ms.length) continue;
    counts[0]++;
    if (!ms.some((m) => m.mine) || !ms.some((m) => !m.mine)) continue;
    counts[1]++;
    if (ms.length < TALKED) continue;
    counts[2]++;
    // she came back on her own: a message of hers after six hours of silence
    if (!ms.some((m, i) => i > 0 && !m.mine && m.ts - ms[i - 1].ts >= NEW_CONV)) continue;
    counts[3]++;
    if (!ms.some(proposes)) continue;
    counts[4]++;
    // went well: my proposal got her yes, or she was the one to propose
    if (!accepted(ms) && !ms.some((m) => !m.mine && proposes(m))) continue;
    counts[5]++;
  }
  const labels = [`Chat con ${p.girls}`, `${p.leiCap} ha risposto`, `${TALKED}+ messaggi`, `Ti ha cercato ${p.lei}`, 'Proposta di vedersi', 'Ha detto sì'];
  return labels.map((label, i) => ({ label, n: counts[i] }));
}

/** Being malamente (a boy) or malmostosa (a girl) is the goal here, on purpose: preciosa, misteriosa, malmostosa. */
const ORDER = ['preciosa', 'misteriosa', 'malmostosa'];

/** The overall label: the one that holds most chats; a tie stays misteriosa. */
export function overall(mal: number, mis: number, pre: number): string {
  if (mal > Math.max(mis, pre)) return 'malmostosa';
  if (pre > Math.max(mis, mal)) return 'preciosa';
  return 'misteriosa';
}

export interface Next { label: string | null; chats: number; progress: number }

/**
 * The next label toward malmostosa and how many chats must each drop one level to get there, the nearest first
 * (a misteriosa turns malmostosa before a preciosa turns misteriosa). progress: how far along to malmostosa, 0 to 1.
 */
export function next(mal: number, mis: number, pre: number): Next {
  const total = Math.max(1, mal + mis + pre);
  const target = ORDER[ORDER.indexOf(overall(mal, mis, pre)) + 1];
  if (target === undefined) return { label: null, chats: 0, progress: 1 };
  let a = mal, b = mis, c = pre, k = 0;
  while (ORDER.indexOf(overall(a, b, c)) < ORDER.indexOf(target)) {
    if (target === 'malmostosa' && b > 0) { b--; a++; } else if (c > 0) { c--; b++; } else if (b > 0) { b--; a++; } else break;
    k++;
  }
  // the share of the way to the top: a chat counts 1 when malmostosa, half when misteriosa
  return { label: target, chats: k, progress: Math.min(1, Math.max(0, (mal + 0.5 * mis) / total)) };
}
