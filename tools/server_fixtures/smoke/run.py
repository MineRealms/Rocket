"""Boot a headless dev server in a scratch directory, run commands over RCON, stop, and scan the log.

py tools/server_fixtures/smoke/run.py forge --game .local-cache/smoke/forge --script checks.txt
py tools/server_fixtures/smoke/run.py neo --game .local-cache/smoke/neo --host GCYR_MULTIVERSION_CHECKOUT

Script lines: a command, optionally followed by " => regex" that its reply must match, "sleep N", or
"restart" to save, stop and boot the same world again. Lines starting with # are ignored.
"""
import argparse
import pathlib
import re
import secrets
import shutil
import socket
import struct
import subprocess
import sys
import time

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[2]
PROPERTIES = r"""allow-flight=true
difficulty=peaceful
enable-rcon=true
enforce-secure-profile=false
gamemode=creative
generate-structures={structures}
generator-settings={{"biome"\:"minecraft\:plains","features"\:false,"lakes"\:false,"layers"\:[{{"block"\:"minecraft\:bedrock","height"\:1}},{{"block"\:"minecraft\:dirt","height"\:2}},{{"block"\:"minecraft\:grass_block","height"\:1}}],"structure_overrides"\:[]}}
level-name=world
level-type=minecraft:flat
max-tick-time=180000
online-mode=false
rcon.password={password}
rcon.port={rcon}
server-ip=127.0.0.1
server-port={port}
simulation-distance=3
spawn-protection=0
view-distance=3
"""


def free_port():
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


class Rcon:
    def __init__(self, port, password):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=120)
        self.send(3, password)
        if self.read()[0] == -1:
            raise RuntimeError("RCON login refused")

    def send(self, kind, text):
        body = struct.pack("<ii", 7, kind) + text.encode() + b"\0\0"
        self.sock.sendall(struct.pack("<i", len(body)) + body)

    def exact(self, size):
        data = b""
        while len(data) < size:
            part = self.sock.recv(size - len(data))
            if not part:
                raise ConnectionError("RCON closed")
            data += part
        return data

    def read(self):
        data = self.exact(struct.unpack("<i", self.exact(4))[0])
        return struct.unpack("<i", data[:4])[0], data[8:-2].decode("utf-8", "replace")

    def run(self, command):
        self.send(2, command)
        return self.read()[1]


def prepare(game, eula, structures):
    game.mkdir(parents=True, exist_ok=True)
    marker = game / "smoke-test-only"
    if not marker.exists():
        if any(game.iterdir()):
            sys.exit(f"{game} is not empty and has no smoke-test-only marker")
        marker.touch()
    if not (game / "eula.txt").exists():
        if not eula or "eula=true" not in pathlib.Path(eula).read_text():
            sys.exit("Pass --eula with an eula.txt you have already accepted")
        shutil.copy(eula, game / "eula.txt")
    values = dict(password=secrets.token_hex(16), rcon=free_port(), port=free_port(), structures=str(structures).lower())
    (game / "server.properties").write_text(PROPERTIES.format(**values))
    return values


def boot(args, game, log):
    values = prepare(game, args.eula, args.structures)
    if args.loader == "forge":
        cwd = REPO / "forge"
        command = [str(cwd / "gradlew.bat"), "-I", str(HERE / "forge.gradle"),
                   f"-Dia.smoke.project={args.project}", f"{args.project.rstrip(':')}:runServer"]
    else:
        cwd = pathlib.Path(args.host).resolve()
        mods = REPO / ".local-cache/neoforge-1.21.1-official/mods"
        command = [str(cwd / "gradlew.bat"), "-I", str(REPO / "tools/neo-mods.init.gradle"),
                   f"-PastraNeoMods={mods}", "-I", str(HERE / "neo.gradle"), ":1.21.1-neoforge:runServer"]
    command += [f"-Dia.smoke.game={game}", f"-Dia.smoke.repo={REPO}", f"-Dia.smoke.heap={args.heap}",
                "--no-configuration-cache", "--console=plain", *args.gradle]
    with open(log, "ab") as out:
        process = subprocess.Popen(command, cwd=cwd, stdout=out, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL)
    latest = game / "logs/latest.log"
    began, deadline = time.time(), time.time() + args.boot
    while time.time() < deadline:
        if process.poll() is not None:
            return process, None
        if latest.exists() and latest.stat().st_mtime > began:
            text = latest.read_text("utf-8", "replace")
            if re.search(r"Done \([\d.]+s\)!", text) and "RCON running on" in text:
                return process, Rcon(values["rcon"], values["password"])
        time.sleep(1)
    print("BOOT TIMEOUT; the server process is still running", process.pid)
    return process, None


def finish(process, rcon, game, kept):
    rcon.run("stop")
    code = process.wait(timeout=300)
    text = (game / "logs/latest.log").read_text("utf-8", "replace")
    kept.append(text)
    saved = "All dimensions are saved" in text
    print(f"STOP exit={code} saved={saved}")
    return code == 0 and saved


def scan(text):
    seen = {}
    for line in text.splitlines():
        hit = re.match(r"\[[^]]*\] \[[^]]*/(ERROR|FATAL)\] (.*)", line)
        if hit:
            key = re.sub(r"\d+", "#", hit[2])[:180]
            seen[key] = seen.get(key, 0) + 1
    for key, count in sorted(seen.items(), key=lambda e: -e[1])[:60]:
        print(f"  {count:5} {key}")
    print(f"LOG {sum(seen.values())} error lines, {len(seen)} kinds")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("loader", choices=["forge", "neo"])
    parser.add_argument("--game", required=True)
    parser.add_argument("--script")
    parser.add_argument("--host", default=str(REPO / ".local-cache/neoforge-1.21.1-official/gcyr-test-src"))
    parser.add_argument("--project", default=":", help="Forge project to run, e.g. :astra-civilization")
    parser.add_argument("--eula")
    parser.add_argument("--structures", action="store_true",
                        help="generate structures; needed in a fresh world by tests that locate natural sites")
    parser.add_argument("--heap", default="3g")
    parser.add_argument("--boot", type=int, default=1200)
    parser.add_argument("--gradle", action="append", default=[])
    args = parser.parse_args()
    game = pathlib.Path(args.game).resolve()
    log = game.parent / f"{game.name}-gradle.log"
    log.parent.mkdir(parents=True, exist_ok=True)
    log.write_bytes(b"")
    lines = pathlib.Path(args.script).read_text("utf-8").splitlines() if args.script else []
    kept, failed, passed = [], 0, 0
    process, rcon = boot(args, game, log)
    if rcon is None:
        sys.exit(f"BOOT FAILED exit={process.poll()}; see {log}")
    print("BOOT ok")
    for line in lines:
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("sleep "):
            time.sleep(float(line[6:]))
        elif line == "restart":
            if not finish(process, rcon, game, kept):
                failed += 1
            process, rcon = boot(args, game, log)
            if rcon is None:
                sys.exit("REBOOT FAILED")
            print("REBOOT ok")
        else:
            command, _, want = line.partition(" => ")
            reply = rcon.run(command)
            good = not want or re.search(want, reply) is not None
            passed += good and bool(want)
            failed += not good
            print(f"{'ok  ' if good else 'FAIL'} {command}\n       {reply[:600]}")
    if not finish(process, rcon, game, kept):
        failed += 1
    scan("\n".join(kept))
    print(f"SMOKE {args.loader} passed={passed} failed={failed}")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8", line_buffering=True)
    main()
