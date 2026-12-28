package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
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
public final class ResidentHistory140Tests {
    @GameTest(template="drift_empty",batch="resident140_history")
    public static void confidenceFollowsRealAttempts(GameTestHelper t) {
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
            mind.practiced("HAUL",false);
            mind.practiced("HAUL",false);
            var row=mob.getPersistentData().getCompound("AstraResidentLessons").getCompound("Interests").getCompound("DELIVER");
            t.assertTrue(!row.contains("Confidence"),"Duplicate poll "+id);
            row.putLong("At",level.getGameTime()-620);
            mind.practiced("SUPPLY",false);
            t.assertTrue(mind.biography().contains("先听取建议"),"Failure did not trigger reflection "+id);
            row.putLong("At",level.getGameTime()-620);
            mind.practiced("DELIVER",true);
            var restored=(PathfinderMob)type.create(level);
            restored.load(mob.saveWithoutId(new CompoundTag()));
            var memory=ResidentBehavior.social(restored);
            t.assertTrue(memory.biography().contains("先自己试") && restored.getTarget()==null
                    && allowed==ResidentBehavior.volunteer(restored),"Confidence or authority "+id);
            var saved=restored.getPersistentData().getCompound("AstraResidentLessons").getCompound("Interests").getCompound("DELIVER");
            saved.putLong("ConfidenceAt",level.getGameTime()-61L*24000);
            t.assertTrue(!memory.biography().contains("先自己试"),"Never reconsidered "+id);
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.contains("interstellar_banker"),"Profiles "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT140_HISTORY count={} reload=true authority=true",seen.size());
        t.succeed();
    }
}
