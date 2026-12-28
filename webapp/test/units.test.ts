// Ports of RedFlagsTest, DraftCheckTest, GeminiPromptTest and HtmlChatTest.
import { describe, expect, it } from 'vitest';
import * as DraftCheck from '../src/core/draftcheck';
import { Builder } from '../src/core/export';
import * as Gemini from '../src/core/gemini';
import * as Merge from '../src/core/merge';
import { chat, exportData, msg } from '../src/core/model';
import { Profile } from '../src/core/profile';
import * as Recontact from '../src/core/recontact';
import * as RedFlags from '../src/core/redflags';
import * as Verdicts from '../src/core/verdicts';

const hersChat = (...hers: string[]) => chat('c', 'Giulia', 'giulia', hers.map((t, i) => msg({ mine: false, ts: i * 1000, text: t })));
const kinds = (p: Profile, ...hers: string[]) => Object.fromEntries(RedFlags.of(hersChat(...hers), p).map((f) => [f.kind, f.count]));
const D = Profile.DEFAULT;

describe('red flags', () => {
  it('vocative only', () => {
    expect(kinds(D, 'grazie bro', 'Bro non so', 'si zio', 'Ok fra❤️', 'vado da mio zio', 'fra poco esco', 'fra me e te', 'devo andare da mio fratello', 'il bro lo vedo preciso'))
      .toEqual({ [RedFlags.BRO]: 4 });
  });
  it('boyfriend and distance', () => {
    expect(kinds(D, 'Sono fidanzata haha', 'restiamo solo amici', 'non cerco niente adesso', 'il mio tipo è strano'))
      .toEqual({ [RedFlags.TAKEN]: 1, [RedFlags.DISTANCE]: 2 });
  });
  it('my messages ignored', () => {
    expect(RedFlags.of(chat('c', 'G', 'g', [msg({ mine: true, ts: 0, text: 'grazie bro' })]))).toEqual([]);
  });
  it('verdict carries flags', () => {
    const msgs = Array.from({ length: 10 }, (_, i) => msg({ mine: i % 2 === 0, ts: 1_000_000 + i * 60_000, text: i === 9 ? 'grazie bro' : 'ciao come va' }));
    const v = Verdicts.compute(exportData({ chats: [chat('c', 'G', 'g', msgs)] }), new Set(['c']), 2_000_000);
    expect(v.map((x) => x.flags)).toEqual([['ti chiama bro, zio o fra (una volta)']]);
  });
  it('girl reading boys', () => {
    const p = new Profile('F', 'M');
    expect(kinds(p, 'grazie sorella', 'ok bro', 'sono fidanzato da un anno', 'mia sorella è a casa')).toEqual({ [RedFlags.BRO]: 2, [RedFlags.TAKEN]: 1 });
    expect(RedFlags.titles(p)[RedFlags.TAKEN]).toBe('parla della sua ragazza');
  });
  it('same sex has no bro flag', () => {
    expect(kinds(new Profile('M', 'M'), 'grazie bro', 'il mio ragazzo arriva')).toEqual({ [RedFlags.TAKEN]: 1 });
    expect(kinds(new Profile('F', 'F'), 'grazie sis')).toEqual({});
  });
  it('labels by profile', () => {
    const p = new Profile('F', 'M');
    expect([p.label('malmostosa'), p.label('preciosa'), p.myLabel('malmostosa'), p.myTitle]).toEqual(['malamente', 'precioso', 'malmostosa', 'Sei una Malmostosa?']);
    expect([D.myLabel('malmostosa'), D.labels('preciosa')]).toEqual(['malamente', 'preciose']);
  });
});

describe('draft check and recontact', () => {
  const day = 24 * 3_600_000;
  it('unanswered in a row', () => {
    const c = chat('1', 'Lei', 'lei', [msg({ mine: false, ts: 1, text: 'ciao' }), msg({ mine: true, ts: 2, text: 'ehi' }), msg({ mine: true, ts: 3, text: 'ci sei?' })]);
    const n = DraftCheck.check('allora?', c, '');
    expect(n[0].text.startsWith('Sarebbe il 3°')).toBe(true);
    expect(n[0].warning).toBe(true);
    expect(DraftCheck.check('allora?', c, 'eccomi').some((x) => x.text.startsWith('Sarebbe'))).toBe(false);
  });
  it('long against hers and too many questions', () => {
    const c = chat('1', 'Lei', 'lei', [1, 2, 3, 4, 5, 6].map((i) => msg({ mine: false, ts: i, text: 'ok va bene' })));
    const long = "allora ti racconto tutta la storia di oggi perché è stata davvero una giornata assurda dall'inizio alla fine";
    expect(DraftCheck.check(long, c, 'x').some((x) => x.text.startsWith('È lunga'))).toBe(true);
    expect(DraftCheck.check('come stai? che fai? dove sei?', c, 'x').some((x) => x.text.startsWith('3 domande'))).toBe(true);
    expect(DraftCheck.check('tutto bene dai', c, 'x').map((x) => x.text)).toEqual(['Niente da segnalare.']);
  });
  it('recontact window and order', () => {
    const now = 100 * day;
    const c = (id: string, ago: number, lastMine: boolean) => chat(id, id, id, [msg({ mine: !lastMine, ts: now - (ago + 1) * day, text: 'a' }), msg({ mine: lastMine, ts: now - ago * day, text: 'b' })]);
    const d = exportData({ chats: [c('p', 10, true), c('m', 8, false), c('old', 60, false), c('new', 2, false)] });
    const v = (id: string, label: Verdicts.Label): Verdicts.Verdict => ({ id, name: id, label, source: 'recenti', messages: 20, last: 0, her: 50, me: 50, reasons: [], before: null, flags: [], meLabel: null, meReasons: [] });
    const r = Recontact.compute(d, [v('m', 'misteriosa'), v('p', 'preciosa'), v('old', 'preciosa'), v('new', 'preciosa')], now, 'Europe/Rome');
    expect(r.map((x) => [x.verdict.id, x.days])).toEqual([['p', 10], ['m', 8]]);
    expect(r[0].lastMine).toBe(true);
  });
});

describe('gemini prompt', () => {
  it('context, style, goal and no names', () => {
    const c = chat('1', 'Giulia Rossi', 'giulia.rx', [
      msg({ mine: true, ts: 1000, text: "ciao! com'è andato l'esame?" }),
      msg({ mine: false, ts: 2000, text: 'benissimo 30' }),
      msg({ mine: false, ts: 3000, share: true, story: true }),
      msg({ mine: false, ts: 4000, text: 'tu che fai stasera?' }),
    ]);
    const v: Verdicts.Verdict = { id: '1', name: 'Giulia Rossi', label: 'preciosa', source: 'recenti', messages: 40, last: 4000, her: 80, me: 60, reasons: ['scrive tanto'], before: null, flags: [], meLabel: null, meReasons: [] };
    const p = Gemini.build('tu che fai stasera?', c, 'Scrivi quasi sempre tutto in minuscolo.', v, 'niente di che, tu?', 'Europe/Rome');
    expect(p).toContain("Io: ciao! com'è andato l'esame?");
    expect(p).toContain('Lei: [risposta a una storia]');
    expect(p).toContain('"tu che fai stasera?"');
    expect(p).not.toContain('Lei: tu che fai stasera?');
    expect(p).toContain('proporre di vedersi');
    expect(p).toContain('Io risponderei così: "niente di che, tu?"');
    expect(p).not.toContain('Giulia');
    expect(p).not.toContain('giulia.rx');
    expect(p).toContain('(fino al 1 gennaio)');
  });
});

describe('html chats', () => {
  const block = (sender: string, date: string, body: string) =>
    `<div class="pam _3-95 _2ph- _a6-g uiBoxWhite noborder"><h2 class="_3-95 _2pim _a6-h _a6-i">${sender}</h2><div class="_3-95 _a6-p"><div>${body}</div></div><div class="_3-94 _a6-o">${date}</div></div>`;
  const text = (t: string, extra = '') => `<div></div><div>${t}</div><div></div><div></div>${extra}`;
  const page = '<html><head><title>‎Giulia R.‎</title></head><body><main>' +
    block('Io Tu', 'dic 19, 2026 3:52 pm', text('ci vediamo sabato?')) +
    block('Giulia R.', 'dic 19, 2026 3:49 pm', text('certo &#064;sabato', '<div><ul class="_a6-q"><li><span>❤Io Tu</span></li></ul></div>')) +
    block('Io Tu', 'dic 19, 2026 3:40 pm', '<div></div><div>Figa</div><div><div><div><a href="https://www.instagram.com/stories/giulia.rx/123/">x</a></div></div></div><div></div>') +
    block('Giulia R.', 'dic 19, 2026 3:30 pm', '<div></div><div></div><div></div><div></div><div><div><audio src="a.mp4"><a href="a.mp4">Clicca per l&#039;audio</a></audio></div></div>') +
    '</main></body></html>';
  const other = '<html><head><title>Marta</title></head><body><main>' + block('Io Tu', 'dic 18, 2026 9:00 pm', text('ciao')) + '</main></body></html>';
  const raw = () => {
    const b = new Builder();
    b.add('your_instagram_activity/messages/inbox/giulia_42/message_1.html', page);
    b.add('your_instagram_activity/messages/inbox/7/message_1.html', other);
    return b.raw();
  };

  it('reads like json', () => {
    const d = Merge.merge(null, raw(), ['html'], 0).data;
    const c = d.chats.find((x) => x.id === '42')!;
    expect(c.name).toBe('Giulia R.');
    const m = c.messages;
    expect(m.map((x) => (x.mine ? 'io' : 'lei'))).toEqual(['lei', 'io', 'lei', 'io']);
    expect(m[0].media).toBe('AUDIO');
    expect(m[1].story && m[1].share).toBe(true);
    expect(m[2].text).toBe('certo @sabato');
    expect([m[2].myRx, m[2].myEmoji]).toEqual([1, '❤']);
    expect(m.every((x) => x.coarse)).toBe(true);
    expect(m[3].ts).toBe(Date.UTC(2026, 11, 19, 23, 52));
  });

  it('json copy replaces the minute one', () => {
    const html = Merge.merge(null, raw(), ['html'], 0).data;
    const ts = Date.UTC(2026, 11, 19, 23, 52, 31);
    const b = new Builder();
    b.add('your_instagram_activity/messages/inbox/giulia.rx_42/message_1.json',
      `{"participants":[{"name":"Giulia R."},{"name":"Io Tu"}],"messages":[{"sender_name":"Io Tu","timestamp_ms":${ts},"content":"ci vediamo sabato?"}]}`);
    const m = Merge.merge(html, b.raw(), ['json'], 1).data.chats.find((x) => x.id === '42')!.messages;
    expect(m.length).toBe(4);
    expect(m[m.length - 1].ts).toBe(ts);
    expect(m[m.length - 1].coarse).toBe(false);
  });
});
