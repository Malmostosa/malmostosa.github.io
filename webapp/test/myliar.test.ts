// Port of MyLiarTest.kt.
import { expect, it } from 'vitest';
import type { ExportData } from '../src/core/model';
import { Profile } from '../src/core/profile';
import { myLiar } from '../src/core/stats';
import { myLiarVerdict } from '../src/ui/malm';

const data = (followers: string[], following: string[]) =>
  ({ followers: new Map(followers.map((u) => [u, null])), following: new Map(following.map((u) => [u, null])) }) as unknown as ExportData;

it('share of followers not followed back', () => {
  expect(myLiar(data(['a', 'b', 'c', 'd'], ['a', 'x']))).toMatchObject({ followers: 4, notBack: 3, level: 'si' });
  expect(myLiar(data(['a', 'b', 'c', 'd', 'e'], ['a', 'b', 'c', 'd']))!.level).toBe('poco');
  expect(myLiar(data(['a', 'b'], ['a', 'b']))!.level).toBe('no');
  expect(myLiar(data([], ['a']))).toBeNull();
});

it('title and verdict follow my gender', () => {
  const girl = new Profile('F', 'M');
  expect(girl.myLiarTitle).toBe('E tu sei una mentirosa?');
  expect(Profile.DEFAULT.myLiarTitle).toBe('E tu sei un mentiroso?');
  expect(myLiarVerdict('poco', girl)).toBe("Un po' mentirosa: qualche follow lo lasci cadere.");
});
