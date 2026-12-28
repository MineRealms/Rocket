package cn.minerealms.ImmersiveAstra.environment.industry;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvagePlatform;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import java.lang.reflect.Method;
import java.util.UUID;

/** Optional FTB Chunks border. On an unknown API, do not start a raid. Never create a claim. */
final class IndustryClaims {
    private static boolean unavailable;
    static boolean allowed(ServerLevel level, ServerPlayer owner, BlockPos at) {
        if (!SalvagePlatform.loaded("ftbchunks"))return true;
        if(unavailable)return false;
        try {
            Class<?> api=Class.forName("dev.ftb.mods.ftbchunks.api.FTBChunksAPI");
            Object manager=api.getMethod("api").invoke(null);
            Object claims=api.getMethod("getManager").invoke(manager);
            Class<?> dim=Class.forName("dev.ftb.mods.ftblibrary.math.ChunkDimPos");
            Object key=dim.getConstructor(net.minecraft.resources.ResourceKey.class,int.class,int.class)
                    .newInstance(level.dimension(),at.getX()>>4,at.getZ()>>4);
            Method get=claims.getClass().getMethod("getChunk",dim);
            Object chunk=get.invoke(claims,key);
            if(chunk==null)return true;
            Object teamData=chunk.getClass().getMethod("getTeamData").invoke(chunk);
            Object team=teamData.getClass().getMethod("getTeam").invoke(teamData);
            return Boolean.TRUE.equals(team.getClass().getMethod("isMember",UUID.class).invoke(team,owner.getUUID()));
        } catch(ReflectiveOperationException|RuntimeException|LinkageError e) {
            unavailable=true;
            LogUtils.getLogger().warn("IA cannot verify FTB Chunks access, suppressing industrial patrols",e);
            return false;
        }
    }
}