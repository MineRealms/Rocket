package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import java.util.TreeSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ResidentLife160Tests {
    @GameTest(template="drift_empty",batch="resident160_life")
    public static void residentMemoriesPreserveSpeciesAndRights(GameTestHelper t) {
        var seen=new TreeSet<String>();
        for (var type:BuiltInRegistries.ENTITY_TYPE) {
            var id=BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (!id.getNamespace().equals("immersiveastra") || !DefaultAttributes.hasSupplier(type)
                    || !(type.create(t.getLevel()) instanceof PathfinderMob actor) || ResidentBehavior.social(actor)==null) continue;
            boolean before=actor instanceof ResidentBehavior.Resident r && r.protectsTerritory();
            var name=actor.getName();
            double strength=actor.getMaxHealth();
            NpcLifeMap.learn(actor,"HAUL",false,38);
            int stress=NpcLifeMap.tension(actor);
            NpcLifeMap.learn(actor,"DELIVER",true,74);
            var loaded=(PathfinderMob)type.create(t.getLevel());
            loaded.load(actor.saveWithoutId(new CompoundTag()));
            t.assertTrue(NpcLifeMap.cost(loaded,"SUPPLY")<0 && NpcLifeMap.cost(loaded,"REPAIR")==0
                    && NpcLifeMap.tension(loaded)<stress && NpcLifeMap.describe(loaded).contains("克服困难"),
                    "Failed to recall a verified recovery for "+id);
            t.assertTrue(loaded.getType()==type && loaded.getName().equals(name) && loaded.getMaxHealth()==strength
                    && before==(loaded instanceof ResidentBehavior.Resident r && r.protectsTerritory()),"Lessons changed role or ability "+id);
            seen.add(id.getPath());
        }
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT160_LIFE count={} ids={}",seen.size(),seen);
        t.assertTrue(seen.size()>=33 && seen.containsAll(java.util.List.of("interstellar_banker",
                "exchange_guard","interstellar_trader","ceres_black_marketeer")),"Incomplete adapter coverage "+seen);
        t.succeed();
    }
}
