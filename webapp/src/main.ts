// Port of App.kt: the shell (top bar, five tabs, settings, onboarding).
import './style.css';
import { icon, installMascot, mascot, wordmark } from './ui/brand';
import { h } from './ui/dom';
import { changed, init, onChange, vm, type Tab } from './state';
import { girlsScreen } from './ui/girls';
import { loveScreen } from './ui/love';
import { malmScreen } from './ui/malm';
import { onboarding } from './ui/onboarding';
import { replyScreen } from './ui/reply';
import { settingsScreen } from './ui/settings';
import { statsScreen } from './ui/stats';

const app = document.getElementById('app')!;
const TABS: { tab: Tab; icon: string; label: () => string }[] = [
  { tab: 'REPLY', icon: 'chat', label: () => 'Rispondi' },
  // "Malmostometro" is too long for one line: break it where it reads well
  { tab: 'GIRLS', icon: 'heart', label: () => 'Malmosto-\nmetro' },
  { tab: 'LOVE', icon: 'spark', label: () => vm.profile.love },
  { tab: 'STATS', icon: 'chart', label: () => 'Analytics' },
  { tab: 'MALM', icon: 'sulk', label: () => vm.profile.liars },
];

const scroll = new Map<string, number>();

function applyTheme() {
  const root = document.documentElement;
  const dark = vm.theme === 'DARK' || (vm.theme === 'SYSTEM' && matchMedia('(prefers-color-scheme: dark)').matches);
  root.dataset.theme = dark ? 'dark' : 'light';
  root.dataset.accent = vm.accent.toLowerCase();
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', dark ? '#090909' : '#f7f3f5');
}

function topBar(): HTMLElement {
  return h('div', { class: 'topbar' },
    wordmark(),
    h('button', { class: 'icon-btn', type: 'button', 'aria-label': 'Impostazioni', onclick: () => { vm.settings = true; changed(); } }, icon('gear')));
}

function bottomBar(): HTMLElement {
  const malm = vm.loaded?.malmostose.length;
  return h('nav', { class: 'tabs', 'aria-label': 'Sezioni' },
    ...TABS.map((t) => h('button', {
      type: 'button', role: 'tab', 'aria-selected': String(vm.tab === t.tab), class: vm.tab === t.tab ? 'on' : '',
      onclick: () => { if (vm.tab !== t.tab) { vm.tab = t.tab; changed(); } else document.querySelector('.content')?.scrollTo({ top: 0, behavior: 'smooth' }); },
    },
      h('span', { class: 'tab-icon' }, icon(t.icon), t.tab === 'MALM' && malm !== undefined ? h('b', { class: 'tab-count' }, String(malm)) : null),
      h('span', { class: 'tab-label' }, t.label()))));
}

function loading(): HTMLElement {
  return h('div', { class: 'loading' }, mascot('THINKING', 'mascot-loading'), h('p', { class: 'brush' }, 'Un attimo…'));
}

function screen(): HTMLElement {
  const l = vm.loaded;
  if (!l) return loading();
  switch (vm.tab) {
    case 'REPLY': return replyScreen(l);
    case 'GIRLS': return girlsScreen(l);
    case 'LOVE': return loveScreen(l);
    case 'STATS': return statsScreen(l);
    case 'MALM': return malmScreen(l);
  }
}

let lastKey = '';
function render() {
  applyTheme();
  const key = !vm.onboarded ? 'onboarding' : vm.settings ? 'settings' : vm.tab;
  const old = app.querySelector<HTMLElement>('.content');
  if (old) scroll.set(lastKey, old.scrollTop);
  let view: HTMLElement;
  if (!vm.onboarded) view = h('div', { class: 'shell' }, h('main', { class: 'content' }, onboarding()));
  else if (vm.settings) view = h('div', { class: 'shell' }, h('main', { class: 'content' }, settingsScreen()));
  else view = h('div', { class: 'shell' }, topBar(), h('main', { class: 'content', id: 'content' }, screen()), bottomBar());
  app.replaceChildren(view);
  const content = app.querySelector<HTMLElement>('.content');
  if (content) content.scrollTop = key === lastKey || scroll.has(key) ? scroll.get(key) ?? 0 : 0;
  lastKey = key;
}

matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => { if (vm.theme === 'SYSTEM') applyTheme(); });
window.addEventListener('popstate', () => { if (vm.settings) { vm.settings = false; changed(); } });

installMascot();
onChange(render);
render();
init();

if ('serviceWorker' in navigator && import.meta.env.PROD) {
  navigator.serviceWorker.register('./sw.js').catch(() => {});
}
