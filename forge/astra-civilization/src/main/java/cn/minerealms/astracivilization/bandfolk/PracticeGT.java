package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Verified result of a player's setup. No arbitrary machine NBT or commands are recorded. */
final class PracticeGT {
    static String demonstrated(ServerPlayer p,BandData.Band b,HandEntity h) {
        if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || p.getMainHandItem().isEmpty()) return null;
        var at=hit.getBlockPos();
        var l=p.serverLevel();
        if (!at.closerToCenterThan(h.position(),10) || !l.hasChunkAt(at) || !l.mayInteract(p,at)
                || !CrewSpace.mayUse(l,at,b.commander) || !FactoryGT.allowed(l,at,b.commander)) return null;
        for (String key:FactoryFleet.machines(b.workOrder)) {
            var mark=b.workOrder.getCompound(key);
            if (!CrewOrders.samePlace(mark,l,at) || mark.hasUUID("Issuer") && !b.canManage(mark.getUUID("Issuer"))) continue;
            var line=FactoryGT.line(l,at,Direction.from3DDataValue(mark.getInt("Face")),p.getMainHandItem().copyWithCount(1));
            if (line.input()!=null && line.output()!=null && line.batch()!=null && line.problem().isEmpty() && !line.busy())
                return line.batch().id();
        }
        return null;
    }
}
