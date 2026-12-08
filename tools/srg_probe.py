"""Resolve debug probe member names from this build's official TSRG2 mapping."""
import gzip
from functools import lru_cache
from pathlib import Path
import re

ROOT = Path(__file__).resolve().parents[1]


@lru_cache(maxsize=1)
def members():
    mapping = ROOT / "forge-1.20.1-47.4.29-mdk/.gradle/mavenizer/repo/net/minecraft/mappings_official/1.20.1-20230612.114412/mappings_official-1.20.1-20230612.114412-map2srg.tsrg.gz"
    selected = {
        "net/minecraft/server/MinecraftServer", "net/minecraft/server/level/ServerPlayer",
        "net/minecraft/server/level/ServerLevel", "net/minecraft/server/level/ServerChunkCache", "net/minecraft/world/entity/Entity",
        "net/minecraft/world/level/Level", "net/minecraft/server/players/PlayerList",
        "net/minecraft/nbt/CompoundTag", "net/minecraft/commands/Commands",
        "net/minecraft/commands/CommandSourceStack", "net/minecraft/util/thread/BlockableEventLoop",
        "net/minecraft/client/Minecraft", "net/minecraft/client/Options", "net/minecraft/client/KeyMapping",
        "net/minecraft/client/OptionInstance", "net/minecraft/client/gui/screens/Screen",
        "net/minecraft/world/phys/Vec3",
        "net/minecraft/world/phys/AABB", "net/minecraft/world/entity/LivingEntity",
        "net/minecraft/world/entity/player/Player",
        "net/minecraft/world/entity/player/Abilities",
        "net/minecraft/world/entity/EntityType",
        "net/minecraft/resources/ResourceKey",
        "net/minecraft/client/renderer/GameRenderer", "net/minecraft/client/Camera",
        "net/minecraft/client/sounds/SoundManager",
    }
    methods, fields, preferred = {}, {}, {}
    owner = None
    with gzip.open(mapping, "rt", encoding="utf-8") as stream:
        if not stream.readline().startswith("tsrg2 "):
            raise RuntimeError("Expected TSRG2 mappings")
        for line in stream:
            if not line.startswith("\t"):
                owner = line.split()[0]
            elif owner in selected and not line.startswith("\t\t"):
                row = line.split()
                if len(row) == 3 and row[1].startswith("(") and owner != "net/minecraft/world/entity/EntityType":
                    methods.setdefault(row[0], set()).add(row[2])
                    if owner == "net/minecraft/world/entity/Entity" and row[0] in {"getX", "getY", "getZ", "getUUID", "createCommandSourceStack"} and row[1].startswith("()"):
                        preferred[row[0]] = row[2]
                    if owner == "net/minecraft/world/entity/Entity" and ((row[0] == "setPos" and row[1] == "(DDD)V")
                            or (row[0] == "setDeltaMovement" and row[1] == "(Lnet/minecraft/world/phys/Vec3;)V")
                            or (row[0] == "restoreFrom" and row[1] == "(Lnet/minecraft/world/entity/Entity;)V")):
                        preferred[row[0]] = row[2]
                    if owner == "net/minecraft/server/players/PlayerList" and row[0] == "getPlayers":
                        preferred[row[0]] = row[2]
                    if owner == "net/minecraft/client/Minecraft" and row[0] == "getInstance":
                        preferred[row[0]] = row[2]
                    if owner == "net/minecraft/world/phys/Vec3" and row[0] == "subtract" and row[1].startswith("(Lnet/minecraft/world/phys/Vec3;"):
                        preferred[row[0]] = row[2]
                    if owner == "net/minecraft/world/phys/AABB" and row[0] == "inflate" and row[1] == "(D)Lnet/minecraft/world/phys/AABB;":
                        preferred[row[0]] = row[2]
                elif len(row) == 2:
                    fields[(owner, row[0])] = row[1]
    unique = {name: next(iter(values)) for name, values in methods.items() if len(values) == 1}
    unique.update(preferred)
    for name in ("name", "run", "toString", "equals", "hashCode", "getClass", "getCurrentServer", "isLoaded", "put", "getLong", "min", "max", "release", "write", "addListener", "size", "isEmpty"):
        unique.pop(name, None)
    # These probes use precisely the UUID and cross-world overloads.
    unique.update(getEntity="m_8791_", teleportTo="m_8999_", getEntitiesOfClass="m_45976_")
    return unique, fields


def srg(source):
    methods, fields = members()
    source = re.sub(r"(?<=\.)([A-Za-z_$][\w$]*)(?=\s*\()", lambda match: methods.get(match[1], match[1]), source)
    source = re.sub(r"(?<=::)([A-Za-z_$][\w$]*)", lambda match: methods.get(match[1], match[1]), source)
    for name in ("player", "level", "options", "gameDirectory", "gameRenderer", "screen"):
        source = source.replace(f"c.{name}", "c." + fields[("net/minecraft/client/Minecraft", name)])
    for name in ("xo", "yo", "zo", "xRotO", "yRotO"):
        source = source.replace(f"view.{name}", "view." + fields[("net/minecraft/world/entity/Entity", name)])
    source = source.replace(").y", ")." + fields[("net/minecraft/world/phys/Vec3", "y")])
    source = source.replace(").flying", ")." + fields[("net/minecraft/world/entity/player/Abilities", "flying")])
    for owner, name in (("net/minecraft/world/phys/Vec3", "ZERO"),
                        ("net/minecraft/world/entity/EntityType", "PIG")):
        source = source.replace(owner.replace('/', '.')+'.'+name,
                                owner.replace('/', '.')+'.'+fields[(owner,name)])
    return source
