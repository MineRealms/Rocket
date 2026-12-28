"""Install the local ROCKET extension into a separately copied RocketFlow pack."""
import argparse
from pathlib import Path
import re
import shutil

ROOT = Path(__file__).resolve().parents[1]
DEFAULT_SOURCE = ROOT / ".local-cache/shaderpacks/RocketFlow_ROCKET"
DEFAULT_DEST = ROOT / ".local-cache/production/client/shaderpacks/RocketFlow_ROCKET"
MARKER = "// ROCKET_SHADER_EXTENSION"


def replace_once(text, anchor, replacement, label):
    if text.count(anchor) != 1:
        raise ValueError(f"Unsupported RocketFlow layout: {label} anchor occurs {text.count(anchor)} times")
    return text.replace(anchor, replacement, 1)


def vacuum_patches(pack, changes):
    shaders = pack / "shaders"

    def source(path):
        return changes[path] if path in changes else path.read_text(encoding="utf-8")

    common_path = shaders / "lib/common.glsl"
    common = source(common_path)
    if "uniform int rocketVacuum;" not in common:
        common = replace_once(common, "    uniform int rocketSpacePass;",
            "    uniform int rocketSpacePass;\n"
            "    uniform int rocketVacuum;\n"
            "    #define ROCKET_VACUUM_MODE\n"
            "    bool rocketVacuumMode() {\n"
            "        #ifdef ROCKET_VACUUM_MODE\n"
            "            return rocketVacuum == 1;\n"
            "        #else\n"
            "            return false;\n"
            "        #endif\n"
            "    }", "vacuum uniform and option")
    if "uniform float rocketVacuumWeight;" not in common:
        common = replace_once(common, "    bool rocketVacuumMode() {", """    uniform float rocketVacuumWeight;
    float rocketAirWeight() {
        #ifdef ROCKET_VACUUM_MODE
            if (isEyeInWater == 0) return rocketVacuum == 1 ? 0.0 : 1.0 - rocketVacuumWeight;
        #endif
        return 1.0;
    }
    bool rocketVacuumMode() {""", "continuous vacuum weight")
        common = replace_once(common, "return rocketVacuum == 1;",
                              "return rocketVacuum == 1 || rocketVacuumWeight >= 1.0;", "full vacuum")
    changes[common_path] = common

    space = "rocketVacuumMode()"
    dry_space = space + " && isEyeInWater == 0"
    atmosphere = "lib/atmospherics/"
    fog = atmosphere + "fog/"
    gates = (
        (fog + "mainFog.glsl", "DoBorderFog", dry_space, "return;"),
        (fog + "mainFog.glsl", "DoAtmosphericFog", dry_space, "return;"),
        (fog + "mainFog.glsl", "DoCaveFog", dry_space, "return;"),
        (fog + "bloomFog.glsl", "GetBloomFog", dry_space, "return 1.0;"),
        (fog + "coloredLightFog.glsl", "GetColoredLightFog", dry_space, "return vec3(0.0);"),
        (atmosphere + "volumetricLight.glsl", "GetVolumetricLight", dry_space, "return vec4(0.0);"),
        (atmosphere + "clouds/mainClouds.glsl", "GetClouds", space, "return vec4(0.0);"),
        (atmosphere + "rainbow.glsl", "GetRainbow", space, "return vec3(0.0);"),
        ("lib/materials/materialMethods/wavingBlocks.glsl", "DoWave_Foliage", space, "return;"),
        ("lib/materials/materialMethods/wavingBlocks.glsl", "DoWave_Leaves", space, "return;"),
    )
    for relative, method, condition, action in gates:
        path = shaders / relative
        contents = source(path)
        declarations = list(re.finditer(r"(?m)^([ \t]*)(?:void|float|vec[34]) " + method + r"\([^{}]*\) \{", contents))
        if len(declarations) != 1:
            raise ValueError(f"Unsupported RocketFlow layout: {method} declaration")
        declaration = declarations[0]
        guard = f"\n{declaration[1]}    if ({condition}) {action}"
        if not contents[declaration.end():].startswith(guard):
            contents = replace_once(contents, declaration[0], declaration[0] + guard, method)
        changes[path] = contents

    # Fade all dry air contributions before the physical world changes. Keep
    # liquid, blindness and darkness fog outside this mix.
    path = shaders / (fog + "mainFog.glsl")
    contents = source(path)
    if "// ROCKET_AIR_FADE" not in contents:
        anchor = "    #ifdef CAVE_FOG\n        DoCaveFog(color, lViewPos);"
        contents = replace_once(contents, anchor, """    // ROCKET_AIR_FADE
    vec3 beforeAir = color;
    float beforeFade = skyFade;
""" + anchor, "air fog inputs")
        anchor = "    if (isEyeInWater == 1) DoWaterFog(color, lViewPos);"
        contents = replace_once(contents, anchor, """    color = mix(beforeAir, color, rocketAirWeight());
    skyFade = mix(beforeFade, skyFade, rocketAirWeight());
""" + anchor, "air fog fade")
    changes[path] = contents
    for relative, term in ((fog + "bloomFog.glsl", "bloomFog * bloomFogMult"),
                           (fog + "coloredLightFog.glsl", "pow(lightFog / sampleCount, vec3(0.25))"),
                           (atmosphere + "volumetricLight.glsl", "volumetricLight")):
        path = shaders / relative
        contents = source(path)
        if "rocketAirWeight()" not in contents:
            changes[path] = replace_once(contents, term + ";", term + " * rocketAirWeight();", relative)

    for program, first_line in (("gbuffers_weather", "    vec4 color = texture2D(tex, texCoord);"),
                                ("gbuffers_clouds", "    #if CLOUD_STYLE_DEFINE != 50\n        discard;")):
        path = shaders / f"program/{program}.glsl"
        contents = source(path)
        guard = f"    if ({space}) discard;"
        if guard not in contents:
            anchor = "void main() {\n" + first_line
            contents = replace_once(contents, anchor, f"void main() {{\n{guard}\n{first_line}", program)
        changes[path] = contents

    properties = shaders / "shaders.properties"
    layout = source(properties)
    option = "ROCKET_VACUUM_MODE"
    if option not in layout:
        anchor = next(line for line in layout.splitlines() if line.strip().startswith("screen.FOG_SETTINGS="))
        layout = replace_once(layout, anchor, anchor + " " + option, "fog settings")
    changes[properties] = layout
    language = shaders / "lang/en_US.lang"
    labels = source(language)
    if f"option.{option}=" not in labels:
        labels += (f"\noption.{option}=Automatic Space Vacuum\n"
                   f"option.{option}.comment=Removes air fog, light shafts and weather in vacuum dimensions.\n")
    changes[language] = labels
    return changes


def station_lighting_source(lighting):
    hook = '    blockLighting += rocketLighting(playerPos, worldGeoNormal, lightmap.x);'
    if hook in lighting:
        return lighting
    lighting = replace_once(lighting, "void DoLighting(", '#include "/lib/rocket/station_lighting.glsl"\n\nvoid DoLighting(',
                            "station lighting include")
    return replace_once(lighting, "    blockLighting *= XLIGHT_I;", hook + "\n    blockLighting *= XLIGHT_I;",
                        "station lamp diffuse")


def planet_patches(pack, changes):
    shaders = pack / "shaders"
    common_path = shaders / "lib/common.glsl"
    light_path = shaders / "lib/lighting/mainLighting.glsl"
    fog_path = shaders / "lib/atmospherics/fog/mainFog.glsl"
    properties_path = shaders / "shaders.properties"
    language_path = shaders / "lang/en_US.lang"
    common, lighting, fog, properties, labels = (
        changes[path] if path in changes else path.read_text(encoding="utf-8")
        for path in (common_path, light_path, fog_path, properties_path, language_path)
    )
    option = "ASTRA_PLANET_ENVIRONMENT"
    if f"#define {option}" not in common:
        anchor = "    uniform int rocketSpacePass;"
        common = replace_once(common, anchor, anchor + """
    #define ASTRA_PLANET_ENVIRONMENT
    #define ASTRA_PLANET_UNIFORMS
    uniform float AstraPlanetActive;
    uniform vec3 AstraPlanetSky;
    uniform vec3 AstraPlanetFog;
    uniform vec3 AstraPlanetSun;
    uniform vec3 AstraPlanetSunDirection;
    uniform float AstraPlanetDaylight;
    uniform float AstraPlanetAmbient;
    uniform float AstraPlanetExposure;
    uniform float AstraPlanetOrbitalExposure;""", "planet uniforms")
    if "uniform vec3 AstraPlanetSunDisc;" not in common:
        anchor = "    uniform float AstraPlanetDaylight;"
        common = replace_once(common, anchor, anchor + """
    uniform vec3 AstraPlanetSunDisc;
    uniform vec3 AstraPlanetParentDirection;
    uniform vec3 AstraPlanetSkyBody;
    uniform float AstraPlanetHaze;""", "planet sky discs")
    if "// ASTRA_PLANET_DIFFUSE" not in lighting:
        anchor = "    vec3 finalDiffuse ="
        lighting = replace_once(lighting, anchor, """    // ASTRA_PLANET_DIFFUSE
    #ifdef ASTRA_PLANET_ENVIRONMENT
        if (AstraPlanetActive > 0.5) {
            float exposed = max(smoothstep(0.05, 0.92, lightmap.y), AstraPlanetOrbitalExposure);
            float exposure = 0.7 + 0.3 * sqrt(clamp(AstraPlanetExposure, 0.1, 4.0));
            float gain = exposure * mix(0.72, 1.0, AstraPlanetDaylight);
            vec3 tint = mix(vec3(1.0), AstraPlanetSun, 0.22 * AstraPlanetDaylight);
            vec3 outside = max(sceneLighting * gain * tint, vec3(clamp(AstraPlanetAmbient, 0.08, 0.35)));
            sceneLighting = mix(sceneLighting, outside, exposed);
        }
    #endif
""" + anchor, "planet diffuse floor")
    if "// ROCKET_CONTINUOUS_SUN" not in lighting:
        anchor = "    vec3 finalDiffuse = pow2(directionShade * vanillaAO)"
        lighting = replace_once(lighting, anchor, """    // ROCKET_CONTINUOUS_SUN
    #if defined OVERWORLD && !defined GBUFFERS_WATER && !defined DH_WATER && !defined GBUFFERS_HAND
        if (rocketSpacePass == 1 && AstraPlanetActive == 0.0 && isEyeInWater == 0) {
            // Use physical ascent, never frame count. The two sides of the level swap
            // have unrelated lightmaps, shadow histories and sun angles.
            // Signed 12-bit block Y wraps at 2048. Decouple from the ground
            // lightmap before this boundary, then change the spectrum over the FULL ascent.
            float weight = smoothstep(150.0, 415.0, rocketReferenceAltitude);
            float clearSky = smoothstep(225.0, 1480.0, rocketReferenceAltitude);
            float direct = max(0.0, dot(worldGeoNormal, normalize(AstraSun)));
            vec3 ambient = mix(vec3(0.55,0.61,0.70),vec3(0.19,0.22,0.27),clearSky);
            vec3 sun = mix(vec3(0.55,0.56,0.58),vec3(0.94,0.92,0.87),clearSky);
            vec3 solar = sqrt(ambient + sun * direct);
            sceneLighting = mix(sceneLighting, solar, weight);
            lightHighlight *= 1.0 - weight;
        }
    #endif
""" + anchor, "stable ascent light")
    lighting = lighting.replace("dot(worldGeoNormal, normalize(vec3(-0.48,0.79,0.38)))",
                                "dot(worldGeoNormal, normalize(AstraSun))")
    lighting = lighting.replace("lightHighlight *= 1.0 - 0.90 * weight;", "lightHighlight *= 1.0 - weight;")
    if "// ROCKET_ORBITAL_FILL" not in lighting:
        anchor = "    finalDiffuse = sqrt(max(finalDiffuse, vec3(0.0)));"
        lighting = replace_once(lighting, anchor, """    // ROCKET_ORBITAL_FILL
    #if defined OVERWORLD && !defined GBUFFERS_WATER && !defined DH_WATER && !defined GBUFFERS_HAND
        if (rocketSpacePass == 1 && AstraPlanetActive == 0.0 && isEyeInWater == 0 && rocketReferenceAltitude > 720.0) {
            float orbit = smoothstep(720.0, 1400.0, rocketReferenceAltitude);
            finalDiffuse += orbit * rocketOrbitalFill(worldGeoNormal, vanillaAO, lViewPos);
        }
    #endif
""" + anchor, "Earth orbital fill")
    if "// ASTRA_PLANET_FOG" not in fog:
        anchor = "            color = mix(color, fogColorM, fog);\n\n            #ifndef GBUFFERS_WATER"
        fog = replace_once(fog, anchor, """            // ASTRA_PLANET_FOG
            #ifdef ASTRA_PLANET_ENVIRONMENT
                if (AstraPlanetActive > 0.5 && isEyeInWater == 0)
                    fogColorM = pow(AstraPlanetFog, vec3(2.2)) * mix(0.19, 1.0, AstraPlanetDaylight);
            #endif
""" + anchor, "planet fog palette")
    if option not in properties:
        anchor = next(line for line in properties.splitlines() if line.strip().startswith("screen.FOG_SETTINGS="))
        properties = replace_once(properties, anchor, anchor + " " + option, "planet settings")
    if f"option.{option}=" not in labels:
        labels += (f"\noption.{option}=Astra Planet Lighting\n"
                   f"option.{option}.comment=Uses each planet's own sky, fog and outdoor light.\n")
    changes.update({common_path: common, light_path: lighting, fog_path: fog,
                    properties_path: properties, language_path: labels})
    return changes


def station_window_sky(source):
    # The late sky pass only sees depthtex0. Draw the same sky before transparent
    # panes write depth, keeping their tint, reflections and the opaque frame.
    if "ROCKET_WINDOW_FLIGHT" in source:
        return source
    if "ROCKET_WINDOW_SKY" not in source:
        source = replace_once(source, "//Program//\nvoid main() {\n    vec3 color =",
            '// ROCKET_WINDOW_SKY\n#include "/lib/rocket/station_sky.glsl"\n'
            '//Program//\nvoid main() {\n    vec3 color =', "station sky uniforms")
    else:
        # Upgrade an installed station-only pass.
        begin = source.index("        if (AstraSceneActive > .5 && rocketVacuumMode()")
        end = source.index("        #ifdef DISTANT_HORIZONS\n        } // End of Actual Sky", begin)
        source = source[:begin] + source[end:]
    source = replace_once(source, "// ROCKET_WINDOW_SKY",
                          "// ROCKET_WINDOW_SKY\n// ROCKET_WINDOW_FLIGHT\nuniform float rocketReferenceAltitude;",
                          "window altitude")
    anchor = "        #ifdef DISTANT_HORIZONS\n        } // End of Actual Sky"
    return replace_once(source, anchor, """        if (isEyeInWater == 0 && AstraPlanetActive == 0.0) {
            float windowOrbit = AstraSceneActive > .5 ? 1.0
                    : (rocketSpacePass == 1 ? smoothstep(1160.0, 1510.0, rocketReferenceAltitude) : 0.0);
            if (windowOrbit > 0.0) {
                vec3 windowRay = normalize(mat3(gbufferModelViewInverse) * nViewPos);
                vec3 orbitalSky = astraStationSky(windowRay) * (1.0 - maxBlindnessDarkness);
                color = mix(color, orbitalSky, windowOrbit);
            }
        }
""" + anchor, "station sky behind glass")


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
    # Upgrade packs with the earlier in-entity vapor branch too. After water
    # Oculus has reset entityId, so recognize the dedicated atlas by its two centre opacities.
    vapor_start = "    // ROCKET_VAPOR_SCATTERING"
    exhaust_start = "    // ROCKET_EMISSIVE_EXHAUST"
    if vapor_start in entities:
        start = entities.index(vapor_start)
        entities = entities[:start] + entities[entities.index(exhaust_start, start):]
    vapor = """    // ROCKET_VAPOR_SCATTERING
    if (all(equal(textureSize(tex, 0), ivec2(768, 768)))
            && abs(texelFetch(tex, ivec2(96, 96), 0).a - 246.0/255.0) < .003
            && abs(texelFetch(tex, ivec2(288, 96), 0).a - 192.0/255.0) < .003) {
        if (color.a < 0.012) discard;
        float daylight = mix(0.46, 1.58, smoothstep(-.1, .12, sin(timeAngle * 6.28318531)));
        vec3 mist = pow(max(color.rgb, vec3(0.0)), vec3(1.65)) * daylight;
        gl_FragData[0] = vec4(mist, color.a);
"""
    entities = replace_once(entities, exhaust_start, vapor +
        """        gl_FragData[1] = vec4(0.0, 1.0, 0.0, 0.0);
        gl_FragData[2] = vec4(0.0);
        gl_FragData[3] = vec4(0.0);
        gl_FragData[4] = vec4(0.0);
        return;
    }
    // ROCKET_EMISSIVE_EXHAUST""", "launch vapor scattering")
    # Oculus 1.8 maps entityTranslucentEmissive to ENTITIES_EYES_TRANS.
    # This pass writes only colortex0, leaving the existing water material intact.
    eyes_path = pack / "shaders/program/gbuffers_spidereyes.glsl"
    eyes = eyes_path.read_text(encoding="utf-8")
    sample = "    vec4 color = texture2D(tex, texCoord) * glColor;\n"
    end = "    // ROCKET_VAPOR_END\n"
    if vapor_start in eyes:
        start = eyes.index(vapor_start)
        eyes = eyes[:start] + eyes[eyes.index(end, start) + len(end):]
    # The late orbital sky only covers far depth. Writing the bounding shell
    # of a faint vacuum jet masks the planet even for almost zero alpha.
    # Convert its coverage into stable samples. Rejected samples keep sky depth.
    plasma = """    // ROCKET_PLASMA_COVERAGE
    if (all(equal(textureSize(tex, 0), ivec2(128, 2048)))
            && abs(texelFetch(tex, ivec2(22, 0), 0).a - 140.0/255.0) < .003
            && abs(texelFetch(tex, ivec2(22, 120), 0).a - 2.0/255.0) < .003) {
        if (color.a < .009) discard;
        if (glColor.b > .985 && glColor.a < .38) {
            float coverage = smoothstep(.009, .126, color.a);
            float sampleNoise = fract(52.9829189 * fract(dot(floor(gl_FragCoord.xy), vec2(.06711056, .00583715))));
            if (coverage <= sampleNoise) discard;
            vec3 plasma = mix(vec3(.20,.64,1.42),vec3(1.22,2.04,3.55),coverage);
            gl_FragData[0] = vec4(plasma, 1.0);
            return;
        }
    }
"""
    eyes = replace_once(eyes, sample, sample + vapor + "        return;\n    }\n" + plasma + end,
                        "translucent emissive launch vapor")
    for entity_id, names in (
        (52010, ("crewed_rocket", "hv_unmanned_rocket", "lunar_lander", "lunar_descent_stage", "orbital_ferry")),
        (52011, ("launch_pad", "hv_launch_pad")),
    ):
        line = f"entity.{entity_id}=" + " ".join(f"immersiveastra:{name}" for name in names)
        present = [row.strip() for row in entity_ids.splitlines() if row.strip().startswith(f"entity.{entity_id}=")]
        legacy = f"entity.{entity_id}=immersiveastra:{names[0]}"
        if present == [legacy] or (entity_id == 52010 and present == [line.rsplit(" ", 1)[0]]):
            entity_ids = "\n".join(line if row.strip() == present[0] else row for row in entity_ids.splitlines()) + "\n"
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
    if "// ROCKET_ORBIT_TARGET_GUARD" not in composite:
        source = "    vec3 color = texture2D(colortex0, texCoord).rgb;"
        guard = """    // ROCKET_ORBIT_TARGET_GUARD
    // A mod atlas temporarily bound in place of the full screen scene cannot
    // be sampled with normalized screen UVs. Keep the previous resolved frame.
    #ifdef OVERWORLD
        if (AstraSceneActive > .5 && any(notEqual(textureSize(colortex0, 0), textureSize(depthtex0, 0)))
                && all(equal(textureSize(colortex2, 0), textureSize(depthtex0, 0)))) {
            gl_FragData[0] = vec4(texelFetch(colortex2, texelCoord, 0).rgb, 1.0);
            return;
        }
    #endif
"""
        composite = replace_once(composite, source, guard + source, "orbital frame binding")
    lighting_path = pack / "shaders/lib/lighting/mainLighting.glsl"
    # Match ElevatorClientMeshes.CABLE_LIGHT, outside the vanilla 16-step light grid.
    # colortex6 alpha remains in the entity range, preserving the temporal filter.
    if "// IA_CABLE_STEEL" not in entities:
        entities = replace_once(entities, "in vec2 lmCoord;", "in vec2 lmCoord;\nflat in float iaCable; // IA_CABLE_STEEL", "cable fragment")
        entities = replace_once(entities, "out vec2 lmCoord;", "out vec2 lmCoord;\nflat out float iaCable;", "cable vertex")
        entities = replace_once(entities, "    lmCoord  = GetLightMapCoordinates();",
            "    lmCoord  = GetLightMapCoordinates();\n"
            "    iaCable = float(all(lessThan(abs(gl_MultiTexCoord1.xy - vec2(27.0,239.0)), vec2(0.25))));", "cable light tag")
        entities = replace_once(entities, "vec4(smoothnessD, materialMask, skyLightFactor, 0.0)",
            "vec4(smoothnessD, materialMask, skyLightFactor, 0.25 * iaCable)", "cable material")
    if "// IA_CABLE_FOG" not in deferred:
        anchor = "        DoFog(color, skyFade, lViewPos, playerPos, VdotU, VdotS, dither);"
        deferred = replace_once(deferred, anchor, """        // IA_CABLE_FOG: the elevator extends beyond the terrain draw radius.
        // Retain haze without substituting the sky at the chunk border.
        bool cableSteel = abs(materialData.a - 0.25) < 0.01;
        if (cableSteel && isEyeInWater == 0 && maxBlindnessDarkness < 0.001) {
            float fogSpan = min(160.0, renderDistance * 0.56);
            float opticalLength = fogSpan * (1.0 - exp(-lViewPos / max(fogSpan, 1.0)));
            // Fade the last visible cable sections into the sky at the geometry limit.
            float cableLimit = min(1024.0, 3.2 * far);
            float tip = smoothstep(0.76, 0.99, lViewPos / cableLimit);
            opticalLength = mix(opticalLength, 1.08 * renderDistance, tip);
            DoFog(color, skyFade, opticalLength, playerPos * (opticalLength / max(lViewPos, 0.001)), VdotU, VdotS, dither);
        } else {
""" + anchor + "\n        }", "long cable fog")
    deferred = station_window_sky(deferred)
    deferred = deferred.replace(
        "            windowRay = astraSkyRay(windowRay, normalize(-gbufferModelViewInverse[2].xyz));\n", "")
    changes = vacuum_patches(pack, {common_path: common, deferred_path: deferred, composite_path: composite,
            fog_path: fog, cave_path: cave, entities_path: entities, eyes_path: eyes, entity_ids_path: entity_ids,
            lighting_path: station_lighting_source(lighting_path.read_text(encoding="utf-8"))})
    return planet_patches(pack, changes)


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
    shared_sky = ROOT / "forge/src/main/resources/assets/immersiveastra/shaders/include"
    for name in ("station_sky.glsl", "planet_sky.glsl"):
        shutil.copy2(shared_sky / name, pack / "shaders/lib/rocket" / name)
    if pack != destination:
        shutil.copytree(pack, destination, dirs_exist_ok=True)
    print(f"Installed ROCKET atmosphere: {destination}")
    for path in changes:
        print(path.relative_to(pack))
    print("shaders/lib/rocket/rocket_atmosphere.glsl")


if __name__ == "__main__":
    main()
