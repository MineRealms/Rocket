"""Verify unmounted non-Elytra descent, below-boundary recovery, and void protection."""
import json
import time

from flight_runtime_suite import BASE, ROOT, execute

STATE = BASE + """
com.google.gson.JsonObject j = new com.google.gson.JsonObject();
j.addProperty("dimension", p.level().dimension().location().toString());
j.addProperty("y", p.getY()); j.addProperty("health", p.getHealth()); j.addProperty("alive", p.isAlive());
j.addProperty("gliding", p.isFallFlying());
j.addProperty("onGround", p.onGround());
j.addProperty("leases", cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.leaseCount());
j.addProperty("status", cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.status(p));
return j.toString();
"""
SETUP = BASE + """
p.stopFallFlying(); cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.logout(p);
p.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.item.ItemStack.EMPTY);
p.setHealth(p.getMaxHealth()); p.invulnerableTime = 0; p.setNoGravity(false);
p.getAbilities().flying = false; p.onUpdateAbilities();
net.minecraft.server.level.ServerLevel space = s.getLevel(cn.minerealms.ImmersiveAstra.dimension.SpaceDimension.SPACE_DIMENSION);
p.teleportTo(space, p.getX(), @Y@, p.getZ(), p.getYRot(), p.getXRot());
p.setDeltaMovement(new net.minecraft.world.phys.Vec3(0, -0.8, 0)); p.hurtMarked = true;
@EXTRA@
return "return fixture without Elytra, no command return";
"""


def main():
    report = {}
    original_altitude = execute(BASE + "return Double.toString(cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude);")
    try:
        execute("net.minecraft.client.Minecraft c = net.minecraft.client.Minecraft.getInstance(); "
                "c.execute(() -> { c.options.pauseOnLostFocus=false; c.setScreen(null); }); return \"unpaused test world\";")
        for name, y, enabled, altitude in [("ordinaryFall", 120, True, 512),
                                          ("highBoundaryFall", 120, True, 2048),
                                          ("missedPortal", 32, True, 512),
                                          ("debugDisabled", 32, False, 512),
                                          ("voidDamage", -80, False, 512)]:
            execute(BASE + f"cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = {str(enabled).lower()}; "
                    f"cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude = {altitude}; "
                    "cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.configure(s, true, cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude); return \"config fixture\";")
            extra = ""
            if name == "voidDamage":
                extra = "if (p.hurt(p.damageSources().fellOutOfWorld(), 100f)) throw new IllegalStateException(\"Space void damage was not cancelled\");"
            execute(SETUP.replace("@Y@", str(y)).replace("@EXTRA@", extra))
            samples = []
            began = time.monotonic()
            while time.monotonic() - began < 45:
                state = execute(STATE)
                samples.append(state)
                if not state["alive"] or state["health"] < 20:
                    raise RuntimeError(f"Space return damaged or killed player: {name}: {state}")
                if state["dimension"] == "minecraft:overworld":
                    if name in ("ordinaryFall", "highBoundaryFall") and not state["onGround"]:
                        time.sleep(0.25)
                        continue
                    report[name] = {"result": "PASS", "samples": samples}
                    print(f"PASS {name}: alive, health={state['health']}, Overworld Y={state['y']:.2f}", flush=True)
                    execute(BASE + "p.setGameMode(net.minecraft.world.level.GameType.CREATIVE); "
                            "p.getAbilities().flying=true; p.onUpdateAbilities(); p.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); return \"safe fixture\";")
                    break
                time.sleep(0.25)
            else:
                raise RuntimeError(f"Space return timed out: {name}: {samples[-1]}")
        report["result"] = "PASS"
    except Exception as error:
        report["result"] = "FAIL"
        report["error"] = str(error)
        raise
    finally:
        execute(BASE + f"cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude = {original_altitude};" + """
cn.minerealms.ImmersiveAstra.Config.debugElytraSpaceFlight = true;
cn.minerealms.ImmersiveAstra.transition.FlightTransferCoordinator.configure(s, true, cn.minerealms.ImmersiveAstra.Config.flightTransitionAltitude);
p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
p.setNoGravity(false); p.getAbilities().flying=true; p.onUpdateAbilities();
net.minecraft.world.item.ItemStack elytra = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA);
elytra.getOrCreateTag().putBoolean("Unbreakable", true);
p.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, elytra);
return "restored creative mode, Elytra and debug flag";
""")
        report["cleanup"] = execute(STATE)
        output = ROOT / ".local-cache/validation/space-return.json"
        output.parent.mkdir(parents=True, exist_ok=True)
        output.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
