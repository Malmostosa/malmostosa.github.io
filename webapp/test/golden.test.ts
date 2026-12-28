// Same checks as GoldenTest.kt: the port must give the Python reference's numbers on the same export.
import { beforeAll, describe, expect, it } from 'vitest';
import type { ExportData } from '../src/core/model';
import * as Gender from '../src/core/gender';
import * as Stats from '../src/core/stats';
import * as Verdicts from '../src/core/verdicts';
import { fixText } from '../src/core/text';
import { builder, json } from './load';

const golden = json('golden.json');
const now: number = golden.now_ms;
const zone = 'Europe/Rome';
let data: ExportData;

beforeAll(async () => { data = (await builder('fixture.zip')).build(); });

describe('golden', () => {
  it('owner and counts', () => {
    expect(data.me).toBe(golden.me);
    expect(data.followers.size).toBe(golden.counts.followers);
    expect(data.following.size).toBe(golden.counts.following);
    expect(data.threadCount).toBe(golden.counts.threads);
  });

  it('contacts', () => {
    const k = Stats.contacts(data, now);
    expect(k.map((c) => c.id)).toEqual(golden.contacts.map((c: any) => c.id));
    golden.contacts.forEach((a: any, i: number) => {
      const b = k[i];
      expect([b.name, b.handle, b.messages, b.last, b.replyRate, b.medianReplyMin, b.myTurns])
        .toEqual([a.name, a.handle, a.messages, a.last, a.reply_rate, a.median_reply_min, a.my_turns]);
    });
  });

  it('malmostose', () => {
    const k = Stats.malmostose(data, now);
    expect(k.map((m) => m.username)).toEqual(golden.malmostose.map((m: any) => m.username));
    expect(k.map((m) => m.followedLabel)).toEqual(golden.malmostose.map((m: any) => m.followed_label));
  });

  it('analytics', () => {
    const g = golden.analytics;
    const a = Stats.analytics(data, zone, now);
    const t = g.totals;
    expect([a.messages, a.sent, a.received, a.sharesSent, a.sharesReceived]).toEqual([t.messages, t.sent, t.received, t.shares_sent, t.shares_received]);
    expect(a.startedByMe).toBe(g.started_by_me);
    expect([a.replyMinutesMe, a.replyMinutesThem]).toEqual([g.reply_minutes.me, g.reply_minutes.them]);
    expect([a.rangeFrom, a.rangeTo]).toEqual([g.range.from, g.range.to]);
    expect(a.heatmap).toEqual(g.heatmap);
    expect(a.monthly.map((m) => [m.month, m.sent, m.received])).toEqual(g.monthly.map((m: any) => [m.month, m.sent, m.received]));
    expect(a.topContacts.map((x) => [x.id, x.mineShare, x.startedByMe])).toEqual(g.top_contacts.map((x: any) => [x.id, x.mine_share, x.started_by_me]));
    expect(a.pending.map((p) => [p.id, p.since])).toEqual(g.pending.map((p: any) => [p.id, p.since]));
    expect(a.pendingCount).toBe(g.pending_count);
  });

  it('funnel and reply speed', () => {
    const g = golden.analytics;
    const a = Stats.analytics(data, zone, now);
    const f = g.funnel;
    expect([a.funnel.opened, a.funnel.replied, a.funnel.talked, a.funnel.date, a.funnel.theyOpened]).toEqual([f.opened, f.replied, f.talked, f.date, f.they_opened]);
    expect(a.replySpeed.n).toEqual(g.reply_speed.n);
    expect(a.replySpeed.median).toEqual(g.reply_speed.median);
    expect(a.replySpeed.best.map((b) => [b.day, b.slot, b.median, b.n])).toEqual(g.reply_speed.best.map((b: any) => [b.day, b.slot, b.median, b.n]));
  });

  it('gender guess', () => {
    const byId = new Map(data.chats.map((c) => [c.id, c]));
    for (const c of golden.contacts) {
      const k = Gender.guess(byId.get(c.id)!);
      expect([c.id, k.guess, k.source, k.f, k.m]).toEqual([c.id, c.gender.guess, c.gender.source, c.gender.f, c.gender.m]);
    }
  });

  it('analytics on the marked chats', () => {
    const g = golden.analytics_marked;
    const keep = new Set(data.chats.filter((c) => Gender.guess(c).guess === 'f').map((c) => c.id));
    const a = Stats.analytics({ ...data, chats: data.chats.filter((c) => keep.has(c.id)) }, zone, now, Stats.exportEnd(data, now));
    expect([a.contacts, a.messages]).toEqual([g.totals.contacts, g.totals.messages]);
    const f = g.funnel;
    expect([a.funnel.opened, a.funnel.replied, a.funnel.talked, a.funnel.date, a.funnel.theyOpened]).toEqual([f.opened, f.replied, f.talked, f.date, f.they_opened]);
    expect(a.replySpeed.median).toEqual(g.reply_speed.median);
  });

  it('interest', () => {
    const g = golden.analytics;
    const a = Stats.analytics(data, zone, now);
    expect(a.interestCount).toBe(g.interest_count);
    expect(a.interest.map((x) => [x.id, x.storyReplies, x.reactions, x.myStoryReplies, x.myReactions, x.monthly, x.recent, x.before, x.trend, x.closingLikes]))
      .toEqual(g.interest.map((x: any) => [x.id, x.story_replies, x.reactions, x.my_story_replies, x.my_reactions, x.monthly, x.recent, x.before, x.trend, x.closing_likes]));
  });

  it('verdicts', () => {
    const ids = new Set(data.chats.filter((c) => Gender.guess(c).guess === 'f').map((c) => c.id));
    const v = Verdicts.compute(data, ids, Stats.exportEnd(data, now));
    expect(v.map((x) => [x.id, x.label, x.source, x.messages, x.her, x.me, x.reasons, x.before]))
      .toEqual(golden.verdicts.map((x: any) => [x.id, x.label, x.source, x.messages, x.her, x.me, x.reasons, x.before]));
  });

  it('encoding fix', () => {
    const latin1 = (s: string) => String.fromCharCode(...new TextEncoder().encode(s));
    expect(fixText(latin1('Città'))).toBe('Città');
    expect(fixText('plain')).toBe('plain');
    expect(fixText('già 😭')).toBe('già 😭');
  });
});
