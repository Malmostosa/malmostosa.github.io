// Port of LinkPicker.kt: pick which Instagram account a chat is.
import * as Links from '../core/links';
import type { Chat, ExportData } from '../core/model';
import { cmp } from '../core/util';
import { avatar, lineButton, searchField } from './brand';
import { fill, h } from './dom';

let query = '';

export function linkPicker(data: ExportData, chat: Chat, current: string | null, onPick: (u: string | null) => void, onBack: () => void): HTMLElement {
  const likely = Links.candidates(data, chat);
  const all = [...Links.accounts(data)].sort(cmp);
  const list = h('div', { class: 'picker-list' });
  const refresh = () => {
    const needle = Links.norm(query);
    const shown = needle.length < 2 ? likely : all.filter((u) => Links.norm(u).includes(needle)).slice(0, 80);
    fill(list, 
      needle.length < 2 && likely.length ? h('p', { class: 'label muted' }, 'Più probabili') : null,
      ...shown.map((u) => {
        const sub = [data.followers.has(u) ? 'ti segue' : null, data.following.has(u) ? 'la segui' : null].filter(Boolean).join(' · ');
        return h('button', { type: 'button', class: 'list-row account', onclick: () => { query = ''; onPick(u); } }, avatar(u, 36),
          h('span', { class: 'grow' }, h('span', { class: `label ${u === current ? 'pink' : ''}` }, `@${u}`), sub ? h('span', { class: 'tiny muted block' }, sub) : null));
      }),
      shown.length ? null : h('p', { class: 'muted small' }, needle.length < 2 ? 'Nessun candidato: cerca il nome utente.' : 'Nessun account trovato.'));
  };
  refresh();
  return h('div', { class: 'screen picker' },
    h('h1', { class: 'title-2' }, `Che profilo è ${chat.name}?`),
    h('p', { class: 'muted small' }, "L'export non collega le chat agli account: scegli tu, una volta sola. Serve a vedere chi hai perso o lasciato andare."),
    searchField(query, 'Cerca tra follower e seguiti', (v) => { query = v; refresh(); }),
    list,
    h('div', { class: 'row-2 wrap' },
      lineButton('Indietro', () => { query = ''; onBack(); }),
      lineButton('Non è tra questi', () => { query = ''; onPick(''); }),
      current !== null ? lineButton('Automatico', () => { query = ''; onPick(null); }) : null));
}
