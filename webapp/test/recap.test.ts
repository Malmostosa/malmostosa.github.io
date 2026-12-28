// Ports of FunnelTest.recap_phrases_follow_the_level, and the mascot of each level as in Recap.kt.
import { expect, it } from 'vitest';
import { Profile } from '../src/core/profile';
import { lines, mascotIds, type RecapData } from '../src/ui/recap';

const boy = Profile.DEFAULT, girl = new Profile('F', 'M');
const d = (label: string): RecapData => ({ label, mal: 0, mis: 0, pre: 0, why: [], next: null, progress: 0 });

it('recap phrases follow the level', () => {
  expect(lines(boy, d('malmostosa'))).toEqual(['♪ \u201CBello e impossibile\u201D.', 'Riesci a fare peggio di me?']);
  expect(lines(girl, d('malmostosa'))[0]).toBe('♪ \u201CBella stronza\u201D, una vera spezzacuori.');
  expect(lines(boy, d('misteriosa'))[0]).toBe('Gli occhi, chico. Non mentono mai.');
  expect(lines(girl, d('misteriosa'))[0]).toBe('Metà angelo, metà visualizzato.');
  expect(lines(girl, d('preciosa'))[0]).toBe('Wifey material: non prenderla per sottona.');
  expect(lines(girl, d('preciosa'))[1]).toBe('Scommetti che sei più malmostosa di me?');
});

it('the recap mascot follows the level', () => {
  expect(['malmostosa', 'misteriosa', 'preciosa'].map((l) => mascotIds(true, l)[2])).toEqual(['m-malamente', 'm-boy-mystery', 'm-boy-precioso']);
  expect(['malmostosa', 'misteriosa', 'preciosa'].map((l) => mascotIds(false, l)[2])).toEqual(['m-grumpy', 'm-smile', 'm-preciosa']);
  expect(mascotIds(false, 'preciosa')[0]).toBe('m-preciosa-fill');
});
