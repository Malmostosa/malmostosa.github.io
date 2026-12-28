// Port of FunnelTest.kt (the recap drawing is checked in the browser, not here).
import { expect, it } from 'vitest';
import * as Funnel from '../src/core/funnel';
import { chat as mkChat, exportData, msg } from '../src/core/model';

const H = 3_600_000;
const chat = (id: string, m: [boolean, string][], gapH = 1) =>
  mkChat(id, id, id, m.map(([mine, text], i) => msg({ mine, ts: 1_700_000_000_000 + i * gapH * H, text })));

it('each step keeps only the chats of the step before', () => {
  const silent = chat('a', [[true, 'ciao']]);
  const short = chat('b', [[true, 'ciao'], [false, 'ciao a te']]);
  // 20+ messages, she comes back after 7 hours, I propose, she says yes
  const talk: [boolean, string][] = Array.from({ length: 18 }, (_, k) => [(k + 1) % 2 === 0, `messaggio numero ${k + 1}`]);
  const good = chat('c', [...talk, [true, 'usciamo sabato?'], [false, 'sì dai volentieri']], 7);
  const d = exportData({ me: 'me', chats: [silent, short, good] });
  expect(Funnel.girlsFunnel(d, new Set(['a', 'b', 'c']), null).map((s) => s.n)).toEqual([3, 2, 1, 1, 1, 1]);
  // a chat that is not counted never enters
  expect(Funnel.girlsFunnel(d, new Set(['a', 'b']), null)[0].n).toBe(2);
});

it('the next level counts the chats to move up', () => {
  expect(Funnel.overall(5, 1, 1)).toBe('malmostosa');
  const n = Funnel.next(5, 1, 1);
  expect([n.label, n.chats]).toEqual(['misteriosa', 2]); // 3,3,1: no longer more malmostose than misteriose
  expect([Funnel.next(0, 4, 2).label, Funnel.next(0, 4, 2).chats]).toEqual(['preciosa', 2]); // 0,2,4
  expect(Funnel.next(0, 1, 5).label).toBeNull();
});
