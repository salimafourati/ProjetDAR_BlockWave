const enc = new TextEncoder();
export const b64 = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)));
const un64 = (s) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const hex = (bytes) =>
  Array.from(new Uint8Array(bytes), (b) => b.toString(16).padStart(2, "0")).join("");
const digest = async (text) => hex(await crypto.subtle.digest("SHA-256", enc.encode(text)));
export const addressOf = async (pub) => (await digest(pub)).slice(0, 40);
const ec = { name: "ECDSA", namedCurve: "P-256" };
async function aes(pass, salt) {
  const base = await crypto.subtle.importKey("raw", enc.encode(pass), "PBKDF2", false, [
    "deriveKey",
  ]);
  return crypto.subtle.deriveKey(
    { name: "PBKDF2", hash: "SHA-256", iterations: 600000, salt },
    base,
    { name: "AES-GCM", length: 256 },
    false,
    ["encrypt", "decrypt"],
  );
}
export async function newVault(pass) {
  const pair = await crypto.subtle.generateKey(ec, true, ["sign", "verify"]);
  const pub = b64(await crypto.subtle.exportKey("spki", pair.publicKey));
  const salt = crypto.getRandomValues(new Uint8Array(16)),
    iv = crypto.getRandomValues(new Uint8Array(12));
  const raw = new Uint8Array(await crypto.subtle.exportKey("pkcs8", pair.privateKey));
  try {
    const encrypted = await crypto.subtle.encrypt(
      { name: "AES-GCM", iv, additionalData: enc.encode("BlockWave|" + pub) },
      await aes(pass, salt),
      raw,
    );
    return ["BW1", pub, b64(salt), b64(iv), b64(encrypted)].join(".");
  } finally {
    raw.fill(0);
  }
}
export async function unlockVault(file, pass) {
  if (!file || file.length > 4096) throw Error("Coffre BW1 invalide.");
  const parts = file.trim().split(".");
  if (parts.length !== 5 || parts[0] !== "BW1") throw Error("Format de coffre invalide.");
  const [, pub, salt, iv, encrypted] = parts;
  try {
    const raw = new Uint8Array(
      await crypto.subtle.decrypt(
        { name: "AES-GCM", iv: un64(iv), additionalData: enc.encode("BlockWave|" + pub) },
        await aes(pass, un64(salt)),
        un64(encrypted),
      ),
    );
    try {
      const key = await crypto.subtle.importKey("pkcs8", raw, ec, false, ["sign"]);
      const pk = await crypto.subtle.importKey("spki", un64(pub), ec, false, ["verify"]);
      const check = enc.encode("vault");
      const sig = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, key, check);
      if (!(await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, pk, sig, check)))
        throw Error();
      return { pub, key, address: await addressOf(pub) };
    } finally {
      raw.fill(0);
    }
  } catch {
    throw Error("Mot de passe incorrect ou coffre endommagé.");
  }
}
function integer(a) {
  let i = 0;
  while (i < a.length - 1 && a[i] === 0) i++;
  const bytes = [...a.slice(i)];
  if (bytes[0] >= 128) bytes.unshift(0);
  return [2, bytes.length, ...bytes];
}
export async function signText(keys, text) {
  const raw = new Uint8Array(
    await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, keys.key, enc.encode(text)),
  );
  if (raw.length !== 64) throw Error("Format de signature inconnu.");
  const data = [...integer(raw.slice(0, 32)), ...integer(raw.slice(32))];
  return b64(Uint8Array.from([48, data.length, ...data]));
}
export async function signWire(keys, recipient, sats) {
  const seed = crypto.getRandomValues(new Uint8Array(8));
  const nonce = new DataView(seed.buffer).getBigInt64(0).toString();
  const fields = [keys.address, recipient, String(sats), String(Date.now()), nonce, keys.pub];
  const id = await digest(fields.join("|"));
  return [...fields, await signText(keys, id)].join(";");
}
export function units(raw, digits) {
  const s = String(raw).trim().replace(",", ".");
  if (!new RegExp("^\\d+(?:\\.\\d{1," + digits + "})?$").test(s))
    throw Error("Montant ou précision invalide.");
  const [a, b = ""] = s.split(".");
  const n = BigInt(a + b.padEnd(digits, "0"));
  if (n <= 0n || n > 2100000000000000n)
    throw Error("Le montant doit être positif et dans les limites du réseau.");
  return Number(n);
}
