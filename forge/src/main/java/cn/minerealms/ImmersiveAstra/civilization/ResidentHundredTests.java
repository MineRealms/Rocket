package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
public final class ResidentHundredTests {
    @GameTest(template="drift_empty",batch="resident100")
    public static void allResidentsKeepTheirOwnAmbitions(GameTestHelper t) {
        var cases=Map.ofEntries(
                Map.entry("interstellar_banker","TRADE"),Map.entry("interstellar_trader","TRADE"),
                Map.entry("exchange_guard","GUARD"),Map.entry("mars_city_grower","FARM"),
                Map.entry("mars_city_ceramist","MAKE"),Map.entry("ice_porter","DELIVER"),
                Map.entry("pump_engineer","POWER"),Map.entry("lunar_villager","DELIVER"),
                Map.entry("mercury_solar_clerk","POWER"),Map.entry("venus_resident","STUDY"),
                Map.entry("proxima_ant_grower","FARM"),Map.entry("proxima_ant_watch","GUARD"),
                Map.entry("proxima_fungal_king","STUDY"),Map.entry("europa_medusan","AID"),
                Map.entry("proxima_grove_tender","FARM"),Map.entry("proxima_night_guide","GUARD"),
                Map.entry("mirror_sentry","GUARD"),Map.entry("silent_priest","AID"),
                Map.entry("europa_medusan_leader","STUDY"),Map.entry("proxima_ant_scout","DELIVER"),
                Map.entry("mars_city_brinemaster","MAKE"),Map.entry("mars_city_warden","GUARD"),
                Map.entry("mercury_drill_walker","POWER"),Map.entry("well_patrol","GUARD"),
                Map.entry("ceres_black_marketeer","TRADE"),Map.entry("mars_city_waymaster","DELIVER"),
                Map.entry("seam_mender","POWER"),Map.entry("ice_factor","TRADE"),
                Map.entry("proxima_ant_queen","STUDY"),Map.entry("vent_mechanic","POWER"),
                Map.entry("echo_guard","GUARD"),Map.entry("light_gatherer","MAKE"),
                Map.entry("proxima_fungal_guard","GUARD"));
        var seen=new HashSet<String>();
        for (var entry:ForgeRegistries.ENTITY_TYPES.getEntries()) {
            var id=entry.getKey().location();
            if (!IA.MODID.equals(id.getNamespace())) continue;
            var type=entry.getValue();
            if (!DefaultAttributes.hasSupplier(type) || !(type.create(t.getLevel()) instanceof PathfinderMob mob)) continue;
            var view=ResidentBehavior.social(mob);
            if (view==null) continue;
            boolean before=ResidentBehavior.volunteer(mob);
            // Hold traits constant to isolate the role and origin of each registered resident.
            view.mood();
            var book=mob.getPersistentData().getCompound("AstraResidentLessons");
            for (String trait:List.of("Care","Caution","Curiosity","Patience","Sociability")) book.putInt(trait,50);
            String bio=view.biography();
            var plan=book.getCompound("Ambition");
            String focus=plan.getString("Field");
            t.assertTrue(bio.contains("志向") && !plan.getBoolean("Local") && !focus.isEmpty()
                    && focus.equals(cases.getOrDefault(id.getPath(),focus)) && view.goalCost(focus)<0,
                    "Wrong origin or work preference "+id+" "+bio+" "+plan);
            var work=new ResidentMind(mob);
            work.result(focus,false,10);
            t.assertTrue(view.goalCost(focus)>0 && plan.getInt("Days")==0,"Failure credited "+id);
            work.result(focus,true,10);
            work.result(focus,true,10);
            var copy=(PathfinderMob)type.create(t.getLevel());
            copy.load(mob.saveWithoutId(new CompoundTag()));
            var restored=ResidentBehavior.social(copy);
            t.assertTrue(plan.getInt("Days")==1 && restored.goalCost(focus)==view.goalCost(focus)
                    && restored.biography().equals(view.biography()) && restored.biography().contains("1/3")
                    && ResidentBehavior.volunteer(copy)==before && copy.getTarget()==null,
                    "Forgot personal effort or changed authority "+id+" "+restored.biography());
            seen.add(id.getPath());
        }
        t.assertTrue(seen.size()>=33 && seen.containsAll(cases.keySet()),"Missing resident group "+seen);
        com.mojang.logging.LogUtils.getLogger().info("RESIDENT100_AMBITIONS count={} types={}",seen.size(),seen);
        t.succeed();
    }
}
