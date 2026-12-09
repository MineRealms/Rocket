"""Install the local ROCKET extension into a separately copied RocketFlow pack."""
import argparse
from pathlib import Path
import shutil

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = ROOT / ".local-cache/shaderpacks/RocketFlow_ROCKET"
DEFAULT_DEST = ROOT / ".local-cache/production/client/shaderpacks/RocketFlow_ROCKET"
MARKER = "// ROCKET_SHADER_EXTENSION"


def replace_once(text, anchor, replacement, label):
    if text.count(anchor) != 1:
        raise ValueError(f"Unsupported RocketFlow layout: {label} anchor occurs {text.count(anchor)} times")
    return text.replace(anchor, replacement, 1)


def patches(pack):
    common_path = pack / "shaders/lib/common.glsl"
    deferred_path = pack / "shaders/program/deferred1.glsl"
    composite_path = pack / "shaders/program/composite5.glsl"
    fog_path = pack / "shaders/lib/atmospherics/fog/mainFog.glsl"
    cave_path = pack / "shaders/lib/atmospherics/fog/caveFactor.glsl"
    entities_path = pack / "shaders/program/gbuffers_entities.glsl"
    entity_ids_path = pack / "shaders/entity.properties"
    common = common_path.read_text(encoding="utf-8")
    deferred = deferred_path.read_text(encoding="utf-8")
    composite = composite_path.read_text(encoding="utf-8")
    fog = fog_path.read_text(encoding="utf-8")
    cave = cave_path.read_text(encoding="utf-8")
    entities = entities_path.read_text(encoding="utf-8")
    entity_ids = entity_ids_path.read_text(encoding="utf-8")
    if "// ROCKET_MESH_SHADOWS" not in entities:
        entities = replace_once(entities, "    vec4 color = texture2D(tex, texCoord);",
            "    // ROCKET_MESH_SHADOWS\n"
            "    bool rocketMesh = entityId == 52010 || entityId == 52011;\n"
            "    vec4 color = texture2D(tex, texCoord);", "mesh material gate")
        entities = replace_once(entities, "        bool noGeneratedNormals = false;",
            "        bool noGeneratedNormals = rocketMesh;", "authored mesh normals")
        entities = replace_once(entities, "        vec3 geoNormal = normalM;",
            "        vec3 geoNormal = rocketMesh ? normalize(gl_FrontFacing ? normal : -normal) : normalM;",
            "geometric shadow normal")
        entities = replace_once(entities, "                   true, 0, smoothnessG, highlightMult, emission);",
            "                   !rocketMesh, 0, smoothnessG, highlightMult, emission);", "continuous entity shadow bias")
    if "// ROCKET_EMISSIVE_EXHAUST" not in entities:
        entities = replace_once(entities, "    color.rgb = mix(color.rgb, entityColor.rgb, entityColor.a);",
            "    color.rgb = mix(color.rgb, entityColor.rgb, entityColor.a);\n"
            "    // ROCKET_EMISSIVE_EXHAUST\n"
            "    #ifdef GBUFFERS_ENTITIES_GLOWING\n"
            "        if (entityId == 52010) {\n"
            "            if (color.a < 0.02) discard;\n"
            "            gl_FragData[0] = vec4(color.rgb * 3.0, color.a);\n"
            "            gl_FragData[1] = vec4(0.0, 1.0, 0.0, 0.0);\n"
            "            gl_FragData[2] = vec4(0.0);\n"
            "            gl_FragData[3] = vec4(0.0, 0.0, 0.0, 1.0);\n"
            "            gl_FragData[4] = vec4(0.5, 0.5, 1.0, 0.0);\n"
            "            return;\n"
            "        }\n"
            "    #endif", "unlit depth-tested exhaust")
    for entity_id, names in (
        (52010, ("crewed_rocket", "hv_unmanned_rocket", "lunar_lander", "lunar_descent_stage")),
        (52011, ("launch_pad", "hv_launch_pad")),
    ):
        line = f"entity.{entity_id}=" + " ".join(f"immersiveastra:{name}" for name in names)
        present = [row.strip() for row in entity_ids.splitlines() if row.strip().startswith(f"entity.{entity_id}=")]
        legacy = f"entity.{entity_id}=immersiveastra:{names[0]}"
        if present == [legacy]:
            entity_ids = "\n".join(line if row.strip() == legacy else row for row in entity_ids.splitlines()) + "\n"
        elif present and present != [line]:
            raise ValueError(f"RocketFlow entity ID collision: {entity_id}")
        elif not present:
            entity_ids += "\n" + line + "\n"
    if "// ROCKET_CONTINUOUS_FOG_ALTITUDE" not in fog:
        fog = replace_once(fog, "    float GetAtmFogAltitudeFactor(float altitude) {",
            "    float GetAtmFogAltitudeFactor(float altitude) {\n"
            "        // ROCKET_CONTINUOUS_FOG_ALTITUDE\n"
            "        if (rocketSpacePass == 1) altitude += rocketAltitude - cameraPosition.y;",
            "continuous atmospheric fog altitude")
    if "// ROCKET_CONTINUOUS_CAVE_ALTITUDE" not in cave:
        cave = replace_once(cave,
            "        return clamp(1.0 - cameraPosition.y / oceanAltitude, 0.0, 1.0 - eyeBrightnessM);",
            "        // ROCKET_CONTINUOUS_CAVE_ALTITUDE\n"
            "        float altitude = rocketSpacePass == 1 ? rocketAltitude : cameraPosition.y;\n"
            "        return clamp(1.0 - altitude / oceanAltitude, 0.0, 1.0 - eyeBrightnessM);",
            "continuous cave fog altitude")
    if MARKER not in common:
        anchor = '    #include "/lib/uniforms.glsl"'
        common = replace_once(common, anchor, anchor + "\n" + MARKER + "\n"
            "    uniform int rocketWorldTime;\n    uniform int rocketMoonPhase;\n"
            "    #ifdef OVERWORLD\n        #define moonPhase rocketMoonPhase\n    #endif", "uniforms")
        anchor = "    #if SHADOW_QUALITY == -1\n      float timeAngle = worldTime / 24000.0;"
        common = replace_once(common, anchor,
            "    #if defined OVERWORLD\n      float timeAngle = float(rocketWorldTime) / 24000.0;\n"
            "    #elif SHADOW_QUALITY == -1\n      float timeAngle = worldTime / 24000.0;", "Overworld clock")
    if MARKER not in deferred:
        deferred = replace_once(deferred, "//Program//\nvoid main() {\n    vec3 color =", MARKER + "\n"
            '#ifdef OVERWORLD\n#include "/lib/rocket/rocket_atmosphere.glsl"\n#endif\n\n'
            "//Program//\nvoid main() {\n    vec3 color =", "fragment entry")
        anchor = "            color = mix(color, clouds.rgb, clouds.a);"
        deferred = replace_once(deferred, anchor,
            "            #ifdef OVERWORLD\n"
            "                if (isEyeInWater == 0) clouds.a *= 1.0 - smoothstep(180.0, 800.0, rocketAltitude);\n"
            "            #endif\n" + anchor, "cloud fade")
        anchor = "    /*DRAWBUFFERS:054*/"
        deferred = replace_once(deferred, anchor,
            "    #ifdef OVERWORLD\n"
            "        if (z0 >= 0.99999 && skyFade >= 0.99999 && isEyeInWater == 0) {\n"
            "            vec3 rocketRay = normalize(mat3(gbufferModelViewInverse) * nViewPos);\n"
            "            vec3 rocketSun = normalize(mat3(gbufferModelViewInverse) * sunVec);\n"
            "            color = rocketAtmosphere(color, rocketRay, rocketSun);\n"
            "        }\n    #endif\n\n" + anchor, "final sky composite")
    deferred = deferred.replace(
        "                clouds.a *= 1.0 - smoothstep(180.0, 800.0, rocketAltitude);",
        "                if (isEyeInWater == 0) clouds.a *= 1.0 - smoothstep(180.0, 800.0, rocketAltitude);")
    if "uniform float rocketAltitude;" not in common:
        common = replace_once(common, "    uniform int rocketWorldTime;",
                              "    uniform float rocketAltitude;\n    uniform int rocketWorldTime;", "altitude uniform")
    if "uniform int rocketSpacePass;" not in common:
        common = replace_once(common, "    uniform int rocketMoonPhase;",
                              "    uniform int rocketMoonPhase;\n    uniform int rocketSpacePass;", "space-pass uniform")
    if "uniform float rocketCloudWeight;" not in common:
        common = replace_once(common, "    uniform float rocketAltitude;",
                              "    uniform float rocketAltitude;\n    uniform float rocketCloudWeight;", "cloud uniform")
    if "uniform float rocketAnimationTime;" not in common:
        common = replace_once(common, "    uniform float rocketCloudWeight;",
                              "    uniform float rocketCloudWeight;\n    uniform float rocketAnimationTime;", "animation clock uniform")
        common = replace_once(common,
            "    float syncedTime = (worldTime + modifiedWorldDay * 24000) * 0.05;",
            "    float syncedTime = rocketSpacePass == 1 ? rocketAnimationTime\n"
            "        : (worldTime + modifiedWorldDay * 24000) * 0.05;", "continuous animation clock")
    deferred = deferred.replace("1.0 - smoothstep(180.0, 800.0, rocketAltitude)", "rocketCloudWeight")
    deferred = deferred.replace('#ifdef OVERWORLD\n#include "/lib/rocket/rocket_atmosphere.glsl"\n#endif\n\n', "")
    for ray, sun in [("normalize(mat3(gbufferModelViewInverse) * nViewPos)",
                      "normalize(mat3(gbufferModelViewInverse) * sunVec)"),
                     ("rocketViewRay(texCoord)", "rocketSunVector()")]:
        deferred = deferred.replace(
            "    #ifdef OVERWORLD\n"
            "        if (z0 >= 0.99999 && skyFade >= 0.99999 && isEyeInWater == 0) {\n"
            f"            vec3 rocketRay = {ray};\n            vec3 rocketSun = {sun};\n"
            "            color = rocketAtmosphere(color, rocketRay, rocketSun);\n"
            "        }\n    #endif\n\n", "")
    composite = composite.replace('#ifdef OVERWORLD\n#include "/lib/rocket/rocket_atmosphere.glsl"\n#endif\n\n',
                                 '#include "/lib/rocket/rocket_atmosphere.glsl"\n\n')
    if MARKER not in composite:
        composite = replace_once(composite, "//Program//\nvoid main() {\n    vec3 color = texture2D(colortex0, texCoord).rgb;", MARKER + "\n"
            '#include "/lib/rocket/rocket_atmosphere.glsl"\n\n'
            "//Program//\nvoid main() {\n    vec3 color = texture2D(colortex0, texCoord).rgb;", "late composite entry")
        composite = replace_once(composite, "    DoBSLTonemap(color);",
            "    if (texture2D(depthtex0, texCoord).r >= 0.999999 && isEyeInWater == 0) {\n"
            "        color = rocketAtmosphere(color, rocketViewRay(texCoord), rocketSunVector());\n"
            "    }\n\n    DoBSLTonemap(color);", "late atmosphere composite")
    composite = composite.replace(
        "    #ifdef OVERWORLD\n        if (texture2D(depthtex0, texCoord).r >= 0.999999 && isEyeInWater == 0) {\n"
        "            color = rocketAtmosphere(color, rocketViewRay(texCoord), rocketSunVector());\n"
        "        }\n    #endif\n\n    DoBSLTonemap(color);",
        "    if (texture2D(depthtex0, texCoord).r >= 0.999999 && isEyeInWater == 0) {\n"
        "        color = rocketAtmosphere(color, rocketViewRay(texCoord), rocketSunVector());\n"
        "    }\n\n    DoBSLTonemap(color);")
    return {common_path: common, deferred_path: deferred, composite_path: composite,
            fog_path: fog, cave_path: cave, entities_path: entities, entity_ids_path: entity_ids}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", type=Path, default=DEFAULT_SOURCE)
    parser.add_argument("--destination", type=Path, default=DEFAULT_DEST)
    args = parser.parse_args()
    pack, destination = args.source.resolve(), args.destination.resolve()
    cache = (ROOT / ".local-cache").resolve()
    if not pack.is_relative_to(cache) or not destination.is_relative_to(cache):
        parser.error("Source and destination must be local .local-cache copies; the original pack is never patched")
    changes = patches(pack)
    for path, contents in changes.items():
        path.write_text(contents, encoding="utf-8", newline="\n")
    overrides = ROOT / "shaderpack-extension/overrides"
    shutil.copytree(overrides, pack, dirs_exist_ok=True)
    shared_sky = ROOT / "forge-1.20.1-47.4.29-mdk/src/main/resources/assets/immersiveastra/shaders/include/station_sky.glsl"
    shutil.copy2(shared_sky, pack / "shaders/lib/rocket/station_sky.glsl")
    if pack != destination:
        shutil.copytree(pack, destination, dirs_exist_ok=True)
    print(f"Installed ROCKET atmosphere: {destination}")
    for path in changes:
        print(path.relative_to(pack))
    print("shaders/lib/rocket/rocket_atmosphere.glsl")


if __name__ == "__main__":
    main()
