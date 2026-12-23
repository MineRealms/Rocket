package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** Verified result of a player's setup. No arbitrary machine NBT or commands are recorded. */
final class PracticeGT {
    static String signature(net.minecraft.world.item.crafting.Recipe<?> recipe) {
        if (!(recipe instanceof com.gregtechceu.gtceu.api.recipe.GTRecipe gt)) return "";
        var item=com.gregtechceu.gtceu.api.capability.recipe.ItemRecipeCapability.CAP;
        if (gt.inputs.size()!=1 || gt.outputs.size()!=1 || !gt.conditions.isEmpty()) return "";
        var consumed=new java.util.ArrayList<Integer>();
        for (var input:gt.getInputContents(item)) {
            if (!(input.content instanceof net.minecraft.world.item.crafting.Ingredient in)) return "";
            if (input.chance==0) {
                if (in.getItems().length!=1) return "";
                consumed.add(in.getItems()[0].save(new net.minecraft.nbt.CompoundTag()).hashCode());
            } else if (input.chance==input.maxChance)
                consumed.add(in instanceof com.gregtechceu.gtceu.api.recipe.ingredient.SizedIngredient s?s.getAmount():1);
            else return "";
        }
        var products=gt.getOutputContents(item);
        if (products.size()!=1 || !(products.get(0).content instanceof net.minecraft.world.item.crafting.Ingredient v)
                || v.getItems().length!=1 || products.get(0).chance!=products.get(0).maxChance) return "";
        return "gt/"+gt.getType()+"/"+consumed+"/"+v.getItems()[0].getCount();
    }

    static String demonstrated(ServerPlayer p,BandData.Band b,HandEntity h) {
        if (!(p.pick(6,1,false) instanceof BlockHitResult hit) || hit.getType()!=HitResult.Type.BLOCK
                || p.getMainHandItem().isEmpty()) return null;
        var at=hit.getBlockPos();
        var l=p.serverLevel();
        if (!at.closerToCenterThan(h.position(),10) || !l.hasChunkAt(at) || !l.mayInteract(p,at)
                || !CrewSpace.mayUse(l,at,b.commander) || !FactoryGT.allowed(l,at,b.commander)) return null;
        for (String key:FactoryFleet.machines(b.workOrder)) {
            var mark=b.workOrder.getCompound(key);
            if (!CrewOrders.samePlace(mark,l,at) || mark.hasUUID("Issuer") && !b.canManage(mark.getUUID("Issuer"))) continue;
            var line=FactoryGT.line(l,at,Direction.from3DDataValue(mark.getInt("Face")),p.getMainHandItem().copyWithCount(1));
            if (line.input()!=null && line.output()!=null && line.batch()!=null && line.problem().isEmpty() && !line.busy())
                return line.batch().id();
        }
        return null;
    }
}
