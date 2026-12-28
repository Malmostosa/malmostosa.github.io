// A few lines of DOM building: no framework, each screen renders from state.
export type Child = Node | string | number | null | undefined | false | Child[];
type Props = Record<string, unknown> & { class?: string; style?: Partial<CSSStyleDeclaration> };

function append(el: Element, children: Child[]) {
  for (const c of children) {
    if (c === null || c === undefined || c === false) continue;
    if (Array.isArray(c)) append(el, c);
    else el.append(c instanceof Node ? c : String(c));
  }
}

function apply(el: Element, props: Props | null | undefined) {
  if (!props) return;
  for (const [k, v] of Object.entries(props)) {
    if (v === null || v === undefined || v === false) continue;
    if (k === 'class') el.setAttribute('class', String(v));
    else if (k === 'style') Object.assign((el as HTMLElement).style, v);
    else if (k.startsWith('on') && typeof v === 'function') el.addEventListener(k.slice(2), v as EventListener);
    else if (k === 'value' && 'value' in el) (el as HTMLInputElement).value = String(v);
    else if (k === 'checked' && 'checked' in el) (el as HTMLInputElement).checked = Boolean(v);
    else el.setAttribute(k, v === true ? '' : String(v));
  }
}

export function h<K extends keyof HTMLElementTagNameMap>(tag: K, props?: Props | null, ...children: Child[]): HTMLElementTagNameMap[K] {
  const el = document.createElement(tag);
  apply(el, props);
  append(el, children);
  return el;
}

const NS = 'http://www.w3.org/2000/svg';
export function s(tag: string, props?: Props | null, ...children: Child[]): SVGElement {
  const el = document.createElementNS(NS, tag);
  apply(el, props);
  append(el, children);
  return el;
}

/** Integers the Italian way, like Java's NumberFormat: 6.278 (Intl leaves 4-digit numbers ungrouped). */
export const n = (x: number) => {
  const neg = x < 0, t = String(Math.abs(Math.round(x)));
  return (neg ? '-' : '') + t.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
};

/** Replaces an element's children (null and false skipped). */
export function fill(el: Element, ...children: Child[]) {
  el.replaceChildren();
  append(el, children);
}
