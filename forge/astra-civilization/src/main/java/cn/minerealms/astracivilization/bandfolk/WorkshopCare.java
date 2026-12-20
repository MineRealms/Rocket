package cn.minerealms.astracivilization.bandfolk;

import java.util.Comparator;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.items.ItemHandlerHelper;

/** Residents use only donated supplies, never an employer's boxes or tickets. */
final class WorkshopCare {
    static String register(ServerPlayer player,String command) {
        var level=player.serverLevel();
        var home=VillageTerritories.at(level,player.blockPosition());
        if (home==null || !home.permits(player.getUUID())) return "请在有雇佣权的城邦内登记";
        if (command.equals("公共维护仓")) {
            if (!(player.pick(5,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                    || !home.protects(hit.getBlockPos()) || !FactoryGT.hatch(level,hit.getBlockPos())
                    || !FactoryGT.allowed(level,hit.getBlockPos(),player.getUUID())) return "请指向本城邦内获授权的格雷维护仓";
            home.publicHatch=hit.getBlockPos().immutable();
            home.hatchOwner=player.getUUID();
            VillageTerritories.get(level).setDirty();
            return "已登记公共工坊 "+home.publicHatch.toShortString();
        }
        var held=player.getMainHandItem();
        if (home.publicHatch==null || !CrewOrder.same(held,FactoryGT.tape())) return "请先登记公共维护仓并手持格雷胶带";
        var local=level.getEntitiesOfClass(HandEntity.class,player.getBoundingBox().inflate(6),
                h -> h.isAlive() && h.commander()==null && !h.wasHired() && !h.isBaby()
                        && VillageRules.home(h)==home && player.hasLineOfSight(h) && h.getInventory().canAddItem(held.copyWithCount(1)))
                .stream().min(Comparator.comparingDouble(h->h.distanceToSqr(player))).orElse(null);
        if (local==null) return "附近没有能接收物资的本地常住居民";
        if (!local.getInventory().addItem(held.copyWithCount(1)).isEmpty()) return "居民背包已满";
        held.shrink(1);
        return "已捐给 "+local.getName().getString()+" 一卷胶带";
    }

    static boolean tick(ServerLevel level,HandEntity hand) {
        if ((hand.tickCount+hand.getId())%40!=0 || hand.commander()!=null || hand.isBaby()) return false;
        var village=VillageRules.home(hand);
        if (village==null || village.publicHatch==null || !village.permits(village.hatchOwner)) return false;
        var pos=village.publicHatch;
        if (!village.protects(pos) || !village.contains(hand.blockPosition()) || !pos.closerToCenterThan(hand.position(),12)
                || !level.hasChunkAt(pos) || !ForgeEventFactory.getMobGriefingEvent(level,hand)) return false;
        var tape=FactoryGT.tape();
        for (int i=0;i<hand.getInventory().getContainerSize();i++) {
            var stack=hand.getInventory().getItem(i);
            if (!CrewOrder.same(stack,tape)) continue;
            if (!HandStorage.inReach(level,hand,pos)) {
                if (!cn.minerealms.astracivilization.storage.NpcStoragePath.canReachFrom(level,hand,pos,hand.getEyePosition())
                        || !FactoryGT.broken(level,pos)) return false;
                return hand.brain.walkToStorage(pos,0.9);
            }
            if (!FactoryGT.allowed(level,pos,village.hatchOwner) || !FactoryGT.broken(level,pos)) return false;
            var handler=FactoryGT.port(level,pos,net.minecraft.core.Direction.UP);
            if (handler==null || !ItemHandlerHelper.insertItem(handler,stack.copyWithCount(1),true).isEmpty()
                    || !ItemHandlerHelper.insertItem(handler,stack.copyWithCount(1),false).isEmpty()) return false;
            stack.shrink(1);
            hand.getInventory().setChanged();
            return true;
        }
        return false;
    }
    private WorkshopCare() {}
}
