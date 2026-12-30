package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcGaze;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.ResidentPose;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

/** Exercise the public pose for every resident, without loading client models on the server. */
final class ResidentMotionChecks {
    private static NpcGaze sample(ResidentPose p,int age) {
        var pose=new ResidentPose(p.mood(),p.intensity(),age,p.style(),"NONE",255,false,p.cues(),0,36);
        return NpcGaze.sample(pose,1,100+age,0);
    }

    static void retry(GameTestHelper test) {
        var level=test.getLevel();
        level.setDayTime(3000);
        int count=0;
        var seen=new java.util.HashSet<String>();
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob) || ResidentBehavior.social(mob)==null) continue;
            mob.setNoAi(true);
            NpcLifeMap.learn(mob,"HAUL",false,24);
            var setback=ResidentPose.read(mob);
            test.assertTrue(setback.workingThrough() && setback.doubtful()
                    && sample(setback,13).reaction().retreat()>0 && sample(setback,13).feeling().press()>0
                    && sample(setback,13).feeling().smile()==0,"No setback for "+id+" "+setback);
            NpcLifeMap.learn(mob,"DELIVER",true,26);
            var retry=ResidentPose.read(mob);
            int courage=NpcLifeMap.courage(mob);
            test.assertTrue(retry.workingThrough() && !retry.doubtful() && retry.cautious()==(courage<45)
                    && retry.decisive()==(courage>=60) && sample(retry,6).reaction().inspect()>0
                    && sample(retry,6).reaction().soften()==0 && sample(retry,21).motion().exhale()>.6f
                    && sample(retry,35).reaction().soften()>.75f && sample(retry,6).feeling().smile()==0
                    && sample(retry,35).feeling().smile()>.5f,"Incorrect recovery for "+id+" "+retry);
            mob.setHealth(mob.getMaxHealth()*.1f);
            var alarm=ResidentPose.read(mob);
            test.assertTrue(alarm.scanning() && sample(alarm,11).feeling().concern()>.9f
                    && sample(alarm,11).feeling().smile()==0,"Recovery overrode alarm for "+id);
            seen.add(id.getPath());
            count++;
        }
        test.assertTrue(count>=33 && seen.containsAll(java.util.List.of("interstellar_banker",
                "interstellar_trader","ceres_black_marketeer","exchange_guard")),
                "Missing merchant, guard or resident pose, found "+seen);
        test.succeed();
    }
}
