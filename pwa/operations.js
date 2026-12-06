import {
  by,
  btc,
  usd,
  when,
  short,
  el,
  field,
  dialog,
  close,
  button,
  toast,
  empty,
  spread,
  statuses,
} from "./view.js";
import { unlockVault, signWire, units, addressOf } from "./crypto.js";
export function operations(ctx) {
  const { state, api, refresh, keyName } = ctx;
  const showError = (node, e) => {
    node.textContent = e.message;
    node.className = "error-text";
  };
  function showReceive() {
    const img = el("img", "qr");
    img.src = "/api/wallet/qr.png";
    img.alt = "QR Code de votre adresse BlockWave";
    dialog(
      "Recevoir des BTC",
      img,
      el("p", "address", state.wallet.address),
      button("Copier l’adresse", copy, "primary"),
    );
  }
  async function copy() {
    try {
      await navigator.clipboard.writeText(state.wallet.address);
      toast("Adresse copiée.");
    } catch {
      toast("Sélectionnez l’adresse pour la copier.");
    }
  }
  function download(content, name, type) {
    const a = el("a");
    const url = URL.createObjectURL(new Blob([content], { type }));
    a.href = url;
    a.download = name;
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1500);
  }
  function backup() {
    const vault = localStorage.getItem(keyName());
    if (!vault) {
      toast("Aucun coffre sur cet appareil.");
      return;
    }
    download(vault, state.user + ".bw", "text/plain");
    toast("Coffre chiffré exporté.");
  }
  function unlock(imported = null) {
    const file = imported || localStorage.getItem(keyName());
    if (!file) {
      dialog(
        "Clé de signature",
        el("p", "explain", "Importez le coffre .bw exporté depuis votre autre appareil."),
        button("Importer un coffre", () => by("vault-file").click(), "primary"),
      );
      return;
    }
    const f = el("form", "form-stack"),
      [l, p] = field("Mot de passe du coffre", "password", { autocomplete: "current-password" }),
      err = el("p"),
      go = el("button", "primary", "Déverrouiller");
    f.append(l, err, go);
    dialog(imported ? "Importer le coffre" : "Déverrouiller la clé", f);
    f.onsubmit = async (e) => {
      e.preventDefault();
      go.disabled = true;
      try {
        const keys = await unlockVault(file, p.value);
        if (keys.address !== state.wallet.address)
          throw Error("Ce coffre appartient à une autre adresse.");
        if (imported) localStorage.setItem(keyName(), file.trim());
        state.keys = keys;
        close();
        toast("Clé de signature disponible.");
        await refresh();
      } catch (ex) {
        showError(err, ex);
      } finally {
        go.disabled = false;
      }
    };
  }
  by("vault-file").onchange = async (e) => {
    const file = e.target.files[0];
    e.target.value = "";
    if (!file) return;
    if (file.size > 4096) {
      toast("Le fichier dépasse la taille d’un coffre BW1.");
      return;
    }
    unlock(await file.text());
  };
  function enterOperation(mode) {
    const wallet = state.wallet,
      signed = mode === "send" || mode === "sell";
    if (signed && !state.keys) {
      unlock();
      return;
    }
    const f = el("form", "form-stack"),
      status = el("p");
    const [amountLabel, amount] = field("Montant en BTC", "text", {
      inputMode: "decimal",
      placeholder: "0,01000000",
    });
    const [toLabel, to] = field("Adresse de destination", "text", {
      minLength: 40,
      maxLength: 40,
      pattern: "[0-9a-fA-F]{40}",
      placeholder: "40 caractères hexadécimaux",
    });
    const [priceLabel, price] = field("Cours limite en USD par BTC", "text", {
      inputMode: "decimal",
      placeholder: "Ex. 60 000",
    });
    const title = {
      send: "Envoyer des BTC",
      sell: "Vendre des BTC",
      buy: "Acheter des BTC",
      limit: "Achat à cours limité",
    }[mode];
    if (mode === "send") f.append(toLabel);
    f.append(amountLabel);
    if (mode === "limit") f.append(priceLabel);
    f.append(
      el(
        "p",
        "",
        signed
          ? "Disponible : " + btc(wallet.sat - wallet.heldSat) + " BTC"
          : "Disponible : " + usd(wallet.cash - wallet.heldCash),
      ),
    );
    const go = el("button", "primary", "Vérifier l’opération");
    f.append(status, go);
    dialog(title, f);
    f.onsubmit = async (e) => {
      e.preventDefault();
      go.disabled = true;
      try {
        const sats = units(amount.value, 8),
          limitCents = mode === "limit" ? units(price.value, 2) : 0;
        const recipient =
          mode === "send"
            ? to.value.trim().toLowerCase()
            : mode === "sell"
              ? "EXCHANGE"
              : wallet.address;
        if (mode === "send" && recipient === wallet.address)
          throw Error("Sélectionnez une autre adresse.");
        const side =
          mode === "send"
            ? "TRANSFER"
            : mode === "sell"
              ? "SELL"
              : mode === "limit"
                ? "LIMIT_BUY"
                : "BUY";
        // Une requête ambiguë conserve exactement le même ordre ou la même signature au prochain essai.
        const fingerprint = [wallet.address, side, sats, recipient, limitCents].join("|");
        const prev = JSON.parse(sessionStorage.getItem("bw.retry") || "null");
        let body = prev?.fingerprint === fingerprint ? prev.body : null;
        const quote = limitCents || state.market.quote.priceCents;
        const hint = await api("/risk", "POST", {
          sats,
          kind: side === "LIMIT_BUY" ? "BUY" : side,
        });
        if (!body) {
          const wire = signed ? await signWire(state.keys, recipient, sats) : null;
          body =
            mode === "send"
              ? { wire }
              : { side, sats, limitCents, requestId: crypto.randomUUID(), wire };
        }
        const check = el("div", "form-stack"),
          info = el(
            "p",
            "",
            signed && mode === "send"
              ? "Adresse : " + recipient
              : "Montant estimé : " + usd((sats / 1e8) * quote),
          );
        const commit = button(
          signed ? "Signer et confirmer" : "Confirmer l’ordre",
          async () => {
            commit.disabled = true;
            back.disabled = true;
            try {
              sessionStorage.setItem("bw.retry", JSON.stringify({ fingerprint, body }));
              const result = await api(mode === "send" ? "/payments" : "/trades", "POST", body);
              sessionStorage.removeItem("bw.retry");
              close();
              toast(
                (mode === "limit" ? "Ordre enregistré · " : "En file de minage · ") +
                  short(result.id),
              );
              await refresh();
            } catch (ex) {
              if (ex.code >= 400 && ex.code < 500) sessionStorage.removeItem("bw.retry");
              showError(msg, ex);
            } finally {
              commit.disabled = false;
              back.disabled = false;
            }
          },
          "primary",
        );
        const back = button("Revenir à la saisie", () => dialog(title, f)),
          msg = el("p");
        check.append(
          spread("Montant", btc(sats) + " BTC"),
          info,
          spread("Exposition indicative", hint.score + " / 100"),
          msg,
          commit,
          back,
        );
        dialog("Vérifier l’opération", check);
      } catch (ex) {
        showError(status, ex);
      } finally {
        go.disabled = false;
      }
    };
  }
  async function notices() {
    const rows = await api("/notifications");
    const area = el("div");
    if (!rows.length) area.append(empty("Les confirmations après réplication apparaîtront ici."));
    for (const n of rows) {
      const line = el("div", "txrow"),
        body = el("div", "txmain");
      body.append(
        el("strong", "", n.message),
        el("small", "", when(n.createdAt) + " · " + short(n.txId)),
      );
      line.append(body);
      area.append(line);
    }
    const max = rows.reduce((m, x) => Math.max(m, x.id), 0);
    localStorage.setItem("bw.read." + state.wallet.address, String(max));
    by("unread").hidden = true;
    dialog("Notifications", area);
  }
  function report() {
    const today = new Date(),
      start = new Date(today);
    start.setUTCDate(start.getUTCDate() - 7);
    const form = el("form", "form-stack"),
      [a, from] = field("Première date UTC", "date", { value: start.toISOString().slice(0, 10) }),
      [b, to] = field("Dernière date UTC", "date", { value: today.toISOString().slice(0, 10) }),
      msg = el("p"),
      go = el("button", "primary", "Télécharger le rapport XML");
    form.append(a, b, msg, go);
    dialog("Rapport de portefeuille", form);
    form.onsubmit = async (e) => {
      e.preventDefault();
      go.disabled = true;
      try {
        if (from.value > to.value) throw Error("Vérifiez les dates.");
        const text = await api(
          "/reports/wallet?from=" + from.value + "&to=" + to.value,
          "GET",
          null,
          true,
        );
        download(text, "blockwave-rapport.xml", "text/xml");
        close();
      } catch (ex) {
        showError(msg, ex);
      } finally {
        go.disabled = false;
      }
    };
  }
  function orders(rows) {
    const dest = by("orders");
    if (!rows.length) {
      dest.replaceChildren(empty("Aucun ordre limite."));
      return;
    }
    dest.replaceChildren(
      ...rows.map((o) => {
        const r = el("div", "txrow"),
          a = el("div", "txmain");
        a.append(
          el("strong", "", btc(o.sats) + " BTC"),
          el("small", "", "Limite " + usd(o.limitCents) + " · " + when(o.createdAt)),
        );
        r.append(a, el("span", "pill", statuses[o.status]));
        if (o.status === "OPEN") {
          r.append(
            button(
              "Annuler",
              () => {
                const confirm = button(
                  "Annuler l’ordre",
                  async () => {
                    confirm.disabled = true;
                    try {
                      await api("/orders/" + encodeURIComponent(o.id), "DELETE");
                      close();
                      toast("Ordre annulé.");
                      await refresh();
                    } catch (ex) {
                      toast(ex.message);
                      confirm.disabled = false;
                    }
                  },
                  "danger",
                );
                dialog(
                  "Annuler cet ordre ?",
                  el("p", "explain", btc(o.sats) + " BTC à " + usd(o.limitCents)),
                  confirm,
                );
              },
              "neutral slim",
            ),
          );
        }
        return r;
      }),
    );
  }
  function account() {
    dialog(
      "Mon compte",
      el("p", "explain", state.user + " · réseau privé"),
      button("Se déconnecter", ctx.logout, "neutral"),
    );
  }
  const map = {
    receive: showReceive,
    copy,
    backup,
    unlock: () => unlock(),
    import: () => by("vault-file").click(),
    report,
    notices,
    account,
    close,
  };
  return {
    orders,
    act: async (key) => {
      if (["send", "buy", "sell", "limit"].includes(key)) enterOperation(key);
      else if (map[key]) await map[key]();
    },
  };
}
