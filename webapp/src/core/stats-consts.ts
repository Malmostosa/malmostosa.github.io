import { rx } from './util';

/** Lines Instagram writes in place of a real message (reactions, deleted messages, shared post placeholders). */
export const SYSTEM = /(mi piace|liked a message|reacted|ha reagito|unsent a message|ha annullato l'invio|inviato un allegato|sent an attachment)/iu;
/** Words that usually mean "let's meet" or "give me your number". Approximate on purpose. */
export const DATE = rx('\\b(usciamo|uscire insieme|ci vediamo|vediamoci|caff[eè]|aperitiv|cena insieme|il tuo numero|mio numero|whatsapp)', 'i');
