// Port of Export.kt's data classes. Maps keep insertion order, like Kotlin's LinkedHashMap.

export type Media = 'NONE' | 'PHOTO' | 'VIDEO' | 'AUDIO' | 'GIF';

/**
 * story: a reply to a story. theirRx / myRx: reactions on this message by them / by me.
 * shot / estTs: from a screenshot (Android only for now). coarse: time to the minute (HTML export).
 */
export interface Msg {
  mine: boolean; ts: number; text: string | null; share: boolean;
  story: boolean; theirRx: number; myRx: number;
  shot: boolean; estTs: boolean;
  media: Media; callSec: number; link: string | null;
  theirEmoji: string; myEmoji: string;
  coarse: boolean;
}

export function msg(p: Partial<Msg> & Pick<Msg, 'mine' | 'ts'>): Msg {
  return {
    text: null, share: false, story: false, theirRx: 0, myRx: 0, shot: false, estTs: false,
    media: 'NONE', callSec: 0, link: null, theirEmoji: '', myEmoji: '', coarse: false, ...p,
  };
}

export interface Alias { name: string; handle: string; seen: number }

/** A 1:1 chat. id: the number at the end of the export folder. names: every name seen, oldest first. */
export interface Chat {
  id: string; name: string; handle: string; messages: Msg[];
  names: Alias[];
  likes: number[];
  /** usernames in this chat's story links: hers, and mine as "~user" (see Links) */
  hints: Map<string, number>;
}

export function aliases(c: Chat): Alias[] {
  return c.names.slice(0, -1);
}

export type FollowFormat = 'json' | 'html';
export interface FollowSnap { at: number; followers: Map<string, number | null>; following: Map<string, number | null>; format: FollowFormat }

export interface ImportReport {
  sources: string[]; at: number; newMessages: number; newChats: number; chats: number; renamedChats: number;
  /** "used", "missing", "partial" or "incomplete" */
  follow: string;
}

export type OutsideKind = 'STORY_LIKE' | 'STORY_VIEW' | 'STICKER' | 'POST_LIKE';
export type OutsideMap = Map<OutsideKind, Map<string, number[]>>;

/** The merged history of every export imported (see Merge). */
export interface ExportData {
  me: string | null;
  chats: Chat[];
  followers: Map<string, number | null>;
  following: Map<string, number | null>;
  threadCount: number;
  meNames: string[];
  otherThreads: Set<string>;
  follow: FollowSnap[];
  imports: ImportReport[];
  outside: OutsideMap;
}

export function chat(id: string, name: string, handle: string, messages: Msg[], extra: Partial<Chat> = {}): Chat {
  return { id, name, handle, messages, names: [{ name, handle, seen: 0 }], likes: [], hints: new Map(), ...extra };
}

export function exportData(p: Partial<ExportData> & Pick<ExportData, 'chats'>): ExportData {
  const me = p.me ?? null;
  return {
    me, followers: new Map(), following: new Map(), threadCount: p.chats.length, meNames: me ? [me] : [],
    otherThreads: new Set(), follow: [], imports: [], outside: new Map(), ...p,
  };
}
