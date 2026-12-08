"""Run an unaccelerated GT launch and GCYR return in the isolated validation save."""
import json
import time

from launch_complex_suite import ROOT, GAME, operate, capture
from launch_debris_trace import server
import spacecraft_probe as craft
from provider_contract_probe import main as check_contract

craft.GAME = GAME
REPORT = ROOT / ".local-cache/provider-mission-validation.json"


def prepare():
    # Previous validation sessions can leave a vehicle in flight. Retire only that test site's craft.
    server('''
var site=(cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine)com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(level,new net.minecraft.core.BlockPos(31,206,0));
if(site==null||!site.commissioned())throw new IllegalStateException("Existing isolated launch site required");
var old=site.rocket();
if(old!=null){
 if(p.getVehicle()==old)cn.minerealms.ImmersiveAstra.rocket.RocketEvents.withAuthorizedDismount(old,p::stopRiding);
 if(!old.getPassengers().isEmpty())throw new IllegalStateException("Other test crew aboard");
 if(!old.cargo().serializeNBT().getList("Items",10).isEmpty())throw new IllegalStateException("Old test craft still contains cargo");
 old.discard();
}
p.teleportTo(level,100,245,-65,36,18);p.getAbilities().flying=true;p.onUpdateAbilities();
level.setDayTime(6000);level.setWeatherParameters(24000,0,false,false);
site.action(3);site.action(8);reply.complete("isolated test site ready");
''')
    operate("seed")
    operate("assemble")
    time.sleep(1)
    state = operate()
    assert state.get("phase") == "PAD", state
    operate("gcyr-target")
    operate("power")
    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        state = operate()
        if state.get("fuel") == 10000 and state.get("oxidizer") == 16000 and state.get("energy") == 2000000:
            break
        time.sleep(1)
    else:
        raise TimeoutError("GT resource loading did not finish")
    operate("board")
    server('p.getAbilities().flying=false;p.onUpdateAbilities();reply.complete("crew seated");')
    operate("survival")
    operate("launch")
    craft.camera("assembly")
    return state


def main():
    check_contract()
    report = {"result": "RUNNING", "fixture": "existing isolated GT site; normal ticks and mission state machine", "events": []}
    last = None
    returned = False
    deadline = time.monotonic() + 1200
    try:
        report["loaded"] = prepare()
        while time.monotonic() < deadline:
            state = operate()
            state.pop("fits", None)
            phase = state.get("phase")
            state["at"] = time.time()
            report["events"].append(state)
            REPORT.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
            if phase != last:
                print(json.dumps({key: state.get(key) for key in ("phase", "dimension", "parts", "health", "transfer", "serverTickMs")}), flush=True)
                if phase in ("ASCENT1", "ASCENT2"):
                    craft.camera("assembly")
                elif phase == "ASCENT3":
                    craft.camera("sla")
                elif phase in ("ORBIT", "REENTRY", "CHUTES", "LANDED"):
                    craft.camera("orbit" if phase == "ORBIT" else "recovery")
                if phase in ("ASCENT1", "SEPARATION12", "ASCENT2", "SEPARATION23", "ASCENT3", "ORBIT", "REENTRY", "CHUTES", "LANDED"):
                    capture("provider-" + phase.lower())
                last = phase
            if phase == "ORBIT" and not returned:
                assert state["dimension"] == "gcyr:overworld_orbit", state
                operate("cabin-check")
                time.sleep(10)
                assert operate()["health"] >= 19.9, "Sealed crew lost health in orbit"
                check_contract()
                operate("seat")
                operate("deorbit")
                returned = True
            if phase == "LANDED":
                assert returned and state["dimension"] == "minecraft:overworld" and state["health"] > 0, state
                expected = {"ASCENT1", "SEPARATION12", "ASCENT2", "SEPARATION23", "ASCENT3", "ORBIT", "SM_SEPARATION", "REENTRY", "CHUTES", "LANDED"}
                observed = {entry.get("phase") for entry in report["events"]}
                assert expected <= observed, expected - observed
                assert len({entry["rocketId"] for entry in report["events"] if "rocketId" in entry}) == 1
                assert len({entry["flightId"] for entry in report["events"] if "flightId" in entry}) == 1
                report["result"] = "PASS"
                operate("creative")
                print("PASS: GT loading, staged launch, GCYR orbit, cabin protection, deorbit and landing", flush=True)
                break
            time.sleep(2)
        else:
            raise TimeoutError("Mission did not finish within 20 minutes")
    except BaseException as error:
        report["result"] = "FAIL"
        report["error"] = str(error)
        raise
    finally:
        REPORT.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
