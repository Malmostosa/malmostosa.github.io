// Port of Onboarding.kt and ProfilePicker.kt.
import { Profile, type Sex } from '../core/profile';
import { finishOnboarding, setProfile, vm } from '../state';
import { choice, lineButton, mascot, paintButton, wordmark } from './brand';
import { h } from './dom';
import { pickZips } from './settings';

/** Who you are and who you write to: changes words and drawings, the tabs stay the same. */
export function profilePicker(): HTMLElement {
  const p = vm.profile;
  return h('div', { class: 'stack-2' },
    h('p', { class: 'muted small' }, 'Sei'),
    choice<Sex>([['M', 'Un ragazzo'], ['F', 'Una ragazza']], p.me, (v) => setProfile(new Profile(v, p.them)), 'Sei'),
    h('p', { class: 'muted small gap-top' }, 'Vuoi leggere le chat con'),
    choice<Sex>([['F', 'Ragazze'], ['M', 'Ragazzi']], p.them, (v) => setProfile(new Profile(p.me, v)), 'Vuoi leggere le chat con'));
}

function step(n: number, title: string, body: string, ...actions: (HTMLElement | null)[]): HTMLElement {
  return h('div', { class: 'step' },
    h('span', { class: 'step-n' }, String(n)),
    h('div', { class: 'stack-2' }, h('h3', null, title), h('p', { class: 'muted small' }, body), ...actions));
}

/** First run: what the app does, then the export it needs (can be skipped). */
export function onboarding(): HTMLElement {
  const l = vm.loaded;
  const imported = l !== null && !l.demo;
  return h('div', { class: 'onboarding stack-4' },
    wordmark('big'),
    mascot('GRUMPY', 'mascot-onboarding'),
    h('p', { class: 'brush hero' }, 'Ti scrivono. Ci penso io.'),
    h('p', { class: 'muted' }, "Malmostosa legge le tue chat di Instagram dall'export ufficiale: ti dice chi ci mette del suo, chi ricontattare e come hai aperto le chat finite bene. Le chat restano su questo telefono, dentro il browser; per farti scrivere le risposte da Gemini decidi tu, ogni volta."),
    step(1, 'Chi sei', 'Cambia le parole e i disegni. Si cambia quando vuoi dalle impostazioni.', profilePicker()),
    step(2, 'Il tuo export', imported ? `Fatto: ${l!.data.chats.length} chat private importate.`
      : 'Su Instagram: Impostazioni › Centro gestione account › Le tue informazioni › Scarica le tue informazioni, formato JSON o HTML. Arriva in qualche ora. Poi scarica lo zip sull\'iPhone (app File) e sceglilo qui.',
      lineButton(vm.importing ?? (imported ? 'Importa di nuovo' : 'Scegli lo zip'), pickZips, { disabled: vm.importing !== null }),
      vm.importError ? h('p', { class: 'small pink' }, vm.importError) : null),
    h('div', { class: 'enter' }, paintButton(imported ? 'Entra' : 'Entra con i dati di esempio', finishOnboarding)),
    step(3, "Mettila nella schermata Home", "In Safari tocca Condividi › Aggiungi alla schermata Home: si apre come un'app, anche senza rete."));
}
