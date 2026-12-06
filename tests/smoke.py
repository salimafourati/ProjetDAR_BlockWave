"""Recette de la pile réelle. Deux portefeuilles éphémères de démonstration y sont créés."""

import argparse
import asyncio
import base64
import hashlib
import os
import secrets
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

from aiohttp import ClientSession, ClientTimeout, CookieJar
from cryptography.hazmat.primitives import serialization, hashes
from cryptography.hazmat.primitives.asymmetric import ec

ROOT = Path(__file__).resolve().parents[1]


class User:
    def __init__(self, base, session):
        self.base, self.http = base.rstrip("/"), session
        self.name = "test_" + secrets.token_hex(5)
        self.password = secrets.token_urlsafe(21)
        self.key = ec.generate_private_key(ec.SECP256R1())
        der = self.key.public_key().public_bytes(
            serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo
        )
        self.public = base64.b64encode(der).decode()
        self.address = hashlib.sha256(self.public.encode()).hexdigest()[:40]

    def sign(self, text):
        return base64.b64encode(
            self.key.sign(text.encode(), ec.ECDSA(hashes.SHA256()))
        ).decode()

    def wire(self, to, amount):
        fields = [
            self.address,
            to,
            str(amount),
            str(int(time.time() * 1000)),
            str(secrets.randbits(62)),
            self.public,
        ]
        return ";".join(
            fields + [self.sign(hashlib.sha256("|".join(fields).encode()).hexdigest())]
        )

    async def call(self, path, method="GET", data=None, status=200):
        async with self.http.request(
            method, self.base + "/api" + path, json=data, headers={"X-BlockWave": "1"}
        ) as resp:
            text = await resp.text()
            assert resp.status == status, (path, resp.status, text[:250])
            if not text:
                return None
            return await resp.json() if "json" in resp.content_type else text

    async def register(self):
        login = {"username": self.name, "password": self.password}
        reg = await self.call(
            "/auth/register",
            "POST",
            {
                **login,
                "publicKey": self.public,
                "proof": self.sign("register|" + self.name + "|" + self.public),
            },
            201,
        )
        assert reg["address"] == self.address
        assert (await self.call("/auth/login", "POST", login))[
            "address"
        ] == self.address

    async def state(self, tx, status):
        for _ in range(140):
            row = next(
                (x for x in await self.call("/transactions") if x["id"] == tx), None
            )
            if row and row["status"] == status:
                return row
            await asyncio.sleep(0.5)
        raise AssertionError("Délai dépassé pour " + tx + " → " + status)


async def main(base, pause):
    timeout = ClientTimeout(total=15)
    async with ClientSession(
        cookie_jar=CookieJar(unsafe=True), timeout=timeout
    ) as first, ClientSession(
        cookie_jar=CookieJar(unsafe=True), timeout=timeout
    ) as second:
        a, b = User(base, first), User(base, second)
        await a.call("/wallet", status=401)
        await a.register()
        await b.register()
        assert (await a.call("/wallet"))["cash"] == 10_000_000
        price = (await a.call("/market?range=1h"))["quote"]["priceCents"]
        assert price > 0
        async with first.get(base + "/api/wallet/qr.png") as qr:
            assert qr.status == 200 and (await qr.read()).startswith(b"\x89PNG")
        report_day = datetime.now(timezone.utc).date().isoformat()
        risk = await a.call("/risk", "POST", {"sats": 3000000, "kind": "BUY"})
        assert 0 <= risk["score"] <= 100
        buy = {
            "side": "BUY",
            "sats": 3000000,
            "limitCents": 0,
            "requestId": str(uuid.uuid4()),
        }
        paid = (await a.call("/trades", "POST", buy, 202))["id"]
        assert (await a.call("/trades", "POST", buy, 202))["id"] == paid
        await a.state(paid, "CONFIRMED")
        assert (await a.call("/wallet"))["sat"] == 3000000
        print(
            "OK · authentification, QR, risque IIOP, achat et rejeu idempotent",
            flush=True,
        )
        ws = await second.ws_connect(
            base.replace("http", "ws", 1) + "/events", origin=base
        )
        try:
            assert (await ws.receive_json(timeout=10))["type"] == "ready"
            try:
                if pause:
                    subprocess.run(
                        ["docker", "compose", "stop", "node-b"], cwd=ROOT, check=True
                    )
                wire = a.wire(b.address, 1000000)
                tx = (await a.call("/payments", "POST", {"wire": wire}, 202))["id"]
                assert (await a.call("/payments", "POST", {"wire": wire}, 202))[
                    "id"
                ] == tx
                if pause:
                    await a.state(tx, "MINED")
                    await asyncio.sleep(2)
                    assert (await a.call("/wallet"))["heldSat"] == 1000000
                    assert (await b.call("/wallet"))["sat"] == 0
                    assert not any(
                        x["txId"] == tx for x in await b.call("/notifications")
                    )
            finally:
                if pause:
                    subprocess.run(
                        ["docker", "compose", "start", "node-b"], cwd=ROOT, check=True
                    )
            row = await a.state(tx, "CONFIRMED")
            assert (await b.call("/wallet"))["sat"] == 1000000
            assert (await a.call("/wallet"))["heldSat"] == 0
            net = await a.call("/network")
            assert len(net["peers"]) == 2 and all(
                p["height"] >= row["height"] for p in net["peers"]
            )
            async with asyncio.timeout(22):
                while True:
                    event = await ws.receive_json()
                    if event["type"] == "notice" and any(
                        n["id"] == event["id"] and n["txId"] == tx
                        for n in await b.call("/notifications")
                    ):
                        break
            assert paid not in {x["id"] for x in await b.call("/transactions")}
        finally:
            await ws.close()
        report = await b.call(
            "/reports/wallet?from=" + report_day + "&to=" + report_day
        )
        xml = ET.fromstring(report)
        ns = "{urn:tn:fss:blockwave:reporting:v1}"
        assert (
            xml.findtext(".//" + ns + "wallet") == b.address
            and int(xml.findtext(".//" + ns + "receivedSats")) == 1000000
        )
        print(
            "OK · transfert signé, deux accusés TCP, notification privée et rapport SOAP",
            flush=True,
        )
        sell = {
            "side": "SELL",
            "sats": 100000,
            "limitCents": 0,
            "wire": b.wire("EXCHANGE", 100000)
        }
        sale = (await b.call("/trades", "POST", sell, 202))["id"]
        await b.state(sale, "CONFIRMED")
        assert (await b.call("/wallet"))["cash"] > 10000000
        limit = {
            "side": "LIMIT_BUY",
            "sats": 100000,
            "limitCents": max(2000, price // 10),
            "requestId": str(uuid.uuid4()),
        }
        oid = (await a.call("/trades", "POST", limit, 202))["id"]
        assert (await a.call("/wallet"))["heldCash"] > 0
        await a.call("/orders/" + oid, "DELETE", status=204)
        assert (await a.call("/wallet"))["heldCash"] == 0
        matched = {**limit, "requestId": str(uuid.uuid4()), "limitCents": price * 2}
        oid = (await a.call("/trades", "POST", matched, 202))["id"]
        async with asyncio.timeout(40):
            while True:
                order = next(x for x in await a.call("/orders") if x["id"] == oid)
                if order["status"] == "EXECUTED":
                    break
                await asyncio.sleep(0.5)
        await a.state(order["txId"], "CONFIRMED")
        await b.call("/auth/logout", "POST", status=204)
        await b.call("/wallet", status=401)
        print(
            "OK · vente, réservation, annulation, exécution limite et révocation de session",
            flush=True,
        )


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--base", default="http://localhost:8080")
    p.add_argument(
        "--pause-node",
        action="store_true",
        help="Arrête temporairement node-b puis le redémarre pour vérifier la barrière de confirmation.",
    )
    opt = p.parse_args()
    asyncio.run(main(opt.base.rstrip("/"), opt.pause_node))
