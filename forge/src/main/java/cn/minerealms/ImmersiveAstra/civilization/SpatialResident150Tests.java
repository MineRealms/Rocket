package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import java.util.ArrayList;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class SpatialResident150Tests {
    private static void stand(PathfinderMob actor,BlockPos feet) {
        actor.setPos(Vec3.atBottomCenterOf(feet));
        actor.setDeltaMovement(Vec3.ZERO);
        actor.setOnGround(true);
    }

    @GameTest(template="drift_empty",batch="spatial150_resident")
    public static void alienPorterUsesVisitedWorkshopFloorAndChecksTheNewBarrier(GameTestHelper t) {
        var level=t.getLevel();
        var at=t.absolutePos(new BlockPos(6,3,6)).atY(level.getMaxBuildHeight()-46);
        for (var p:BlockPos.betweenClosed(at.west(4).north(4),at.east(4).south(4))) {
            level.setBlock(p.below(),Blocks.STONE.defaultBlockState(),2);
            for (int i=0;i<=2;i++) level.setBlock(p.above(i),Blocks.AIR.defaultBlockState(),2);
        }
        var worker=Civilization.PORTER.get().create(level);
        worker.setNoAi(true);
        worker.restrictTo(at,14);
        var station=at.north();
        level.setBlockAndUpdate(station,Blocks.SMITHING_TABLE.defaultBlockState());
        var nodes=new ArrayList<Node>();
        for (int i=4;i>=0;i--) nodes.add(new Node(at.getX()-i,at.getY(),at.getZ()));
        stand(worker,at.west(4));
        var nav=(NpcGroundNavigation)worker.getNavigation();
        t.assertTrue(nav.moveTo(new Path(nodes,at,true),.9),"Could not start the real porter navigation");
        for (int i=4;i>=0;i--) {stand(worker,at.west(i));nav.tick();}
        nav.stop();
        new ResidentMind(worker).route(at.west(4),station,true,20);
        var copy=Civilization.PORTER.get().create(level);
        copy.load(worker.saveWithoutId(new CompoundTag()));
        copy.restrictTo(at,14);
        stand(copy,at.south(4));
        var ground=(NpcGroundNavigation)copy.getNavigation();
        var sites=Set.of(at.north(4));
        var route=ground.learnedPath(null,sites);
        t.assertTrue(route!=null && route.canReach() && route.getTarget().equals(at.north(4)),
                "Alien could not use the surveyed floor after reload");
        for (int x=-4;x<=4;x++) level.setBlockAndUpdate(at.south(2).east(x),Blocks.OAK_FENCE.defaultBlockState());
        t.assertTrue(ground.learnedPath(null,sites)==null,"Porter crossed a closed fence or left the visited area");
        level.removeBlock(at.south(2).east(2),false);
        var detour=ground.learnedPath(null,sites);
        t.assertTrue(detour!=null && detour.canReach() && level.getBlockState(at.south(2)).is(Blocks.OAK_FENCE),
                "Did not use the reopened passage, or removed the fence");
        t.succeed();
    }
}
