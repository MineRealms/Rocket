package cn.minerealms.ImmersiveAstra.mixin.launch;

import cn.minerealms.ImmersiveAstra.bandfolk.HandEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = Villager.class, remap = false)
abstract class BandfolkVillagerBreedingMixin {
    @Redirect(method = {
            "getBreedOffspring(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/npc/Villager;",
            "m_142606_(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/AgeableMob;)Lnet/minecraft/world/entity/npc/Villager;"},
            at = @At(value = "NEW", target = "(Lnet/minecraft/world/entity/EntityType;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/npc/VillagerType;)Lnet/minecraft/world/entity/npc/Villager;"),
            remap = false)
    private Villager bandfolk$createChild(EntityType<? extends Villager> type, Level level, VillagerType variant) {
        var child = new HandEntity(type, level);
        child.setVillagerData(child.getVillagerData().setType(variant));
        return child;
    }
}
