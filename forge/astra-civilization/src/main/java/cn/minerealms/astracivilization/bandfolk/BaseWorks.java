package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import cn.minerealms.astracivilization.storage.NpcStoragePath;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.util.BlockSnapshot;

/** One-shot builds. Only empty, approved cells are eligible; completed cells are never rebuilt by this order. */
final class BaseWorks {
    private BaseWorks() {}
    private static final Set<Block> MATERIALS=Set.of(Blocks.STONE,Blocks.STONE_BRICKS,Blocks.SMOOTH_STONE,Blocks.IRON_BLOCK,
            Blocks.COBBLESTONE,Blocks.POLISHED_ANDESITE,Blocks.DEEPSLATE_BRICKS,Blocks.WHITE_CONCRETE,Blocks.QUARTZ_BLOCK);
    private static final List<BlockPos> PAD=offsets(1), OUTPOST=offsets(2);
    private static final List<BlockPos> VILLAGE=village();
    private static List<BlockPos> cells(String design) {
        return switch (design) { case "平台" -> PAD; case "聚落" -> VILLAGE; default -> OUTPOST; };
    }

    // Two 3x3 open courts facing the street. Fits the existing 64-bit progress mask.
    private static List<BlockPos> village() {
        var plan=new ArrayList<BlockPos>();
        for (int x=-3;x<=3;x++) for (int z=-2;z<=2;z++) {
            if (x==0 || Math.abs(z)<=1) plan.add(new BlockPos(x,0,z));
            if (Math.abs(z)>1 || Math.abs(x)!=3 && Math.abs(z)!=1 || x==0) continue;
            for (int y=1;y<=2;y++) plan.add(new BlockPos(x,y,z));
        }
        return List.copyOf(plan);
    }

    static int materials(String design,ItemStack sample) {
        return Set.of("平台","前哨","聚落").contains(design) && MATERIALS.contains(Block.byItem(sample.getItem()))
                ?cells(design).size():0;
    }
    private static List<BlockPos> offsets(int n) {
        var plan=new ArrayList<BlockPos>();
        for (int y=0;y<=(n==1?0:2);y++) for(int z=-n;z<=n;z++) for(int x=-n;x<=n;x++) {
            if (y>0 && (Math.max(Math.abs(x),Math.abs(z))<n || z==n && x==0)) continue;
            plan.add(new BlockPos(x,y,z));
        }
        return List.copyOf(plan);
    }

    static String plan(ServerPlayer p,BandData.Band band,CompoundTag rule,ItemStack sample,BlockPos center,String design) {
        return validate(p.serverLevel(),p,band,rule,sample,center,design);
    }

    static String validate(net.minecraft.server.level.ServerLevel level,ServerPlayer p,BandData.Band band,
                           CompoundTag rule,ItemStack sample,BlockPos center,String design) {
        if (!Set.of("平台","前哨","聚落").contains(design)) return "请选择 平台、前哨或聚落";
        if (!MATERIALS.contains(Block.byItem(sample.getItem()))) return "请用铁块、石砖等普通结构材料";
        var plan=cells(design);
        for(var offset:plan) {
            var at=center.offset(offset);
            if (level.isOutsideBuildHeight(at) || !HandTerrain.editable(level,at) || p!=null && !level.mayInteract(p,at)
                    || !CrewSpace.mayUse(level,at,band.commander) || !level.isEmptyBlock(at) || level.getBlockEntity(at)!=null
                    || !level.getFluidState(at).isEmpty() || at.getY()==center.getY()
                    && !level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP))
                return "需获授权、平整且无阻挡的地基 "+at.toShortString();
        }
        rule.putString("Design",design);
        rule.putLong("Center",center.asLong());
        rule.putInt("Target",plan.size());
        return null;
    }

    static void step(CrewOrder w,CompoundTag rule) {
        int count=rule.getInt("Placed"), left=rule.getInt("Target")-count;
        var hand=w.bag.getItem(0);
        if (left==0 || w.stage().equals("退建材")) {
            if (!hand.isEmpty()) {
                var box=w.box("仓库");
                if (box==null) return;
                w.put(box,0,64);
                if (!w.bag.isEmpty()) { w.pause("请清理退料空间");return; }
            }
            if (left==0) {
                rule.putBoolean("Done",true);
                PlanetSupply.finish(w,rule,"建设完成");
            } else {
                PlanetSupply.finish(w,rule,"工地受阻 "+rule.getString("Obstacle"));
                rule.putLong("After",w.now+300);
            }
            return;
        }
        if (hand.isEmpty()) {
            var box=w.box("仓库");
            if (box==null) return;
            if (w.take("仓库",box,w.product,Math.min(16,left),0)==0) {
                PlanetSupply.finish(w,rule,"等待基地建材");
                return;
            }
            w.stage("基地施工");
            return;
        }
        var block=Block.byItem(hand.getItem());
        if (!CrewOrder.same(hand,w.product) || !MATERIALS.contains(block)) { w.pause("请核对基地建材");return; }
        var level=w.level;
        var center=BlockPos.of(rule.getLong("Center"));
        var plan=cells(rule.getString("Design"));
        long mask=rule.getLong("Mask");
        // A builder standing inside a prospective cell must be able to lay the next clear one first.
        int chosen=-1;
        double distance=Double.MAX_VALUE;
        var issuer=level.getServer().getPlayerList().getPlayer(rule.getUUID("Issuer"));
        for (int i=0;i<plan.size();i++) {
            if ((mask&(1L<<i))!=0) continue;
            var at=center.offset(plan.get(i));
            var d=w.hand.distanceToSqr(at.getCenter());
            if (d>=distance || !level.hasChunkAt(at) || !level.isEmptyBlock(at)
                    || !level.getBlockState(at.below()).isFaceSturdy(level,at.below(),Direction.UP)
                    || at.getY()>center.getY() && !level.getBlockState(at.below()).is(block)
                    || !level.getEntities((net.minecraft.world.entity.Entity)null,new AABB(at),e->e.isAlive() && !e.isSpectator()).isEmpty()) continue;
            chosen=i;distance=d;
        }
        int index=chosen<0?Long.numberOfTrailingZeros(~mask):chosen;
        if (index>=plan.size()) { w.pause("请核对基地建设清单");return; }
        var at=center.offset(plan.get(index));
        if (chosen<0 || !HandTerrain.editable(level,at) || level.getBlockEntity(at)!=null
                || !level.getFluidState(at).isEmpty() || !CrewSpace.mayUse(level,at,w.band.commander)
                || issuer!=null && issuer.level()==level && !level.mayInteract(issuer,at)) {
            blocked(w,rule,at);return;
        }
        // Reaching upwards is measured from the eyes. The navigator can stop a
        // fraction of a block before the exact centre of a valid standing cell.
        var eyes=w.hand.getEyePosition();
        if (at.closerToCenterThan(eyes,2.75) && at.closerToCenterThan(w.hand.position(),3.75)
                && NpcStoragePath.canReachFrom(level,w.hand,at,eyes)) {
            w.hand.getNavigation().stop();
            w.hand.jobs.routeTicks=0;
        } else if (!w.reach("工地",at)) {
            if (w.hand.brain.routeDeferred(at)) blocked(w,rule,at);
            return;
        }
        var before=BlockSnapshot.create(level.dimension(),level,at);
        if (!level.isEmptyBlock(at) || !level.setBlock(at,block.defaultBlockState(),Block.UPDATE_CLIENTS)) {
            blocked(w,rule,at);return;
        }
        if (ColonyWorks.denied(w,before) || !level.getBlockState(at).is(block)) {
            if (level.getBlockState(at).is(block)) {
                boolean old=level.restoringBlockSnapshots;
                level.restoringBlockSnapshots=true;
                try { before.restore(true,false); } finally { level.restoringBlockSnapshots=old; }
            }
            blocked(w,rule,at);return;
        }
        hand.shrink(1);
        rule.putLong("Mask",mask|(1L<<chosen));
        rule.putInt("Placed",count+1);
        rule.putString("Note",w.hand.getName().getString()+" 施工中");
        w.job.putInt("Need",left-1);
        level.blockUpdated(at,block);
        w.hand.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        if (left==1) { rule.putBoolean("Done",true);PlanetSupply.finish(w,rule,"建设完成"); }
    }

    private static void blocked(CrewOrder w,CompoundTag rule,BlockPos at) {
        rule.putString("Obstacle",at.toShortString());
        w.stage("退建材");
        w.pause("工地受阻，保留原结构并退料 "+at.toShortString());
    }
}
