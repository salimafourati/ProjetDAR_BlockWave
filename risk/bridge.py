"""Adaptateur interne HTTP vers IIOP. Le seul calcul se trouve dans le servant."""

import os
import sys
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlsplit, parse_qs
import omniORB
from omniORB import CORBA
import BlockWave


class Handler(BaseHTTPRequestHandler):
    def reply(self, status, body):
        data = body.encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "text/plain; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        route = urlsplit(self.path)
        if route.path not in ("/risk", "/health"):
            return self.reply(404, "absent")
        try:
            values = parse_qs(route.query)
            bps = 0 if route.path == "/health" else int(values["bps"][0])
            flag = "0" if route.path == "/health" else values["trading"][0]
            if not 0 <= bps <= 10000 or flag not in ("0", "1"):
                raise ValueError()
        except (KeyError, ValueError, IndexError):
            return self.reply(400, "Paramètres invalides")
        try:
            service = orb.string_to_object(os.environ["RISK_IOR"])._narrow(
                BlockWave.RiskService
            )
            result = service.assess(bps, flag == "1")
            return self.reply(200, str(result.score))
        except (CORBA.SystemException, AttributeError):
            return self.reply(503, "CORBA indisponible")

    def log_message(self, fmt, *args):
        if len(args) > 1 and str(args[1]) != "200":
            super().log_message(fmt, *args)


if __name__ == "__main__":
    orb = CORBA.ORB_init(sys.argv, CORBA.ORB_ID)
    omniORB.setClientCallTimeout(2000)
    ThreadingHTTPServer(("0.0.0.0", 8050), Handler).serve_forever()
