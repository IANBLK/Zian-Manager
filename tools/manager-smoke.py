import tempfile
"""Dedicated API-only integration test; localhost ports and an isolated build world."""
import json
import os
from pathlib import Path
import socket
import struct
import subprocess
import time

ROOT = Path(__file__).resolve().parents[1]
# Each invocation starts fresh; only its two passes share the fixture world.
# Reusing a previous smoke.marker makes legitimate cooldown expiry look like failure.
(ROOT / "build").mkdir(exist_ok=True)
GAME = Path(tempfile.mkdtemp(prefix="manager-smoke-lootr-run-" if os.environ.get("ZIANMANAGER_WITH_LOOTR")=="true" else "manager-smoke-run-", dir=ROOT / "build"))
EVIDENCE = ROOT / ("build/manager-smoke-lootr-evidence" if os.environ.get("ZIANMANAGER_WITH_LOOTR")=="true" else "build/manager-smoke-evidence")
PASSWORD = "zian-standalone-local-test"

def rcon(command):
    def read_exact(sock, length):
        data = b""
        while len(data) < length:
            block = sock.recv(length - len(data))
            if not block:
                raise EOFError("RCON disconnected")
            data += block
        return data
    def receive(sock):
        size = struct.unpack("<i", read_exact(sock, 4))[0]
        body = read_exact(sock, size)
        return struct.unpack("<ii", body[:8]), body[8:-2].decode("utf-8", errors="replace")
    def send(sock, rid, kind, text):
        data = struct.pack("<ii", rid, kind) + text.encode() + b"\0\0"
        sock.sendall(struct.pack("<i", len(data)) + data)
    with socket.create_connection(("127.0.0.1", 25587), 10) as sock:
        sock.settimeout(20)
        send(sock, 1, 3, PASSWORD)
        if receive(sock)[0][0] == -1:
            raise RuntimeError("Test RCON authentication failed")
        send(sock, 2, 2, command)
        try:
            return receive(sock)[1]
        except EOFError:
            if command != "stop":
                raise
            return "Stopped"

def wait_for(process, log, text, timeout=600, offset=0):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        content = log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""
        tail = content[offset:]
        if "native smoke FAILED" in tail or "streamer smoke FAILED" in tail or "Encountered an unexpected exception" in tail or "Display entityNot a string" in tail:
            raise RuntimeError(tail[-12000:])
        if text in tail:
            return
        if process.poll() is not None:
            raise RuntimeError(f"Server exited waiting for {text}:\n{tail[-12000:]}")
        time.sleep(1)
    raise TimeoutError(f"Timed out waiting for {text}")

def run(pass_number):
    log = EVIDENCE / f"server-{pass_number}.log"
    env = dict(os.environ, ZIANMANAGER_SMOKE="true", ZIANMANAGER_STREAMER_SMOKE="true")
    gradle = str(ROOT / "gradlew.bat") if os.name == "nt" else "gradle"
    with log.open("w", encoding="utf-8") as output:
        command = [gradle, "--no-daemon", "runManagerSmoke", "-PsmokeDir="+str(GAME.relative_to(ROOT)).replace("\\","/")]
        # A fresh CI checkout needs MDG's generated asset properties. Existing local
        # environments can skip the download after that required file exists.
        if (ROOT / "build/moddev/minecraft_assets.properties").exists():
            command += ["-x", "downloadAssets"]
        if pass_number == 2 or os.environ.get("ZIANMANAGER_WITH_LOOTR")=="true": command += ["-PwithLootr"]
        process = subprocess.Popen(command, cwd=ROOT, env=env, stdout=output, stderr=subprocess.STDOUT)
        try:
            wait_for(process, log, "native smoke passed:")
            wait_for(process, log, "streamer smoke passed:")
            rcon("stop")
            process.wait(timeout=60)
            if process.returncode != 0:
                raise RuntimeError(f"Dedicated server exited with {process.returncode}")
        finally:
            if process.poll() is None:
                try:
                    rcon("stop")
                    process.wait(timeout=30)
                except Exception:
                    process.terminate()
                    process.wait(timeout=15)
    print(f"Standalone server pass {pass_number} completed")

if __name__ == "__main__":
    EVIDENCE.mkdir(parents=True, exist_ok=True)
    (GAME / "config").mkdir(parents=True, exist_ok=True)
    (GAME / "eula.txt").write_text("eula=true\n", encoding="utf-8")
    (GAME / "server.properties").write_text(f"server-ip=127.0.0.1\nserver-port=25586\nonline-mode=false\nenable-rcon=true\nrcon.password={PASSWORD}\nrcon.port=25587\ndifficulty=normal\nlevel-type=minecraft:flat\nmax-players=4\nview-distance=2\nsimulation-distance=2\n", encoding="utf-8")
    if os.environ.get("ZIAN_STORAGE_SHARDED_SMOKE") == "true":
        import uuid
        data = GAME / "world/data/zianmanager"
        data.mkdir(parents=True, exist_ok=True)
        for filename, field, version in [("claims.json", "schemaVersion", 3), ("keys.json", "schema", 2)]:
            name=filename+".players-"+str(uuid.uuid4())
            (data/name).mkdir()
            (data/filename).write_text(json.dumps({field:version,"layout":"per-player-v1","directory":name,"cacheLimit":32}),encoding="utf-8")
    if os.environ.get("ZIAN_STORAGE_SQLITE_SMOKE") == "true":
        world=GAME/"world"
        world.mkdir(parents=True,exist_ok=True)
        java=Path(os.environ["JAVA_HOME"])/"bin"/("java.exe" if os.name=="nt" else "java")
        classpath=os.pathsep.join([str(ROOT/"build/classes/java/main"),str(ROOT/"build/resources/main")])
        subprocess.run([str(java),"-cp",classpath,"com.ianblk.zianmanager.storage.StorageMaintenance","migrate-offline",str(world)],check=True)
    run(1)
    run(2)
