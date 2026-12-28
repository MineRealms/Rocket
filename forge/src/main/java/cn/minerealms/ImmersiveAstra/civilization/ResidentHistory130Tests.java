package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.NpcReasoning;
import java.util.HashSet;
import net.minecraft.core.BlockPos;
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
public final class ResidentHistory130Tests {
    @GameTest(template="drift_empty",batch="resident130_history")
    public static void repeatedExperienceChangesButDoesNotOverrideDuty(GameTestHelper t) {
        var level=t.getLevel();
        var seen=new HashSet<String>();
        var p=t.absolutePos(new BlockPos(4,3,4));
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            var type=entry.getValue();
            if (!IA.MODID.equals(id.getNamespace()) || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(level) instanceof PathfinderMob mob)) continue;
            var mind=ResidentBehavior.social(mob);
            if (mind==null) continue;
            boolean allowed=ResidentBehavior.volunteer(mob);
            mob.moveTo(p,90,0);
            mind.airIncident(p,"运输");
            mind.airIncident(p,"运输");
            var d=mob.getPersistentData().getCompound("AstraFeelings");
            t.assertTrue(d.getInt("Vigilance")==1,"Repeated alarm "+id);
            d.putLong("IncidentAt",level.getGameTime()-15000);
            d.putLong("Decompression",level.getGameTime()-15000);
            mind.airIncident(p,"运输");
            d.remove("Alarm");
            d.remove("Safety");
            t.assertTrue(mind.emotionalCost("MOON")>0 && mind.emotionalCost("救援")==0
                    && mind.emotionalCost("供氧")==0,"Duty or temperament "+id);
            var site=p.east(6);
            NpcReasoning.failed(mob,"HAUL",site,NpcReasoning.Cause.PATH);
            var cause=mob.getPersistentData().getCompound("AstraDeliberation");
            cause.getList("Evidence",10).getCompound(0).putLong("Time",level.getGameTime()-31);
            NpcReasoning.failed(mob,"HAUL",site,NpcReasoning.Cause.PATH);
            cause.remove("Evidence");
            var restored=(PathfinderMob)type.create(level);
            restored.load(mob.saveWithoutId(new CompoundTag()));
            var memory=ResidentBehavior.social(restored);
            t.assertTrue(memory.biography().contains("习惯先查退路") && memory.emotionalCost("MOON")>0
                    && NpcReasoning.approachCost(restored,"SUPPLY",site)>0
                    && NpcReasoning.approachCost(restored,"SUPPLY",site.above(2))==0
                    && allowed==ResidentBehavior.volunteer(restored) && restored.getTarget()==null,
                    "Persistence changed learning or authority "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT130_HISTORY count={} reload=true authority=true",seen.size());
        t.succeed();
    }
}
