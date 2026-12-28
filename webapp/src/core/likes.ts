import type { Chat, Msg } from './model';

// ---------------- likes ----------------

/**
 * The notice Instagram adds as a message from them when they like / react to one of mine. Not a message: its time
 * is the only record of WHEN they liked it, kept in Chat.likes.
 */
export const Likes = {
  NOTICE: /^\s*(?:[\w.]+ )?(liked a message|reacted .{1,12} to your message|ha messo "?mi piace"? a un messaggio|ha reagito con .{1,12} al tuo messaggio)\s*$/iu,
  /** A like nobody follows up within this time closes the exchange. */
  CLOSES_MS: 6 * 3_600_000,
  isNotice(m: Msg): boolean {
    return m.text != null && Likes.NOTICE.test(m.text);
  },
  split(c: Chat): Chat {
    if (!c.messages.some(Likes.isNotice)) return c;
    const notices = c.messages.filter(Likes.isNotice), real = c.messages.filter((m) => !Likes.isNotice(m));
    const likes = [...new Set([...c.likes, ...notices.filter((m) => !m.mine).map((m) => m.ts)])].sort((a, b) => a - b);
    return { ...c, messages: real, likes };
  },
};

