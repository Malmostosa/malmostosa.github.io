const $ = (s, root = document) => root.querySelector(s);
const $$ = (s, root = document) => [...root.querySelectorAll(s)];
const state = { contacts: [], malmostose: [], analytics: null, current: null, view: "reply", scope: localStorage.getItem("scope") || "all" };

const nf = new Intl.NumberFormat("it-IT");
const n = (x) => nf.format(x);
// whole characters, not UTF-16 halves; stylised letters (𝓖) folded to plain ones
const initials = (name) => name.normalize("NFKC").split(/\s+/).filter(Boolean).map((w) => Array.from(w)[0]).slice(0, 2).join("").toUpperCase();
const pct = (p) => (p == null ? "—" : `${Math.round(p * 100)}%`);
const minutes = (min) =>
  min == null ? "—" : min < 1 ? "<1 min" : min < 60 ? `${min} min` : min < 1440 ? `${Math.round(min / 60)} h` : `${Math.round(min / 1440)} g`;
const esc = (s) => String(s).replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" })[c]);
const MESI = "gen feb mar apr mag giu lug ago set ott nov dic".split(" ");
const GIORNI = ["Lun", "Mar", "Mer", "Gio", "Ven", "Sab", "Dom"];
const monthLabel = (ym) => `${MESI[+ym.slice(5) - 1]} ${ym.slice(2, 4)}`;

async function api(path, body) {
  const res = await fetch(path, body ? {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  } : undefined);
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `Errore del server (${res.status})`);
  return data;
}

/* ---------------- theme ---------------- */
function applyTheme(choice) {
  if (choice === "light" || choice === "dark") document.documentElement.dataset.theme = choice;
  else delete document.documentElement.dataset.theme;
  localStorage.setItem("theme", choice);
  $$("[data-theme-choice]").forEach((b) => b.setAttribute("aria-checked", b.dataset.themeChoice === choice));
}

function setupSettings() {
  const btn = $("#settings-btn");
  const panel = $("#settings-panel");
  const toggle = (open) => { panel.hidden = !open; btn.setAttribute("aria-expanded", open); };
  btn.addEventListener("click", () => toggle(panel.hidden));
  document.addEventListener("click", (e) => { if (!e.target.closest(".settings")) toggle(false); });
  document.addEventListener("keydown", (e) => { if (e.key === "Escape") toggle(false); });
  $$("[data-theme-choice]").forEach((b) => b.addEventListener("click", () => applyTheme(b.dataset.themeChoice)));
  applyTheme(localStorage.getItem("theme") || "dark");
}

/* ---------------- navigation ---------------- */
function showView(view) {
  state.view = view;
  $$(".nav-item[data-view]").forEach((b) => b.setAttribute("aria-current", b.dataset.view === view ? "page" : "false"));
  for (const v of ["reply", "ragazze", "analytics", "malmostose"]) $(`#view-${v}`).hidden = v !== view;
  $(".main").scrollTop = 0;
  if (view === "analytics") renderAnalytics();
  if (view === "ragazze") loadGirls();
}

/* ---------------- tooltip ---------------- */
const tip = {
  show(html, x, y) { const t = $("#tooltip"); t.innerHTML = html; t.style.left = `${x}px`; t.style.top = `${y}px`; t.hidden = false; },
  hide() { $("#tooltip").hidden = true; },
};

/* ---------------- RISPONDI ---------------- */
// The mascot leaning on the message: grumpy while waiting, redraws herself while thinking,
// smiles when the replies are in ("l'ho fatta sorriderla").
function setMood(mood) {
  const m = $(".mascot-lean");
  m.classList.toggle("is-thinking", mood === "thinking");
  m.classList.toggle("is-happy", mood === "smile");
  $(".m-face", m).setAttribute("href", `assets/mascotte.svg#m-${mood === "smile" ? "smile" : "grumpy"}`);
}

function renderContacts(filter = "") {
  const list = $("#contacts");
  const q = filter.trim().toLowerCase();
  const items = state.contacts.filter((c) => !q || c.name.toLowerCase().includes(q) || c.handle.includes(q));
  list.innerHTML = items.length ? "" : `<li class="none">Nessun contatto trovato.</li>`;
  for (const c of items) {
    const li = document.createElement("li");
    li.innerHTML = `
      <button type="button" class="contact" aria-current="${c.id === state.current?.id}">
        <span class="avatar">${esc(initials(c.name))}</span>
        <span class="contact-text"><span class="contact-name">${esc(c.name)}</span><span class="contact-meta">@${esc(c.handle)} · ${esc(c.last)}</span></span>
        <span class="rate" title="Quante volte ti risponde">${pct(c.reply_rate)}</span>
      </button>`;
    $("button", li).addEventListener("click", () => select(c));
    list.append(li);
  }
}

/** "prima: giulia.rx" when the chat had another username or name in an earlier export. */
function aliasLine(c) {
  const old = (c.aliases || []).flatMap((a) => [a.handle !== c.handle ? `@${a.handle}` : null, a.name !== c.name ? a.name : null]).filter(Boolean);
  return old.length ? `<p class="alias">prima: ${[...new Set(old)].map(esc).join(", ")}</p>` : "";
}

const dateIt = (ms) => new Date(ms).toLocaleDateString("it-IT", { day: "numeric", month: "short", year: "numeric" });

function select(c) {
  state.current = c;
  renderContacts($("#search").value);
  $("#contact-head").innerHTML = `
    <span class="avatar">${esc(initials(c.name))}</span>
    <div>
      <h2>${esc(c.name)}</h2>
      ${aliasLine(c)}
      <div class="stats">
        ${c.reply_rate == null ? `<span>Troppi pochi messaggi per le statistiche</span>` : `
        <span>Ti risponde <b>${pct(c.reply_rate)}</b> delle volte</span>
        <span>Di solito dopo <b>${minutes(c.median_reply_min)}</b></span>`}
        <span><b>${n(c.messages)}</b> messaggi</span>
        ${c.username ? `<span>@${esc(c.username)}</span>` : ""}
      </div>
      <button type="button" class="btn-line link-btn" id="link-open">${c.username ? "Cambia profilo" : "Collega profilo"}</button>
    </div>`;
  $("#link-open").addEventListener("click", () => openLinkPicker(c));
}

/* ---------------- collega profilo ---------------- */
// The export doesn't say which account a chat is: likely ones first, then a search among followers and following.
let linkFor = null, linkOpts = null;
async function openLinkPicker(c) {
  linkFor = c;
  $("#link-title").textContent = `Che profilo è ${c.name}?`;
  $("#link-search").value = "";
  $("#link-list").innerHTML = `<li class="none">Un attimo…</li>`;
  $("#link-picker").hidden = false;
  linkOpts = await api(`/api/link-options?id=${encodeURIComponent(c.id)}`);
  $("#link-auto").hidden = !linkOpts.manual;
  renderLinkList("");
  $("#link-search").focus();
}

function renderLinkList(q) {
  const needle = q.toLowerCase().replace(/[^a-z0-9]/g, "");
  const fol = new Set(linkOpts.followers), fing = new Set(linkOpts.following);
  const list = needle.length < 2 ? linkOpts.candidates
    : linkOpts.accounts.filter((u) => u.replace(/[^a-z0-9]/g, "").includes(needle)).slice(0, 80);
  $("#link-sub").textContent = needle.length < 2 ? (list.length ? "Più probabili" : "Nessun candidato: cerca il nome utente.") : `${list.length} account`;
  $("#link-list").innerHTML = list.map((u) => `<li><button type="button" class="link-item${u === linkOpts.current ? " is-on" : ""}" data-u="${esc(u)}">
      <span class="avatar">${esc(initials(u))}</span><span><b>@${esc(u)}</b><small>${[fol.has(u) ? "ti segue" : "", fing.has(u) ? "la segui" : ""].filter(Boolean).join(" · ")}</small></span></button></li>`).join("");
  $$("#link-list .link-item").forEach((b) => b.addEventListener("click", () => saveLink(b.dataset.u)));
}

async function saveLink(username) {
  await api("/api/link", { id: linkFor.id, username });
  $("#link-picker").hidden = true;
  const c = await api("/api/contacts");
  state.contacts = c.contacts;
  const cur = state.contacts.find((x) => x.id === linkFor.id);
  if (cur && state.current?.id === cur.id) select(cur);
  if (state.view === "ragazze") loadGirls();
}

function setupLinkPicker() {
  $("#link-search").addEventListener("input", (e) => renderLinkList(e.target.value));
  $("#link-cancel").addEventListener("click", () => { $("#link-picker").hidden = true; });
  $("#link-none").addEventListener("click", () => saveLink(""));
  $("#link-auto").addEventListener("click", () => saveLink(null));
  document.addEventListener("keydown", (e) => { if (e.key === "Escape") $("#link-picker").hidden = true; });
}

function showLoading() {
  const started = Date.now();
  setMood("thinking");
  $("#results").innerHTML = `
    <div class="loading">
      <p class="brush">Ci sto pensando…</p><p class="muted">Il modello gira sul tuo PC, ci vuole un po'. <span id="elapsed">0 s</span></p>
    </div>`;
  const t = setInterval(() => {
    const el = $("#elapsed");
    if (!el) return clearInterval(t);
    el.textContent = `${Math.floor((Date.now() - started) / 1000)} s`;
  }, 1000);
  return () => clearInterval(t);
}

function showSuggestions(list) {
  const ol = document.createElement("ol");
  ol.className = "sugg-list";
  list.forEach((s, i) => {
    const li = $("#tpl-suggestion").content.firstElementChild.cloneNode(true);
    $(".pct", li).textContent = pct(s.p);
    $(".bubble-out", li).textContent = s.text;
    $(".reason", li).textContent = s.reason;
    if (i === 0) $(".sugg-body", li).insertAdjacentHTML("afterbegin", `<span class="best"><svg aria-hidden="true"><use href="#i-smile"/></svg>La migliore</span>`);
    const btn = $(".btn-copy", li);
    btn.addEventListener("click", async () => {
      await navigator.clipboard.writeText(s.text);
      btn.classList.add("done");
      $("use", btn).setAttribute("href", "#i-check");
      $("span", btn).textContent = "Copiata";
      setTimeout(() => {
        btn.classList.remove("done");
        $("use", btn).setAttribute("href", "#i-copy");
        $("span", btn).textContent = "Copia";
      }, 1800);
    });
    ol.append(li);
  });
  $("#results").replaceChildren(ol);
  setMood("smile");
}

function showError(msg) {
  setMood("grumpy");
  $("#results").innerHTML = `<p class="error"><b>Non ci sono riuscita.</b> ${esc(msg)}</p>`;
}

async function generate(e) {
  e?.preventDefault();
  const message = $("#incoming").value.trim();
  if (!message) return $("#incoming").focus();
  const btn = $("#generate");
  btn.disabled = true;
  $("span", btn).textContent = "Sto scrivendo…";
  const stop = showLoading();
  try {
    const data = await api("/api/suggest", { contact: state.current?.id, message });
    showSuggestions(data.suggestions);
  } catch (err) {
    showError(err.message === "Failed to fetch" ? "Il server locale non risponde: è avviato?" : err.message);
  } finally {
    stop();
    btn.disabled = false;
    $("span", btn).textContent = "Genera risposte";
  }
}

/* ---------------- ANALYTICS ---------------- */
const svg = (w, h, inner, label) =>
  `<svg viewBox="0 0 ${w} ${h}" role="img" aria-label="${esc(label)}">${inner}</svg>`;

function niceMax(v) {
  if (v <= 0) return 1;
  const p = 10 ** Math.floor(Math.log10(v));
  return [1, 2, 2.5, 5, 10].map((k) => k * p).find((k) => k >= v);
}

function monthlyChart(el, rows) {
  if (rows.length < 2) { el.innerHTML = `<p class="muted">Servono almeno due mesi di messaggi.</p>`; return; }
  const W = Math.max(el.clientWidth, 320), H = 240, m = { t: 12, r: 64, b: 28, l: 44 };
  const max = niceMax(Math.max(...rows.flatMap((r) => [r.sent, r.received])));
  const x = (i) => m.l + (i * (W - m.l - m.r)) / (rows.length - 1);
  const y = (v) => m.t + (H - m.t - m.b) * (1 - v / max);
  const path = (k) => rows.map((r, i) => `${i ? "L" : "M"}${x(i).toFixed(1)},${y(r[k]).toFixed(1)}`).join("");
  const ticks = [0, max / 2, max];
  const step = Math.ceil(rows.length / Math.floor((W - m.l - m.r) / 56));
  const last = rows.length - 1;
  let ly = { sent: y(rows[last].sent), received: y(rows[last].received) };
  if (Math.abs(ly.sent - ly.received) < 14) {  // keep the two end labels apart
    const mid = (ly.sent + ly.received) / 2, up = rows[last].sent >= rows[last].received;
    ly = { sent: mid + (up ? -8 : 8), received: mid + (up ? 8 : -8) };
  }
  el.innerHTML = svg(W, H, `
    <g class="axis">
      ${ticks.map((t) => `<line class="grid-line" x1="${m.l}" x2="${W - m.r}" y1="${y(t)}" y2="${y(t)}"/><text x="${m.l - 8}" y="${y(t) + 4}" text-anchor="end">${n(t)}</text>`).join("")}
      ${rows.map((r, i) => (i % step === 0 || i === last) && (i === last || last - i >= step)
        ? `<text x="${x(i)}" y="${H - 6}" text-anchor="middle">${monthLabel(r.month)}</text>` : "").join("")}
    </g>
    <path class="area-me" d="${path("sent")}L${x(last)},${y(0)}L${x(0)},${y(0)}Z"/>
    <path class="series series-them" d="${path("received")}"/>
    <path class="series series-me" d="${path("sent")}"/>
    <text class="end-label" x="${x(last) + 8}" y="${ly.sent + 4}">Tu</text>
    <text class="end-label" x="${x(last) + 8}" y="${ly.received + 4}">Altri</text>
    <g class="hover" visibility="hidden">
      <line class="crosshair" y1="${m.t}" y2="${H - m.b}"/>
      <circle class="dot dot-them" r="4.5"/><circle class="dot dot-me" r="4.5"/>
    </g>
    <rect class="hit" x="${m.l}" y="${m.t}" width="${W - m.l - m.r}" height="${H - m.t - m.b}" fill="transparent"/>`,
    `Messaggi al mese, da ${monthLabel(rows[0].month)} a ${monthLabel(rows[last].month)}: tuoi e ricevuti`);

  const s = $("svg", el), hover = $(".hover", s);
  $(".hit", s).addEventListener("pointermove", (e) => {
    const box = s.getBoundingClientRect(), scale = W / box.width;
    const i = Math.max(0, Math.min(last, Math.round(((e.clientX - box.left) * scale - m.l) / ((W - m.l - m.r) / last))));
    const r = rows[i];
    hover.setAttribute("visibility", "visible");
    $(".crosshair", hover).setAttribute("x1", x(i)); $(".crosshair", hover).setAttribute("x2", x(i));
    $(".dot-me", hover).setAttribute("cx", x(i)); $(".dot-me", hover).setAttribute("cy", y(r.sent));
    $(".dot-them", hover).setAttribute("cx", x(i)); $(".dot-them", hover).setAttribute("cy", y(r.received));
    tip.show(`<b>${monthLabel(r.month)}</b><br>Tu: ${n(r.sent)} · Altri: ${n(r.received)}`,
      box.left + x(i) / scale, box.top + y(Math.max(r.sent, r.received)) / scale);
  });
  $(".hit", s).addEventListener("pointerleave", () => { hover.setAttribute("visibility", "hidden"); tip.hide(); });
}

function heatmap(el, heat) {
  const W = Math.max(el.clientWidth, 300), lw = 34, th = 18;
  const cw = (W - lw) / 24, ch = Math.min(cw, 24), H = th + ch * 7;
  const max = Math.max(1, ...heat.flat());
  const level = (v) => (v === 0 ? 0 : Math.ceil((v / max) * 5));  // 5 steps, one hue
  const cells = heat.flatMap((row, d) => row.map((v, h) => {
    const lv = level(v);
    return `<rect class="cell${lv ? "" : " cell-empty"}" data-d="${d}" data-h="${h}" data-v="${v}"
      x="${lw + h * cw}" y="${th + d * ch}" width="${cw}" height="${ch}" rx="3" ${lv ? `fill-opacity="${[0, .18, .36, .56, .78, 1][lv]}"` : ""}/>`;
  })).join("");
  el.innerHTML = svg(W, H, `
    ${[0, 6, 12, 18].map((h) => `<text x="${lw + h * cw}" y="11">${h}:00</text>`).join("")}
    ${GIORNI.map((g, d) => `<text x="0" y="${th + d * ch + ch / 2 + 4}">${g}</text>`).join("")}
    ${cells}`, "Mappa dei tuoi messaggi per giorno della settimana e ora");
  $("svg", el).addEventListener("pointerover", (e) => {
    const c = e.target.closest(".cell");
    if (!c) return tip.hide();
    const b = c.getBoundingClientRect();
    tip.show(`<b>${GIORNI[c.dataset.d]} ${c.dataset.h}:00</b><br>${n(c.dataset.v)} messaggi`, b.left + b.width / 2, b.top);
  });
  $("svg", el).addEventListener("pointerleave", tip.hide);
}

function speedGrid(el, rs) {
  const slots = rs.median[0].length, sh = rs.slot_hours;
  const W = Math.max(el.clientWidth, 300), lw = 34, th = 18, cw = (W - lw) / slots, ch = 20, H = th + ch * 7;
  const vals = rs.median.flat().filter((v) => v != null);
  const lo = Math.min(...vals), hi = Math.max(...vals);
  const op = (v) => (hi === lo ? 1 : 1 - ((v - lo) / (hi - lo)) * 0.82);  // faster = stronger pink
  const range = (k) => `${k * sh}–${(k + 1) * sh}`;
  const cells = rs.median.flatMap((row, d) => row.map((v, k) => `<rect class="cell${v == null ? " cell-empty" : ""}"
    data-d="${d}" data-k="${k}" x="${lw + k * cw}" y="${th + d * ch}" width="${cw}" height="${ch}" rx="3"
    ${v == null ? "" : `fill-opacity="${op(v).toFixed(2)}"`}/>`)).join("");
  el.innerHTML = svg(W, H, `
    ${Array.from({ length: slots }, (_, k) => `<text x="${lw + k * cw + cw / 2}" y="11" text-anchor="middle">${range(k)}</text>`).join("")}
    ${GIORNI.map((g, d) => `<text x="0" y="${th + d * ch + ch / 2 + 4}">${g}</text>`).join("")}
    ${cells}`, "Tempo di risposta tipico degli altri per giorno e fascia oraria del tuo messaggio");
  $("svg", el).addEventListener("pointerover", (e) => {
    const c = e.target.closest(".cell");
    if (!c) return tip.hide();
    const d = +c.dataset.d, k = +c.dataset.k, v = rs.median[d][k], cnt = rs.n[d][k];
    const b = c.getBoundingClientRect();
    tip.show(`<b>${GIORNI[d]} ${range(k)}</b><br>${v == null ? `Troppo poche risposte (${cnt})` : `Rispondono in ${minutes(v)} · ${n(cnt)} risposte`}`, b.left + b.width / 2, b.top);
  });
  $("svg", el).addEventListener("pointerleave", tip.hide);
  $("#an-speed-best").innerHTML = rs.best.length
    ? `Ti rispondono più in fretta ${rs.best.map((b) => `<b>${GIORNI[b.day].toLowerCase()} ${range(b.slot)}</b> (${minutes(b.median)})`).join(", ")}.`
    : `Servono almeno ${rs.min_replies} risposte in una fascia per dire qualcosa.`;
}

function funnelChart(el, f) {
  const steps = [
    ["Hai scritto tu", f.opened],
    ["Ha risposto", f.replied],
    ["20+ messaggi", f.talked],
    [`Vedersi <small>stima</small>`, f.date],
  ];
  el.innerHTML = steps.map(([label, v], i) => `
    <li>
      <span class="f-label">${label}</span>
      <span class="f-bar"><span style="width:${f.opened ? (v / f.opened) * 100 : 0}%"></span></span>
      <span class="f-n">${n(v)}${i ? ` <small>${pct(steps[i - 1][1] ? v / steps[i - 1][1] : null)}</small>` : ""}</span>
    </li>`).join("");
  $("#an-funnel-note").textContent = (f.they_opened ? `Altre ${n(f.they_opened)} chat le hanno aperte loro. ` : "")
    + "\"Vedersi\" cerca parole come caffè, usciamo, ci vediamo, numero nei primi messaggi: è approssimativo.";
}

const TREND = { up: ["in crescita", "up"], down: ["in calo", "down"], flat: ["stabile", "flat"] };
const plural = (k, one, many) => `${n(k)} ${k === 1 ? one : many}`;

function interestList(el, list, total) {
  if (!list.length) { el.innerHTML = `<li class="none">Nessuna risposta alle tue storie né reazioni negli ultimi 12 mesi.</li>`; $("#an-interest-note").textContent = ""; return; }
  const max = Math.max(1, ...list.flatMap((x) => x.monthly));
  el.innerHTML = list.map((x) => {
    const [label, cls] = TREND[x.trend];
    const bars = x.monthly.map((v, i) => `<rect x="${i * 7}" y="${20 - Math.max(v ? 2 : 1, (v / max) * 20)}" width="5" height="${Math.max(v ? 2 : 1, (v / max) * 20)}" rx="1" class="${v ? "i-bar-on" : "i-bar-off"}"/>`).join("");
    return `<li>
      <span class="avatar">${esc(initials(x.name))}</span>
      <span class="i-text"><span class="i-name">${esc(x.name)}</span>
        <span class="i-counts">${plural(x.story_replies, "risposta alle storie", "risposte alle storie")} · ${plural(x.reactions, "reazione", "reazioni")}${x.closing_likes ? ` · ${plural(x.closing_likes, "like che chiude", "like che chiudono")}` : ""}
        <span class="i-mine">Da parte tua: ${plural(x.my_story_replies, "risposta", "risposte")} · ${plural(x.my_reactions, "reazione", "reazioni")}</span></span></span>
      <svg class="i-spark" viewBox="0 0 82 20" role="img" aria-label="Segnali per mese, ultimi 12 mesi: ${x.monthly.join(", ")}">${bars}</svg>
      <span class="trend trend-${cls}">${label}</span>
    </li>`;
  }).join("");
  $("#an-interest-note").textContent = `${total > list.length ? `Le prime ${list.length} di ${n(total)} persone con almeno un segnale. ` : ""}"In crescita" o "in calo": gli ultimi 3 mesi contro i 3 prima.`;
}

function topContacts(el, list) {
  const max = Math.max(1, ...list.map((c) => c.messages));
  el.innerHTML = `<ul class="top-list">${list.map((c) => {
    const w = (c.messages / max) * 100;
    return `<li class="top-row" data-tip="<b>${esc(c.name)}</b><br>Scrivi tu il ${pct(c.mine_share)} dei messaggi<br>Inizi tu il ${pct(c.started_by_me)} delle conversazioni">
      <span class="top-name">${esc(c.name)}</span>
      <span class="top-bar" style="width:${w}%"><span class="me" style="flex:${c.mine_share}"></span><span class="them" style="flex:${1 - c.mine_share}"></span></span>
      <span class="top-n">${n(c.messages)}</span>
    </li>`;
  }).join("")}</ul>`;
  $$(".top-row", el).forEach((r) => {
    r.addEventListener("pointerenter", () => { const b = $(".top-bar", r).getBoundingClientRect(); tip.show(r.dataset.tip, b.left + b.width / 2, b.top); });
    r.addEventListener("pointerleave", tip.hide);
  });
}

function renderAnalytics() {
  const a = state.analytics;
  if (!a) return;
  const t = a.totals;
  const only = state.scope === "marked";
  $("#an-range").textContent = a.range ? `${only ? "Solo le chat segnate" : "Chat private"}, da ${a.range.from} a ${a.range.to}`
    : only ? "Nessuna chat segnata: scegline qualcuna da \"Scegli chi conta\"." : "Nessuna chat privata nell'export.";
  $("#an-facts").innerHTML = [
    [n(t.messages), `messaggi in <b>${n(t.contacts)} chat</b>. Il ${pct(t.messages ? t.sent / t.messages : null)} li hai scritti tu.`],
    [pct(a.started_by_me), `delle conversazioni le <b>inizi tu</b>, dopo almeno 6 ore di silenzio.`],
    [minutes(a.reply_minutes.me), `è il tuo tempo di risposta tipico. Gli altri ci mettono <b>${minutes(a.reply_minutes.them)}</b>.`],
    [n(t.shares_sent), `reel e post che hai mandato. Ne hai ricevuti <b>${n(t.shares_received)}</b>.`],
  ].map(([num, text]) => `<div class="fact"><span class="fact-num">${num}</span><p class="fact-text">${text}</p></div>`).join("");

  monthlyChart($("#ch-monthly"), a.monthly);
  heatmap($("#ch-heat"), a.heatmap);
  topContacts($("#ch-top"), a.top_contacts);
  speedGrid($("#ch-speed"), a.reply_speed);
  interestList($("#an-interest"), a.interest, a.interest_count);
  funnelChart($("#an-funnel"), a.funnel);

  $("#an-pending").innerHTML = a.pending.length ? a.pending.map((p) => `
    <li>
      <span class="avatar">${esc(initials(p.name))}</span>
      <span class="p-text"><span class="p-name">${esc(p.name)}</span><span class="p-since">Il tuo ultimo messaggio: ${esc(p.since)}</span></span>
      <button type="button" class="btn-line" data-open="${esc(p.id)}">Rispondi</button>
    </li>`).join("") + (a.pending_count > a.pending.length ? `<li class="none">e altre ${a.pending_count - a.pending.length}</li>` : "")
    : `<li class="none">Nessuna chat lasciata a metà.</li>`;
  $$("[data-open]", $("#an-pending")).forEach((b) => b.addEventListener("click", () => {
    const c = state.contacts.find((x) => x.id === b.dataset.open);
    showView("reply");
    if (c) select(c);
  }));

  $("#an-emojis").textContent = a.emojis.map(([e]) => e).join(" ");
  const wmax = a.words[0]?.[1] || 1;
  $("#an-words").innerHTML = a.words.length ? a.words.map(([w, c]) => `
    <li><span>${esc(w)}</span><span class="w-n">${n(c)}</span><span class="w-bar" style="width:${(c / wmax) * 100}%"></span></li>`).join("")
    : `<li class="none">Nessun testo nei tuoi messaggi.</li>`;
}

/* ---------------- who counts ---------------- */
const GENDER = { f: "ragazza", m: "ragazzo" };
const SOURCE = { messaggi: "dai messaggi", nome: "dal nome" };

function renderScope() {
  $$("[data-scope]").forEach((b) => b.setAttribute("aria-checked", String(b.dataset.scope === state.scope)));
  $("#scope-n").textContent = `· ${state.contacts.filter((c) => c.counted).length}`;
}

function renderWho() {
  // undecided chats first, the ones with most messages on top: those are the ones to check by hand
  const list = [...state.contacts].sort((a, b) => (b.gender.guess == null) - (a.gender.guess == null) || b.messages - a.messages);
  const unsure = list.filter((c) => c.gender.guess == null && !c.manual).length;
  $("#who-unsure").textContent = unsure ? `${n(unsure)} da controllare, in cima.` : "";
  $("#who-list").innerHTML = list.map((c) => {
    const g = c.gender;
    const guess = g.guess ? `${GENDER[g.guess]} ${SOURCE[g.source]}` : "non so";
    return `<li>
      <span class="avatar">${esc(initials(c.name))}</span>
      <span class="who-text"><span class="who-name">${esc(c.name)}</span>
        ${aliasLine(c)}<span class="who-guess">${guess}${c.manual ? ` · a mano <button type="button" class="link" data-reset="${esc(c.id)}">torna alla stima</button>` : ""}</span></span>
      <label class="switch"><input type="checkbox" role="switch" data-count="${esc(c.id)}" ${c.counted ? "checked" : ""} aria-label="Conta ${esc(c.name)} nelle analytics"><span></span></label>
    </li>`;
  }).join("");
}

async function setCounted(id, counted) {
  await api("/api/label", { id, counted });
  const c = state.contacts.find((x) => x.id === id);
  c.manual = counted !== null;
  c.counted = counted ?? c.gender.guess === "f";
  renderWho();
  renderScope();
  if (state.scope === "marked") await loadAnalytics();
}

async function loadAnalytics() {
  const a = await api(state.scope === "marked" ? "/api/analytics?scope=marked" : "/api/analytics");
  state.analytics = a.analytics;
  if (state.view === "analytics") renderAnalytics();
}

function setupWho() {
  $$("[data-scope]").forEach((b) => b.addEventListener("click", async () => {
    state.scope = b.dataset.scope;
    localStorage.setItem("scope", state.scope);
    renderScope();
    await loadAnalytics();
  }));
  $("#who-toggle").addEventListener("click", () => {
    const open = $("#who").hidden;
    $("#who").hidden = !open;
    $("#who-toggle").setAttribute("aria-expanded", String(open));
    $("#who-toggle").textContent = open ? "Chiudi" : "Scegli chi conta";
  });
  $("#who-list").addEventListener("change", (e) => {
    const box = e.target.closest("[data-count]");
    if (box) setCounted(box.dataset.count, box.checked);
  });
  $("#who-list").addEventListener("click", (e) => {
    const b = e.target.closest("[data-reset]");
    if (b) setCounted(b.dataset.reset, null);
  });
}

/* ---------------- LE RAGAZZE ---------------- */
const GIRL_GROUPS = [
  { label: "preciosa", title: "preciose", note: "Rispondono bene e ci mettono del loro: approfondisci la conoscenza.",
    art: ["m-preciosa-fill", "m-preciosa-body", "m-preciosa"] },
  { label: "misteriosa", title: "misteriose", note: "Segnali misti, o troppo pochi messaggi per dire.", art: ["m-fill", "m-body", "m-smile"] },
  { label: "malmostosa", title: "malmostose", note: "Chiuse in chat: scrivono poco, lasciano fare tutto a te.", art: ["m-fill", "m-body", "m-grumpy"] },
];
const monthYear = (ts) => new Date(ts).toLocaleDateString("it-IT", { month: "short", year: "numeric" });

async function loadGirls() {
  const el = $("#girls");
  if (!el.innerHTML) el.innerHTML = `<p class="muted">Un attimo…</p>`;
  const r = await api("/api/verdicts");
  renderGirls(r.verdicts || []);
  renderChances(r);
}

const dayLong = (ts) => new Date(ts).toLocaleDateString("it-IT", { day: "numeric", month: "short", year: "numeric" });

function renderChances(r) {
  const head = !r.has_follow ? "Serve un export con «Follower e seguiti» per vedere chi hai perso."
    : r.unlinked ? `${r.unlinked} preciose non hanno ancora un profilo collegato: aprile in Rispondi e usa «Collega profilo». Finché non sono collegate qui non compaiono.`
    : "Tutte le preciose hanno un profilo collegato.";
  const block = (title, note, rows, what) => `<section class="girl-group">
      <h3 class="malm-title"><span class="malm-num">${rows.length}</span> <span class="brush">${title}</span></h3><p class="muted">${note}</p>
      <ul class="interest">${rows.map((v) => girlRow(v, `@${v.username} · ${what(v)}`)).join("") || `<li class="none">Nessuna tra quelle collegate.</li>`}</ul>
    </section>`;
  $("#girls").insertAdjacentHTML("beforeend", `<section class="chances"><h2>Occasioni perse</h2><p class="muted">${head}</p>
    ${block("preciose sfuggenti", "Preciose che non ti seguono più: le hai perse.", r.chances.lost,
      (v) => v.since ? `ha smesso di seguirti il ${dayLong(v.since)}` : "non ti segue")}
    ${block("trattate malamente", "Le hai trattate malamente: ti seguono ancora, ma tu non le segui più.", r.chances.dropped,
      (v) => v.since ? `hai smesso di seguirla il ${dayLong(v.since)}` : "non la segui")}</section>`);
  $$("#girls .chances li.girl").forEach((li) => li.addEventListener("click", () => {
    const c = state.contacts.find((x) => x.id === li.dataset.id);
    if (c) { select(c); showView("reply"); }
  }));
}

function girlRow(v, extra = "") {
  const meta = [extra, v.source === "storico" && v.her !== null ? `dallo storico · ultimo messaggio ${monthYear(v.last)}` : "",
    v.before ? `prima era ${v.before}` : ""].filter(Boolean).join(" · ");
  const reasons = v.reasons.join(" · ");
  return `<li data-id="${esc(v.id)}" class="girl">
    <span class="avatar">${esc(initials(v.name))}</span>
    <span class="i-text"><span class="i-name">${esc(v.name)}</span>
      <span class="i-counts">${esc(reasons.charAt(0).toUpperCase() + reasons.slice(1))}</span>
      ${meta ? `<span class="i-mine">${esc(meta)}</span>` : ""}</span>
    ${v.her !== null ? `<span class="score score-her">lei ${v.her}</span><span class="score">tu ${v.me}</span>` : ""}
  </li>`;
}

function renderGirls(list) {
  $("#girls").innerHTML = GIRL_GROUPS.map((g) => {
    const all = list.filter((v) => v.label === g.label);
    const judged = all.filter((v) => v.her !== null).sort((a, b) => (a.source !== "recenti") - (b.source !== "recenti") || b.her - a.her);
    const few = all.filter((v) => v.her === null);
    const [fill, body, face] = g.art;
    return `<section class="girl-group">
      <header class="girl-head">
        <svg class="mascot mascot-girl" viewBox="0 0 707 952" aria-hidden="true"><use class="m-fill" href="assets/mascotte.svg#${fill}"/><use class="m-line" href="assets/mascotte.svg#${body}"/><use class="m-line m-face" href="assets/mascotte.svg#${face}"/></svg>
        <div><h3 class="malm-title"><span class="malm-num">${all.length}</span> <span class="brush">${g.title}</span></h3><p class="muted">${g.note}</p></div>
      </header>
      <ul class="interest">${judged.map((v) => girlRow(v)).join("") || (few.length ? "" : `<li class="none">Nessuna, per ora.</li>`)}</ul>
      ${few.length ? `<details class="girl-few"><summary>Le ${few.length} con pochi messaggi</summary><ul class="interest">${few.map((v) => girlRow(v)).join("")}</ul></details>` : ""}
    </section>`;
  }).join("");
  $$("#girls li.girl").forEach((li) => li.addEventListener("click", () => {
    const c = state.contacts.find((x) => x.id === li.dataset.id);
    if (c) { select(c); showView("reply"); }
  }));
}

/* ---------------- MENTIROSE (accounts I follow that don't follow back) ---------------- */
function renderChanges(ch) {
  const box = $("#malm-changes");
  if (!ch) { box.hidden = true; return; }
  const list = (title, users) => users.length ? `<div class="ch-group"><h3>${title} <span class="muted">${n(users.length)}</span></h3><p>${users.map((u) => `@${esc(u)}`).join(", ")}</p></div>` : "";
  box.hidden = false;
  box.innerHTML = `<p class="panel-note">Tra l'import del ${dateIt(ch.since)} e quello del ${dateIt(ch.at)}</p>
    ${list("Hanno smesso di seguirti", ch.unfollowed_you)}
    ${list("Nuovi follower", ch.new_followers)}
    ${ch.renamed.length ? `<div class="ch-group"><h3>Hanno cambiato username <span class="muted">${n(ch.renamed.length)}</span></h3><p>${ch.renamed.map((r) => `@${esc(r.from)} → @${esc(r.to)}`).join(", ")}</p><p class="panel-note">Riconosciuti dalla data del follow, uguale al secondo: non li conto come persi.</p></div>` : ""}
    ${!ch.unfollowed_you.length && !ch.new_followers.length && !ch.renamed.length ? `<p class="muted">Nessun cambiamento nei follower.</p>` : ""}`;
}

function renderMalmostose(filter = "") {
  const q = filter.trim().toLowerCase();
  const items = state.malmostose.filter((m) => !q || m.username.includes(q));
  const ul = $("#malm-list");
  if (!items.length) {
    ul.innerHTML = `<li class="none">${state.malmostose.length ? "Nessun nome utente trovato."
      : state.counts?.following ? "Nessuna mentirosa: ti seguono tutti." : "Questo export non contiene follower e seguiti. Riscaricalo da Instagram includendo «Follower e seguiti»."}</li>`;
    return;
  }
  ul.innerHTML = items.map((m) => `
    <li>
      <span class="avatar">${esc(m.username[0].toUpperCase())}</span>
      <span class="malm-user">@${esc(m.username)}<span class="malm-since">${m.followed_label ? `La segui da ${esc(m.followed_label.replace(/ fa$/, ""))}` : ""}</span></span>
      <a class="btn-line" target="_blank" rel="noopener noreferrer" href="https://www.instagram.com/${encodeURIComponent(m.username)}/"><svg class="icon"><use href="#i-out"/></svg>Profilo</a>
    </li>`).join("");
}

/* ---------------- data ---------------- */
function renderStatus(s) {
  const box = $("#data-status"), text = $("#data-status-text");
  box.classList.toggle("is-error", !!s.error);
  if (s.error) {
    text.innerHTML = `<strong>Import non riuscito.</strong> ${esc(s.error)}${s.demo ? " Intanto vedi l'export di esempio." : ""}`;
  } else if (s.demo) {
    text.innerHTML = `<strong>Export di esempio.</strong> Metti lo zip JSON di Instagram nella cartella <code>export/</code> e premi Ricarica.`;
  } else {
    const last = s.imports[s.imports.length - 1];
    const follow = {
      used: "", missing: s.follow_at ? ` Follower dall'import del ${dateIt(s.follow_at)}.` : " Senza follower e seguiti.",
      partial: ` L'ultimo export ha meno follower del solito: sembra limitato a un periodo, tengo quelli del ${s.follow_at ? dateIt(s.follow_at) : "precedente"}.`,
      incomplete: " L'ultimo export ha solo follower o solo seguiti: non li ho aggiornati.",
    }[last.follow];
    text.innerHTML = `<strong>${n(s.imports.length)} ${s.imports.length === 1 ? "export importato" : "export uniti"}.</strong>
      L'ultimo il ${dateIt(last.at)}: ${n(last.new_messages)} messaggi nuovi${last.renamed_chats ? `, ${n(last.renamed_chats)} cambi di nome` : ""}.
      ${n(s.counts.threads)} chat in tutto.${follow}`;
  }
}

async function loadAll() {
  const [c, m, a] = await Promise.all([api("/api/contacts"), api("/api/malmostose"),
    api(state.scope === "marked" ? "/api/analytics?scope=marked" : "/api/analytics")]);
  renderStatus(c);
  state.contacts = c.contacts;
  state.counts = c.counts;
  state.malmostose = m.malmostose;
  renderChanges(m.changes);
  state.analytics = a.analytics;
  renderScope();
  renderWho();
  $("#malm-count").textContent = state.malmostose.length;
  $("#malm-num").textContent = state.malmostose.length;
  renderMalmostose($("#malm-search").value);
  state.current = state.contacts.find((x) => x.id === state.current?.id) || state.contacts[0] || null;
  renderContacts($("#search").value);
  if (state.current) select(state.current);
  else $("#contact-head").innerHTML = `<p class="muted">Nessuna chat privata trovata nell'export.</p>`;
  if (state.view === "analytics") renderAnalytics();
}

async function reload() {
  const btn = $("#reload");
  btn.disabled = true;
  btn.textContent = "Leggo l'export…";
  try { await api("/api/reload", {}); } catch { /* the error comes back in the status below */ }
  try { await loadAll(); } catch (err) { renderStatus({ error: err.message }); }
  btn.disabled = false;
  btn.textContent = "Ricarica export";
}

function init() {
  setupSettings();
  setupWho();
  setupLinkPicker();
  $("#compose").addEventListener("submit", generate);
  $("#incoming").addEventListener("input", () => setMood("grumpy"));
  $("#incoming").addEventListener("keydown", (e) => { if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) generate(e); });
  $("#search").addEventListener("input", (e) => renderContacts(e.target.value));
  $("#malm-search").addEventListener("input", (e) => renderMalmostose(e.target.value));
  $("#reload").addEventListener("click", reload);
  $$(".nav-item[data-view]").forEach((b) => b.addEventListener("click", () => showView(b.dataset.view)));
  let rt;
  addEventListener("resize", () => { clearTimeout(rt); rt = setTimeout(() => state.view === "analytics" && renderAnalytics(), 150); });
  loadAll().catch(() => renderStatus({ error: "Il server locale non risponde: avvialo con python3 server.py" }));
}

init();
