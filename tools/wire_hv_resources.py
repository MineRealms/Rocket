"""Merge HV translations and produce the small block/model resource declarations."""
import json
from copy import deepcopy
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RESOURCES = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources"
ASSETS = RESOURCES / "assets/immersiveastra"

STATES = {
    "unformed": ("Unformed", "结构未成型"), "ready": ("Ready", "就绪"),
    "need_research_or_clearance": ("Research or launch clearance required", "需要科研认证或清空发射区域"),
    "need_kit": ("Vehicle kit required", "需要火箭套件"),
    "earth_only": ("HV flight programs require an Earth launch site", "HV 飞行任务仅支持地球发射场"),
    "assembled": ("Vehicle assembled", "火箭已装配"), "loading": ("Loading propellants and power", "正在加注与充电"),
    "loaded": ("Loaded", "加注完成"), "retracting": ("Retracting umbilical", "正在缩回供给臂"),
    "flying": ("Mission in flight", "飞行任务进行中"), "launch_rejected": ("Launch interlock", "发射联锁未满足"),
    "vehicle_away": ("Mission vehicle away", "航天器执行任务中"), "held": ("Ground hold", "地面暂停"),
    "pressure_test": ("Pressure test", "压力试验"), "static_fire": ("Static firing", "静态点火"),
    "test_wait_resources": ("Test paused: power or propellant", "试验暂停：缺少电力或推进剂"),
    "ground_certified": ("Ground tests certified", "地面试验认证完成"),
    "output_full": ("Output bus full", "输出总线已满"), "analyzing": ("Analyzing recovered telemetry", "正在分析回收遥测"),
    "invalid_data": ("Invalid or already analyzed data", "数据无效或已经分析"),
    "analysis_wait_power": ("Analysis paused: power", "分析暂停：缺少电力"),
    "analysis_complete": ("Analysis complete", "分析完成"), "recovered": ("Vehicle recovered", "航天器已回收"),
    "crew_egress_required": ("Crew must exit before recovery", "乘员出舱后才能回收"),
    "flight_failed": ("Flight failed", "飞行失败"), "solar_obstructed": ("Array obstructed", "光伏阵列被遮挡"),
    "solar_dark": ("No direct stellar illumination", "无恒星直射光"), "generating": ("Generating", "正在发电"),
}
ACTIONS = {"assemble": ("Assemble", "装配"), "load": ("Fuel / charge", "加注与充电"),
    "launch": ("Launch", "发射"), "hold": ("Hold", "暂停"), "recover": ("Recover", "回收"),
    "test": ("Run ground tests", "开始地面试验"), "analyze": ("Analyze telemetry", "分析遥测")}
MACHINES = {"lp0": ("LP-0 Prototype Launch Pad", "LP-0 原型发射台"),
    "lp1": ("LP-1 Light Launch Pad", "LP-1 轻型发射台"), "test": ("HV Propulsion Test Stand", "HV 推进试车架"),
    "telemetry": ("HV Telemetry Station", "HV 遥测分析台"), "solar": ("HV Photovoltaic Station", "HV 光伏电站")}
CONTROLLERS = ("proto_launch_pad", "light_launch_pad", "medium_launch_pad", "hv_test_stand",
               "hv_telemetry_station", "hv_photovoltaic_station", "s0_orbital_command_core")


def write(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def controller_models():
    blockstate = json.loads((ASSETS / "blockstates/launch_complex.json").read_text(encoding="utf-8"))
    machine = json.loads((ASSETS / "models/block/machine/launch_complex.json").read_text(encoding="utf-8"))
    # Facing-only blockstate predicates cover the additional GT properties. The
    # machine's unconditional variant renders both formed and unformed states.
    for controller in CONTROLLERS:
        model_id = f"immersiveastra:block/machine/{controller}"
        state = deepcopy(blockstate)
        for variant in state["variants"].values():
            variant["model"] = model_id
        model = deepcopy(machine)
        model["machine"] = f"immersiveastra:{controller}"
        write(ASSETS / f"blockstates/{controller}.json", state)
        write(ASSETS / f"models/block/machine/{controller}.json", model)
        write(ASSETS / f"models/item/{controller}.json", {"parent": model_id})


def main():
    for index, language in enumerate(("en_us", "zh_cn")):
        path = ASSETS / f"lang/{language}.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        data.update(json.loads((ASSETS / f"lang/hv_{language}.json").read_text(encoding="utf-8")))
        for group, entries in (("state", STATES), ("action", ACTIONS), ("machine", MACHINES)):
            data.update({f"immersiveastra.hv.{group}.{key}": texts[index] for key, texts in entries.items()})
        common = {
            "formed": ("Structure formed - HV", "结构成型 — HV"), "status": ("Status: %s", "状态：%s"),
            "resources": ("Fuel %s mB / LOX %s mB / battery %s EU", "燃料 %s mB / 液氧 %s mB / 电池 %s EU"),
            "altitude": ("Altitude %s m / speed %s m/s", "物理高度 %s m / 速度 %s m/s"),
            "progress": ("Work: %s / %s ticks", "进度：%s / %s tick"), "power": ("Output %s EU/t / total %s EU", "输出 %s EU/t / 累计 %s EU"),
        }
        data.update({f"immersiveastra.hv.{key}": value[index] for key, value in common.items()})
        data["block.immersiveastra.hv_photovoltaic_panel"] = ("HV Photovoltaic Panel", "HV 光伏面板")[index]
        for key, texts in MACHINES.items():
            registry = {"lp0": "proto_launch_pad", "lp1": "light_launch_pad", "test": "hv_test_stand", "telemetry": "hv_telemetry_station", "solar": "hv_photovoltaic_station"}[key]
            data[f"block.immersiveastra.{registry}"] = texts[index]
        write(path, data)
    write(ASSETS / "blockstates/hv_photovoltaic_panel.json", {"variants": {"": {"model": "immersiveastra:block/hv_photovoltaic_panel"}}})
    write(ASSETS / "models/block/hv_photovoltaic_panel.json", {"parent": "minecraft:block/cube", "textures": {
        "particle": "immersiveastra:block/hv_photovoltaic_panel", "up": "immersiveastra:block/hv_photovoltaic_panel",
        **{side: "minecraft:block/iron_block" for side in ("down", "north", "south", "west", "east")}}})
    write(ASSETS / "models/item/hv_photovoltaic_panel.json", {"parent": "immersiveastra:block/hv_photovoltaic_panel"})
    write(RESOURCES / "data/immersiveastra/loot_tables/blocks/hv_photovoltaic_panel.json", {
        "type": "minecraft:block", "pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "immersiveastra:hv_photovoltaic_panel"}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    controller_models()
    print("HV locales, seven GT controller models, photovoltaic model/blockstate/loot merged")


if __name__ == "__main__":
    main()
