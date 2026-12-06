"""Vérifications autonomes. Prérequis : Java 21 avec jdk.compiler, Node 22.13+ et Python 3."""

import subprocess
import sys
import tempfile
from pathlib import Path

root = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(root / "risk"))
from scoring import assess

assert assess(0, False) == (0, "Faible")
assert assess(10000, True) == (100, "Élevé")
assert assess(5000, False) == (43, "Modéré")
for invalid in (-1, 10001):
    try:
        assess(invalid, False)
    except ValueError:
        continue
    raise AssertionError("Exposition invalide acceptée")
print("OK · calcul de risque et limites", flush=True)
with tempfile.TemporaryDirectory() as tmp:
    test_dir = Path(tmp)
    classes = test_dir / "classes"
    classes.mkdir()
    sources = [
        str(p)
        for module in ("core", "node")
        for p in (root / module / "src/main/java").rglob("*.java")
    ]
    sources += [str(root / "tests/ProtocolCheck.java")]

    def run(*args):
        subprocess.run(list(map(str, args)), cwd=root, check=True)

    run(
        "java",
        "-m",
        "jdk.compiler/com.sun.tools.javac.Main",
        "-encoding",
        "UTF-8",
        "-d",
        classes,
        *sources
    )
    run("node", "tests/vault-roundtrip.mjs", "create", test_dir)
    run("java", "-cp", classes, "ProtocolCheck", test_dir)
    run("node", "tests/vault-roundtrip.mjs", "verify", test_dir)
