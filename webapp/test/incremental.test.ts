// Same checks as IncrementalTest.kt: four exports merged one after the other give what merge.py gives.
// Every step also goes through a structured clone, as IndexedDB stores it.
import { expect, it } from 'vitest';
import * as Merge from '../src/core/merge';
import type { ExportData } from '../src/core/model';
import { aliases } from '../src/core/model';
import * as Stats from '../src/core/stats';
import { json, raw } from './load';

it('merges like python', async () => {
  const golden = json('incr_golden.json');
  const now: number = golden.now, day: number = golden.day;
  let stored: ExportData | null = null;
  const names = ['incr_a', 'incr_b', 'incr_c', 'incr_d'];
  for (let i = 0; i < names.length; i++) {
    const name = names[i];
    const at = now + i * day;
    const r = Merge.merge(stored, await raw(name + '.zip'), [name], at);
    stored = structuredClone(r.data);
    expect(stored).toEqual(r.data);
    const d = stored!;
    const g = golden.steps[i];
    const rep = g.report;
    expect([r.report.newMessages, r.report.newChats, r.report.chats, r.report.renamedChats, r.report.follow], `report ${name}`)
      .toEqual([rep.new_messages, rep.new_chats, rep.chats, rep.renamed_chats, rep.follow]);
    expect(d.me).toBe(g.me);
    expect([d.followers.size, d.following.size, d.threadCount], `counts ${name}`).toEqual([g.counts.followers, g.counts.following, g.counts.threads]);
    const kc = Stats.contacts(d, at);
    expect(kc.map((c) => [c.id, c.name, c.handle, c.messages, c.myTurns, aliases(d.chats.find((x) => x.id === c.id)!).map((a) => [a.name, a.handle])]), `contacts ${name}`)
      .toEqual(g.contacts.map((c: any) => [c.id, c.name, c.handle, c.messages, c.my_turns, c.aliases]));
    const gch = g.follow_changes;
    const kch = Merge.changes(d);
    if (gch == null) expect(kch).toBeNull();
    else {
      expect([kch!.unfollowedYou, kch!.newFollowers, kch!.youUnfollowed, kch!.youFollowed, kch!.renamed.map((x) => [x.from, x.to]), kch!.renamesChecked], `changes ${name}`)
        .toEqual([gch.unfollowed_you, gch.new_followers, gch.you_unfollowed, gch.you_followed, gch.renamed.map((x: any) => [x.from, x.to]), gch.renames_checked]);
    }
  }
});
