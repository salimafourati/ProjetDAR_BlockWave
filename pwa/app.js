import {
  by,
  btc,
  usd,
  when,
  spread,
  bootIcons,
  close,
  toast,
  renderRows,
  drawMarket,
  paint,
} from "./view.js";
import { newVault, unlockVault, signText } from "./crypto.js";
import { operations } from "./operations.js";

const state = { user: null, keys: null, wallet: null, market: null, range: "1h", offset: 0 };
const pages = {
  overview: "Vue d’ensemble",
  activity: "Activité",
  trade: "Trading",
  wallet: "Portefeuille",
};
let register = false,
  epoch = 0,
  refreshing = false,
  refreshAgain = false,
  socket,
  retry,
  timer,
  wait = 1000,
  lastNotice = 0;
const keyName = () => "bw.vault." + state.user;
function banner(message = "") {
  by("global-error").textContent = message;
  by("global-error").hidden = !message;
}
function connection(message, live = false) {
  by("connection").textContent = message;
  by("connection").classList.toggle("live", live);
}
async function api(path, method = "GET", body = null, xml = false) {
  let res;
  try {
    res = await fetch("/api" + path, {
      method,
      credentials: "same-origin",
      cache: "no-store",
      headers: { "X-BlockWave": "1", ...(body ? { "Content-Type": "application/json" } : {}) },
      body: body ? JSON.stringify(body) : undefined,
    });
  } catch {
    throw Error("Serveur inaccessible. Vérifiez la connexion au réseau.");
  }
  if (!res.ok) {
    const detail = await res.json().catch(() => ({}));
    const err = Error(detail.error || detail.message || "Réponse du serveur " + res.status);
    err.code = res.status;
    if (res.status === 401 && state.user && !path.startsWith("/auth")) {
      leave();
      by("auth-state").textContent = "Votre session a expiré. Reconnectez-vous.";
    }
    throw err;
  }
  if (res.status === 204) return null;
  return xml ? res.text() : res.json();
}
async function logout() {
  try {
    await api("/auth/logout", "POST");
    leave();
  } catch (e) {
    toast(e.message);
  }
}
const ops = operations({ state, api, refresh, keyName, logout });
function clearWalletDisplay() {
  for (const id of [
    "balance-btc",
    "balance-usd",
    "cash",
    "held",
    "held-usd",
    "quote",
    "variation",
    "trade-price",
    "trade-source",
    "chart-source",
    "chart-time",
    "address",
    "key-status",
  ])
    by(id).textContent = "—";
  for (const id of ["recent", "history", "orders", "network"]) by(id).replaceChildren();
  by("unread").hidden = true;
  by("toast").hidden = true;
  paint([]);
}
function leave() {
  epoch++;
  clearTimeout(retry);
  clearInterval(timer);
  if (socket) {
    socket.onclose = null;
    socket.close();
    socket = null;
  }
  Object.assign(state, { user: null, keys: null, wallet: null, market: null, offset: 0 });
  sessionStorage.removeItem("bw.retry");
  sessionStorage.removeItem("bw.user");
  sessionStorage.removeItem("bw.address");
  clearWalletDisplay();
  close();
  by("auth").hidden = false;
  by("shell").hidden = true;
  by("password").value = "";
  setMode(false);
  by("username").focus();
}
function setMode(create) {
  register = create;
  by("auth-title").textContent = create ? "Créer un portefeuille" : "Connexion";
  by("auth-desc").textContent = create
    ? "Choisissez un identifiant et un mot de passe de 12 caractères minimum."
    : "Accédez à votre portefeuille BlockWave.";
  by("auth-switch").textContent = create ? "J’ai déjà un compte" : "Créer un portefeuille";
  by("auth-go").textContent = create ? "Créer mon portefeuille" : "Se connecter";
  by("password").minLength = create ? 12 : 1;
  by("password").autocomplete = create ? "new-password" : "current-password";
  by("auth-state").textContent = "";
}
function route() {
  const tab = Object.hasOwn(pages, location.hash.slice(1)) ? location.hash.slice(1) : "overview";
  for (const [id, title] of Object.entries(pages)) {
    by(id).hidden = id !== tab;
    if (id === tab) {
      by("page-title").textContent = title;
      by("crumb").textContent = "Mon espace / " + title;
    }
  }
  document.querySelectorAll("[data-tab]").forEach((n) => {
    if (n.dataset.tab === tab) n.setAttribute("aria-current", "page");
    else n.removeAttribute("aria-current");
  });
  if (tab === "overview" && state.market)
    requestAnimationFrame(() => paint(state.market?.points || []));
}
function present(w, m, history, recent, orders, net, notices) {
  if (w.address !== state.wallet.address) {
    leave();
    by("auth-state").textContent = "Le compte actif a changé. Reconnectez-vous.";
    return;
  }
  state.wallet = w;
  state.market = m;
  by("balance-btc").textContent = btc(w.sat - w.heldSat) + " BTC";
  by("balance-usd").textContent =
    "≈ " + usd(((w.sat - w.heldSat) / 1e8) * m.quote.priceCents) + " disponibles";
  by("cash").textContent = usd(w.cash - w.heldCash);
  by("held").textContent = btc(w.heldSat) + " BTC";
  by("held-usd").textContent = usd(w.heldCash);
  by("address").textContent = w.address;
  by("key-status").textContent = state.keys
    ? "Clé déverrouillée sur cet appareil."
    : localStorage.getItem(keyName())
      ? "Coffre local verrouillé."
      : "Importez votre coffre pour signer sur cet appareil.";
  drawMarket(m);
  renderRows("recent", recent.slice(0, 4), w.address);
  renderRows("history", history.slice(0, 20), w.address);
  ops.orders(orders);
  by("prev").disabled = state.offset === 0;
  by("next").disabled = history.length <= 20;
  by("page-no").textContent = "Page " + (1 + state.offset / 20);
  by("network").replaceChildren(
    spread("Bloc canonique", "#" + net.tip.height),
    ...net.peers.map((p) =>
      spread(
        p.name,
        p.seenAt ? "Bloc " + p.height + " · " + when(p.seenAt) : "En attente du premier accusé",
      ),
    ),
  );
  const newest = notices.reduce((v, n) => Math.max(v, n.id), 0);
  by("unread").hidden = newest <= Number(localStorage.getItem("bw.read." + w.address) || 0);
  if (lastNotice && newest > lastNotice && notices[0]) toast(notices[0].message);
  lastNotice = Math.max(lastNotice, newest);
  banner();
}
let updatingQuote = false;
async function quoteUpdate() {
  if (!state.market || updatingQuote || !state.user) return;
  updatingQuote = true;
  const stamp = epoch,
    range = state.range;
  try {
    const market = await api("/market?range=" + range);
    if (state.user && stamp === epoch && range === state.range) {
      state.market = market;
      drawMarket(market);
      by("balance-usd").textContent =
        "≈ " +
        usd(((state.wallet.sat - state.wallet.heldSat) / 1e8) * market.quote.priceCents) +
        " disponibles";
    }
  } catch (e) {
    if (state.user && stamp === epoch) banner(e.message);
  } finally {
    updatingQuote = false;
  }
}
async function refresh() {
  if (!state.user) return;
  if (refreshing) {
    refreshAgain = true;
    return;
  }
  refreshing = true;
  const stamp = epoch,
    range = state.range,
    offset = state.offset;
  try {
    const hist = api("/transactions?offset=" + offset + "&limit=21");
    const data = await Promise.all([
      api("/wallet"),
      api("/market?range=" + range),
      hist,
      offset ? api("/transactions?limit=4") : hist,
      api("/orders"),
      api("/network"),
      api("/notifications"),
    ]);
    if (stamp === epoch && range === state.range && offset === state.offset) present(...data);
  } catch (e) {
    if (stamp === epoch && state.user) banner(e.message);
  } finally {
    refreshing = false;
    if (refreshAgain) {
      refreshAgain = false;
      refresh();
    }
  }
}
function connect() {
  if (!state.user || !navigator.onLine) return;
  const stamp = epoch;
  socket = new WebSocket(
    (location.protocol === "https:" ? "wss://" : "ws://") + location.host + "/events",
  );
  socket.onopen = () => {
    if (stamp === epoch) {
      connection("En direct", true);
      wait = 1000;
      refresh();
    }
  };
  socket.onmessage = (e) => {
    if (stamp !== epoch) return;
    try {
      const msg = JSON.parse(e.data);
      if (msg.type === "notice") {
        if (msg.id > lastNotice) toast("Nouvelle confirmation sur votre portefeuille.");
        refresh();
      }
      if (msg.type === "price") quoteUpdate();
    } catch {}
  };
  socket.onclose = () => {
    if (stamp !== epoch) return;
    connection(navigator.onLine ? "Reconnexion…" : "Hors ligne");
    clearTimeout(retry);
    retry = setTimeout(connect, wait);
    wait = Math.min(wait * 2, 30000);
  };
}
async function enter(user, wallet, keys) {
  epoch++;
  state.user = user;
  state.keys = keys;
  state.wallet = wallet;
  state.offset = 0;
  lastNotice = 0;
  wait = 1000;
  clearWalletDisplay();
  sessionStorage.setItem("bw.user", user);
  sessionStorage.setItem("bw.address", wallet.address);
  by("identity").textContent = user;
  by("initial").textContent = user.slice(0, 1).toUpperCase();
  by("auth").hidden = true;
  by("shell").hidden = false;
  by("today").textContent = new Date().toLocaleDateString("fr-FR", {
    weekday: "long",
    day: "numeric",
    month: "long",
    year: "numeric",
  });
  by("password").value = "";
  setMode(false);
  banner();
  connection("Connexion…");
  route();
  await refresh();
  if (!state.user) return;
  connect();
  timer = setInterval(refresh, 15000);
}
by("auth-switch").onclick = () => setMode(!register);
by("auth-form").onsubmit = async (event) => {
  event.preventDefault();
  const user = by("username").value.trim().toLowerCase(),
    pass = by("password").value,
    create = register;
  by("auth-go").disabled = by("auth-switch").disabled = true;
  by("auth-state").textContent = create ? "Création du coffre…" : "Connexion…";
  try {
    if (!crypto.subtle)
      throw Error("Ouvrez BlockWave en HTTPS ou sur localhost pour accéder au coffre.");
    const storage = "bw.vault." + user;
    let vault = localStorage.getItem(storage),
      keys = null;
    if (create) {
      if (!/^[a-z0-9_-]{3,40}$/.test(user))
        throw Error("Utilisez 3 à 40 lettres minuscules, chiffres, tirets ou soulignés.");
      if (!vault) {
        vault = await newVault(pass);
        localStorage.setItem(storage, vault);
      }
      keys = await unlockVault(vault, pass);
      await api("/auth/register", "POST", {
        username: user,
        password: pass,
        publicKey: keys.pub,
        proof: await signText(keys, "register|" + user + "|" + keys.pub),
      });
    }
    const session = await api("/auth/login", "POST", { username: user, password: pass });
    if (!keys && vault) {
      try {
        keys = await unlockVault(vault, pass);
      } catch {}
    }
    if (keys?.address !== session.address) keys = null;
    await enter(session.username, { address: session.address }, keys);
    if (create) toast("Portefeuille créé. Exportez le coffre depuis Portefeuille.");
  } catch (e) {
    by("auth-state").textContent = e.message;
  } finally {
    by("auth-go").disabled = by("auth-switch").disabled = false;
  }
};
document.addEventListener("click", async (e) => {
  const btn = e.target.closest("[data-action],[data-range]");
  if (!btn) return;
  if (btn.dataset.range) {
    state.range = btn.dataset.range;
    document
      .querySelectorAll("[data-range]")
      .forEach((b) => b.setAttribute("aria-pressed", String(b === btn)));
    await refresh();
  }
  if (btn.dataset.action) {
    if (!state.market && ["buy", "sell", "send", "limit"].includes(btn.dataset.action)) {
      toast("En attente des données du portefeuille.");
      return;
    }
    try {
      await ops.act(btn.dataset.action);
    } catch (err) {
      toast(err.message);
    }
  }
});
by("prev").onclick = () => {
  state.offset = Math.max(0, state.offset - 20);
  refresh();
};
by("next").onclick = () => {
  state.offset += 20;
  refresh();
};
addEventListener("hashchange", route);
addEventListener("online", () => {
  if (state.user) {
    refresh();
    if (!socket || socket.readyState === WebSocket.CLOSED) {
      clearTimeout(retry);
      connect();
    }
  }
});
addEventListener("offline", () => {
  connection("Hors ligne");
  banner("Connexion interrompue. Les opérations nécessitent le serveur.");
});
new ResizeObserver(() => {
  if (state.market) paint(state.market.points);
}).observe(by("chart"));
bootIcons();
if ("serviceWorker" in navigator) navigator.serviceWorker.register("/sw.js").catch(() => {});
const previous = sessionStorage.getItem("bw.user");
if (previous) {
  by("username").value = previous;
  api("/wallet")
    .then((w) => {
      if (w.address === sessionStorage.getItem("bw.address")) return enter(previous, w, null);
    })
    .catch(() => {});
}
