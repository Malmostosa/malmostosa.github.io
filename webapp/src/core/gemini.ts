// Port of GeminiPrompt.kt: the text handed to Gemini when the owner asks for a reply. It leaves the device only on
// that tap, after the owner has seen it. No names or usernames: "Lei" (or "Lui") and "Io".
import type { Chat, Msg } from './model';
import { Profile } from './profile';
import { SYSTEM } from './stats-consts';
import { MESI_LUNGHI, zoned } from './util';
import type { Verdict } from './verdicts';

const CONTEXT = 12;

function line(m: Msg, p: Profile): string {
  const who = m.mine ? 'Io' : p.leiCap;
  const t = m.text && m.text.trim() && !SYSTEM.test(m.text) ? m.text : null;
  const what = m.story && t !== null ? `(risponde a una storia) ${t}` : m.story ? '[risposta a una storia]' : m.share ? '[post o reel condiviso]' : t === null ? '[foto, video o vocale]' : t;
  return `${who}: ${what.replaceAll('\n', ' / ')}`;
}

function label(v: Verdict | null | undefined, p: Profile): string {
  const rs = v && v.reasons.length ? ` (${v.reasons.join(', ')})` : '';
  switch (v?.label) {
    case 'preciosa': return `Risponde bene e ci mette del suo${rs}. Obiettivo: approfondire la conoscenza e, se il momento è giusto, proporre di vedersi.`;
    case 'malmostosa': return `È piuttosto ${p.t('chiusa', 'chiuso')}${rs}. Obiettivo: un messaggio leggero e breve, senza pressione e senza domande a raffica.`;
    case 'misteriosa': return v.her === null
      ? `Ci siamo scritti poco, non so ancora com'è. Obiettivo: incuriosir${p.la} con leggerezza.`
      : `Segnali misti${rs}. Obiettivo: stimolar${p.la} con una domanda leggera, senza insistere.`;
    default: return 'Obiettivo: tenere viva la conversazione con leggerezza.';
  }
}

function goal(v: Verdict | null | undefined, p: Profile): string {
  return label(v, p) + (v && v.flags.length ? ` Attenzione, nei suoi messaggi: ${v.flags.join(', ')}: potrebbe vederti come ${p.i("un'amica", 'un amico')}.` : '');
}

/** received: what she just wrote; draft: the owner's own attempt, if any; style: StyleProfile described. */
export function build(received: string, chat: Chat | null | undefined, style: string, verdict: Verdict | null | undefined, draft: string | null, zone: string, p: Profile = Profile.DEFAULT): string {
  const got = received.trim();
  let ms = (chat?.messages ?? []).slice(-CONTEXT);
  const lastM = ms[ms.length - 1];
  if (got && lastM && !lastM.mine && lastM.text?.trim() === got) ms = ms.slice(0, -1);
  const before = ms.map((m) => line(m, p));
  const lastTs = chat?.messages[chat.messages.length - 1]?.ts;
  const out: string[] = [];
  out.push(`Aiutami a rispondere in una chat su Instagram con ${p.t('una ragazza', 'un ragazzo')} che mi interessa. Sono ${p.i('una ragazza', 'un ragazzo')}.`);
  if (before.length) {
    out.push('');
    let h = 'Gli ultimi messaggi tra noi, dal più vecchio';
    if (lastTs !== undefined) { const z = zoned(lastTs, zone); h += ` (fino al ${z.day} ${MESI_LUNGHI[z.month - 1]})`; }
    out.push(h + ':');
    out.push(...before);
  }
  if (got) {
    out.push('');
    out.push('Il suo ultimo messaggio, a cui devo rispondere:');
    out.push(`"${got.replaceAll('\n', ' / ')}"`);
  }
  out.push('');
  out.push(`Come scrivo io: ${style}`);
  out.push(`Com'è la situazione: ${goal(verdict, p)}`);
  const d = draft?.trim() ?? '';
  if (d) {
    out.push('');
    out.push(`Io risponderei così: "${d.replaceAll('\n', ' / ')}". Dimmi se va bene e come migliorarla.`);
  }
  out.push('');
  out.push('Proponimi 3 risposte diverse, brevi e nel mio stile (come scriverei davvero in chat, non frasi da manuale), ' +
    'ognuna con una riga sul perché funziona. Niente insistenza, niente formalità.');
  return out.join('\n');
}
