// Port of SettingsScreen.kt (without the Android-only parts: notifications and the encrypted copy).
import { changed, importZips, setAccent, setTheme, vm, wipeAll, type Accent, type Loaded, type Theme } from '../state';
import { choice, icon, lineButton } from './brand';
import { h } from './dom';
import { profilePicker } from './onboarding';

/** Zip picker: Instagram exports arrive as one or more .zip files. */
export function pickZips() {
  const input = h('input', { type: 'file', accept: '.zip,application/zip,application/x-zip-compressed', multiple: true, hidden: true });
  input.addEventListener('change', () => { void importZips([...(input.files ?? [])]); input.remove(); });
  document.body.append(input);
  input.click();
}

function section(title: string, ...content: (HTMLElement | null)[]): HTMLElement {
  return h('section', { class: 'settings-section stack-2' }, h('h3', null, title), ...content);
}

const DAY_FMT = new Intl.DateTimeFormat('it-IT', { day: 'numeric', month: 'short', year: 'numeric' });

function importsText(l: Loaded): string {
  const d = l.data;
  const last = d.imports[d.imports.length - 1];
  if (!last) return `${d.chats.length} chat private.`;
  const follow = last.follow === 'partial' ? " L'ultimo export ha meno follower del solito: sembra limitato a un periodo, tengo quelli precedenti."
    : last.follow === 'incomplete' ? " L'ultimo export ha solo follower o solo seguiti: non li ho aggiornati."
    : d.follow.length === 0 ? ' Senza follower e seguiti.' : '';
  return `${d.imports.length} ${d.imports.length === 1 ? 'export importato' : 'export uniti'}. L'ultimo il ${DAY_FMT.format(last.at).replace('.', '')}: ${last.newMessages} messaggi nuovi` +
    (last.renamedChats > 0 ? `, ${last.renamedChats} cambi di nome` : '') +
    `. ${d.chats.length} chat private · ${d.followers.size} follower · ${d.following.size} seguiti.${follow}` +
    ' I prossimi export si aggiungono: basta l\'ultimo mese.';
}

let confirmWipe = false;

export function settingsScreen(): HTMLElement {
  const l = vm.loaded;
  const back = () => { vm.settings = false; confirmWipe = false; changed(); };
  return h('div', { class: 'settings' },
    h('div', { class: 'settings-head' },
      h('button', { class: 'icon-btn', type: 'button', 'aria-label': 'Indietro', onclick: back }, icon('back')),
      h('h1', null, 'Impostazioni')),
    section('Chi sei', profilePicker()),
    section('Tema',
      h('p', { class: 'muted small' }, 'Sfondo'),
      choice<Theme>([['DARK', 'Scuro'], ['LIGHT', 'Chiaro'], ['SYSTEM', 'Sistema']], vm.theme, setTheme, 'Sfondo'),
      h('p', { class: 'muted small' }, 'Colore'),
      choice<Accent>([['FUCHSIA', 'Fucsia'], ['COBALT', 'Cobalto'], ['RED', 'Rosso']], vm.accent, setAccent, 'Colore')),
    section('I tuoi dati',
      h('p', { class: 'muted small' }, l === null ? 'Carico…' : l.demo ? 'Stai vedendo un export di esempio, inventato.' : importsText(l)),
      h('p', { class: 'muted note' }, "Su Instagram: Impostazioni › Centro gestione account › Le tue informazioni › Scarica le tue informazioni, in formato JSON o HTML, come preferisci (anche misti: l'app riconosce gli stessi messaggi nei due formati). Scarica lo zip nell'app File, poi sceglilo qui, o tutti gli zip se sono più di uno. Ogni export si aggiunge a quelli già importati: dopo il primo, basta scaricare l'ultimo mese. Lo zip si legge qui nel browser, non viene caricato da nessuna parte; dopo l'import si può cancellare."),
      lineButton(vm.importing ?? 'Importa export (.zip)', pickZips, { disabled: vm.importing !== null }),
      vm.importError ? h('p', { class: 'small pink' }, `Import non riuscito: ${vm.importError}`) : null),
    section('Privacy',
      h('p', { class: 'muted small' }, "Chat e statistiche restano solo su questo telefono, nella memoria di Safari: l'app non manda niente in rete, nemmeno statistiche d'uso. Unica eccezione: quando tocchi «Chiedi a Gemini», il testo che vedi nell'anteprima lo passi tu all'app che scegli."),
      h('p', { class: 'muted note' }, "Se cancelli i dati di Safari o togli l'app dalla schermata Home, i dati importati si perdono: tieni gli zip finché ti servono."),
      confirmWipe
        ? h('div', { class: 'confirm stack-2' },
          h('p', { class: 'small' }, 'Cancellare tutto? Elimina i dati importati e le tue scelte. Non si può annullare.'),
          h('div', { class: 'row-2' },
            lineButton('Cancella', () => { confirmWipe = false; void wipeAll(); }, { active: true }),
            lineButton('Annulla', () => { confirmWipe = false; changed(); })))
        : lineButton('Cancella tutti i dati', () => { confirmWipe = true; changed(); })),
    h('p', { class: 'muted note credits' }, 'Malmostosa è open source (AGPL-3.0). Nome, logo e mascotte sono riservati.'));
}
