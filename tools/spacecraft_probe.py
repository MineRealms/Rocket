"""Operate and capture the crewed prototype on its isolated Rosetta test client."""
import argparse
import json
import os
from pathlib import Path
import time

ROOT = Path(__file__).resolve().parents[1]
GAME = ROOT / ".local-cache/production/client"
os.environ.setdefault("ROCKET_BRIDGE_PORT", "48792")
os.environ.setdefault("ROCKET_BRIDGE_TOKEN_FILE", str(GAME / "RosettaRemoteDebugBridge/remote-token.txt"))
from flight_probe import request
from shaderpack_capture_suite import client
from srg_probe import srg

_client = client


def client(code):
    return _client(srg(code))


def operate(action="state"):
    response = request("exec", {"code": srg((ROOT / "tools/probes/spacecraft.java").read_text(encoding="utf-8")), "args": [action]})
    if not response.get("ok"):
        raise RuntimeError(json.dumps(response, ensure_ascii=False))
    result = response["result"]["result"].rsplit("  [", 1)[0]
    return json.loads(result) if result.startswith("{") else result


def setup():
    for site in range(32):
        operate(f"prepare-setup:{site}")
        # Chunk entities finish loading on subsequent server ticks after a teleport.
        time.sleep(2)
        deadline = time.monotonic() + 45
        while time.monotonic() < deadline:
            state = operate("setup")
            if state.get("siteOccupied"):
                break
            if state.get("siteReady") is False:
                time.sleep(.5)
                continue
            return state
        else:
            raise RuntimeError(f"Validation site {site} did not finish loading")
    raise RuntimeError("No unoccupied validation site")


def camera(mode):
    if mode == "cabin":
        return client("""
c.setCameraEntity(c.player); c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
c.player.setYRot(180);c.player.setXRot(0);c.setScreen(null);c.options.hideGui=false;
reply.complete("cabin camera");
""")
    if mode == "panel":
        return client("""
if(c.player.getVehicle() instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity)c.setScreen(new cn.minerealms.ImmersiveAstra.client.rocket.RocketScreen((cn.minerealms.ImmersiveAstra.rocket.RocketEntity)c.player.getVehicle()));
reply.complete("panel opened");
""")
    distance, pitch = {"assembly": (180, 12), "sla": (60, 12), "engine": (100, -55), "orbit": (32, 12), "recovery": (70, -12)}[mode]
    return client('''
c.setCameraEntity(c.player);c.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
c.player.setYRot(135);c.player.setXRot(@PITCH@);c.setScreen(null);c.options.hideGui=true;
var field=cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.class.getDeclaredField("zoomDistance");field.setAccessible(true);field.setDouble(null,@DISTANCE@);
reply.complete("tracking camera");
'''.replace("@PITCH@", str(pitch)).replace("@DISTANCE@", str(distance)))


def client_state():
    return client('''
net.minecraft.world.entity.Entity v=c.getCameraEntity();
net.minecraft.world.entity.Entity r=c.player.getVehicle();
var cam=c.gameRenderer.getMainCamera();
reply.complete("entity="+v.position()+" yaw="+v.getYRot()+" pitch="+v.getXRot()+" rocket="+(r==null?"none":r.position())+" fps="+c.getFps()+" view="+c.options.getCameraType()+" camera="+cam.m_90583_()+" orientation="+cam.rotation()+" cameraDistance="+(r instanceof cn.minerealms.ImmersiveAstra.rocket.RocketEntity?cn.minerealms.ImmersiveAstra.client.rocket.RocketClient.cameraDistance((cn.minerealms.ImmersiveAstra.rocket.RocketEntity)r):0));
''')


def capture(label):
    filename = f"crewed-{label}-{time.time_ns()}.png"
    client("""
net.minecraft.client.Screenshot.m_92295_(c.gameDirectory,"@FILE@",c.getMainRenderTarget(),message->{});
reply.complete("capture queued");
""".replace("@FILE@", filename))
    path = GAME / "screenshots" / filename
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        if path.is_file() and path.stat().st_size > 10000:
            return path
        time.sleep(.2)
    raise RuntimeError(f"Screenshot was not written: {path}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", nargs="?", default="state")
    parser.add_argument("--camera", choices=["cabin", "panel", "assembly", "sla", "engine", "orbit", "recovery"])
    parser.add_argument("--capture")
    args = parser.parse_args()
    if args.action == "client-state":
        print(client_state())
    elif args.action != "none":
        print(json.dumps(setup() if args.action == "setup" else operate(args.action), ensure_ascii=False, indent=2))
    if args.camera:
        print(camera(args.camera))
    if args.capture:
        time.sleep(1)
        print(capture(args.capture))


if __name__ == "__main__":
    main()
