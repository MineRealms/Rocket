package cn.minerealms.ImmersiveAstra.elevator;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.*;
import java.util.*;
import java.util.function.Predicate;

/** Independent seals keep the final orbital recipe exact even after changing a modpack. */
final class WarpSeals {
    record Seal(String mod, List<ItemStack> ingredients, boolean fallback) {}
    private static final Map<String,List<String>> costs=Map.of(
            "thaumcraft",List.of("32 void_ingot","16 thaumium_ingot","16 order_shard","2 advanced_alchemical_construct"),
            "astralsorcery",List.of("1 celestial_collector_crystal","8 prism","16 glass_lens"),
            "botania",List.of("4 gaia_ingot","32 elementium_ingot","8 dragonstone"),
            "pollution",List.of("16 attuned_crystal_wafer","4 astral_lens_advanced","8 living_magic_biofilm"),
            "gtca",List.of("8 space_elevator_internal_structure"),
            "gtnn",List.of("8 radiation_proof_machine_casing"));

    static List<Seal> resolve(Predicate<String> enabled) {
        List<Seal> result=new ArrayList<>();
        for(String mod : WarpParts.modules){
            if(!enabled.test(mod))continue;
            List<ItemStack> ingredients=new ArrayList<>();
            boolean fallback=false;
            for(String cost:costs.get(mod)){
                String[] fields=cost.split(" ");
                var id=ResourceLocation.fromNamespaceAndPath(mod,fields[1]);
                var item=BuiltInRegistries.ITEM.get(id);
                if(item==null || item==Items.AIR){
                    String alias=switch(fields[1]){
                        case "celestial_collector_crystal" -> "attuned_celestial_crystal";
                        case "living_magic_biofilm" -> "magic_control_assembly_ev";
                        default -> null;
                    };
                    if(alias!=null)item=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(mod,alias));
                }
                if(item==null || item==Items.AIR){
                    fallback=true;
                    com.mojang.logging.LogUtils.getLogger().warn("Warp seal {}: missing {}, using supplementary UV materials",mod,id);
                }else ingredients.add(new ItemStack(item,Integer.parseInt(fields[0])));
            }
            result.add(new Seal(mod,ingredients,fallback));
        }
        return result;
    }
    private WarpSeals(){}
}
