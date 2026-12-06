export const by = (id) => document.getElementById(id);
export const btc = (s) =>
  new Intl.NumberFormat("fr-FR", { maximumFractionDigits: 8 }).format(Number(s) / 1e8);
export const usd = (c) =>
  new Intl.NumberFormat("fr-FR", {
    style: "currency",
    currency: "USD",
    currencyDisplay: "narrowSymbol",
  }).format(Number(c) / 100);
export const when = (value) =>
  new Date(value).toLocaleString("fr-FR", {
    day: "2-digit",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  });
export const short = (a) => (a.length > 14 ? a.slice(0, 7) + "…" + a.slice(-5) : a);
export const statuses = {
  QUEUED: "En file de minage",
  MINED: "Réplication en cours",
  CONFIRMED: "Confirmée",
  REJECTED: "Rejetée",
  OPEN: "Ouvert",
  EXECUTED: "Exécuté",
  CANCELLED: "Annulé",
};
export const el = (tag, cls = "", txt = "") => {
  const n = document.createElement(tag);
  if (cls) n.className = cls;
  if (txt) n.textContent = txt;
  return n;
};
const icons = {
  overview: ["M3 3h7v8H3z M14 3h7v5h-7z M3 15h7v6H3z M14 12h7v9h-7z"],
  history: ["M3 12a9 9 0 1 0 2.1-5.8L3 9 M3 4v5h5 M12 7v5l3 2"],
  trade: ["M4 19V5 M4 19h16 M7 15l4-5 4 2 5-7"],
  wallet: ["M4 6h14a2 2 0 0 1 2 2v11H5a2 2 0 0 1-2-2V6l12-3 1 3 M20 11h-5v4h5"],
  bell: ["M5 16h14l-2-3V9a5 5 0 0 0-10 0v4l-2 3z M10 19a2.1 2.1 0 0 0 4 0"],
  send: ["M12 20V4 M6 10l6-6 6 6"],
  receive: ["M12 4v16 M6 14l6 6 6-6"],
  qr: ["M3 3h6v6H3z M15 3h6v6h-6z M3 15h6v6H3z M15 15h2v2h4v4h-6z"],
  close: ["M6 6l12 12 M18 6 6 18"],
  network: ["M8 3h8v5H8z M12 8v4 M5 16v-4h14v4 M2 16h6v5H2z M16 16h6v5h-6z"],
  file: ["M6 3h8l4 4v14H6z M14 3v5h4 M9 12h6 M9 16h6"],
};
export function icon(key) {
  const ns = "http://www.w3.org/2000/svg",
    s = document.createElementNS(ns, "svg");
  s.setAttribute("viewBox", "0 0 24 24");
  s.setAttribute("aria-hidden", "true");
  s.setAttribute("class", "ico");
  for (const d of icons[key] || []) {
    const p = document.createElementNS(ns, "path");
    p.setAttribute("d", d);
    s.append(p);
  }
  return s;
}
export function bootIcons() {
  document.querySelectorAll("[data-icon]").forEach((n) => n.replaceWith(icon(n.dataset.icon)));
}
export function empty(text) {
  return el("p", "empty", text);
}
let toastTimer;
export function toast(text) {
  const n = by("toast");
  n.textContent = text;
  n.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => (n.hidden = true), 5100);
}
export function dialog(title, ...children) {
  by("dialog-title").textContent = title;
  by("dialog-body").replaceChildren(...children);
  if (!by("dialog").open) by("dialog").showModal();
}
export function close() {
  if (by("dialog").open) by("dialog").close();
}
export const button = (label, handler, cls = "neutral") => {
  const b = el("button", cls, label);
  b.type = "button";
  b.addEventListener("click", handler);
  return b;
};
export function field(label, type = "text", props = {}) {
  const wrap = el("label", "", label),
    input = el("input");
  input.type = type;
  input.required = true;
  Object.assign(input, props);
  wrap.append(input);
  return [wrap, input];
}
export function renderRows(target, rows, address) {
  const n = by(target);
  if (!rows.length) {
    n.replaceChildren(empty("Aucune opération sur ce portefeuille."));
    return;
  }
  n.replaceChildren(
    ...rows.map((t) => {
      const incoming = t.recipient === address,
        label =
          t.kind === "BUY"
            ? "Achat de Bitcoin"
            : t.kind === "SELL"
              ? "Vente de Bitcoin"
              : incoming
                ? "Réception BTC"
                : "Envoi BTC";
      const row = el("div", "txrow"),
        sign = el("span", "txicon" + (incoming ? "" : " out"));
      sign.append(icon(incoming ? "receive" : "send"));
      const a = el("div", "txmain"),
        b = el("div", "txamount");
      a.append(
        el("strong", "", label),
        el("small", "", when(t.createdAt) + " · " + short(incoming ? t.sender : t.recipient)),
      );
      b.append(
        el("strong", incoming ? "positive" : "", (incoming ? "+" : "−") + btc(t.sats) + " BTC"),
        el("small", "", statuses[t.status] || t.status),
      );
      row.append(sign, a, b);
      return row;
    }),
  );
}
export function paint(points) {
  const canvas = by("chart"),
    box = canvas.getBoundingClientRect();
  if (box.width < 1) return;
  const d = Math.min(window.devicePixelRatio || 1, 2),
    w = box.width,
    h = box.height;
  canvas.width = Math.round(w * d);
  canvas.height = Math.round(h * d);
  const c = canvas.getContext("2d");
  c.scale(d, d);
  c.clearRect(0, 0, w, h);
  if (!points.length) {
    c.fillStyle = "#a4b1c3";
    c.fillText("En attente d’une cotation", 8, h / 2);
    return;
  }
  const values = points.map((p) => Number(p.priceCents) / 100),
    lo = Math.min(...values),
    hi = Math.max(...values);
  const margin = Math.max((hi - lo) * 0.22, hi * 0.00018, 1),
    min = lo - margin,
    max = hi + margin,
    edge = w - 66;
  const end = points[points.length - 1].time,
    start = points[0].time;
  const pos = (p, i) => [
    6 + (points.length === 1 ? 0.5 : (p.time - start) / Math.max(1, end - start)) * (edge - 10),
    9 + ((max - values[i]) / (max - min)) * (h - 22),
  ];
  c.font = "11px system-ui";
  c.textAlign = "left";
  for (let i = 0; i < 4; i++) {
    const y = 9 + (i * (h - 22)) / 3;
    c.strokeStyle = "#2b3544";
    c.setLineDash([3, 5]);
    c.beginPath();
    c.moveTo(4, y);
    c.lineTo(edge, y);
    c.stroke();
    c.fillStyle = "#acbacb";
    c.fillText(Math.round(max - (i * (max - min)) / 3).toLocaleString("fr-FR"), edge + 6, y + 4);
  }
  c.setLineDash([]);
  const pts = points.map(pos),
    line = () => {
      c.beginPath();
      pts.forEach(([x, y], i) => (i ? c.lineTo(x, y) : c.moveTo(x, y)));
    };
  line();
  c.lineTo(pts[pts.length - 1][0], h - 5);
  c.lineTo(pts[0][0], h - 5);
  c.closePath();
  const grad = c.createLinearGradient(0, 0, 0, h);
  grad.addColorStop(0, "rgba(92,221,168,.26)");
  grad.addColorStop(1, "rgba(92,221,168,0)");
  c.fillStyle = grad;
  c.fill();
  line();
  c.strokeStyle = "#6ce1b2";
  c.lineWidth = 2.6;
  c.lineJoin = "round";
  c.stroke();
  const [x, y] = pts[pts.length - 1];
  c.beginPath();
  c.arc(x, y, 4, 0, Math.PI * 2);
  c.fillStyle = "#8df2ca";
  c.fill();
  canvas.setAttribute(
    "aria-label",
    "Cours BTC en dollars, minimum " + usd(lo * 100) + ", maximum " + usd(hi * 100),
  );
}
export function drawMarket(m) {
  const price = m.quote.priceCents,
    p = m.points,
    src = m.quote.source === "COINGECKO" ? "Cotation CoinGecko" : "Cours simulé";
  by("quote").textContent = usd(price);
  by("trade-price").textContent = usd(price);
  by("trade-source").textContent = src;
  by("chart-source").textContent = src;
  by("chart-time").textContent = when(p[0]?.time || m.quote.time) + " – " + when(m.quote.time);
  const diff = p.length > 1 ? (price / p[0].priceCents - 1) * 100 : null;
  by("variation").textContent =
    diff === null
      ? "Observation initiale"
      : (diff >= 0 ? "+" : "") +
        diff.toLocaleString("fr-FR", { maximumFractionDigits: 2, minimumFractionDigits: 2 }) +
        " %";
  by("variation").className = diff === null ? "muted" : diff >= 0 ? "positive" : "negative";
  paint(p);
}
export function spread(a, b) {
  const r = el("div", "spread");
  r.append(el("span", "", a), el("strong", "", b));
  return r;
}
