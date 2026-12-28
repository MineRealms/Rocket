package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentImitation120Tests {
    private static CompoundTag notes(PathfinderMob who) {
        return who.getPersistentData().getCompound("AstraResidentLessons");
    }

    @GameTest(template="drift_empty",batch="resident120_imitation")
    public static void localLearningAcrossCivilizations(GameTestHelper t) {
        var level=t.getLevel();
        level.setDayTime(3000);
        var center=t.absolutePos(new BlockPos(18,3,15));
        var site=center.offset(6-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=level.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(level.isPositionEntityTicking(site)
                && level.areEntitiesLoaded(chunk.toLong()),"Resident teaching section is not ticking"))
            .thenExecute(()->{
                try {
                    for (var p:BlockPos.betweenClosed(site.offset(-2,-1,-2),site.offset(4,-1,2))) {
                        level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                        for (int h=1;h<=4;h++) level.setBlockAndUpdate(p.above(h),Blocks.AIR.defaultBlockState());
                    }
                    verify(t,site);
                } finally {
                    if (forced) level.setChunkForced(chunk.x,chunk.z,false);
                }
            }).thenSucceed();
    }

    // Inject the same two completed-work callbacks used by the wood planner.
    // This proves perception and transfer, not permission to construct a building.
    private static void verify(GameTestHelper t,BlockPos site) {
        var level=t.getLevel();
        var seen=new HashSet<String>();
        String stairs="wood/minecraft:oak_stairs", other="wood/minecraft:spruce_stairs";
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob learner)) continue;
            var apprentice=ResidentBehavior.social(learner);
            if (apprentice==null) continue;
            var teacher=(PathfinderMob)type.create(level);
            var source=new ResidentMind(teacher);
            var student=new ResidentMind(learner);
            learner.moveTo(site.east(2),90,0);
            learner.setYHeadRot(90);
            learner.setOnGround(true);
            teacher.moveTo(site,-90,0);
            teacher.setOnGround(true);
            teacher.setYHeadRot(-90);
            boolean allowed=ResidentBehavior.volunteer(learner);
            t.assertTrue(level.addFreshEntity(learner),"Could not index "+id);
            try {
                for (int i=0;i<3;i++) source.social.receipt(apprentice,true);
                source.result(stairs,true,8);
                source.social.idle(level,PathfinderMob.class,h->h==learner?apprentice:null);
                long old=level.getGameTime()-1;
                notes(teacher).getCompound("ShowPupil").putLong("At",old);
                notes(learner).getCompound("WatchTeacher").putLong("At",old);
                source.result(stairs,true,8);
                var tip=notes(learner).getCompound("Advice").getCompound("Plan/"+stairs);
                t.assertTrue(tip.contains("Cut") && !notes(learner).contains("Plan"),
                        "No visible live cut or invented practice "+id+" "+tip);
                student.result(stairs,true,8);
                double preferred=student.workCost(other,site);
                var saved=learner.saveWithoutId(new CompoundTag());
                var copy=(PathfinderMob)type.create(level);
                copy.load(saved);
                var restored=new ResidentMind(copy);
                t.assertTrue(preferred==restored.workCost(other,site),"Lost preference "+id);
                notes(copy).remove("VerifiedExample");
                t.assertTrue(preferred<restored.workCost(other,site),"Missing analogue "+id);
                student.result(other,false,6);
                t.assertTrue(!notes(learner).contains("VerifiedExample") && student.mentorWeight(teacher.getUUID(),"Plan",stairs)>1
                        && allowed==ResidentBehavior.volunteer(learner) && learner.getTarget()==null,
                        "Learning changed authority, trust or allegiance "+id);
                seen.add(id.getPath());
            } finally {
                learner.discard();
            }
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Missing profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT120_IMITATION count={} reload=true transfer=true correction=true",seen.size());
    }
}
