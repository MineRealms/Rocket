package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import cn.minerealms.ImmersiveAstra.storage.NpcGroundNavigation;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentRoomTests {
    @GameTest(template="drift_empty",batch="room136_aliens")
    public static void lowDoorFitsThePorterButLunarVillagerUsesSecondExit(GameTestHelper t) {
        var level=t.getLevel();
        var p=t.absolutePos(new BlockPos(5,1,5)).atY(273);
        for (int x=-4;x<=4;x++) for (int z=-3;z<=3;z++) {
            var at=p.offset(x,0,z);
            boolean wall=Math.abs(x)==3 && z!=0 || Math.abs(z)==3;
            level.setBlockAndUpdate(at.below(),Blocks.STONE.defaultBlockState());
            for (int y=0;y<=2;y++) level.setBlockAndUpdate(at.above(y),
                    (wall?Blocks.STONE_BRICKS:Blocks.AIR).defaultBlockState());
        }
        var lintel=p.east(3).above(2);
        level.setBlockAndUpdate(lintel,Blocks.GLASS.defaultBlockState());
        var threat=EntityType.ZOMBIE.create(level);
        threat.setPos(Vec3.atBottomCenterOf(p.north(2)));
        var porter=Civilization.PORTER.get().create(level);
        var lunar=LunarVillage.VILLAGER.get().create(level);
        for (var actor:List.<PathfinderMob>of(porter,lunar)) {
            actor.setNoAi(true);
            actor.setPos(Vec3.atBottomCenterOf(p));
            actor.restrictTo(p,10);
            actor.setOnGround(true);
            t.assertTrue(actor.getNavigation() instanceof NpcGroundNavigation,"Ground traveller lacks shared navigation");
        }
        var low=((NpcGroundNavigation)porter.getNavigation()).escapeRoom(threat,q->q.getX()>=p.getX());
        var high=(NpcGroundNavigation)lunar.getNavigation();
        t.assertTrue(low!=null && low.canReach() && low.getTarget().equals(p.east(4))
                && high.escapeRoom(threat,q->q.getX()>=p.getX())==null,"A two-high door ignored the actual body");
        var west=high.escapeRoom(threat,q->true);
        t.assertTrue(west!=null && west.getTarget().equals(p.west(4)) && level.getBlockState(lintel).is(Blocks.GLASS),
                "Lunar resident ignored the tall west entrance or removed the lintel");
        level.removeBlock(lintel,false);
        var east=high.escapeRoom(threat,q->q.getX()>=p.getX());
        t.assertTrue(east!=null && east.getTarget().equals(p.east(4)),"Did not recheck the enlarged doorway");
        t.succeed();
    }
}
