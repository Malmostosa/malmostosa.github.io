// Port of ReplyScreen.kt (without notifications and screenshots): pick a chat, paste her message, ask Gemini.
import * as DraftCheck from '../core/draftcheck';
import * as Gemini from '../core/gemini';
import * as Outside from '../core/outside';
import * as Stats from '../core/stats';
import { capitalize } from '../core/util';
import type { Verdict } from '../core/verdicts';
import { changed, setLink, vm, zone, type Loaded } from '../state';
import { aliasText, avatar, demoBanner, lineButton, mascot, paintButton, searchField } from './brand';
import { fill, h } from './dom';
import { linkPicker } from './linkpicker';
import { minutes } from './stats';

const pct = (p: number | null) => (p === null || Number.isNaN(p) ? '—' : `${Math.round(p * 100)}%`);
const ui = { contactId: null as string | null, query: '', message: '', draft: '', linking: false, status: '' };

function contactHeader(l: Loaded, ct: Stats.Contact, verdict: Verdict | undefined): HTMLElement {
  const pf = vm.profile;
  const chat = l.data.chats.find((c) => c.id === ct.id);
  const username = vm.links.get(ct.id) ?? null;
  const o = username ? Outside.summary(l.data, chat, username, Stats.exportEnd(l.data, Date.now())) : null;
  const alias = aliasText(chat);
  const outside = o && o.mine + o.storyViews + o.herStoryReplies > 0 ? (() => {
    const mine = [o.storyLikes > 0 ? `${o.storyLikes} like alle sue storie` : null, o.storyViews > 0 ? `${o.storyViews} storie viste` : null,
      o.stickers > 0 ? `${o.stickers} risposte ai suoi sondaggi` : null, o.postLikes > 0 ? `${o.postLikes} like ai suoi post` : null].filter(Boolean).join(' · ') || 'niente';
    return h('p', { class: `small ${o.chasing ? 'pink' : 'muted'}` }, `Fuori dalla chat (12 mesi): tu ${mine} · ${pf.lei} ${o.herStoryReplies} risposte alle tue storie` + (o.chasing ? ` · ${pf.la} insegui` : ''));
  })() : null;
  return h('div', { class: 'contact-head' }, avatar(ct.name, 52),
    h('div', { class: 'stack-1' },
      h('h2', { class: 'title-2' }, ct.name),
      alias ? h('p', { class: 'muted small italic' }, alias) : null,
      h('p', { class: 'muted small' }, ct.replyRate === null ? 'Troppi pochi messaggi per le statistiche' : `Ti risponde ${pct(ct.replyRate)} delle volte · di solito dopo ${minutes(ct.medianReplyMin)}`),
      h('p', { class: 'muted small' }, `${ct.messages} messaggi` + (username ? ` · @${username}` : '')),
      verdict ? h('p', { class: 'label pink' }, capitalize(pf.label(verdict.label)) + (verdict.her !== null ? ` · ${pf.lei} ${verdict.her}, tu ${verdict.me}` : '') +
        (verdict.source === 'storico' && verdict.her !== null ? ' · dallo storico' : '')) : null,
      verdict?.flags.length ? h('p', { class: 'small pink' }, 'Red flag: ' + verdict.flags.join(' · ')) : null,
      outside,
      h('div', null, lineButton(username === null ? 'Collega profilo' : 'Cambia profilo', () => { ui.linking = true; changed(); }))));
}

/** iPhone: the share sheet (Gemini, ChatGPT, Note…); without it, the clipboard. The text leaves only on this tap. */
async function handOver(text: string, status: HTMLElement) {
  try {
    if (navigator.share) { await navigator.share({ text }); return; }
  } catch (e) {
    if (e instanceof DOMException && e.name === 'AbortError') return;
  }
  try {
    await navigator.clipboard.writeText(text);
    status.textContent = 'Copiato: aprilo in Gemini e incollalo.';
  } catch {
    status.textContent = 'Non riesco a copiarlo: tienilo premuto nell\'anteprima e copialo.';
  }
}

async function copy(text: string, status: HTMLElement) {
  try { await navigator.clipboard.writeText(text); status.textContent = 'Copiato: aprilo in Gemini e incollalo.'; }
  catch { status.textContent = 'Non riesco a copiarlo: selezionalo nell\'anteprima e copialo.'; }
}

function geminiDialog(text: string): HTMLDialogElement {
  const status = h('p', { class: 'small pink', role: 'status' });
  const dlg = h('dialog', { class: 'sheet', 'aria-labelledby': 'gemini-title' },
    h('h2', { id: 'gemini-title' }, 'Questo testo va a Gemini (Google)'),
    h('p', { class: 'muted small' }, "Niente nomi né nomi utente. Si apre la condivisione dell'iPhone: scegli l'app Gemini (o un'altra), decidi tu se inviarlo."),
    h('pre', { class: 'prompt' }, text),
    status,
    h('div', { class: 'row-2 wrap' },
      lineButton('Condividi', () => void handOver(text, status), { active: true }),
      lineButton('Copia', () => void copy(text, status)),
      lineButton('Annulla', () => dlg.close())));
  dlg.addEventListener('close', () => dlg.remove());
  return dlg;
}

export function replyScreen(l: Loaded): HTMLElement {
  const pf = vm.profile;
  if (vm.focusContact) { ui.contactId = vm.focusContact; vm.focusContact = null; }
  if (vm.draftRequest !== null) { ui.draft = vm.draftRequest; vm.draftRequest = null; }
  if (!ui.contactId || !l.contacts.some((c) => c.id === ui.contactId)) {
    ui.contactId = [...l.contacts].sort((a, b) => (l.lastTs.get(b.id) ?? 0) - (l.lastTs.get(a.id) ?? 0))[0]?.id ?? null;
  }
  const contact = l.contacts.find((c) => c.id === ui.contactId);
  const chat = contact ? l.data.chats.find((c) => c.id === contact.id) : undefined;
  if (ui.linking && chat) {
    return linkPicker(l.data, chat, vm.links.get(chat.id) ?? null, (u) => { ui.linking = false; setLink(chat.id, u); }, () => { ui.linking = false; changed(); });
  }
  const verdict = vm.verdicts?.find((v) => v.id === contact?.id);

  // who wrote to you: most recent chats first
  const chips = h('div', { class: 'chips', role: 'radiogroup', 'aria-label': 'Contatti' });
  const fillChips = () => {
    const q = ui.query.trim().toLowerCase();
    const shown = l.contacts.filter((c) => !q || c.name.toLowerCase().includes(q) || c.handle.toLowerCase().includes(q))
      .sort((a, b) => (l.lastTs.get(b.id) ?? 0) - (l.lastTs.get(a.id) ?? 0));
    fill(chips, ...shown.slice(0, 30).map((ct) => h('button', {
      type: 'button', role: 'radio', 'aria-checked': String(ct.id === ui.contactId), class: `chip-contact ${ct.id === ui.contactId ? 'on' : ''}`,
      onclick: () => { ui.contactId = ct.id; changed(); },
    }, avatar(ct.name, 30), h('span', null, ct.name))), shown.length ? null : h('p', { class: 'muted small' }, 'Nessun contatto trovato.'));
  };
  fillChips();

  const notes = h('div', { class: 'notes', 'aria-live': 'polite' });
  const ask = paintButton('Chiedi a Gemini', () => {
    const text = Gemini.build(ui.message, chat, l.style, verdict, ui.draft, zone, pf);
    const dlg = geminiDialog(text);
    document.body.append(dlg);
    dlg.showModal();
  });
  const refresh = () => {
    fill(notes, ...DraftCheck.check(ui.draft, chat, ui.message, pf).map((n) =>
      h('p', { class: `small ${n.warning ? 'pink' : 'muted'}` }, (n.warning ? '! ' : '· ') + n.text)));
    (ask as HTMLButtonElement).disabled = !ui.message.trim() && !ui.draft.trim();
  };
  const received = h('textarea', { class: 'bubble-in', rows: 4, placeholder: 'Incolla qui il messaggio…', 'aria-label': 'Ti ha scritto',
    oninput: (e: Event) => { ui.message = (e.target as HTMLTextAreaElement).value; refresh(); } });
  received.value = ui.message;
  const draft = h('textarea', { class: 'draft', rows: 3, placeholder: 'La tua bozza (facoltativa)', 'aria-label': 'La tua bozza',
    oninput: (e: Event) => { ui.draft = (e.target as HTMLTextAreaElement).value; refresh(); } });
  draft.value = ui.draft;
  refresh();

  return h('div', { class: 'screen reply' },
    l.demo ? demoBanner() : null,
    searchField(ui.query, 'Cerca un contatto', (v) => { ui.query = v; fillChips(); }),
    chips,
    contact ? contactHeader(l, contact, verdict) : null,
    h('div', { class: 'received' },
      h('p', { class: 'brush' }, 'Ti ha scritto'),
      mascot('GRUMPY', 'mascot-reply'),
      received),
    draft,
    notes,
    h('div', { class: 'ask' }, ask),
    h('p', { class: 'muted small' }, 'Incolla il suo messaggio, scrivi se vuoi la tua bozza: Gemini ti propone tre risposte nel tuo stile e ti dice se la bozza funziona.'));
}
