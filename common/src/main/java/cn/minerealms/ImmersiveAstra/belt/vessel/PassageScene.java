package cn.minerealms.ImmersiveAstra.belt.vessel;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheCenterPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

/** The ordered marker precedes vanilla respawn. Only send terrain after admission. */
final class PassageScene {
    static void begin(ServerPlayer player, ServerLevel level, Vec3 feet) {
        var tag = new CompoundTag();
        tag.putString("passageFrom",player.level().dimension().location().toString());
        tag.putString("passageTo",level.dimension().location().toString());
        tag.putLong("passageAt",BlockPos.containing(feet).asLong());
        ConsoleLink.send(player,tag);
    }

    static void arrive(ServerPlayer player, ServerLevel level, Vec3 feet) {
        if (player.position().distanceToSqr(feet)>4) return;
        var center = new ChunkPos(player.blockPosition());
        var chunks = level.getChunkSource();
        player.connection.send(new ClientboundSetChunkCacheCenterPacket(center.x,center.z));
        // Prioritize only the already resident, illuminated sections around the aperture.
        // No chunk tickets and no extra GT tick or inventory replication.
        for(int ring=0;ring<=1;ring++)for(int x=-ring;x<=ring;x++)for(int z=-ring;z<=ring;z++){
            if(Math.max(Math.abs(x),Math.abs(z))!=ring)continue;
            var chunk=chunks.getChunkNow(center.x+x,center.z+z);
            if(chunk!=null&&chunk.isLightCorrect())
                player.connection.send(new ClientboundLevelChunkWithLightPacket(chunk,chunks.getLightEngine(),null,null));
        }
    }

    private PassageScene(){}
}
