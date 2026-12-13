"""Inspect and photograph the isolated singleplayer exhibition through Rosetta."""
import argparse
import json
from pathlib import Path
import sys
import time

ROOT = Path(__file__).resolve().parents[3]
sys.path.insert(0, str(ROOT / "tools"))
from flight_probe import request
from srg_probe import srg


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--game-dir", type=Path, required=True)
    parser.add_argument("--port", type=int, default=48792)
    parser.add_argument("--capture")
    parser.add_argument("--position", type=float, nargs=5, metavar=("X", "Y", "Z", "YAW", "PITCH"))
    parser.add_argument("--java", type=Path)
    parser.add_argument("--hud", action="store_true")
    args = parser.parse_args()
    game = args.game_dir.resolve()
    token = game / "RosettaRemoteDebugBridge/remote-token.txt"

    def execute(code):
        result = request("exec", {"code": srg(code)}, args.port, token)
        if not result.get("ok"):
            raise RuntimeError(json.dumps(result, ensure_ascii=False))
        print(json.dumps(result, ensure_ascii=False, indent=2))
        return result

    if args.java:
        execute(args.java.read_text(encoding="utf-8"))
        return
    if args.position:
        x, y, z, yaw, pitch = args.position
        execute("""
net.minecraft.server.MinecraftServer s = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
net.minecraft.server.level.ServerPlayer p = s.getPlayerList().getPlayers().get(0);
p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
p.getAbilities().flying = true;
p.onUpdateAbilities();
p.teleportTo(s.overworld(), @X@, @Y@, @Z@, @YAW@f, @PITCH@f);
return "showcase camera positioned";
""".replace("@X@", str(x)).replace("@Y@", str(y)).replace("@Z@", str(z))
            .replace("@YAW@", str(yaw)).replace("@PITCH@", str(pitch)))
        time.sleep(5)
    filename = "showcase-" + args.capture + ".png" if args.capture else ""
    body = """
net.minecraft.client.Minecraft c = net.minecraft.client.Minecraft.getInstance();
java.util.concurrent.CompletableFuture<String> reply = new java.util.concurrent.CompletableFuture<>();
c.execute(() -> { try {
    c.setScreen(null);
    c.options.hideGui = @HIDE@;
    c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
    c.setCameraEntity(c.player);
    long handle = c.getWindow().m_85439_();
    org.lwjgl.glfw.GLFW.glfwShowWindow(handle);
    org.lwjgl.glfw.GLFW.glfwFocusWindow(handle);
    com.google.gson.JsonObject state = new com.google.gson.JsonObject();
    state.addProperty("dimension", c.level.dimension().location().toString());
    state.addProperty("player", c.player.position().toString());
    state.addProperty("fps", c.getFps());
    state.addProperty("windowVisible", org.lwjgl.glfw.GLFW.glfwGetWindowAttrib(handle, org.lwjgl.glfw.GLFW.GLFW_VISIBLE));
    state.addProperty("width", c.getWindow().m_85441_());
    state.addProperty("height", c.getWindow().m_85442_());
    @CAPTURE@
    reply.complete(state.toString());
} catch (Throwable error) { reply.completeExceptionally(error); } });
return reply.get(45, java.util.concurrent.TimeUnit.SECONDS);
""".replace("@HIDE@", str(not args.hud).lower()).replace("@CAPTURE@",
        'net.minecraft.client.Screenshot.m_92295_(c.gameDirectory, "' + filename + '", c.getMainRenderTarget(), message -> {});' if filename else "")
    execute(body)
    if filename:
        path = game / "screenshots" / filename
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            if path.exists() and path.stat().st_size > 10000:
                print(path)
                return
            time.sleep(.2)
        raise RuntimeError(f"Screenshot not written: {path}")


if __name__ == "__main__":
    main()
