// Port of Profile.kt: who uses the app (me) and who they write to (them). Picks the words, palette and mascot.
export type Sex = 'M' | 'F';

const MALE: Record<string, string> = { preciosa: 'precioso', misteriosa: 'misterioso', malmostosa: 'malamente' };
const PLURAL_F: Record<string, string> = { preciosa: 'preciose', misteriosa: 'misteriose', malmostosa: 'malmostose' };
const PLURAL_M: Record<string, string> = { preciosa: 'preciosi', misteriosa: 'misteriosi', malmostosa: 'malamente' };

export class Profile {
  constructor(readonly me: Sex = 'M', readonly them: Sex = 'F') {}
  static readonly DEFAULT = new Profile();

  private get f() { return this.them === 'F'; }
  private get iF() { return this.me === 'F'; }

  /** A word about them / about me. */
  t(fem: string, masc: string) { return this.f ? fem : masc; }
  i(fem: string, masc: string) { return this.iF ? fem : masc; }

  get genderKey() { return this.f ? 'f' : 'm'; }
  get lei() { return this.t('lei', 'lui'); }
  get leiCap() { return this.t('Lei', 'Lui'); }
  get la() { return this.t('la', 'lo'); }
  get le() { return this.t('le', 'gli'); }
  get girl() { return this.t('ragazza', 'ragazzo'); }
  get girls() { return this.t('ragazze', 'ragazzi'); }
  get girlsCap() { return this.t('Ragazze', 'Ragazzi'); }
  get love() { return this.t('Falla innamorarla', 'Fallo innamorarlo'); }
  get liars() { return this.t('Mentirose', 'Mentirosi'); }
  get myLiar() { return this.i('mentirosa', 'mentiroso'); }
  get myLiarTitle() { return this.i('E tu sei una mentirosa?', 'E tu sei un mentiroso?'); }
  get liar() { return this.t('mentirosa', 'mentiroso'); }

  label(key: string) { return this.f ? key : MALE[key] ?? key; }
  labels(key: string) { return this.f ? PLURAL_F[key] ?? key : PLURAL_M[key] ?? key; }
  myLabel(key: string) { return this.iF ? key : MALE[key] ?? key; }
  get myTitle() { return this.i('Sei una Malmostosa?', 'Sei un Malamente?'); }

  equals(o: Profile) { return this.me === o.me && this.them === o.them; }
}
