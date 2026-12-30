package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;

/** One-shot builds. Only empty, approved cells are eligible; completed cells are never rebuilt by this order. */
final class BaseWorks {
    private BaseWorks() {}
    private static final Set<Block> MATERIALS=Set.of(Blocks.STONE,Blocks.STONE_BRICKS,Blocks.SMOOTH_STONE,Blocks.IRON_BLOCK,
            Blocks.COBBLESTONE,Blocks.POLISHED_ANDESITE,Blocks.DEEPSLATE_BRICKS,Blocks.WHITE_CONCRETE,Blocks.QUARTZ_BLOCK);
    private static final List<BlockPos> PAD=offsets(1), OUTPOST=offsets(2);
    private static final List<BlockPos> VILLAGE=village();
    static List<BlockPos> cells(String design) {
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
            if (level.isOutsideBuildHeight(at) || !level.hasChunkAt(at) || !level.getWorldBorder().isWithinBounds(at) || VillageTerritories.at(level,at)!=null || p!=null && !level.mayInteract(p,at)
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

}
