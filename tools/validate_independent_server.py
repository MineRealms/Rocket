"""Boot and stop the cached dedicated Forge profile without IP or any renderer mods."""
import hashlib
import json
from pathlib import Path
import shutil
import socket
import subprocess
import time

from launch_production_client import quarantine_detached_mods

ROOT = Path(__file__).resolve().parents[1]
PROFILE = ROOT / ".local-cache/production/server"
JAVA = Path(r"C:\Program Files\Eclipse Adoptium\jdk-17.0.18.8-hotspot\bin\java.exe")


def main():
    with socket.socket() as sock:
        if sock.connect_ex(("127.0.0.1", 25572)) == 0:
            raise RuntimeError("Dedicated validation port 25572 is already occupied")
    quarantine = quarantine_detached_mods(PROFILE)
    source = ROOT / "forge-1.20.1-47.4.29-mdk/build/libs/immersiveastra-1.0.0.jar"
    shutil.copy2(source, PROFILE / "mods" / source.name)
    output = ROOT / ".local-cache/validation/independent-server-console.log"
    output.parent.mkdir(parents=True, exist_ok=True)
    report = {"startupOnly": True, "quarantined": quarantine,
              "jarSha1": hashlib.sha1(source.read_bytes()).hexdigest(),
              "mods": sorted(path.name for path in (PROFILE / "mods").glob("*.jar"))}
    process = None
    try:
        with output.open("w", encoding="utf-8") as log:
            process = subprocess.Popen([str(JAVA), "@user_jvm_args.txt",
                                        "@libraries/net/minecraftforge/forge/1.20.1-47.4.29/win_args.txt",
                                        "--nogui", "--world", "ROCKET-Independent-Validation"],
                                       cwd=PROFILE, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT, text=True)
            report["pid"] = process.pid
            print(f"Starting dedicated validation PID {process.pid}", flush=True)
            began = time.monotonic()
            while time.monotonic() - began < 120:
                contents = output.read_text(encoding="utf-8", errors="replace")
                if "Done (" in contents:
                    report["readySeconds"] = time.monotonic() - began
                    process.stdin.write("execute in immersiveastra:space run time query daytime\n")
                    process.stdin.flush()
                    break
                if process.poll() is not None:
                    raise RuntimeError(f"Dedicated server exited early: {process.returncode}; see {output}")
                time.sleep(.5)
            else:
                raise TimeoutError(f"Dedicated server startup timed out; see {output}")
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                contents = output.read_text(encoding="utf-8", errors="replace")
                if "The time is" in contents:
                    report["spaceDimensionQuery"] = next(line for line in contents.splitlines() if "The time is" in line)
                    break
                time.sleep(.1)
            else:
                raise RuntimeError("Space dimension query did not complete")
            process.stdin.write("stop\n")
            process.stdin.flush()
            report["exitCode"] = process.wait(timeout=30)
            if process.returncode != 0:
                raise RuntimeError(f"Dedicated server exited with {process.returncode}")
            report["result"] = "PASS"
    except Exception as error:
        report["result"] = "FAIL"
        report["error"] = str(error)
        raise
    finally:
        if process is not None and process.poll() is None:
            try:
                process.stdin.write("stop\n"); process.stdin.flush()
                process.wait(timeout=20)
            except (OSError, subprocess.TimeoutExpired):
                process.kill(); process.wait(timeout=10)
        (output.parent / "independent-server.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
        print(json.dumps(report, indent=2), flush=True)


if __name__ == "__main__":
    main()
