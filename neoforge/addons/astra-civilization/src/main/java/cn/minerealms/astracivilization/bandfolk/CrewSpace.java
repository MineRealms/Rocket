package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import java.lang.reflect.Method;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

/** The optional host implements this small NBT protocol. Never links host classes on a Bandfolk-only server. */
final class CrewSpace {
    private static Method endpoint;
    private static boolean missing;

    static CompoundTag call(String op,ServerLevel level,BlockPos pos,LivingEntity who,UUID owner) {
        if (!missing && ModList.get().isLoaded("immersiveastra")) {
            try {
                if (endpoint == null) endpoint = Class.forName("cn.minerealms.ImmersiveAstra.environment.CrewPort")
                        .getMethod("request",String.class,ServerLevel.class,BlockPos.class,LivingEntity.class,UUID.class);
                return (CompoundTag)endpoint.invoke(null,op,level,pos,who,owner);
            } catch (ReflectiveOperationException ex) {
                missing = !(ex instanceof java.lang.reflect.InvocationTargetException);
                com.mojang.logging.LogUtils.getLogger().warn("Crew transport bridge unavailable for {}", op, ex);
            }
        }
        return new CompoundTag();
    }

    static boolean mayUse(ServerLevel level,BlockPos pos,UUID owner) {
        if (!ModList.get().isLoaded("immersiveastra")) return true;
        var tag = call("access",level,pos,null,owner);
        return tag.getBoolean("Allow") || !tag.contains("Allow") && level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
    }


    static int air(HandEntity hand) {
        return call("suit",(ServerLevel)hand.level(),hand.blockPosition(),hand,hand.commander()).getInt("Seconds");
    }

    static boolean safe(ServerLevel level, BlockPos at, HandEntity hand) {
        if (!level.hasChunkAt(at)) return false;
        if (!ModList.get().isLoaded("immersiveastra")) return level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD);
        return call("depot",level,at,null,hand.commander()).getBoolean("Gravity")
                && (air(hand)>=60 || call("environment",level,at,null,hand.commander()).getBoolean("Safe"));
    }

    static CompoundTag freight(String operation,ServerLevel level,BlockPos at,UUID owner,ItemStack sample,CompoundTag request) {
        if (level==null || !ModList.get().isLoaded("immersiveastra")) return new CompoundTag();
        try {
            var method=Class.forName("cn.minerealms.ImmersiveAstra.freight.FreightData")
                    .getMethod(operation,ServerLevel.class,BlockPos.class,UUID.class,ItemStack.class,CompoundTag.class);
            return (CompoundTag)method.invoke(null,level,at,owner,sample,request);
        } catch (ReflectiveOperationException ex) {
            com.mojang.logging.LogUtils.getLogger().warn("Crew freight bridge unavailable for {}",operation,ex);
            return new CompoundTag();
        }
    }
}
