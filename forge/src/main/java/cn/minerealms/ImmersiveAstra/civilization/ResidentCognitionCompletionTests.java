package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcDeliberation;
import java.util.HashSet;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class ResidentCognitionCompletionTests {
    @GameTest(template="drift_empty",batch="resident140_cognition")
    public static void independentExperienceAndTransfer(GameTestHelper t) {
        var level=t.getLevel();
        var destination=level.getServer().getLevel(cn.minerealms.ImmersiveAstra.venus.VenusContent.VENUS);
        t.assertTrue(destination!=null && destination!=level,"Requires Venus as a separate destination");
        var seen=new HashSet<String>();
        long now=level.getGameTime();
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob)) continue;
            var mind=ResidentBehavior.social(mob);
            if (mind==null) continue;
            boolean eligible=ResidentBehavior.volunteer(mob);
            for(boolean ok:new boolean[]{false,false,true,true,true,true}) {
                mind.practiced("HAUL",ok);
                var row=mob.getPersistentData().getCompound("AstraResidentLessons").getCompound("Interests").getCompound("DELIVER");
                row.putLong("At",now-620);
            }
            for (int i=0;i<3;i++) {
                NpcDeliberation.outcome(mob,"HAUL",true,60);
                var d=mob.getPersistentData().getCompound("AstraDeliberation");
                d.getCompound("物流").putLong("When",now-620);
                d.getCompound("PracticeByTask").getCompound("HAUL").putLong("At",now-620);
            }
            var copy=(PathfinderMob)type.create(level);
            copy.load(mob.saveWithoutId(new CompoundTag()));
            var restored=ResidentBehavior.social(copy);
            var history=copy.getPersistentData().getCompound("AstraDeliberation");
            history.getCompound("物流").putLong("When",now-24001);
            t.assertTrue(restored.biography().contains("近四次做成4次") && restored.biography().contains("遇阻愿意多试一次")
                    && NpcDeliberation.familiarity(copy,"SUPPLY")>0 && NpcDeliberation.familiarity(copy,"REPAIR")==0,
                    "No compressed or transferred experience "+id);
            NpcDeliberation.outcome(copy,"SUPPLY",false,50);
            NpcDeliberation.outcome(copy,"HAUL",true,30);
            NpcDeliberation.outcome(copy,"联产备料",true,30);
            t.assertTrue(NpcDeliberation.familiarity(copy,"SUPPLY")==0 && NpcDeliberation.familiarity(copy,"DELIVER")>0,
                    "A failed receiving task was renewed by unrelated successes "+id);
            var book=copy.getPersistentData().getCompound("AstraResidentLessons");
            double study=restored.disposition("STUDY"),aid=restored.disposition("AID");
            book.getCompound("Tenacity").putLong("At",now-61L*24000);
            t.assertTrue(restored.disposition("STUDY")>study && aid==restored.disposition("AID")
                    && eligible==ResidentBehavior.volunteer(copy) && copy.getTarget()==null,
                    "Temperament did not influence learning independently of permissions "+id);
            var origin=new net.minecraft.core.BlockPos(18,80,17);
            var goal=origin.east(7);
            copy.moveTo(origin,0,0);
            restored.airIncident(origin,"缺氧撤离");
            var traveller=(PathfinderMob)type.create(destination);
            traveller.load(copy.saveWithoutId(new CompoundTag()));
            var abroad=ResidentBehavior.social(traveller);
            boolean permitted=ResidentBehavior.volunteer(traveller);
            double before=abroad.disposition("EXPLORE");
            t.assertTrue(abroad.checkAir(goal) && abroad.routeRisk(goal,"远行")==0
                    && NpcDeliberation.familiarity(traveller,"DELIVER")==0,
                    "Failed to separate local history from survival precaution "+id);
            abroad.airCheck(true);
            traveller.moveTo(goal,0,0);
            abroad.safePassage(goal);
            t.assertTrue(abroad.disposition("EXPLORE")>before && abroad.checkAir(origin)
                    && traveller.getTarget()==null && permitted==ResidentBehavior.volunteer(traveller),
                    "Local proof became permission or skipped future checks "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT140_COGNITION count={} compressed=true transfer=true destination=venus foreignAir=true",seen.size());
        t.succeed();
    }
}
