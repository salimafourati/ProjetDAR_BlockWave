"""Créer les secrets locaux une seule fois, y compris sous Windows."""

import os
import secrets
from pathlib import Path

root = Path(__file__).resolve().parents[1]
dest = root / ".env"
template = (root / ".env.example").read_text(encoding="utf-8")
for name in (
    "PG_ADMIN_PASSWORD",
    "BW_KERNEL_PASSWORD",
    "BW_READER_PASSWORD",
    "BROKER_PASSWORD",
    "PEER_SECRET",
):
    template = template.replace("<" + name + ">", secrets.token_hex(32))
try:
    fd = os.open(dest, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
except FileExistsError:
    print("Le fichier .env existe déjà. Ses secrets sont conservés.")
else:
    with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as out:
        out.write(template)
    print("Configuration locale créée dans .env.")
