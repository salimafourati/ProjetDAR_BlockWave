import assert from "node:assert/strict";
import { readFile, writeFile } from "node:fs/promises";
import { join } from "node:path";
import { newVault, unlockVault, signWire, units, b64 } from "../pwa/crypto.js";
const [mode, dir] = process.argv.slice(2),
  pass = "Coffre de démonstration 21!";
const path = (n) => join(dir, n);
if (mode === "create") {
  const safe = await newVault(pass),
    keys = await unlockVault(safe, pass);
  await assert.rejects(unlockVault(safe, "mauvais"));
  assert.equal(units("0,02000001", 8), 2000001);
  assert.throws(() => units("0.000000001", 8));
  await writeFile(path("web.bw"), safe);
  await writeFile(path("web.wire"), await signWire(keys, "b".repeat(40), 2000001));
} else {
  const keys = await unlockVault(await readFile(path("java.bw"), "utf8"), pass);
  assert.equal(keys.address, await readFile(path("java.address"), "utf8"));
  console.log("OK · coffres BW1 Java et Web Crypto dans les deux sens");
}
