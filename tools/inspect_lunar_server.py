"""Read authoritative vehicle poses through the local test server debug bridge."""
import json
import socket
import sys
from pathlib import Path

PROFILE=Path(__file__).resolve().parents[1]/".local-cache/gcyr-lunar-server"
CODE="""
net.minecraft.server.MinecraftServer server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
StringBuilder out = new StringBuilder();
for (net.minecraft.server.level.ServerLevel level : server.getAllLevels()) {
    for (net.minecraft.world.entity.Entity entity : level.getAllEntities()) {
        if (entity instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity) {
            cn.minerealms.ImmersiveAstra.hv.HvRocketEntity craft = (cn.minerealms.ImmersiveAstra.hv.HvRocketEntity) entity;
            if (!craft.isDebris()) out.append(level.getClass().getMethod("m_46472_").invoke(level)).append(" ").append(craft.state()).append(" pos=").append(entity.getClass().getMethod("m_20182_").invoke(entity)).append(" tick=").append(entity.getClass().getField("f_19797_").get(entity)).append("\\n");
        }
    }
}
return out.toString();
"""

if __name__=="__main__":
    code="net.minecraft.server.MinecraftServer server=net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer(); server.getClass().getMethod(\"m_7570_\", boolean.class).invoke(server,false); return \"shutdown requested\";" if "--stop" in sys.argv else CODE
    request={"token":(PROFILE/"RosettaRemoteDebugBridge/remote-token.txt").read_text().strip(),"cmd":"exec","args":{"code":code}}
    with socket.create_connection(("127.0.0.1",48796),timeout=30) as connection:
        connection.sendall((json.dumps(request)+"\n").encode())
        print(connection.makefile("r",encoding="utf-8").readline())
