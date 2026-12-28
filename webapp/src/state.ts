// Port of AppViewModel.kt: what the screens show, computed once per import, and the owner's choices.
import demoUrl from '../../android/app/src/main/assets/demo_export.zip?url';
import { Builder, wanted } from './core/export';
import * as Funnel from './core/funnel';
import * as Gender from './core/gender';
import * as Links from './core/links';
import * as Merge from './core/merge';
import type { ExportData } from './core/model';
import * as Phases from './core/phases';
import { Profile, type Sex } from './core/profile';
import * as Stats from './core/stats';
import { describe, styleOf } from './core/style';
import { localZone } from './core/util';
import * as Verdicts from './core/verdicts';
import { readZip } from './core/zip';
import * as Store from './store';

export type Theme = 'DARK' | 'LIGHT' | 'SYSTEM';
export type Accent = 'FUCHSIA' | 'COBALT' | 'RED';
export type Tab = 'REPLY' | 'GIRLS' | 'LOVE' | 'STATS' | 'MALM';

export interface Loaded {
  demo: boolean;
  data: ExportData;
  contacts: Stats.Contact[];
  lastTs: Map<string, number>;
  analytics: Stats.Analytics;
  gender: Map<string, Gender.Guess>;
  malmostose: Stats.Malmostosa[];
  changes: Merge.FollowChanges | null;
  style: string;
}

// ---------------- preferences (localStorage: choices only, never chat text) ----------------

const P = 'malmostosa.';
function pref<T>(k: string, d: T): T {
  try { const v = localStorage.getItem(P + k); return v === null ? d : (JSON.parse(v) as T); } catch { return d; }
}
function setPref(k: string, v: unknown) { localStorage.setItem(P + k, JSON.stringify(v)); }

export const zone = localZone();

export const vm = {
  loaded: null as Loaded | null,
  importing: null as string | null,
  importError: null as string | null,
  theme: pref<Theme>('theme', 'DARK'),
  accent: pref<Accent>('accent', 'FUCHSIA'),
  onboarded: pref('onboarded', false),
  profile: new Profile(pref<Sex>('me', 'M'), pref<Sex>('them', 'F')),
  /** chats set by hand: id -> counts. The rest follow the gender guess. */
  labels: new Map<string, boolean>(Object.entries(pref<Record<string, boolean>>('labels', {}))),
  onlyMarked: pref('onlyMarked', false),
  /** chat id -> username chosen by hand ("" = none of these). */
  manualLinks: new Map<string, string>(Object.entries(pref<Record<string, string>>('links', {}))),
  links: new Map<string, string>(),
  verdicts: null as Verdicts.Verdict[] | null,
  phases: null as Phases.PhasesResult | null,
  /** From the chats that count to the ones that went well, step by step (Analytics). */
  girlsFunnel: null as Funnel.FunnelStep[] | null,
  /** How many years back from the end of the export the analytics, the steps and the funnel count; null = all. */
  period: ((y: number) => (y > 0 ? y : null))(pref<number>('period', Phases.YEARS)),
  markedAnalytics: null as Stats.Analytics | null,
  tab: 'REPLY' as Tab,
  settings: false,
  focusContact: null as string | null,
  draftRequest: null as string | null,
};

const listeners: (() => void)[] = [];
export function onChange(f: () => void) { listeners.push(f); }
export function changed() { for (const f of listeners) f(); }

export function counted(l: Loaded, id: string): boolean {
  return vm.labels.get(id) ?? l.gender.get(id)?.guess === vm.profile.genderKey;
}

function sinceOf(end: number): number | null {
  return vm.period === null ? null : end - vm.period * 365 * 86_400_000;
}

/** Only the messages (and likes) inside the period; chats left empty drop out. */
function windowed(d: ExportData, end: number): ExportData {
  const since = sinceOf(end);
  if (since === null) return d;
  return { ...d, chats: d.chats.flatMap((c) => {
    const ms = c.messages.filter((m) => m.ts >= since);
    return ms.length ? [{ ...c, messages: ms, likes: c.likes.filter((t) => t >= since) }] : [];
  }) };
}

function compute(d: ExportData, demo: boolean): Loaded {
  const now = Date.now();
  const end = Stats.exportEnd(d, now);
  return {
    demo, data: d,
    contacts: Stats.contacts(d, now, end),
    lastTs: new Map(d.chats.map((c) => [c.id, c.messages[c.messages.length - 1].ts])),
    analytics: Stats.analytics(windowed(d, end), zone, now, end, vm.profile),
    gender: new Map(d.chats.map((c) => [c.id, Gender.guess(c)])),
    malmostose: Stats.malmostose(d, now),
    changes: Merge.changes(d),
    style: describe(styleOf(d)),
  };
}

/** Verdicts, phases, links and the marked-only analytics: they depend on the choices too. */
function refreshDerived() {
  const l = vm.loaded;
  if (!l) return;
  const ids = new Set(l.data.chats.filter((c) => counted(l, c.id)).map((c) => c.id));
  const now = Date.now();
  const end = Stats.exportEnd(l.data, now);
  vm.verdicts = Verdicts.compute(l.data, ids, end, vm.profile);
  vm.phases = Phases.compute(l.data, ids, vm.verdicts, end, vm.profile, vm.period);
  vm.girlsFunnel = Funnel.girlsFunnel(l.data, ids, sinceOf(end), vm.profile);
  vm.links = new Map([...Links.automatic(l.data, l.data.chats.map((c) => c.id)), ...vm.manualLinks].filter(([, u]) => u !== ''));
  vm.markedAnalytics = vm.onlyMarked ? Stats.analytics(windowed({ ...l.data, chats: l.data.chats.filter((c) => ids.has(c.id)) }, end), zone, now, end, vm.profile) : null;
}

function setLoaded(d: ExportData, demo: boolean) {
  vm.loaded = compute(d, demo);
  refreshDerived();
}

async function demoData(): Promise<ExportData> {
  const blob = await (await fetch(demoUrl)).blob();
  const b = new Builder();
  await readZip(blob, wanted, (p, t) => b.add(p, t));
  return b.build();
}

export async function init() {
  let real: ExportData | null = null;
  try { real = await Store.load(); } catch { real = null; }
  setLoaded(real ?? (await demoData()), real === null);
  changed();
}

const tick = () => new Promise((r) => setTimeout(r, 0));

/** Reads the chosen zips in the browser and merges them into what is already stored. Nothing is uploaded. */
export async function importZips(files: File[]) {
  if (!files.length) return;
  vm.importError = null;
  try {
    const b = new Builder();
    let read = 0;
    for (let i = 0; i < files.length; i++) {
      vm.importing = `Leggo lo zip ${i + 1} di ${files.length}…`;
      changed();
      await tick();
      await readZip(files[i], wanted, (p, t) => {
        b.add(p, t);
        read++;
        if (read % 20 === 0) { vm.importing = `Zip ${i + 1} di ${files.length}: ${read} file letti…`; changed(); }
      });
    }
    vm.importing = 'Unisco allo storico…';
    changed();
    await tick();
    const raw = b.raw();
    const old = await Store.load();
    const res = Merge.merge(old, raw, files.map((f) => `${f.name}:${f.size}`), Date.now());
    vm.importing = 'Calcolo le statistiche…';
    changed();
    await tick();
    await Store.save(res.data);
    setLoaded(res.data, false);
  } catch (e) {
    vm.importError = e instanceof Error ? e.message : 'Import non riuscito';
  } finally {
    vm.importing = null;
    changed();
  }
}

export function setProfile(p: Profile) {
  if (p.equals(vm.profile)) return;
  vm.profile = p;
  setPref('me', p.me); setPref('them', p.them);
  if (vm.loaded) setLoaded(vm.loaded.data, vm.loaded.demo);
  changed();
}

/** null = back to the automatic guess. */
export function setLabel(id: string, counts: boolean | null) {
  if (counts === null) vm.labels.delete(id); else vm.labels.set(id, counts);
  setPref('labels', Object.fromEntries(vm.labels));
  refreshDerived();
  changed();
}

export function setOnlyMarked(on: boolean) {
  vm.onlyMarked = on;
  setPref('onlyMarked', on);
  refreshDerived();
  changed();
}

/** null = back to automatic; "" = this chat has none of the accounts. */
export function setLink(id: string, username: string | null) {
  if (username === null) vm.manualLinks.delete(id); else vm.manualLinks.set(id, username);
  setPref('links', Object.fromEntries(vm.manualLinks));
  refreshDerived();
  changed();
}

export function setPeriod(years: number | null) {
  if (years === vm.period) return;
  vm.period = years;
  setPref('period', years ?? 0);
  if (vm.loaded) setLoaded(vm.loaded.data, vm.loaded.demo);
  changed();
}

export function setTheme(t: Theme) { vm.theme = t; setPref('theme', t); changed(); }
export function setAccent(a: Accent) { vm.accent = a; setPref('accent', a); changed(); }
export function finishOnboarding() { vm.onboarded = true; setPref('onboarded', true); changed(); }

export function openContact(id: string) {
  vm.focusContact = id;
  vm.tab = 'REPLY';
  changed();
}

export async function wipeAll() {
  await Store.wipe();
  vm.labels.clear();
  vm.manualLinks.clear();
  for (const k of ['labels', 'links']) localStorage.removeItem(P + k);
  setLoaded(await demoData(), true);
  changed();
}
