package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.world.item.crafting.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.nbt.CompoundTag;
import java.util.*;

/** Transfer only an observed procedure's preference. The candidate still has to pass its own live recipe check. */
final class ProcedureMemory {
    private ProcedureMemory() {}

    static String signature(ServerLevel level,String id) {
        var key=ResourceLocation.tryParse(id);
        if (key==null) return "";
        var recipe=level.getRecipeManager().byKey(key).map(RecipeHolder::value).orElse(null);
        if (recipe instanceof CraftingRecipe c && !c.isSpecial()) {
            var group=c.getGroup();
            var shape=new StringBuilder(c instanceof ShapedRecipe r?"S"+r.getWidth()+"x"+r.getHeight():"U");
            int unique=0;
            var seen=new HashMap<String,Integer>();
            for (var part:c.getIngredients()) {
                if (part.isEmpty()) { shape.append('-');continue; }
                var items=part.getItems();
                if (items.length==0) return "";
                String family=WorkshopRecipes.id(items[0].getItem());
                if (!seen.containsKey(family)) seen.put(family,++unique);
                shape.append(seen.get(family));
            }
            if (group.isBlank()) return "";
            return "bench/"+group+"/"+shape+"/"+c.getResultItem(level.registryAccess()).getCount();
        }
        if (recipe!=null && net.neoforged.fml.ModList.get().isLoaded("gtceu"))
            return PracticeGT.signature(recipe);
        return "";
    }

    static void teach(ServerLevel l,CompoundTag skills,String id) {
        var signatures=skills.getCompound("Families");
        String shape=signature(l,id);
        if (!shape.isEmpty()) signatures.putString(id,shape);
        var methods=skills.getCompound("Methods");
        for (String k:new ArrayList<>(signatures.getAllKeys())) if (!methods.contains(k)) signatures.remove(k);
        skills.put("Families",signatures);
    }

    static double adjustment(HandEntity h,String id,CompoundTag skills,BandData.Band b) {
        if (!skills.contains("Families") || !(h.level() instanceof ServerLevel l)) return 0;
        String shape=signature(l,id);
        if (shape.isEmpty()) return 0;
        var methods=skills.getCompound("Methods");
        var patterns=skills.getCompound("Families");
        for (String known:patterns.getAllKeys()) {
            if (!shape.equals(patterns.getString(known)) || !methods.hasUUID(known) || !b.canManage(methods.getUUID(known))) continue;
            if (skills.getCompound("Steps").getCompound(known).contains("Workflow")) continue;
            if (shape.equals(signature(l,known))) return -1;
        }
        return 0;
    }
}
