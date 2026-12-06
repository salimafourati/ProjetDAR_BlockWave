"""Parcours Chromium contre un serveur de test en mémoire. Aucune donnée de ce module n’est livrée à la gateway."""

import argparse
import asyncio
import base64
import hashlib
import math
import os
from datetime import datetime, timezone
from pathlib import Path

from aiohttp import web
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from playwright.async_api import async_playwright, expect

ROOT = Path(__file__).resolve().parents[2]
PWA = ROOT / "pwa"


class Fixture:
    def __init__(self):
        self.address = None
        self.session = False
        self.sent = None
        self.online = set()
        self.notices = []
        self.ranges = []
        self.port = 0

    async def serve(self, req):
        path = req.path
        if path == "/events":
            sock = web.WebSocketResponse()
            await sock.prepare(req)
            self.online.add(sock)
            try:
                await sock.send_json({"type": "ready"})
                async for _ in sock:
                    pass
            finally:
                self.online.discard(sock)
            return sock
        if not path.startswith("/api/"):
            name = path.strip("/") or "index.html"
            if "/" in name or name not in {
                p.name for p in PWA.iterdir() if p.is_file()
            }:
                raise web.HTTPNotFound()
            return web.FileResponse(PWA / name)
        p = path[4:]
        if req.method in ("POST", "DELETE"):
            assert req.headers.get("X-BlockWave") == "1"
        if p == "/auth/register":
            d = await req.json()
            self.address = hashlib.sha256(d["publicKey"].encode()).hexdigest()[:40]
            self.public = serialization.load_der_public_key(
                base64.b64decode(d["publicKey"])
            )
            self.public.verify(
                base64.b64decode(d["proof"]),
                ("register|" + d["username"] + "|" + d["publicKey"]).encode(),
                ec.ECDSA(hashes.SHA256()),
            )
            return web.json_response({"address": self.address}, status=201)
        if p == "/auth/login" and self.address:
            self.session = True
            return web.json_response({"username": "salima", "address": self.address})
        if not self.session:
            return web.json_response({"error": "Connexion requise."}, status=401)
        address = self.address
        now = int(datetime.now(timezone.utc).timestamp() * 1000)
        if p == "/wallet":
            data = {
                "address": address,
                "sat": 84520000,
                "heldSat": 1500000,
                "cash": 2781525,
                "heldCash": 125325,
            }
        elif p == "/market":
            self.ranges.append(req.query.get("range"))
            points = [
                {
                    "time": now - (71 - i) * 50000,
                    "priceCents": int(
                        6451000
                        + i * 1250
                        + math.sin(i * 0.34) * 19200
                        + math.sin(i * 1.4) * 6600
                    ),
                }
                for i in range(72)
            ]
            data = {"quote": {**points[-1], "source": "SIMULATION"}, "points": points}
        elif p == "/transactions":
            data = [
                {
                    "id": str(i) * 64,
                    "kind": kind,
                    "sender": src,
                    "recipient": to,
                    "sats": sat,
                    "status": status,
                    "createdAt": datetime.fromtimestamp(
                        now / 1000 - i * 4200, timezone.utc
                    ).isoformat(),
                }
                for i, (kind, src, to, sat, status) in enumerate(
                    [
                        ("BUY", "EXCHANGE", address, 4000000, "CONFIRMED"),
                        ("TRANSFER", address, "b" * 40, 1500000, "MINED"),
                        ("TRANSFER", "c" * 40, address, 8700000, "CONFIRMED"),
                    ]
                )
            ]
        elif p == "/network":
            data = {
                "tip": {"height": 48},
                "peers": [
                    {
                        "name": n + ":9001",
                        "height": 48,
                        "seenAt": datetime.now(timezone.utc).isoformat(),
                    }
                    for n in ("node-a", "node-b")
                ],
            }
        elif p == "/orders":
            data = []
        elif p == "/notifications":
            data = self.notices
        elif p == "/risk":
            data = {"score": 17}
        elif p == "/payments":
            wire = (await req.json())["wire"]
            parts = wire.split(";")
            assert len(parts) == 7 and parts[:3] == [address, "b" * 40, "2000001"]
            txid = hashlib.sha256("|".join(parts[:6]).encode()).hexdigest()
            self.public.verify(
                base64.b64decode(parts[6]), txid.encode(), ec.ECDSA(hashes.SHA256())
            )
            self.sent = txid
            data = {"id": txid}
        elif p == "/trades":
            body = await req.json()
            assert (
                body["side"] == "BUY" and body["sats"] == 1000000 and body["requestId"]
            )
            data = {"id": "0" * 64}
        elif p == "/auth/logout":
            self.session = False
            return web.Response(status=204)
        else:
            raise web.HTTPNotFound()
        return web.json_response(data)


async def run(screens, executable):
    fx = Fixture()
    server = web.Application()
    server.router.add_route("*", "/{tail:.*}", fx.serve)
    runner = web.AppRunner(server)
    await runner.setup()
    site = web.TCPSite(runner, "127.0.0.1", 0)
    await site.start()
    port = runner.addresses[0][1]
    try:
        async with async_playwright() as pw:
            browser = await pw.chromium.launch(
                headless=True, executable_path=executable, args=["--no-sandbox"]
            )
            context = await browser.new_context(
                viewport={"width": 1366, "height": 940},
                locale="fr-FR",
                device_scale_factor=1,
            )
            page = await context.new_page()
            errors = []
            page.on("pageerror", lambda e: errors.append(str(e)))
            await page.goto(f"http://127.0.0.1:{port}")
            await page.locator("#auth-switch").click()
            await page.get_by_label("Identifiant").fill("salima")
            await page.get_by_label("Mot de passe", exact=True).fill(
                "Portefeuille de soutenance 2026 !"
            )
            await page.locator("#auth-go").click()
            await expect(page.locator("#balance-btc")).to_have_text("0,8302 BTC")
            await expect(page.locator("#connection")).to_have_text("En direct")
            await page.locator("#toast").wait_for(state="hidden", timeout=9000)
            if screens:
                screens.mkdir(parents=True, exist_ok=True)
                await page.screenshot(path=str(screens / "dashboard-desktop.png"))
            await page.get_by_role("button", name="7 j", exact=True).click()
            await page.wait_for_function(
                "document.querySelector('[data-range=\"7d\"]').getAttribute('aria-pressed')==='true'"
            )
            await page.get_by_role("button", name="Envoyer", exact=True).click()
            await page.get_by_label("Adresse de destination").fill("b" * 40)
            await page.get_by_label("Montant en BTC").fill("0,02000001")
            await page.get_by_role("button", name="Vérifier l’opération").click()
            await page.get_by_role("button", name="Signer et confirmer").click()
            await page.get_by_role("dialog").wait_for(state="hidden")
            assert fx.sent and "7d" in fx.ranges
            await page.locator("#nav [data-tab=trade]").click()
            await page.get_by_role("button", name="Acheter", exact=True).click()
            await page.get_by_label("Montant en BTC").fill("0,01")
            await page.get_by_role("button", name="Vérifier l’opération").click()
            await page.get_by_role("button", name="Confirmer l’ordre").click()
            await page.get_by_role("dialog").wait_for(state="hidden")
            fx.notices = [
                {
                    "id": 10,
                    "createdAt": datetime.now(timezone.utc).isoformat(),
                    "message": "Envoi confirmé · bloc 49",
                    "txId": fx.sent,
                }
            ]
            for sock in fx.online:
                await sock.send_json({"type": "notice", "id": 10})
            await page.locator("#unread").wait_for(state="visible")
            await page.get_by_role("button", name="Notifications", exact=True).click()
            await page.get_by_role("dialog").get_by_text(
                "Envoi confirmé · bloc 49"
            ).wait_for()
            await page.get_by_role("button", name="Fermer").click()
            await page.set_viewport_size({"width": 390, "height": 844})
            await page.locator(".mobile-nav [data-tab=overview]").click()
            await page.locator("#toast").wait_for(state="hidden", timeout=9000)
            for tab in ("overview", "activity", "trade", "wallet"):
                await page.locator(".mobile-nav [data-tab=" + tab + "]").click()
                assert await page.evaluate(
                    "document.documentElement.scrollWidth<=innerWidth"
                ), tab
                if screens and tab == "overview":
                    await page.screenshot(path=str(screens / "dashboard-mobile.png"))
            await page.locator("[data-action=backup]").click()
            await page.evaluate("navigator.serviceWorker.ready")
            keys = await page.evaluate(
                "async()=>{let c=await caches.open('blockwave-shell-v2.0.0');return (await c.keys()).map(r=>new URL(r.url).pathname)}"
            )
            assert "/app.js" in keys and not any(p.startswith("/api") for p in keys)
            await context.set_offline(True)
            await page.reload()
            await page.locator("#auth-form").wait_for()
            assert not errors, errors
            await browser.close()
            print(
                "OK · Chromium : inscription, envoi ECDSA, achat, notification WebSocket, mobile 390 px, cache hors ligne"
            )
    finally:
        await runner.cleanup()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--screens", type=Path)
    parser.add_argument("--chromium", default=os.environ.get("CHROMIUM_PATH"))
    args = parser.parse_args()
    asyncio.run(run(args.screens, args.chromium))
